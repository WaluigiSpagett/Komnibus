package app.komnibus.engine.reader

import android.graphics.Bitmap
import kotlin.math.abs

data class CropRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
}

/**
 * Normalized content rectangle inside the original uncropped page (`0f..1f`).
 * Used to keep sticky notes and dHash coordinates locked to the same artwork
 * regardless of each reader's Auto-Crop setting.
 */
data class NormalizedCropRect(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f,
) {
    val width: Float get() = (right - left).coerceAtLeast(1e-4f)
    val height: Float get() = (bottom - top).coerceAtLeast(1e-4f)
    val isUncropped: Boolean get() = left <= 0.001f && top <= 0.001f && right >= 0.999f && bottom >= 0.999f

    fun toCropped(x: Float, y: Float): Pair<Float, Float> =
        ((x - left) / width) to ((y - top) / height)

    fun toUncropped(cx: Float, cy: Float): Pair<Float, Float> =
        (left + cx * width).coerceIn(0f, 1f) to (top + cy * height).coerceIn(0f, 1f)
}

/**
 * Pure-Kotlin uniform page-margin detector and cropper.
 * Safely trims white, newsprint, or black scanner borders while preserving splash art and
 * preventing aggressive over-cropping.
 */
object PageMarginCropper {
    private const val COLOR_TOLERANCE = 24
    private const val CONTENT_RATIO_THRESHOLD = 0.015f
    private const val MAX_EDGE_TRIM_FRACTION = 0.22f
    private const val MIN_RETAINED_AREA_FRACTION = 0.55f
    private const val PADDING_FRACTION = 0.008f

    fun detectContentRect(
        pixels: IntArray,
        width: Int,
        height: Int,
    ): CropRect {
        if (width < 16 || height < 16 || pixels.size < width * height) {
            return CropRect(0, 0, width, height)
        }

        // Sample 4 corners to infer the border background color
        val corners = intArrayOf(
            pixels[0],
            pixels[width - 1],
            pixels[(height - 1) * width],
            pixels[(height - 1) * width + (width - 1)],
        )
        val bgR = corners.sumOf { (it shr 16) and 0xFF } / 4
        val bgG = corners.sumOf { (it shr 8) and 0xFF } / 4
        val bgB = corners.sumOf { it and 0xFF } / 4

        // If the 4 corners disagree sharply, the page is likely full-bleed artwork—skip cropping.
        val cornersUniform = corners.all { isNear(it, bgR, bgG, bgB, COLOR_TOLERANCE + 10) }
        if (!cornersUniform) {
            return CropRect(0, 0, width, height)
        }

        val maxTrimX = (width * MAX_EDGE_TRIM_FRACTION).toInt()
        val maxTrimY = (height * MAX_EDGE_TRIM_FRACTION).toInt()
        val minRowHits = (width * CONTENT_RATIO_THRESHOLD).toInt().coerceAtLeast(2)
        val minColHits = (height * CONTENT_RATIO_THRESHOLD).toInt().coerceAtLeast(2)

        var top = 0
        while (top < maxTrimY) {
            var hits = 0
            val rowOffset = top * width
            for (x in 0 until width step 2) {
                if (!isNear(pixels[rowOffset + x], bgR, bgG, bgB, COLOR_TOLERANCE)) {
                    hits += 2
                    if (hits >= minRowHits) break
                }
            }
            if (hits >= minRowHits) break
            top++
        }

        var bottom = height
        while (height - bottom < maxTrimY && bottom > top + 16) {
            var hits = 0
            val rowOffset = (bottom - 1) * width
            for (x in 0 until width step 2) {
                if (!isNear(pixels[rowOffset + x], bgR, bgG, bgB, COLOR_TOLERANCE)) {
                    hits += 2
                    if (hits >= minRowHits) break
                }
            }
            if (hits >= minRowHits) break
            bottom--
        }

        var left = 0
        while (left < maxTrimX) {
            var hits = 0
            for (y in top until bottom step 2) {
                if (!isNear(pixels[y * width + left], bgR, bgG, bgB, COLOR_TOLERANCE)) {
                    hits += 2
                    if (hits >= minColHits) break
                }
            }
            if (hits >= minColHits) break
            left++
        }

        var right = width
        while (width - right < maxTrimX && right > left + 16) {
            var hits = 0
            val col = right - 1
            for (y in top until bottom step 2) {
                if (!isNear(pixels[y * width + col], bgR, bgG, bgB, COLOR_TOLERANCE)) {
                    hits += 2
                    if (hits >= minColHits) break
                }
            }
            if (hits >= minColHits) break
            right--
        }

        val padX = (width * PADDING_FRACTION).toInt().coerceAtLeast(2)
        val padY = (height * PADDING_FRACTION).toInt().coerceAtLeast(2)
        val padded = CropRect(
            left = (left - padX).coerceAtLeast(0),
            top = (top - padY).coerceAtLeast(0),
            right = (right + padX).coerceAtMost(width),
            bottom = (bottom + padY).coerceAtMost(height),
        )

        val retainedArea = (padded.width.toLong() * padded.height.toLong()).toFloat() /
            (width.toLong() * height.toLong()).toFloat()
        if (retainedArea < MIN_RETAINED_AREA_FRACTION || padded.width < 16 || padded.height < 16) {
            return CropRect(0, 0, width, height)
        }
        return padded
    }

