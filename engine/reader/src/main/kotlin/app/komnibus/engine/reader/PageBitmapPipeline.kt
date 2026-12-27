package app.komnibus.engine.reader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.util.LruCache
import app.komnibus.source.api.ComicSource
import app.komnibus.source.api.PageSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

data class DecodedPage(
    val pageIndex: Int,
    val slices: List<Bitmap>,
    val dimensions: PageDimensions,
    val cropRect: NormalizedCropRect = NormalizedCropRect(),
    val rawWidth: Int = dimensions.width,
    val rawHeight: Int = dimensions.height,
)

/**
 * Memory-bounded LRU page decoder & prefetcher with automatic tall-image chunking
 * so Webtoon/Infinity vertical strips never hit Android's 4096px GPU texture limit.
 */
class PageBitmapPipeline(
    private val source: ComicSource,
    private val pages: List<PageSource>,
    private val scope: CoroutineScope,
    private val maxEdgePx: Int = 3840,
    private val webtoonSliceHeightPx: Int = 2400,
    @Volatile var cropBorders: Boolean = false,
) {
    private val maxCacheBytes: Int = ((Runtime.getRuntime().maxMemory() / 4L).coerceIn(32L * 1024 * 1024, 256L * 1024 * 1024)).toInt()

    private val cache = object : LruCache<Int, DecodedPage>(maxCacheBytes) {
        override fun sizeOf(key: Int, value: DecodedPage): Int =
            value.slices.sumOf { it.allocationByteCount }
    }

    private val thumbnailCache = object : LruCache<Int, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: Int, value: Bitmap): Int = value.allocationByteCount
    }

    private val rawBytesCache = object : LruCache<Int, ByteArray>(16 * 1024 * 1024) {
        override fun sizeOf(key: Int, value: ByteArray): Int = value.size
    }

    private val pageLocks = ConcurrentHashMap<Int, Mutex>()
    private val prefetchJobs = ConcurrentHashMap<Int, Job>()
    private val generation = AtomicInteger(0)

    fun invalidatePages() {
        generation.incrementAndGet()
        prefetchJobs.values.forEach { it.cancel() }
        prefetchJobs.clear()
        cache.evictAll()
        rawBytesCache.evictAll()
    }

    suspend fun loadThumbnail(pageIndex: Int, maxThumbEdgePx: Int = 180): Bitmap? {
        if (pageIndex !in pages.indices) return null
        thumbnailCache.get(pageIndex)?.let { return it }
        cache.get(pageIndex)?.slices?.firstOrNull()?.let { full ->
            val thumb = withContext(Dispatchers.Default) {
                val ratio = (maxThumbEdgePx.toFloat() / maxOf(full.width, full.height).coerceAtLeast(1)).coerceAtMost(1f)
                Bitmap.createScaledBitmap(
                    full,
                    (full.width * ratio).toInt().coerceAtLeast(24),
                    (full.height * ratio).toInt().coerceAtLeast(24),
                    true,
                )
            }
            thumbnailCache.put(pageIndex, thumb)
            return thumb
        }
        return withContext(Dispatchers.IO) {
            try {
                val bytes = source.fetchPageStream(pages[pageIndex]).use { it.stream.readBoundedBytes(MAX_PAGE_BYTES) }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
                val sample = computeSampleSize(bounds.outWidth, bounds.outHeight, maxThumbEdgePx, sliceForWebtoon = false)
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.also { bmp ->
                    thumbnailCache.put(pageIndex, bmp)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                null
            }
        }
    }

    fun getCached(pageIndex: Int): DecodedPage? = cache.get(pageIndex)

    suspend fun loadPage(pageIndex: Int, sliceForWebtoon: Boolean = false): DecodedPage? {
        if (pageIndex !in pages.indices) return null
        cache.get(pageIndex)?.let { return it }

        val expectedGen = generation.get()
        val lock = pageLocks.computeIfAbsent(pageIndex) { Mutex() }
        return lock.withLock {
            if (generation.get() == expectedGen) {
                cache.get(pageIndex)?.let { return@withLock it }
            }
            withContext(Dispatchers.IO) {
                try {
                    val rawBytes = source.fetchPageStream(pages[pageIndex]).use { it.stream.readBoundedBytes(MAX_PAGE_BYTES) }
                    decodeAndSlice(pageIndex, rawBytes, sliceForWebtoon)?.let { decoded ->
                        if (generation.get() == expectedGen) {
                            cache.put(pageIndex, decoded)
                            decoded
                        } else {
                            null
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    null
                }
            }
        }
    }

    fun prefetchAround(centerPage: Int, radius: Int = 2, sliceForWebtoon: Boolean = false) {
        val range = (centerPage - 1).coerceAtLeast(0)..(centerPage + radius).coerceAtMost(pages.lastIndex)
        prefetchJobs.entries.removeAll { (idx, job) ->
            if (idx !in range) {
                job.cancel()
                true
            } else {
                !job.isActive
            }
        }
        for (idx in range) {
            if (cache.get(idx) != null) continue
            if (prefetchJobs[idx]?.isActive == true) continue
            val job = scope.launch(Dispatchers.IO) {
                loadPage(idx, sliceForWebtoon)
            }
            prefetchJobs[idx] = job
            job.invokeOnCompletion { prefetchJobs.remove(idx, job) }
        }
    }

    fun clear() {
        generation.incrementAndGet()
        prefetchJobs.values.forEach { it.cancel() }
        prefetchJobs.clear()
        cache.evictAll()
        thumbnailCache.evictAll()
        rawBytesCache.evictAll()
    }

    /**
     * Decodes a zoomed panel region at 100% native resolution via [BitmapRegionDecoder]
     * when the base page had to be downsampled (`sampleSize > 1`). Returns `null` if the
     * page was already decoded at full 1:1 native resolution.
     */
    suspend fun loadNativeRegion(
        pageIndex: Int,
        leftNorm: Float,
        topNorm: Float,
        rightNorm: Float,
        bottomNorm: Float,
        maxRegionEdgePx: Int = 2048,
    ): Bitmap? = withContext(Dispatchers.IO) {
        val bytes = rawBytesCache.get(pageIndex) ?: return@withContext null
        val cached = cache.get(pageIndex) ?: return@withContext null
        val cropRect = cached.cropRect
        val (uLeft, uTop) = cropRect.toUncropped(leftNorm.coerceIn(0f, 1f), topNorm.coerceIn(0f, 1f))
        val (uRight, uBottom) = cropRect.toUncropped(rightNorm.coerceIn(0f, 1f), bottomNorm.coerceIn(0f, 1f))
        if (uRight <= uLeft || uBottom <= uTop) return@withContext null
        runCatching {
            val decoder = BitmapRegionDecoder.newInstance(bytes, 0, bytes.size, false)
            try {
                val rw = decoder.width
                val rh = decoder.height
                val l = (uLeft * rw).toInt().coerceIn(0, (rw - 1).coerceAtLeast(0))
                val t = (uTop * rh).toInt().coerceIn(0, (rh - 1).coerceAtLeast(0))
                val r = (uRight * rw).toInt().coerceIn(l + 1, rw)
                val b = (uBottom * rh).toInt().coerceIn(t + 1, rh)
                val regionMaxEdge = maxOf(r - l, b - t)
                var sample = 1
                while (regionMaxEdge / sample > maxRegionEdgePx) sample *= 2
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                decoder.decodeRegion(Rect(l, t, r, b), opts)
            } finally {
                decoder.recycle()
            }
        }.getOrNull()
    }

    private fun decodeAndSlice(
        pageIndex: Int,
        bytes: ByteArray,
        sliceForWebtoon: Boolean,
    ): DecodedPage? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val rawW = bounds.outWidth
        val rawH = bounds.outHeight
        if (rawW <= 0 || rawH <= 0) return null

        val sampleSize = computeSampleSize(rawW, rawH, maxEdgePx, sliceForWebtoon)
        if (sampleSize > 1 && bytes.size <= MAX_RAW_BYTES_CACHE_ITEM) {
            rawBytesCache.put(pageIndex, bytes)
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        // Stream tall webtoon strips through BitmapRegionDecoder so giant vertical PNG/JPEGs never OOM
        val estimatedHeight = rawH / sampleSize
        if (sliceForWebtoon && estimatedHeight > webtoonSliceHeightPx) {
            val regionSlices = runCatching {
                decodeTallRegions(bytes, rawW, rawH, sampleSize, webtoonSliceHeightPx)
            }.getOrNull()
            if (!regionSlices.isNullOrEmpty()) {
                val totalH = regionSlices.sumOf { it.height }
                val dims = PageDimensions(width = regionSlices.first().width, height = totalH)
                return DecodedPage(
                    pageIndex = pageIndex,
                    slices = regionSlices,
                    dimensions = dims,
                    rawWidth = rawW,
                    rawHeight = rawH,
                )
            }
        }

        val rawDecoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) ?: return null
        val (full, cropRect) = if (cropBorders && !sliceForWebtoon) {
            PageMarginCropper.cropBitmapWithRect(rawDecoded).also { (cropped, _) ->
                if (cropped !== rawDecoded) rawDecoded.recycle()
            }
        } else {
            rawDecoded to NormalizedCropRect()
        }
        val dims = PageDimensions(width = full.width, height = full.height)

        val slices = if (full.height > webtoonSliceHeightPx) {
            sliceTallBitmap(full, webtoonSliceHeightPx).also {
                if (it.size > 1) full.recycle()
            }
        } else {
            listOf(full)
        }
        return DecodedPage(
            pageIndex = pageIndex,
            slices = slices,
            dimensions = dims,
            cropRect = cropRect,
            rawWidth = (rawW * cropRect.width).toInt().coerceAtLeast(full.width),
            rawHeight = (rawH * cropRect.height).toInt().coerceAtLeast(full.height),
        )
    }

    private fun decodeTallRegions(
        bytes: ByteArray,
        rawW: Int,
        rawH: Int,
        sampleSize: Int,
        sliceHeightPx: Int,
    ): List<Bitmap> {
        val decoder = BitmapRegionDecoder.newInstance(bytes, 0, bytes.size)
        return try {
            val stepRaw = (sliceHeightPx * sampleSize).coerceAtLeast(512)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val slices = mutableListOf<Bitmap>()
            var y = 0
            while (y < rawH) {
                val bottom = minOf(y + stepRaw, rawH)
                val slice = decoder.decodeRegion(Rect(0, y, rawW, bottom), opts)
                if (slice != null) slices += slice
                y = bottom
            }
            slices
        } finally {
            decoder.recycle()
        }
    }

    private fun computeSampleSize(
        width: Int,
        height: Int,
        maxEdge: Int,
        sliceForWebtoon: Boolean,
    ): Int {
        var sample = 1
        // For tall Webtoon strips, only downsample width; height gets sliced cleanly.
        val constrainDimension = if (sliceForWebtoon && height > width * 2) width else maxOf(width, height)
        while (constrainDimension / sample > maxEdge) {
            sample *= 2
        }
        return sample
    }

    private fun sliceTallBitmap(bitmap: Bitmap, sliceHeight: Int): List<Bitmap> {
        val slices = mutableListOf<Bitmap>()
        var y = 0
        while (y < bitmap.height) {
            val h = minOf(sliceHeight, bitmap.height - y)
            slices += Bitmap.createBitmap(bitmap, 0, y, bitmap.width, h)
            y += h
        }
        return slices
    }

    private fun InputStream.readBoundedBytes(maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = read(buf)
            if (read < 0) break
            total += read
            check(total <= maxBytes) { "Page image exceeds ${maxBytes / (1024 * 1024)} MB safety limit" }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    companion object {
        private const val MAX_PAGE_BYTES = 50 * 1024 * 1024
        private const val MAX_RAW_BYTES_CACHE_ITEM = 12 * 1024 * 1024
    }
}
