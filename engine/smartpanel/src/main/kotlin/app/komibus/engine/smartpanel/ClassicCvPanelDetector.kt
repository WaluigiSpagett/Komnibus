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
 * Pure-Kotlin zero-allocation-per-pixel Recursive X-Y Cut + Dual-Pass Gutter Projection panel detector (v2).
 *
 * Pass 1: Background-color gutter matching (handles classic white/cream gutters and black/dark gutters,
 *         tolerant of JPEG compression artifacts and speech bubbles that slightly cross gutters).
 * Pass 2: Low-variance uniform-strip gutter fallback (detects solid-colored gutters on full-bleed pages
 *         where interior gutters differ from the outer border color).
 *
 * Runs in ~10-25ms on downscaled bitmaps with zero native/ML APK size overhead.
 */
object ClassicCvPanelDetector {

    const val DETECTOR_ID = "cv-v2"

    private const val COLOR_TOLERANCE = 40
    private const val GUTTER_MATCH_RATIO = 0.86f
    private const val LOW_VARIANCE_DELTA = 18
    private const val LOW_VARIANCE_MATCH_RATIO = 0.90f
    private const val MIN_PANEL_FRACTION = 0.035f
    private const val MAX_RECURSION_DEPTH = 6
    private const val BREATHING_PADDING = 0.012f

