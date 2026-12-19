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
 * Pure-Kotlin YOLO/DETR-compatible ONNX output tensor decoder with:
 * - Class separation (`class 0 = panel`, optional `class 1 = speech_bubble` for bubble-safe expansion)
 * - Non-Maximum Suppression (NMS)
 * - Speech-bubble boundary expansion so dialogue poking across gutters is never clipped
 * - Grid edge squaring & alignment (`ClassicCvPanelDetector.squareAndAlignBoxes`)
 * - Recursive X-Y reading order sorting (`PanelOrderSorter`)
 */
object OnnxYoloPanelPostProcessor {

    fun decode(
        matrix: Array<FloatArray>,
        transform: LetterboxTransform,
        isRtl: Boolean,
        confidenceThreshold: Float = 0.30f,
        iouThreshold: Float = 0.45f,
        maxPanels: Int = 22,
    ): PanelDetectionResult? {
        if (matrix.isEmpty() || matrix[0].isEmpty()) return null

        val rows = matrix.size
        val cols = matrix[0].size
        val isTransposedYolo = rows in 5..16 && cols > rows

        val panelCandidates = mutableListOf<ScoredBox>()
        val bubbleCandidates = mutableListOf<ScoredBox>()

        if (isTransposedYolo) {
            val hasBubbleClass = rows >= 6
            for (i in 0 until cols) {
                val panelScore = matrix[4][i]
                val cx = matrix[0][i]
                val cy = matrix[1][i]
                val bw = matrix[2][i]
                val bh = matrix[3][i]
                if (panelScore >= confidenceThreshold) {
                    unletterbox(cx, cy, bw, bh, panelScore, transform, minW = 0.045f, minH = 0.038f)
                        ?.let { panelCandidates += it }
                }
                if (hasBubbleClass) {
                    val bubbleScore = matrix[5][i]
                    if (bubbleScore >= 0.40f) {
                        unletterbox(cx, cy, bw, bh, bubbleScore, transform, minW = 0.02f, minH = 0.02f)
                            ?.let { bubbleCandidates += it }
                    }
                }
            }
        } else {
            for (i in 0 until rows) {
                val row = matrix[i]
                if (row.size < 5) continue
                val score = if (row.size == 5) {
                    row[4]
                } else if (row.size == 6) {
                    // [x1/cx, y1/cy, x2/w, y2/h, conf, clsId] — only keep panel class 0
                    if (row[5] > 0.5f) 0f else row[4]
                } else {
                    // [cx, cy, w, h, objConf, cls0_panel, ...]
                    row[4] * row[5]
                }
                if (score < confidenceThreshold) continue
                unletterbox(row[0], row[1], row[2], row[3], score, transform, minW = 0.045f, minH = 0.038f)
                    ?.let { panelCandidates += it }
            }
        }

        if (panelCandidates.isEmpty()) return null
        val keptPanels = nonMaxSuppression(panelCandidates, iouThreshold).take(maxPanels)
        if (keptPanels.isEmpty()) return null
        val keptBubbles = nonMaxSuppression(bubbleCandidates, iouThreshold)

        // Expand panels slightly to embrace any speech bubble poking past a border (<= 5% of page)
        val expanded = expandForSpeechBubbles(keptPanels, keptBubbles)

        val rawPanels = expanded.mapIndexed { idx, box ->
            PanelBox(
                left = box.left,
                top = box.top,
                right = box.right,
                bottom = box.bottom,
                orderIndex = idx,
                confidence = box.score,
            )
        }
        val squared = ClassicCvPanelDetector.squareAndAlignBoxes(rawPanels)
        val ordered = PanelOrderSorter.sort(squared, isRtl)
        val avgConf = (keptPanels.sumOf { it.score.toDouble() } / keptPanels.size).toFloat().coerceIn(0f, 1f)
        return PanelDetectionResult(
            panels = ordered,
            confidence = avgConf,
            detectorId = "onnx-yolo13n-v1",
        )
    }

    private fun expandForSpeechBubbles(
        panels: List<ScoredBox>,
        bubbles: List<ScoredBox>,
    ): List<ScoredBox> {
        if (bubbles.isEmpty()) return panels
        val out = panels.toMutableList()
        for (b in bubbles) {
            val bArea = ((b.right - b.left) * (b.bottom - b.top)).coerceAtLeast(1e-6f)
            var bestIdx = -1
            var bestOverlap = 0f
            for (i in out.indices) {
                val p = out[i]
                val il = maxOf(b.left, p.left)
                val it = maxOf(b.top, p.top)
                val ir = minOf(b.right, p.right)
                val ib = minOf(b.bottom, p.bottom)
                val inter = (ir - il).coerceAtLeast(0f) * (ib - it).coerceAtLeast(0f)
                val frac = inter / bArea
                if (frac > bestOverlap) {
                    bestOverlap = frac
                    bestIdx = i
                }
            }
            if (bestIdx >= 0 && bestOverlap in 0.35f..0.985f) {
                val p = out[bestIdx]
                if ((p.left - b.left) <= 0.055f &&
                    (b.right - p.right) <= 0.055f &&
                    (p.top - b.top) <= 0.055f &&
                    (b.bottom - p.bottom) <= 0.055f
                ) {
                    out[bestIdx] = p.copy(
                        left = minOf(p.left, b.left).coerceIn(0f, 1f),
                        top = minOf(p.top, b.top).coerceIn(0f, 1f),
                        right = maxOf(p.right, b.right).coerceIn(0f, 1f),
                        bottom = maxOf(p.bottom, b.bottom).coerceIn(0f, 1f),
                    )
                }
            }
        }
        return out
    }

    private fun unletterbox(
        cxRaw: Float,
        cyRaw: Float,
        wRaw: Float,
        hRaw: Float,
        score: Float,
        t: LetterboxTransform,
        minW: Float,
        minH: Float,
    ): ScoredBox? {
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
        if (r - l < minW || b - top < minH) return null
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
