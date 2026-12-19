package app.komibus.engine.smartpanel

import app.komibus.core.model.PanelBox
import kotlin.math.min

/**
 * Recursive X-Y Layout Tree comic panel reading-order sorter:
 * - Cuts horizontally into full tiers first (top-to-bottom)
 * - When a tall panel spans multiple stacked rows (T-junction), cuts vertically into columns
 *   (left-to-right for Western comics, right-to-left for Manga) and recursively sorts each column!
 * - Handles overlapping/inset panels inside full-bleed splashes by reading corner anchor + area.
 */
object PanelOrderSorter {

    fun sort(panels: List<PanelBox>, isRtl: Boolean): List<PanelBox> {
        if (panels.size <= 1) return panels.mapIndexed { i, b -> b.copy(orderIndex = i) }
        return recursiveSort(panels, isRtl).mapIndexed { index, box -> box.copy(orderIndex = index) }
    }

    private fun recursiveSort(panels: List<PanelBox>, isRtl: Boolean): List<PanelBox> {
        if (panels.size <= 1) return panels

        // 1. Try horizontal cut (top-to-bottom full tiers)
        val ys = panels.flatMap { listOf(it.top, it.bottom) }.distinct().sorted()
        for (i in 0 until ys.lastIndex) {
            val yMid = (ys[i] + ys[i + 1]) * 0.5f
            val above = mutableListOf<PanelBox>()
            val below = mutableListOf<PanelBox>()
            var crossing = 0
            for (p in panels) {
                val tol = min(0.025f, p.height.coerceAtLeast(0.01f) * 0.18f)
                when {
                    p.bottom <= yMid + tol -> above += p
                    p.top >= yMid - tol -> below += p
                    else -> crossing++
                }
            }
            if (crossing == 0 && above.isNotEmpty() && below.isNotEmpty()) {
                return recursiveSort(above, isRtl) + recursiveSort(below, isRtl)
            }
        }

        // 2. Try vertical cut (separates tall left/right panels from stacked adjacent columns!)
        val xs = panels.flatMap { listOf(it.left, it.right) }.distinct().sorted()
        for (i in 0 until xs.lastIndex) {
            val xMid = (xs[i] + xs[i + 1]) * 0.5f
            val leftGroup = mutableListOf<PanelBox>()
            val rightGroup = mutableListOf<PanelBox>()
            var crossing = 0
            for (p in panels) {
                val tol = min(0.025f, p.width.coerceAtLeast(0.01f) * 0.18f)
                when {
                    p.right <= xMid + tol -> leftGroup += p
                    p.left >= xMid - tol -> rightGroup += p
                    else -> crossing++
                }
            }
            if (crossing == 0 && leftGroup.isNotEmpty() && rightGroup.isNotEmpty()) {
                val (first, second) = if (isRtl) rightGroup to leftGroup else leftGroup to rightGroup
                return recursiveSort(first, isRtl) + recursiveSort(second, isRtl)
            }
        }

        // 3. Fallback for genuinely overlapping / nested inset panels:
        // Group by coarse top band (6%) then reading corner (3% bucket), placing smaller corner inset before giant splash
        return if (isRtl) {
            panels.sortedWith(
                compareBy<PanelBox>(
                    { (it.top / 0.06f).toInt() },
                    { -(it.right / 0.03f).toInt() },
                    { it.width * it.height },
                ),
            )
        } else {
            panels.sortedWith(
                compareBy<PanelBox>(
                    { (it.top / 0.06f).toInt() },
                    { (it.left / 0.03f).toInt() },
                    { it.width * it.height },
                ),
            )
        }
    }

    /**
     * Clean quadrant/strip fallback for borderless full-bleed pages when neither ML nor CV finds panels.
     */
    fun fallbackQuadrants(isWideSplash: Boolean, isRtl: Boolean): List<PanelBox> {
        val raw = if (isWideSplash) {
            listOf(
                PanelBox(0f, 0f, 0.52f, 1f, 0, 0.5f),
                PanelBox(0.48f, 0f, 1f, 1f, 1, 0.5f),
            )
        } else {
            listOf(
                PanelBox(0f, 0f, 0.52f, 0.52f, 0, 0.5f),
                PanelBox(0.48f, 0f, 1f, 0.52f, 1, 0.5f),
                PanelBox(0f, 0.48f, 0.52f, 1f, 2, 0.5f),
                PanelBox(0.48f, 0.48f, 1f, 1f, 3, 0.5f),
            )
        }
        return sort(raw, isRtl = isRtl)
    }
}
