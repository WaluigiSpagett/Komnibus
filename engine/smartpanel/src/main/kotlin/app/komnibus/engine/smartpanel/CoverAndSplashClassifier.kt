package app.komnibus.engine.smartpanel

import app.komnibus.core.model.PanelBox

/**
 * Pure-Kotlin heuristic classifier that identifies front covers, variant/chapter covers,
 * minimalist title/credits pages, and splash pages whose extra YOLO detections are only
 * artist names, logos, masthead strips, issue badges, or barcodes.
 *
 * Returning `true` instructs [HybridSmartPanelEngine] to emit a single full-page box
 * (`[0, 0, 1, 1]`) so Smart Panel guided reading stays zoomed out and advances in one tap.
 */
object CoverAndSplashClassifier {

    fun isCoverOrNoZoomSplash(
        panels: List<PanelBox>,
        pageIndex: Int,
        isDoubleSpread: Boolean,
        bubbleCount: Int,
        fromCvFallback: Boolean = false,
    ): Boolean {
        if (panels.isEmpty()) return true
        if (isDoubleSpread) {
            // Wraparound double-page front cover (page 0, silent, dominant box covering >=72% of spread)
            return pageIndex == 0 &&
                bubbleCount == 0 &&
                panels.size <= 3 &&
                panels.maxOf { area(it) } >= 0.72f
        }
        if (panels.size == 1) {
            return pageIndex == 0 || area(panels[0]) >= 0.55f
        }

        val dominant = panels.maxBy { area(it) }
        val maxArea = area(dominant)
        val substantialCount = panels.count { area(it) >= 0.07f }
        val totalArea = panels.sumOf { area(it).toDouble() }.toFloat()

        // Rule 1: Front cover (page 0) stays full-page unless it clearly looks like a coverless story page.
        val looksLikeStoryPage = bubbleCount >= 1 || (substantialCount >= 3 && maxArea < 0.52f)
        if (pageIndex == 0 && !looksLikeStoryPage) {
            return true
        }

        // Remaining rules apply only when no speech bubbles were detected (silent covers, credits, variants).
        if (bubbleCount > 0) return false
        // CV fallback has no speech-bubble detector, so never collapse multi-panel interior pages.
        if (fromCvFallback && pageIndex > 0 && panels.size >= 3) return false

        val othersAreCreditsOrDecorations = panels.all { box ->
            box === dominant || isDecorativeOrCreditBox(box, dominant)
        }

        // Rule 2: Dominant cover/splash + artist-name / logo / barcode / overlapping sub-boxes.
        if (maxArea >= 0.52f && dominant.width >= 0.60f && dominant.height >= 0.55f && othersAreCreditsOrDecorations) {
            return true
        }

        // Rule 3: Split cover (top title masthead + main artwork + bottom creator credits / barcode).
        if (panels.size <= 4 &&
            maxArea >= 0.45f &&
            dominant.width >= 0.65f &&
            dominant.height >= 0.48f &&
            othersAreCreditsOrDecorations
        ) {
            return true
        }

        // Rule 4: Minimalist title / creator credits / indicia page with sparse small boxes.
        if (panels.size <= 2 && totalArea < 0.28f && maxArea < 0.24f) {
            return true
        }

        return false
    }

    private fun isDecorativeOrCreditBox(box: PanelBox, dominant: PanelBox): Boolean {
        val boxArea = area(box)
        val overlapWithDom = intersectionArea(box, dominant) / boxArea.coerceAtLeast(1e-6f)
        // 1. Mostly overlapping/inside the dominant cover art (artist credit box, badge, barcode, logo).
        if (overlapWithDom >= 0.45f) return true
        // 2. Small corner/credit/barcode/logo box (tightened so ~10-13% reaction panels aren't suppressed).
        if (boxArea < 0.085f) return true
        // 3. Thin top/bottom masthead or creator-credits banner strip.
        if (box.height <= 0.22f && (box.bottom <= 0.28f || box.top >= 0.72f)) return true
        return false
    }

    private fun area(box: PanelBox): Float =
        (box.right - box.left).coerceAtLeast(0f) * (box.bottom - box.top).coerceAtLeast(0f)

    private fun intersectionArea(a: PanelBox, b: PanelBox): Float {
        val l = maxOf(a.left, b.left)
        val t = maxOf(a.top, b.top)
        val r = minOf(a.right, b.right)
        val bt = minOf(a.bottom, b.bottom)
        return (r - l).coerceAtLeast(0f) * (bt - t).coerceAtLeast(0f)
    }
}
