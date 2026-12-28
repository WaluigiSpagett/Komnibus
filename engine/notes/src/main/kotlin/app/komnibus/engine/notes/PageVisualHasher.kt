package app.komnibus.engine.notes

import android.graphics.Bitmap
import app.komnibus.core.model.PageNote
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

sealed interface VisualAlignmentResult {
    data object NoHash : VisualAlignmentResult
    data class MatchedExact(val hammingDistance: Int) : VisualAlignmentResult
    data class MatchedShifted(val offset: Int, val hammingDistance: Int) : VisualAlignmentResult
    data class Unmatched(val bestDistance: Int) : VisualAlignmentResult
}

/**
 * Pure 64-bit difference hash (`dHash`) perceptual visual verifier.
 * Stores ZERO image pixels — only an 8-byte Long fingerprint — so Komnibus can:
 *  1. Auto-align partner sticky notes across editions with extra covers/credit pages (±2 pages).
 *  2. Refuse to paste a sticky note onto completely mismatched artwork.
 */
@Singleton
class PageVisualHasher @Inject constructor() {

    fun computeFullPageDHash(bitmap: Bitmap): Long =
        computeRegionDHash(bitmap, 0f, 0f, 1f, 1f)

    /**
     * Returns `null` for nearly uniform/blank solid-color pages (`maxLuma - minLuma < 8`)
     * so blank pages never anchor false ±1/±2 edition shifts.
     */
    fun computeFullPageDHashOrNull(bitmap: Bitmap): Long? {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 1 || h <= 1) return null
        val grid = downsampleToLumaGrid(bitmap, 0, 0, w, h)
        if (isFlatLuma(grid)) return null
        return computeDHashFromLuma(GRID_W, GRID_H, grid)
    }

    fun computePatchDHash(
        bitmap: Bitmap,
        xNorm: Float,
        yNorm: Float,
        widthNorm: Float = 0.28f,
        heightNorm: Float = 0.20f,
    ): Long {
        val left = xNorm.coerceIn(0f, 0.9f)
        val top = yNorm.coerceIn(0f, 0.9f)
        val right = (left + widthNorm.coerceIn(0.08f, 1f)).coerceAtMost(1f)
        val bottom = (top + heightNorm.coerceIn(0.08f, 1f)).coerceAtMost(1f)
        return computeRegionDHash(bitmap, left, top, right, bottom)
    }

    private fun computeRegionDHash(
        bitmap: Bitmap,
        leftNorm: Float,
        topNorm: Float,
        rightNorm: Float,
        bottomNorm: Float,
    ): Long {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 1 || h <= 1) return 0L

        val x0 = (leftNorm * (w - 1)).roundToInt().coerceIn(0, w - 1)
        val y0 = (topNorm * (h - 1)).roundToInt().coerceIn(0, h - 1)
        val x1 = (rightNorm * (w - 1)).roundToInt().coerceIn(x0 + 1, w - 1)
        val y1 = (bottomNorm * (h - 1)).roundToInt().coerceIn(y0 + 1, h - 1)

        val grid = downsampleToLumaGrid(
            bitmap = bitmap,
            x0 = x0,
            y0 = y0,
            regionW = (x1 - x0 + 1).coerceAtLeast(1),
            regionH = (y1 - y0 + 1).coerceAtLeast(1),
        )
        return computeDHashFromLuma(GRID_W, GRID_H, grid)
    }

    /**
     * Filtered downscale to a 9x8 grayscale grid so dHash is invariant across decode
     * resolutions (e.g. 2200px vs 3840px) and minor scaling/compression differences.
     */
    private fun downsampleToLumaGrid(
        bitmap: Bitmap,
        x0: Int,
        y0: Int,
        regionW: Int,
        regionH: Int,
    ): IntArray {
        val isFullBitmap = x0 == 0 && y0 == 0 && regionW == bitmap.width && regionH == bitmap.height
        val region = if (isFullBitmap) {
            bitmap
        } else {
            Bitmap.createBitmap(bitmap, x0, y0, regionW, regionH)
        }
        val scaled = if (region.width == GRID_W && region.height == GRID_H) {
            region
        } else {
            Bitmap.createScaledBitmap(region, GRID_W, GRID_H, true)
        }
        val grid = IntArray(GRID_W * GRID_H)
        for (gy in 0 until GRID_H) {
            for (gx in 0 until GRID_W) {
                val color = scaled.getPixel(gx, gy)
                val r = (color shr 16) and 0xFF
                val g = (color shr 8) and 0xFF
                val b = color and 0xFF
                grid[gy * GRID_W + gx] = (r * 299 + g * 587 + b * 114) / 1000
            }
        }
        if (scaled !== region && scaled !== bitmap) {
            scaled.recycle()
        }
        if (region !== bitmap) {
            region.recycle()
        }
        return grid
    }

    companion object {
        const val GRID_W = 9
        const val GRID_H = 8
        const val DEFAULT_MAX_HAMMING_DISTANCE = 12

        /**
         * Pure-Kotlin dHash over any grayscale luma buffer (`width x height`, values 0..255).
         * Directly unit-testable on the JVM without Android Bitmap.
         */
        fun computeDHashFromLuma(width: Int, height: Int, luma: IntArray): Long {
            if (width < 2 || height < 2 || luma.size < width * height) return 0L
            var hash = 0L
            var bitIndex = 0
            for (gy in 0 until 8) {
                val sy = (gy * (height - 1)) / 7
                for (gx in 0 until 8) {
                    val sxLeft = (gx * (width - 1)) / 8
                    val sxRight = ((gx + 1) * (width - 1)) / 8
                    val left = luma[sy * width + sxLeft]
                    val right = luma[sy * width + sxRight]
                    if (left > right) {
                        hash = hash or (1L shl bitIndex)
                    }
                    bitIndex++
                }
            }
            return hash
        }

        fun isFlatLuma(luma: IntArray, minSpread: Int = 8): Boolean {
            if (luma.isEmpty()) return true
            var minV = Int.MAX_VALUE
            var maxV = Int.MIN_VALUE
            for (v in luma) {
                if (v < minV) minV = v
                if (v > maxV) maxV = v
            }
            return (maxV - minV) < minSpread
        }

        fun hammingDistance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

        /**
         * Verifies whether a note's stored `pageVisualHash` matches the current page,
         * or matches a nearby page within ±2 offsets (e.g., extra cover / credits page).
         */
        fun resolveNotePageAlignment(
            note: PageNote,
            currentPageIndex: Int,
            pageHashes: Map<Int, Long>,
            maxDistance: Int = DEFAULT_MAX_HAMMING_DISTANCE,
        ): VisualAlignmentResult {
            val expected = note.pageVisualHash ?: return VisualAlignmentResult.NoHash
            val exactHash = pageHashes[currentPageIndex]
            val exactDist = exactHash?.let { hammingDistance(expected, it) }
            if (exactDist != null && exactDist <= maxDistance) {
                return VisualAlignmentResult.MatchedExact(exactDist)
            }

            var bestOffset = 0
            var bestDist = exactDist ?: Int.MAX_VALUE
            for (offset in listOf(-1, 1, -2, 2)) {
                val candidateHash = pageHashes[currentPageIndex + offset] ?: continue
                val d = hammingDistance(expected, candidateHash)
                if (d < bestDist) {
                    bestDist = d
                    bestOffset = offset
                }
            }
            return when {
                bestOffset != 0 && bestDist <= maxDistance -> VisualAlignmentResult.MatchedShifted(bestOffset, bestDist)
                exactDist == null -> VisualAlignmentResult.NoHash
                else -> VisualAlignmentResult.Unmatched(bestDist)
            }
        }

        /**
         * Determines whether a note should be rendered inline on [currentPageIndex] instead of
         * being relegated to the unmatched-notes bar.
         *
         * Notes from the exact same file fingerprint share 1:1 page indices regardless of decode
         * resolution or legacy point-sampled hashes, and the user's own notes on streamed /
         * unfingerprinted sources are likewise trusted directly.
         */
        fun isNoteTrustedForPage(
            note: PageNote,
            currentPageIndex: Int,
            pageHashes: Map<Int, Long>,
            myAuthorId: String,
            activeFileFingerprint: String?,
            maxDistance: Int = DEFAULT_MAX_HAMMING_DISTANCE,
        ): Boolean {
            if (!activeFileFingerprint.isNullOrBlank() && note.fileFingerprint == activeFileFingerprint) {
                return true
            }
            if (note.authorId == myAuthorId && (activeFileFingerprint.isNullOrBlank() || note.fileFingerprint.isNullOrBlank())) {
                return true
            }
            val alignment = resolveNotePageAlignment(note, currentPageIndex, pageHashes, maxDistance)
            return alignment !is VisualAlignmentResult.Unmatched && alignment !is VisualAlignmentResult.MatchedShifted
        }
    }
}
