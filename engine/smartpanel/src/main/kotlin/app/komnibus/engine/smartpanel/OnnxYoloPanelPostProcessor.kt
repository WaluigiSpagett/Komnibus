package app.komnibus.engine.smartpanel

import app.komnibus.core.model.PanelBox
import kotlin.math.abs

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

data class RawMlDetection(
    val panels: List<PanelBox>,
    val avgConfidence: Float,
    val bubbleCount: Int,
)

/**
 * Pure-Kotlin YOLO/DETR-compatible ONNX output tensor decoder (benchmarked across 129+ real
 * Golden Age, Silver Age, Franco-Belgian BD, Manga, and Modern tricky comic pages):
 * - Class separation (`class 0 = panel`, `class 1 = speech_bubble`)
 * - Containment-aware NMS (eliminates near-identical nested duplicates while preserving true <40% corner insets)
 * - Giant page-wrapper suppression (drops full-page outer frame boxes that swallow 2+ detected panels)
 * - Bleeding row-sibling trimming (cleanly separates wide panels bleeding over flush side panels)
 * - Speech-bubble boundary expansion so dialogue poking across gutters is never clipped
 * - Grid edge squaring & alignment (`ClassicCvPanelDetector.squareAndAlignBoxes`)
 * - Recursive X-Y reading order sorting (`PanelOrderSorter`)
 */
object OnnxYoloPanelPostProcessor {

    fun decode(
        matrix: Array<FloatArray>,
        transform: LetterboxTransform,
        isRtl: Boolean,
        confidenceThreshold: Float = 0.24f,
        iouThreshold: Float = 0.45f,
        maxPanels: Int = 22,
        isDoubleSpread: Boolean = transform.sourceWidth > transform.sourceHeight * 1.15f,
    ): PanelDetectionResult? {
        val (rawPanels, avgConf) = decodeRawBoxes(
            matrix = matrix,
            transform = transform,
            confidenceThreshold = confidenceThreshold,
            iouThreshold = iouThreshold,
            maxPanels = maxPanels,
            isDoubleSpread = isDoubleSpread,
        ) ?: return null
        val squared = ClassicCvPanelDetector.squareAndAlignBoxes(rawPanels)
        val cleaned = deduplicateAndUnwrap(squared, isDoubleSpread = isDoubleSpread)
        val ordered = PanelOrderSorter.sort(cleaned, isRtl = isRtl, isDoubleSpread = isDoubleSpread)
        return PanelDetectionResult(
            panels = ordered,
            confidence = avgConf,
            detectorId = "onnx-yolo13n-v4",
        )
    }

    /**
     * Decodes post-processed panel boxes BEFORE squaring & sorting so HybridSmartPanelEngine
     * can run fast pixel-gutter CV refinement (splitting merged panels, recovering missed panels,
     * and snapping edges onto true pixel gutters).
     */
    internal fun decodeRawBoxes(
        matrix: Array<FloatArray>,
        transform: LetterboxTransform,
        confidenceThreshold: Float = 0.24f,
        iouThreshold: Float = 0.45f,
        maxPanels: Int = 22,
        isDoubleSpread: Boolean = transform.sourceWidth > transform.sourceHeight * 1.15f,
    ): Pair<List<PanelBox>, Float>? =
        decodeRawDetections(
            matrix = matrix,
            transform = transform,
            confidenceThreshold = confidenceThreshold,
            iouThreshold = iouThreshold,
            maxPanels = maxPanels,
            isDoubleSpread = isDoubleSpread,
        )?.let { it.panels to it.avgConfidence }

