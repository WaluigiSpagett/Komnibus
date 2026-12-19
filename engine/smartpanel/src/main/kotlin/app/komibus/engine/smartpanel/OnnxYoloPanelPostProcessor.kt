package app.komibus.engine.smartpanel

import app.komibus.core.model.PanelBox

data class LetterboxTransform(
    val inputSize: Int,
    val scale: Float,
    val padX: Float,
    val padY: Float,
    val sourceWidth: Int,
    val sourceHeight: Int,
) {
    companion object {
        fun compute(sourceWidth: Int, sourceHeight: Int, inputSize: Int): LetterboxTransform {
            val scale = minOf(
                inputSize.toFloat() / sourceWidth.coerceAtLeast(1),
                inputSize.toFloat() / sourceHeight.coerceAtLeast(1),
            )
            val scaledW = sourceWidth * scale
            val scaledH = sourceHeight * scale
            return LetterboxTransform(
                inputSize = inputSize,
                scale = scale,
                padX = (inputSize - scaledW) * 0.5f,
                padY = (inputSize - scaledH) * 0.5f,
                sourceWidth = sourceWidth,
                sourceHeight = sourceHeight,
            )
        }
    }
}

data class ScoredBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val score: Float,
)

/**
 * Pure-Kotlin YOLO/DETR-compatible ONNX output tensor decoder with Non-Maximum Suppression.
 * Supports both YOLOv8/v11 transposed layout `[channels, numBoxes]` (where channels = 4 + numClasses)
 * and standard row-major layout `[numBoxes, attrs]` (where attrs >= 5: cx, cy, w, h, conf[, ...]).
 */
object OnnxYoloPanelPostProcessor {

    fun decode(
        matrix: Array<FloatArray>,
        transform: LetterboxTransform,
        isRtl: Boolean,
        confidenceThreshold: Float = 0.35f,
        iouThreshold: Float = 0.45f,
        maxPanels: Int = 18,
    ): PanelDetectionResult? {
        if (matrix.isEmpty() || matrix[0].isEmpty()) return null

        val rows = matrix.size
        val cols = matrix[0].size
        val isTransposedYoloV8 = rows in 5..16 && cols > rows

        val candidates = mutableListOf<ScoredBox>()
        if (isTransposedYoloV8) {
            for (i in 0 until cols) {
                var bestScore = 0f
                for (c in 4 until rows) {
                    val s = matrix[c][i]
                    if (s > bestScore) bestScore = s
                }
                if (bestScore < confidenceThreshold) continue
                val cx = matrix[0][i]
                val cy = matrix[1][i]
                val bw = matrix[2][i]
                val bh = matrix[3][i]
                unletterbox(cx, cy, bw, bh, bestScore, transform)?.let { candidates += it }
            }
        } else {
            for (i in 0 until rows) {
                val row = matrix[i]
                if (row.size < 5) continue
                val score = if (row.size == 5) {
                    row[4]
                } else {
                    // Support [cx, cy, w, h, objConf, cls0, ...] or [x1, y1, x2, y2, conf, clsId]
                    val obj = row[4]
                    var maxCls = 1f
                    if (row.size > 6) {
                        maxCls = 0f
                        for (c in 5 until row.size) {
                            if (row[c] > maxCls) maxCls = row[c]
                        }
                    }
                    obj * maxCls
                }
                if (score < confidenceThreshold) continue
                unletterbox(row[0], row[1], row[2], row[3], score, transform)?.let { candidates += it }
            }
        }

        if (candidates.isEmpty()) return null
        val kept = nonMaxSuppression(candidates, iouThreshold).take(maxPanels)
        if (kept.isEmpty()) return null

        val rawPanels = kept.mapIndexed { idx, box ->
            PanelBox(
                left = box.left,
                top = box.top,
                right = box.right,
                bottom = box.bottom,
                orderIndex = idx,
                confidence = box.score,
            )
        }
        val ordered = PanelOrderSorter.sort(rawPanels, isRtl)
        val avgConf = (kept.sumOf { it.score.toDouble() } / kept.size).toFloat().coerceIn(0f, 1f)
        return PanelDetectionResult(
            panels = ordered,
            confidence = avgConf,
            detectorId = "onnx-yolo-v1",
        )
    }

    private fun unletterbox(
        cxRaw: Float,
        cyRaw: Float,
        wRaw: Float,
        hRaw: Float,
        score: Float,
        t: LetterboxTransform,
    ): ScoredBox? {
        // Handle models emitting either pixel-space [0..inputSize] or normalized [0..1]
        val isNormalized = cxRaw <= 1.5f && cyRaw <= 1.5f && wRaw <= 1.5f && hRaw <= 1.5f
        val cx = if (isNormalized) cxRaw * t.inputSize else cxRaw
        val cy = if (isNormalized) cyRaw * t.inputSize else cyRaw
        val w = if (isNormalized) wRaw * t.inputSize else wRaw
        val h = if (isNormalized) hRaw * t.inputSize else hRaw

        val x1 = ((cx - w * 0.5f - t.padX) / t.scale) / t.sourceWidth.coerceAtLeast(1)
        val y1 = ((cy - h * 0.5f - t.padY) / t.scale) / t.sourceHeight.coerceAtLeast(1)
        val x2 = ((cx + w * 0.5f - t.padX) / t.scale) / t.sourceWidth.coerceAtLeast(1)
        val y2 = ((cy + h * 0.5f - t.padY) / t.scale) / t.sourceHeight.coerceAtLeast(1)

        val l = x1.coerceIn(0f, 1f)
        val top = y1.coerceIn(0f, 1f)
        val r = x2.coerceIn(0f, 1f)
        val b = y2.coerceIn(0f, 1f)
        if (r - l < 0.04f || b - top < 0.04f) return null
        return ScoredBox(l, top, r, b, score)
    }

    internal fun nonMaxSuppression(
        boxes: List<ScoredBox>,
        iouThreshold: Float,
    ): List<ScoredBox> {
        val sorted = boxes.sortedByDescending { it.score }
        val kept = mutableListOf<ScoredBox>()
        for (candidate in sorted) {
            if (kept.none { iou(it, candidate) > iouThreshold }) {
                kept += candidate
            }
        }
        return kept
    }

    internal fun iou(a: ScoredBox, b: ScoredBox): Float {
        val interL = maxOf(a.left, b.left)
        val interT = maxOf(a.top, b.top)
        val interR = minOf(a.right, b.right)
        val interB = minOf(a.bottom, b.bottom)
        val interArea = (interR - interL).coerceAtLeast(0f) * (interB - interT).coerceAtLeast(0f)
        if (interArea <= 0f) return 0f
        val areaA = (a.right - a.left) * (a.bottom - a.top)
        val areaB = (b.right - b.left) * (b.bottom - b.top)
        val union = (areaA + areaB - interArea).coerceAtLeast(1e-6f)
        return interArea / union
    }
}