    fun cropBitmap(bitmap: Bitmap): Bitmap = cropBitmapWithRect(bitmap).first

    fun cropBitmapWithRect(bitmap: Bitmap): Pair<Bitmap, NormalizedCropRect> {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 32 || h < 32) return bitmap to NormalizedCropRect()
        // Analyze a fast downscaled copy (~360px max edge) then map rect back to full res
        val scale = (360f / maxOf(w, h)).coerceAtMost(1f)
        val sw = (w * scale).toInt().coerceAtLeast(16)
        val sh = (h * scale).toInt().coerceAtLeast(16)
        val sample = if (scale < 1f) Bitmap.createScaledBitmap(bitmap, sw, sh, false) else bitmap
        val pixels = IntArray(sw * sh)
        sample.getPixels(pixels, 0, sw, 0, 0, sw, sh)
        if (sample !== bitmap) sample.recycle()

        val smallRect = detectContentRect(pixels, sw, sh)
        if (smallRect.left == 0 && smallRect.top == 0 && smallRect.right == sw && smallRect.bottom == sh) {
            return bitmap to NormalizedCropRect()
        }
        val inv = 1f / scale
        val fullLeft = (smallRect.left * inv).toInt().coerceIn(0, w - 16)
        val fullTop = (smallRect.top * inv).toInt().coerceIn(0, h - 16)
        val fullRight = (smallRect.right * inv).toInt().coerceIn(fullLeft + 16, w)
        val fullBottom = (smallRect.bottom * inv).toInt().coerceIn(fullTop + 16, h)
        if (fullLeft <= 2 && fullTop <= 2 && fullRight >= w - 2 && fullBottom >= h - 2) {
            return bitmap to NormalizedCropRect()
        }
        val norm = NormalizedCropRect(
            left = fullLeft.toFloat() / w.toFloat(),
            top = fullTop.toFloat() / h.toFloat(),
            right = fullRight.toFloat() / w.toFloat(),
            bottom = fullBottom.toFloat() / h.toFloat(),
        )
        return Bitmap.createBitmap(bitmap, fullLeft, fullTop, fullRight - fullLeft, fullBottom - fullTop) to norm
    }

    private fun isNear(pixel: Int, r: Int, g: Int, b: Int, tolerance: Int): Boolean {
        val pr = (pixel shr 16) and 0xFF
        val pg = (pixel shr 8) and 0xFF
        val pb = pixel and 0xFF
        return abs(pr - r) <= tolerance && abs(pg - g) <= tolerance && abs(pb - b) <= tolerance
    }
}