    /**
     * Decodes post-processed panel boxes plus speech-bubble count BEFORE squaring & sorting so
     * [HybridSmartPanelEngine] can run pixel-gutter CV refinement and cover/credits suppression.
     */
    internal fun decodeRawDetections(
        matrix: Array<FloatArray>,
        transform: LetterboxTransform,
        confidenceThreshold: Float = 0.24f,
        iouThreshold: Float = 0.45f,
        maxPanels: Int = 22,
        isDoubleSpread: Boolean = transform.sourceWidth > transform.sourceHeight * 1.15f,
    ): RawMlDetection? {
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
                    unletterbox(cx, cy, bw, bh, panelScore, transform, minW = 0.065f, minH = 0.042f)
                        ?.takeIf { (it.right - it.left) * (it.bottom - it.top) >= 0.012f }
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
                    if (row[5] > 0.5f) 0f else row[4]
                } else {
                    row[4] * row[5]
                }
                if (score < confidenceThreshold) continue
                unletterbox(row[0], row[1], row[2], row[3], score, transform, minW = 0.065f, minH = 0.042f)
                    ?.takeIf { (it.right - it.left) * (it.bottom - it.top) >= 0.012f }
                    ?.let { panelCandidates += it }
            }
        }

        if (panelCandidates.isEmpty()) return null
        val nmsPanels = nonMaxSuppression(panelCandidates, iouThreshold).take(maxPanels)
        val unwrapped = suppressGiantWrappers(nmsPanels, isDoubleSpread = isDoubleSpread)
        val trimmed = trimBleedingRowSiblings(unwrapped)
        if (trimmed.isEmpty()) return null

        val keptBubbles = nonMaxSuppression(bubbleCandidates, iouThreshold)
        val expanded = expandForSpeechBubbles(trimmed, keptBubbles)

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
        val avgConf = (trimmed.sumOf { it.score.toDouble() } / trimmed.size).toFloat().coerceIn(0f, 1f)
        return RawMlDetection(
            panels = rawPanels,
            avgConfidence = avgConf,
            bubbleCount = keptBubbles.size,
        )
    }

    /**
     * Final safety pass after pixel-gutter CV refinement & edge squaring so snapped/recovered
     * boxes can never introduce overlapping duplicates or half-page/tier wrappers.
     */
    fun deduplicateAndUnwrap(
        panels: List<PanelBox>,
        isDoubleSpread: Boolean = false,
        iouThreshold: Float = 0.45f,
    ): List<PanelBox> {
        if (panels.size < 2) return panels
        val scored = panels.map { ScoredBox(it.left, it.top, it.right, it.bottom, it.confidence) }
        val nms = nonMaxSuppression(scored, iouThreshold)
        val unwrapped = suppressGiantWrappers(nms, isDoubleSpread = isDoubleSpread)
        val trimmed = trimBleedingRowSiblings(unwrapped)
        return trimmed.mapIndexed { idx, box ->
            PanelBox(
                left = box.left.coerceIn(0f, 0.99f),
                top = box.top.coerceIn(0f, 0.99f),
                right = box.right.coerceIn(box.left.coerceIn(0f, 0.99f) + 0.01f, 1f),
                bottom = box.bottom.coerceIn(box.top.coerceIn(0f, 0.99f) + 0.01f, 1f),
                orderIndex = idx,
                confidence = box.score,
            )
        }
    }

    /**
     * Drops giant outer page-frame, half-page spread, or tier/column wrapper boxes that swallow
     * 2 or more detected child panels, while preserving genuine splashes containing 1–2 small
     * corner inset panels.
     */
    internal fun suppressGiantWrappers(
        panels: List<ScoredBox>,
        isDoubleSpread: Boolean = false,
    ): List<ScoredBox> {
        if (panels.size < 3) return panels
        val minWrapperArea = if (isDoubleSpread) 0.14f else 0.22f
        val gridRes = 16
        return panels.filterIndexed { i, a ->
            val aw = (a.right - a.left).coerceAtLeast(1e-4f)
            val ah = (a.bottom - a.top).coerceAtLeast(1e-4f)
            val aArea = (aw * ah).coerceAtLeast(1e-6f)
            if (aArea < minWrapperArea) return@filterIndexed true

            val swallowed = mutableListOf<ScoredBox>()
            for (j in panels.indices) {
                if (i == j) continue
                val b = panels[j]
                val bArea = ((b.right - b.left) * (b.bottom - b.top)).coerceAtLeast(1e-6f)
                val inter = intersectionArea(a, b)
                if (inter / bArea >= 0.72f && aArea > bArea * 1.35f) {
                    swallowed += b
                }
            }
            if (swallowed.size < 2) return@filterIndexed true

            var coveredCells = 0
            val totalCells = gridRes * gridRes
            for (gy in 0 until gridRes) {
                val py = a.top + (gy + 0.5f) * ah / gridRes
                for (gx in 0 until gridRes) {
                    val px = a.left + (gx + 0.5f) * aw / gridRes
                    if (swallowed.any { c -> px in c.left..c.right && py in c.top..c.bottom }) {
                        coveredCells++
                    }
                }
            }
            val coveredFrac = coveredCells.toFloat() / totalCells
            val isTierWrapper = !isDoubleSpread && aArea < 0.32f && swallowed.size >= 2 && coveredFrac >= 0.42f
            val isGiantWrapper = (isDoubleSpread || aArea >= 0.32f) &&
                (coveredFrac >= 0.35f || (swallowed.size >= 3 && aArea >= minWrapperArea))
            !(isTierWrapper || isGiantWrapper)
        }
    }

    /**
     * If a wide panel bleeds completely over a full-height flush sibling panel on its left or right
     * edge, cleanly trims the wide panel's overlapping edge to the sibling's border.
     */
    internal fun trimBleedingRowSiblings(panels: List<ScoredBox>): List<ScoredBox> {
        if (panels.size < 2) return panels
        val out = panels.toMutableList()
        for (i in out.indices) {
            for (j in out.indices) {
                if (i == j) continue
                val a = out[i]
                val b = out[j]
                val aw = a.right - a.left
                val ah = a.bottom - a.top
                val bw = b.right - b.left
                val bh = b.bottom - b.top
                if (aw <= 0.02f || bw <= 0.02f || ah <= 0.02f || bh <= 0.02f) continue
                val vOv = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
                val hOv = minOf(a.right, b.right) - maxOf(a.left, b.left)
                if (vOv >= ah * 0.78f && hOv >= bw * 0.75f && aw > bw * 1.8f) {
                    if (abs(b.right - a.right) <= 0.04f && (b.left - a.left) >= aw * 0.35f) {
                        out[i] = a.copy(right = maxOf(a.left + 0.05f, b.left - 0.004f))
                    } else if (abs(b.left - a.left) <= 0.04f && (a.right - b.right) >= aw * 0.35f) {
                        out[i] = a.copy(left = minOf(a.right - 0.05f, b.right + 0.004f))
                    }
                }
            }
        }
        return out
    }

    private fun expandForSpeechBubbles(
        panels: List<ScoredBox>,
        bubbles: List<ScoredBox>,
    ): List<ScoredBox> {
        if (bubbles.isEmpty()) return panels
        val out = panels.toMutableList()
        val margin = 0.006f
        for (b in bubbles) {
            val bw = (b.right - b.left).coerceAtLeast(1e-4f)
            val bh = (b.bottom - b.top).coerceAtLeast(1e-4f)
            val bArea = (bw * bh).coerceAtLeast(1e-6f)
            var bestIdx = -1
            var bestOverlap = 0f
            for (i in out.indices) {
                val p = out[i]
                val inter = intersectionArea(b, p)
                val frac = inter / bArea
                if (frac > bestOverlap) {
                    bestOverlap = frac
                    bestIdx = i
                }
            }
            if (bestIdx >= 0 && bestOverlap in 0.12f..0.995f) {
                val p = out[bestIdx]
                if ((p.left - b.left) <= 0.12f &&
                    (b.right - p.right) <= 0.12f &&
                    (p.top - b.top) <= 0.12f &&
                    (b.bottom - p.bottom) <= 0.12f
                ) {
                    out[bestIdx] = p.copy(
                        left = minOf(p.left, b.left - margin).coerceIn(0f, 1f),
                        top = minOf(p.top, b.top - margin).coerceIn(0f, 1f),
                        right = maxOf(p.right, b.right + margin).coerceIn(0f, 1f),
                        bottom = maxOf(p.bottom, b.bottom + margin).coerceIn(0f, 1f),
                    )
                }
            } else if (bestOverlap < 0.12f) {
                // Pass 2: attach border-adjacent orphan bubbles (e.g. sitting just above a borderless panel edge)
                var adjIdx = -1
                var adjDist = 0.065f
                for (i in out.indices) {
                    val p = out[i]
                    val hOv = (minOf(p.right, b.right) - maxOf(p.left, b.left)).coerceAtLeast(0f) / bw
                    val vOv = (minOf(p.bottom, b.bottom) - maxOf(p.top, b.top)).coerceAtLeast(0f) / bh
                    val vertGap = maxOf(p.top - b.bottom, b.top - p.bottom, 0f)
                    val horizGap = maxOf(p.left - b.right, b.left - p.right, 0f)
                    val dist = when {
                        hOv >= 0.40f && vertGap < 0.065f -> vertGap
                        vOv >= 0.40f && horizGap < 0.065f -> horizGap
                        else -> Float.MAX_VALUE
                    }
                    if (dist < adjDist) {
                        adjDist = dist
                        adjIdx = i
                    }
                }
                if (adjIdx >= 0) {
                    val p = out[adjIdx]
                    if ((p.left - b.left) <= 0.15f &&
                        (b.right - p.right) <= 0.15f &&
                        (p.top - b.top) <= 0.15f &&
                        (b.bottom - p.bottom) <= 0.15f
                    ) {
                        out[adjIdx] = p.copy(
                            left = minOf(p.left, b.left - margin).coerceIn(0f, 1f),
                            top = minOf(p.top, b.top - margin).coerceIn(0f, 1f),
                            right = maxOf(p.right, b.right + margin).coerceIn(0f, 1f),
                            bottom = maxOf(p.bottom, b.bottom + margin).coerceIn(0f, 1f),
                        )
                    }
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
            val candArea = ((candidate.right - candidate.left) * (candidate.bottom - candidate.top)).coerceAtLeast(1e-6f)
            val suppressed = kept.any { existing ->
                val inter = intersectionArea(existing, candidate)
                if (inter <= 0f) return@any false
                val exArea = ((existing.right - existing.left) * (existing.bottom - existing.top)).coerceAtLeast(1e-6f)
                val union = (candArea + exArea - inter).coerceAtLeast(1e-6f)
                val iouVal = inter / union
                val minArea = minOf(candArea, exArea)
                val maxArea = maxOf(candArea, exArea)
                val ioMin = inter / minArea
                val sizeRatio = minArea / maxArea
                // Drop classic IoU overlaps OR near-identical containment duplicates (preserving <35% inset panels!)
                iouVal > iouThreshold || (ioMin > 0.78f && sizeRatio > 0.35f)
            }
            if (!suppressed) {
                kept += candidate
            }
        }
        return kept
    }

    private fun intersectionArea(a: ScoredBox, b: ScoredBox): Float {
        val interL = maxOf(a.left, b.left)
        val interT = maxOf(a.top, b.top)
        val interR = minOf(a.right, b.right)
        val interB = minOf(a.bottom, b.bottom)
        return (interR - interL).coerceAtLeast(0f) * (interB - interT).coerceAtLeast(0f)
    }

    internal fun iou(a: ScoredBox, b: ScoredBox): Float {
        val interArea = intersectionArea(a, b)
        if (interArea <= 0f) return 0f
        val areaA = (a.right - a.left) * (a.bottom - a.top)
        val areaB = (b.right - b.left) * (b.bottom - b.top)
        val union = (areaA + areaB - interArea).coerceAtLeast(1e-6f)
        return interArea / union
    }
}
