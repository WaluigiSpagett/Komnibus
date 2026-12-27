package app.komnibus.engine.smartpanel

import android.content.Context
import android.graphics.Bitmap
import app.komnibus.core.database.dao.PanelCacheDao
import app.komnibus.core.database.entity.PanelCacheEntity
import app.komnibus.core.datastore.UserPreferencesRepository
import app.komnibus.core.model.PanelBox
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Optional community/user JSON sidecar schema for exact authored panel coordinates.
 */
@Serializable
data class SidecarPanelMap(
    val schemaVersion: Int = 1,
    val pages: Map<Int, List<PanelBox>> = emptyMap(),
)

/**
 * Extension point for the optional downloadable ONNX / LiteRT comic-panel object detector.
 * Zero memory overhead by default; activates automatically when enabled and a model file is present.
 */
interface OptionalMlPanelDetector {
    val isModelInstalled: Boolean
    suspend fun detect(bitmap: Bitmap, isRtl: Boolean): PanelDetectionResult?
}

/**
 * Hybrid Smart Panel Pipeline:
 * 1. Room SQLite PanelCache hit (instant)
 * 2. Optional JSON sidecar override
 * 3. Fast Pure-Kotlin CV Gutter/X-Y Cut detector (~15ms)
 * 4. Optional downloadable ONNX ML detector (when enabled, installed, & CV confidence is low)
 * 5. Smart Quadrant / Wide-Splash fallback
 */