    fun detectFromPixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        isRtl: Boolean = false,
    ): PanelDetectionResult {
        if (width < 32 || height < 32 || pixels.size < width * height) {
            return PanelDetectionResult(emptyList(), 0f, DETECTOR_ID)
        }

        val bgColor = estimateBackgroundColor(pixels, width, height)
        val initial = trimMargins(pixels, width, height, RawRect(0, 0, width, height), bgColor)
        if (initial.width < width * 0.15f || initial.height < height * 0.15f) {
            return PanelDetectionResult(emptyList(), 0f, DETECTOR_ID)
        }

        // Pass 1: Border-color gutter X-Y cut
        val pass1Leaves = mutableListOf<RawRect>()
        recursiveSplit(
            pixels = pixels,
            imgW = width,
            imgH = height,
            rect = initial,
            bgColor = bgColor,
            depth = 0,
            useVarianceFallback = false,
            out = pass1Leaves,
        )

        var validRects = filterValidRects(pixels, width, height, pass1Leaves, bgColor)
        var confidence = 0.92f

        // Pass 2: If border-color pass couldn't find multiple panels (e.g., full-bleed page with dark/colored interior gutters),
        // retry with low-variance uniform-strip detection.
        if (validRects.size < 2) {
            val pass2Leaves = mutableListOf<RawRect>()
            recursiveSplit(
                pixels = pixels,
                imgW = width,
                imgH = height,
                rect = initial,
                bgColor = bgColor,
                depth = 0,
                useVarianceFallback = true,
                out = pass2Leaves,
            )
            val pass2Valid = filterValidRects(pixels, width, height, pass2Leaves, bgColor)
            if (pass2Valid.size >= 2) {
                validRects = pass2Valid
                confidence = 0.84f
            }
        }

        if (validRects.size < 2) {
            return PanelDetectionResult(
                panels = emptyList(),
                confidence = if (validRects.size == 1) 0.25f else 0f,
                detectorId = DETECTOR_ID,
            )
        }

        val rawBoxes = validRects.mapIndexed { idx, r ->
            val left = (r.left.toFloat() / width - BREATHING_PADDING).coerceIn(0f, 0.98f)
            val top = (r.top.toFloat() / height - BREATHING_PADDING).coerceIn(0f, 0.98f)
            val right = (r.right.toFloat() / width + BREATHING_PADDING).coerceIn(left + 0.02f, 1f)
            val bottom = (r.bottom.toFloat() / height + BREATHING_PADDING).coerceIn(top + 0.02f, 1f)
            PanelBox(
                left = left,
                top = top,
                right = right,
                bottom = bottom,
                orderIndex = idx,
                confidence = confidence,
            )
        }
        val ordered = PanelOrderSorter.sort(rawBoxes, isRtl = isRtl)
        return PanelDetectionResult(
            panels = ordered,
            confidence = confidence,
            detectorId = DETECTOR_ID,
        )
    }

    private fun filterValidRects(
        pixels: IntArray,
        width: Int,
        height: Int,
        leaves: List<RawRect>,
        bgColor: Int,
    ): List<RawRect> {
        val totalArea = (width * height).toFloat()
        return leaves
            .map { trimMargins(pixels, width, height, it, bgColor) }
            .filter { rect ->
                val areaFrac = rect.area / totalArea
                areaFrac >= MIN_PANEL_FRACTION && rect.width >= width * 0.11f && rect.height >= height * 0.075f
            }
    }

    private fun recursiveSplit(
        pixels: IntArray,
        imgW: Int,
        imgH: Int,
        rect: RawRect,
        bgColor: Int,
        depth: Int,
        useVarianceFallback: Boolean,
        out: MutableList<RawRect>,
    ) {
        if (depth >= MAX_RECURSION_DEPTH || rect.width < imgW * 0.15f || rect.height < imgH * 0.11f) {
            out += rect
            return
        }

        val minHRun = (imgH * 0.008f).toInt().coerceAtLeast(3)
        val minVRun = (imgW * 0.008f).toInt().coerceAtLeast(3)

        // Try horizontal gutter split first (comic tiers / rows)
        val hSplitY = findBestHorizontalGutter(pixels, imgW, rect, bgColor, minHRun, useVarianceFallback)
        if (hSplitY != null) {
            val topRect = trimMargins(pixels, imgW, imgH, RawRect(rect.left, rect.top, rect.right, hSplitY.first), bgColor)
            val bottomRect = trimMargins(pixels, imgW, imgH, RawRect(rect.left, hSplitY.second, rect.right, rect.bottom), bgColor)
            if (topRect.height > imgH * 0.06f && bottomRect.height > imgH * 0.06f) {
                recursiveSplit(pixels, imgW, imgH, topRect, bgColor, depth + 1, useVarianceFallback, out)
                recursiveSplit(pixels, imgW, imgH, bottomRect, bgColor, depth + 1, useVarianceFallback, out)
                return
            }
        }

        // Otherwise try vertical gutter split (panels side-by-side inside a tier)
        val vSplitX = findBestVerticalGutter(pixels, imgW, rect, bgColor, minVRun, useVarianceFallback)
        if (vSplitX != null) {
            val leftRect = trimMargins(pixels, imgW, imgH, RawRect(rect.left, rect.top, vSplitX.first, rect.bottom), bgColor)
            val rightRect = trimMargins(pixels, imgW, imgH, RawRect(vSplitX.second, rect.top, rect.right, rect.bottom), bgColor)
            if (leftRect.width > imgW * 0.08f && rightRect.width > imgW * 0.08f) {
                recursiveSplit(pixels, imgW, imgH, leftRect, bgColor, depth + 1, useVarianceFallback, out)
                recursiveSplit(pixels, imgW, imgH, rightRect, bgColor, depth + 1, useVarianceFallback, out)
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
        useVarianceFallback: Boolean,
    ): Pair<Int, Int>? {
        val margin = (rect.height * 0.08f).toInt().coerceAtLeast(4)
        val startY = rect.top + margin
        val endY = rect.bottom - margin
        if (startY >= endY) return null

        var runStart = -1
        var best: Pair<Int, Int>? = null
        var bestLen = 0

        for (y in startY until endY) {
            val isGutter = if (useVarianceFallback) {
                isUniformStripRow(pixels, imgW, rect.left, rect.right, y)
            } else {
                isGutterRow(pixels, imgW, rect.left, rect.right, y, bgColor)
            }
            if (isGutter) {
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
        useVarianceFallback: Boolean,
    ): Pair<Int, Int>? {
        val margin = (rect.width * 0.08f).toInt().coerceAtLeast(4)
        val startX = rect.left + margin
        val endX = rect.right - margin
        if (startX >= endX) return null

        var runStart = -1
        var best: Pair<Int, Int>? = null
        var bestLen = 0

        for (x in startX until endX) {
            val isGutter = if (useVarianceFallback) {
                isUniformStripCol(pixels, imgW, rect.top, rect.bottom, x)
            } else {
                isGutterCol(pixels, imgW, rect.top, rect.bottom, x, bgColor)
            }
            if (isGutter) {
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
        return matching.toFloat() / count >= GUTTER_MATCH_RATIO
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
        return matching.toFloat() / count >= GUTTER_MATCH_RATIO
    }

    private fun isUniformStripRow(
        pixels: IntArray,
        imgW: Int,
        xStart: Int,
        xEnd: Int,
        y: Int,
    ): Boolean {
        val count = (xEnd - xStart).coerceAtLeast(2)
        val rowOffset = y * imgW
        val ref = pixels[rowOffset + xStart + count / 2]
        // Only treat very dark or very bright uniform strips as gutters (avoids splitting flat blue sky!)
        val lum = luminance(ref)
        if (lum in 42..212) return false
        var matching = 0
        for (x in xStart until xEnd) {
            if (isWithinDelta(pixels[rowOffset + x], ref, LOW_VARIANCE_DELTA)) matching++
        }
        return matching.toFloat() / count >= LOW_VARIANCE_MATCH_RATIO
    }

    private fun isUniformStripCol(
        pixels: IntArray,
        imgW: Int,
        yStart: Int,
        yEnd: Int,
        x: Int,
    ): Boolean {
        val count = (yEnd - yStart).coerceAtLeast(2)
        val ref = pixels[(yStart + count / 2) * imgW + x]
        val lum = luminance(ref)
        if (lum in 42..212) return false
        var matching = 0
        for (y in yStart until yEnd) {
            if (isWithinDelta(pixels[y * imgW + x], ref, LOW_VARIANCE_DELTA)) matching++
        }
        return matching.toFloat() / count >= LOW_VARIANCE_MATCH_RATIO
    }

    private fun estimateBackgroundColor(pixels: IntArray, width: Int, height: Int): Int {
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

    private fun luminance(c: Int): Int {
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        return (r * 30 + g * 59 + b * 11) / 100
    }

    private fun isNearColor(c1: Int, c2: Int): Boolean = isWithinDelta(c1, c2, COLOR_TOLERANCE)

    private fun isWithinDelta(c1: Int, c2: Int, delta: Int): Boolean {
        val dr = abs(((c1 shr 16) and 0xFF) - ((c2 shr 16) and 0xFF))
        val dg = abs(((c1 shr 8) and 0xFF) - ((c2 shr 8) and 0xFF))
        val db = abs((c1 and 0xFF) - (c2 and 0xFF))
        return dr <= delta && dg <= delta && db <= delta
    }
}
