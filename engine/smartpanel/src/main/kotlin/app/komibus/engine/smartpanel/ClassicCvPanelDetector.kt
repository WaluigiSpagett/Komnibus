package app.komibus.engine.smartpanel

import app.komibus.core.model.PanelBox
import kotlin.math.abs

data class RawRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val area: Int get() = width * height
}

data class PanelDetectionResult(
    val panels: List<PanelBox>,
    val confidence: Float,
    val detectorId: String,
)

/**
 * Pure-Kotlin zero-allocation-per-pixel Recursive X-Y Cut + Gutter Projection panel detector.
 * Works on both classic white-gutter Western/Manga pages and dark-gutter modern comics.
 * Runs in ~10-25ms on downscaled bitmaps with zero native/ML APK size overhead.
 */
object ClassicCvPanelDetector {

    private const val COLOR_TOLERANCE = 32
    private const val GUTTER_ROW_MATCH_RATIO = 0.94f
    private const val MIN_PANEL_FRACTION = 0.04f
    private const val MAX_RECURSION_DEPTH = 6

    fun detectFromPixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        isRtl: Boolean = false,
    ): PanelDetectionResult {
        if (width < 32 || height < 32 || pixels.size < width * height) {
            return PanelDetectionResult(emptyList(), 0f, "cv-v1")
        }

        val bgColor = estimateBackgroundColor(pixels, width, height)
        val initial = trimMargins(pixels, width, height, RawRect(0, 0, width, height), bgColor)
        if (initial.width < width * 0.15f || initial.height < height * 0.15f) {
            return PanelDetectionResult(emptyList(), 0f, "cv-v1")
        }

        val leaves = mutableListOf<RawRect>()
        recursiveSplit(
            pixels = pixels,
            imgW = width,
            imgH = height,
            rect = initial,
            bgColor = bgColor,
            depth = 0,
            out = leaves,
        )

        val totalArea = (width * height).toFloat()
        val validRects = leaves
            .map { trimMargins(pixels, width, height, it, bgColor) }
            .filter { rect ->
                val areaFrac = rect.area / totalArea
                areaFrac >= MIN_PANEL_FRACTION && rect.width >= width * 0.12f && rect.height >= height * 0.08f
            }

        if (validRects.size < 2) {
            return PanelDetectionResult(
                panels = emptyList(),
                confidence = if (validRects.size == 1) 0.25f else 0f,
                detectorId = "cv-v1",
            )
        }

        val rawBoxes = validRects.mapIndexed { idx, r ->
            PanelBox(
                left = (r.left.toFloat() / width).coerceIn(0f, 0.99f),
                top = (r.top.toFloat() / height).coerceIn(0f, 0.99f),
                right = (r.right.toFloat() / width).coerceIn(0.01f, 1f),
                bottom = (r.bottom.toFloat() / height).coerceIn(0.01f, 1f),
                orderIndex = idx,
                confidence = 0.92f,
            )
        }
        val ordered = PanelOrderSorter.sort(rawBoxes, isRtl = isRtl)
        return PanelDetectionResult(
            panels = ordered,
            confidence = 0.92f,
            detectorId = "cv-v1",
        )
    }

    private fun recursiveSplit(
        pixels: IntArray,
        imgW: Int,
        imgH: Int,
        rect: RawRect,
        bgColor: Int,
        depth: Int,
        out: MutableList<RawRect>,
    ) {
        if (depth >= MAX_RECURSION_DEPTH || rect.width < imgW * 0.16f || rect.height < imgH * 0.12f) {
            out += rect
            return
        }

        val minHRun = (imgH * 0.01f).toInt().coerceAtLeast(3)
        val minVRun = (imgW * 0.01f).toInt().coerceAtLeast(3)

        // Try horizontal gutter split first (comic tiers / rows)
        val hSplitY = findBestHorizontalGutter(pixels, imgW, rect, bgColor, minHRun)
        if (hSplitY != null) {
            val topRect = trimMargins(pixels, imgW, imgH, RawRect(rect.left, rect.top, rect.right, hSplitY.first), bgColor)
            val bottomRect = trimMargins(pixels, imgW, imgH, RawRect(rect.left, hSplitY.second, rect.right, rect.bottom), bgColor)
            if (topRect.height > imgH * 0.06f && bottomRect.height > imgH * 0.06f) {
                recursiveSplit(pixels, imgW, imgH, topRect, bgColor, depth + 1, out)
                recursiveSplit(pixels, imgW, imgH, bottomRect, bgColor, depth + 1, out)
                return
            }
        }

        // Otherwise try vertical gutter split (panels side-by-side inside a tier)
        val vSplitX = findBestVerticalGutter(pixels, imgW, rect, bgColor, minVRun)
        if (vSplitX != null) {
            val leftRect = trimMargins(pixels, imgW, imgH, RawRect(rect.left, rect.top, vSplitX.first, rect.bottom), bgColor)
            val rightRect = trimMargins(pixels, imgW, imgH, RawRect(vSplitX.second, rect.top, rect.right, rect.bottom), bgColor)
            if (leftRect.width > imgW * 0.08f && rightRect.width > imgW * 0.08f) {
                recursiveSplit(pixels, imgW, imgH, leftRect, bgColor, depth + 1, out)
                recursiveSplit(pixels, imgW, imgH, rightRect, bgColor, depth + 1, out)
                return
            }
        }

        out += rect
    }

    private fun findBestHorizontalGutter(
        pixels: IntArray,
        imgW: Int,
        rect: RawRect,
        bgColor: Int,
        minRun: Int,
    ): Pair<Int, Int>? {
        val margin = (rect.height * 0.08f).toInt().coerceAtLeast(4)
        val startY = rect.top + margin
        val endY = rect.bottom - margin
        if (startY >= endY) return null

        var runStart = -1
        var best: Pair<Int, Int>? = null
        var bestLen = 0

        for (y in startY until endY) {
            if (isGutterRow(pixels, imgW, rect.left, rect.right, y, bgColor)) {
                if (runStart == -1) runStart = y
            } else if (runStart != -1) {
                val len = y - runStart
                if (len >= minRun && len > bestLen) {
                    bestLen = len
                    best = runStart to y
                }
                runStart = -1
            }
        }
        if (runStart != -1) {
            val len = endY - runStart
            if (len >= minRun && len > bestLen) {
                best = runStart to endY
            }
        }
        return best
    }

    private fun findBestVerticalGutter(
        pixels: IntArray,
        imgW: Int,
        rect: RawRect,
        bgColor: Int,
        minRun: Int,
    ): Pair<Int, Int>? {
        val margin = (rect.width * 0.08f).toInt().coerceAtLeast(4)
        val startX = rect.left + margin
        val endX = rect.right - margin
        if (startX >= endX) return null

        var runStart = -1
        var best: Pair<Int, Int>? = null
        var bestLen = 0

        for (x in startX until endX) {
            if (isGutterCol(pixels, imgW, rect.top, rect.bottom, x, bgColor)) {
                if (runStart == -1) runStart = x
            } else if (runStart != -1) {
                val len = x - runStart
                if (len >= minRun && len > bestLen) {
                    bestLen = len
                    best = runStart to x
                }
                runStart = -1
            }
        }
        if (runStart != -1) {
            val len = endX - runStart
            if (len >= minRun && len > bestLen) {
                best = runStart to endX
            }
        }
        return best
    }

    private fun trimMargins(
        pixels: IntArray,
        imgW: Int,
        imgH: Int,
        rect: RawRect,
        bgColor: Int,
    ): RawRect {
        var top = rect.top.coerceIn(0, imgH - 1)
        var bottom = rect.bottom.coerceIn(top + 1, imgH)
        var left = rect.left.coerceIn(0, imgW - 1)
        var right = rect.right.coerceIn(left + 1, imgW)

        while (top < bottom - 1 && isGutterRow(pixels, imgW, left, right, top, bgColor)) top++
        while (bottom > top + 1 && isGutterRow(pixels, imgW, left, right, bottom - 1, bgColor)) bottom--
        while (left < right - 1 && isGutterCol(pixels, imgW, top, bottom, left, bgColor)) left++
        while (right > left + 1 && isGutterCol(pixels, imgW, top, bottom, right - 1, bgColor)) right--

        return RawRect(left, top, right, bottom)
    }

    private fun isGutterRow(
        pixels: IntArray,
        imgW: Int,
        xStart: Int,
        xEnd: Int,
        y: Int,
        bgColor: Int,
    ): Boolean {
        val count = (xEnd - xStart).coerceAtLeast(1)
        val rowOffset = y * imgW
        var matching = 0
        for (x in xStart until xEnd) {
            if (isNearColor(pixels[rowOffset + x], bgColor)) matching++
        }
        return matching.toFloat() / count >= GUTTER_ROW_MATCH_RATIO
    }

    private fun isGutterCol(
        pixels: IntArray,
        imgW: Int,
        yStart: Int,
        yEnd: Int,
        x: Int,
        bgColor: Int,
    ): Boolean {
        val count = (yEnd - yStart).coerceAtLeast(1)
        var matching = 0
        for (y in yStart until yEnd) {
            if (isNearColor(pixels[y * imgW + x], bgColor)) matching++
        }
        return matching.toFloat() / count >= GUTTER_ROW_MATCH_RATIO
    }

    private fun estimateBackgroundColor(pixels: IntArray, width: Int, height: Int): Int {
        // Sample border pixels and take quantized mode (handles white, cream, and black gutters)
        val counts = HashMap<Int, Int>(32)
        fun addSample(c: Int) {
            val q = ((c shr 16 and 0xF0) shl 16) or ((c shr 8 and 0xF0) shl 8) or (c and 0xF0)
            counts[q] = (counts[q] ?: 0) + 1
        }
        val stepX = (width / 40).coerceAtLeast(1)
        val stepY = (height / 40).coerceAtLeast(1)
        for (x in 0 until width step stepX) {
            addSample(pixels[x])
            addSample(pixels[(height - 1) * width + x])
        }
        for (y in 0 until height step stepY) {
            addSample(pixels[y * width])
            addSample(pixels[y * width + (width - 1)])
        }
        return counts.maxByOrNull { it.value }?.key ?: 0xFFFFFF
    }

    private fun isNearColor(c1: Int, c2: Int): Boolean {
        val dr = abs(((c1 shr 16) and 0xFF) - ((c2 shr 16) and 0xFF))
        val dg = abs(((c1 shr 8) and 0xFF) - ((c2 shr 8) and 0xFF))
        val db = abs((c1 and 0xFF) - (c2 and 0xFF))
        return dr <= COLOR_TOLERANCE && dg <= COLOR_TOLERANCE && db <= COLOR_TOLERANCE
    }
}