@Singleton
class HybridSmartPanelEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val panelCacheDao: PanelCacheDao,
    private val mlDetector: DefaultMlPanelDetector,
    private val preferencesRepository: UserPreferencesRepository,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val sidecarDir: File by lazy { File(context.filesDir, "panel_sidecars").apply { mkdirs() } }

    val mlModelStatus: StateFlow<MlModelStatus> = mlDetector.status

    suspend fun downloadMlModel(url: String, expectedSha256: String? = null): Result<Unit> {
        val result = mlDetector.downloadModel(url, expectedSha256)
        if (result.isSuccess) {
            preferencesRepository.setSmartPanelMlEnabled(true)
            panelCacheDao.clearAll()
        }
        return result
    }

    suspend fun deleteMlModel() {
        mlDetector.deleteModel()
        preferencesRepository.setSmartPanelMlEnabled(false)
        panelCacheDao.clearAll()
    }

    suspend fun clearCache() {
        panelCacheDao.clearAll()
    }

    suspend fun detectPanels(
        entryId: String,
        pageIndex: Int,
        bitmap: Bitmap,
        isRtl: Boolean,
        cropBorders: Boolean = false,
    ): List<PanelBox> = withContext(Dispatchers.Default) {
        val cacheKey = "${entryId}:${if (isRtl) "rtl" else "ltr"}:${if (cropBorders) "crop" else "raw"}"

        val mlEnabled = runCatching { preferencesRepository.preferences.first().smartPanelMlEnabled }.getOrDefault(true)
        val mlActive = mlEnabled && mlDetector.isModelInstalled

        // 1. SQLite cache hit (respects ML toggle, crop state & auto-upgrades legacy pre-v4.4 / pre-v3.3 cache entries)
        panelCacheDao.getPanels(cacheKey, pageIndex)
            ?.takeIf { cached ->
                cached.panels.isNotEmpty() && when {
                    cached.detectorVersion == "sidecar-v1" -> true
                    mlActive -> cached.detectorVersion.startsWith("onnx-yolo13n-v4.4")
                    else -> cached.detectorVersion.startsWith("cv-v3.3") || cached.detectorVersion == "fallback-quadrant"
                }
            }
            ?.let { return@withContext it.panels }

        val aspect = bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1).toFloat()
        val isUltraWideBanner = aspect > 2.20f
        if (isUltraWideBanner) {
            val bannerPanels = listOf(PanelBox(0f, 0f, 1f, 1f, orderIndex = 0, confidence = 0.95f))
            cachePanels(cacheKey, pageIndex, bannerPanels, if (mlActive) "onnx-yolo13n-v4.4-banner" else "cv-v3.3-banner")
            return@withContext bannerPanels
        }
        val isDoubleSpread = aspect in 1.15f..2.20f

        // 2. Sidecar JSON override
        loadSidecarPanels(entryId, pageIndex, isRtl, isDoubleSpread)?.let { sidecarPanels ->
            cachePanels(cacheKey, pageIndex, sidecarPanels, "sidecar-v1")
            return@withContext sidecarPanels
        }

        // 3. Primary Neural Comic Panel + Speech-Bubble Detector + Hybrid Pixel-Gutter CV Refinement
        if (mlActive) {
            val rawMl = mlDetector.detectRawWithMetadata(bitmap)
            val isWraparoundCover = isDoubleSpread &&
                pageIndex == 0 &&
                (rawMl?.bubbleCount ?: 0) == 0 &&
                rawMl?.panels?.any { it.width * it.height >= 0.72f } == true
            if (isWraparoundCover) {
                val coverPanels = listOf(PanelBox(0f, 0f, 1f, 1f, orderIndex = 0, confidence = rawMl?.avgConfidence ?: 0.95f))
                cachePanels(cacheKey, pageIndex, coverPanels, "onnx-yolo13n-v4.4-cover")
                return@withContext coverPanels
            }
            val spreadHalfResult = if (isDoubleSpread && bitmap.width >= 128) {
                detectCleanSpineDoubleSpread(bitmap, isRtl, rawMl)
            } else {
                null
            }
            if (spreadHalfResult != null) {
                val (ordered, _) = spreadHalfResult
                cachePanels(cacheKey, pageIndex, ordered, "onnx-yolo13n-v4.4-split")
                return@withContext ordered
            }

            if (rawMl != null && rawMl.panels.isNotEmpty()) {
                val refined = refineWithPixels(bitmap, rawMl.panels, isDoubleSpread = isDoubleSpread)
                val squared = ClassicCvPanelDetector.squareAndAlignBoxes(refined)
                val cleaned = OnnxYoloPanelPostProcessor.deduplicateAndUnwrap(
                    panels = squared,
                    isDoubleSpread = isDoubleSpread,
                )
                val ordered = PanelOrderSorter.sort(cleaned, isRtl = isRtl, isDoubleSpread = isDoubleSpread)
                val isCoverOrNoZoom = CoverAndSplashClassifier.isCoverOrNoZoomSplash(
                    panels = ordered,
                    pageIndex = pageIndex,
                    isDoubleSpread = isDoubleSpread,
                    bubbleCount = rawMl.bubbleCount,
                )
                if (isCoverOrNoZoom) {
                    val coverPanels = listOf(PanelBox(0f, 0f, 1f, 1f, orderIndex = 0, confidence = rawMl.avgConfidence))
                    cachePanels(cacheKey, pageIndex, coverPanels, "onnx-yolo13n-v4.4-cover")
                    return@withContext coverPanels
                }
                if (ordered.size >= 2) {
                    cachePanels(cacheKey, pageIndex, ordered, "onnx-yolo13n-v4.4")
                    return@withContext ordered
                }
            }
        }

        // 4. Fast Pure-Kotlin CV Fallback (cv-v3) if ONNX is disabled or returns no panels
        val softwareBmp = if (bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            bitmap
        }
        val scaled = downscaleForAnalysis(softwareBmp, maxEdge = 720)
        if (softwareBmp !== bitmap && softwareBmp !== scaled) {
            softwareBmp.recycle()
        }
        val cvResult = try {
            val pixels = IntArray(scaled.width * scaled.height)
            scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
            ClassicCvPanelDetector.detectFromPixels(
                pixels = pixels,
                width = scaled.width,
                height = scaled.height,
                isRtl = isRtl,
            )
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }

        val cvIsCoverOrNoZoom = CoverAndSplashClassifier.isCoverOrNoZoomSplash(
            panels = cvResult.panels,
            pageIndex = pageIndex,
            isDoubleSpread = isDoubleSpread,
            bubbleCount = 0,
            fromCvFallback = true,
        )
        val finalResult = when {
            cvResult.confidence >= 0.7f && cvResult.panels.size >= 2 && !cvIsCoverOrNoZoom -> cvResult.copy(
                detectorId = if (mlActive) "onnx-yolo13n-v4.4-cv-fallback" else "cv-v3.3",
            )
            pageIndex == 0 || cvIsCoverOrNoZoom || (mlActive && !isDoubleSpread) -> PanelDetectionResult(
                panels = listOf(PanelBox(0f, 0f, 1f, 1f, orderIndex = 0, confidence = 0.9f)),
                confidence = 0.9f,
                detectorId = if (mlActive) "onnx-yolo13n-v4.4-cover" else "cv-v3.3-cover",
            )
            else -> PanelDetectionResult(
                panels = PanelOrderSorter.fallbackQuadrants(isDoubleSpread, isRtl),
                confidence = 0.5f,
                detectorId = "fallback-quadrant",
            )
        }

        cachePanels(cacheKey, pageIndex, finalResult.panels, finalResult.detectorId)
        finalResult.panels
    }

    private suspend fun detectCleanSpineDoubleSpread(
        bitmap: Bitmap,
        isRtl: Boolean,
        fullRaw: RawMlDetection? = null,
    ): Pair<List<PanelBox>, Float>? {
        val resolvedFullRaw = fullRaw ?: mlDetector.detectRawWithMetadata(bitmap)
        val hasCrossSpinePanel = resolvedFullRaw?.panels?.any { box ->
            val area = box.width * box.height
            box.left < 0.46f && box.right > 0.54f && area < 0.85f
        } == true
        if (hasCrossSpinePanel) return null

        val softwareBmp = if (bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            bitmap
        }
        val spineX = softwareBmp.width / 2
        if (spineX < 64 || softwareBmp.width - spineX < 64) {
            if (softwareBmp !== bitmap) softwareBmp.recycle()
            return null
        }

        val leftBmp = Bitmap.createBitmap(softwareBmp, 0, 0, spineX, softwareBmp.height)
        val rightBmp = Bitmap.createBitmap(softwareBmp, spineX, 0, softwareBmp.width - spineX, softwareBmp.height)
        return try {
            val spineNorm = spineX.toFloat() / softwareBmp.width.toFloat()
            val leftRaw = mlDetector.detectRaw(leftBmp)
            val rightRaw = mlDetector.detectRaw(rightBmp)
            if (leftRaw == null || rightRaw == null || leftRaw.first.isEmpty() || rightRaw.first.isEmpty()) {
                return null
            }

            val leftOrdered = refineSortHalf(leftBmp, leftRaw.first, isRtl)
                .map { b ->
                    b.copy(
                        left = (b.left * spineNorm).coerceIn(0f, 0.99f),
                        right = (b.right * spineNorm).coerceIn((b.left * spineNorm) + 0.01f, 1f),
                    )
                }
            val rightOrdered = refineSortHalf(rightBmp, rightRaw.first, isRtl)
                .map { b ->
                    val mappedL = (spineNorm + b.left * (1f - spineNorm)).coerceIn(0f, 0.99f)
                    val mappedR = (spineNorm + b.right * (1f - spineNorm)).coerceIn(mappedL + 0.01f, 1f)
                    b.copy(left = mappedL, right = mappedR)
                }

            val combined = (if (isRtl) rightOrdered + leftOrdered else leftOrdered + rightOrdered)
                .mapIndexed { idx, box -> box.copy(orderIndex = idx) }
            val avgConf = ((leftRaw.second + rightRaw.second) * 0.5f).coerceIn(0f, 1f)
            if (combined.size >= 2) combined to avgConf else null
        } finally {
            leftBmp.recycle()
            rightBmp.recycle()
            if (softwareBmp !== bitmap) softwareBmp.recycle()
        }
    }

    private fun refineSortHalf(halfBmp: Bitmap, rawPanels: List<PanelBox>, isRtl: Boolean): List<PanelBox> {
        val refined = refineWithPixels(halfBmp, rawPanels, isDoubleSpread = false)
        val squared = ClassicCvPanelDetector.squareAndAlignBoxes(refined)
        val cleaned = OnnxYoloPanelPostProcessor.deduplicateAndUnwrap(squared, isDoubleSpread = false)
        return PanelOrderSorter.sort(cleaned, isRtl = isRtl, isDoubleSpread = false)
    }

    private fun refineWithPixels(
        bitmap: Bitmap,
        rawPanels: List<PanelBox>,
        isDoubleSpread: Boolean = bitmap.width > bitmap.height * 1.15f,
    ): List<PanelBox> {
        val softwareBmp = if (bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            bitmap
        }
        val scaled = downscaleForAnalysis(softwareBmp, maxEdge = 480)
        if (softwareBmp !== bitmap && softwareBmp !== scaled) {
            softwareBmp.recycle()
        }
        return try {
            val pixels = IntArray(scaled.width * scaled.height)
            scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
            ClassicCvPanelDetector.refineMlPanelsWithPixels(
                pixels = pixels,
                width = scaled.width,
                height = scaled.height,
                mlPanels = rawPanels,
                isDoubleSpread = isDoubleSpread,
            )
        } catch (_: Throwable) {
            rawPanels
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }
    }

    private fun loadSidecarPanels(
        entryId: String,
        pageIndex: Int,
        isRtl: Boolean,
        isDoubleSpread: Boolean,
    ): List<PanelBox>? {
        val safeId = entryId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val file = File(sidecarDir, "$safeId.json")
        if (!file.exists()) return null
        return runCatching {
            val map = json.decodeFromString<SidecarPanelMap>(file.readText())
            map.pages[pageIndex]?.takeIf { it.isNotEmpty() }?.let {
                PanelOrderSorter.sort(it, isRtl = isRtl, isDoubleSpread = isDoubleSpread)
            }
        }.getOrNull()
    }

    private suspend fun cachePanels(cacheKey: String, pageIndex: Int, panels: List<PanelBox>, detector: String) {
        panelCacheDao.putPanels(
            PanelCacheEntity(
                entryId = cacheKey,
                pageIndex = pageIndex,
                panels = panels,
                detectorVersion = detector,
                updatedAtEpochMs = System.currentTimeMillis(),
            ),
        )
    }

    private fun downscaleForAnalysis(bitmap: Bitmap, maxEdge: Int): Bitmap {
        val largest = maxOf(bitmap.width, bitmap.height)
        if (largest <= maxEdge) return bitmap
        val scale = maxEdge.toFloat() / largest.toFloat()
        val rawW = (bitmap.width * scale).toInt()
        val rawH = (bitmap.height * scale).toInt()
        val w = if (bitmap.width >= 32 && bitmap.height > bitmap.width * 6) rawW.coerceAtLeast(1) else rawW.coerceAtLeast(32)
        val h = if (bitmap.height >= 32 && bitmap.width > bitmap.height * 6) rawH.coerceAtLeast(1) else rawH.coerceAtLeast(32)
        return Bitmap.createScaledBitmap(bitmap, w, h, true)
    }
}
