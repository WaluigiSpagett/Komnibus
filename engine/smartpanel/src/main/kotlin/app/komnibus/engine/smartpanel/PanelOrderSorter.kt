package app.komnibus.engine.smartpanel

import app.komnibus.core.model.PanelBox
import kotlin.math.min

/**
 * Recursive X-Y Layout Tree comic panel reading-order sorter:
 * - Splits double-page spreads at the center spine first so each page reads completely
 * - Cuts horizontally into full tiers first (top-to-bottom)
 * - When a tall panel spans multiple stacked rows (T-junction), cuts vertically into columns
 *   (left-to-right for Western comics, right-to-left for Manga) and recursively sorts each column!
 * - Uses a minimum-crossing split fallback when a single overlapping panel blocks a clean cut
 * - Handles overlapping/inset panels inside full-bleed splashes by reading corner anchor + area.
 */
object PanelOrderSorter {

    fun sort(
        panels: List<PanelBox>,
        isRtl: Boolean,
        isDoubleSpread: Boolean = false,
    ): List<PanelBox> {
        if (panels.size <= 1) return panels.mapIndexed { i, b -> b.copy(orderIndex = i) }

        val ordered = if (isDoubleSpread) {
            splitDoubleSpread(panels, isRtl) ?: recursiveSort(panels, isRtl, isDoubleSpread = true)
        } else {
            recursiveSort(panels, isRtl, isDoubleSpread = false)
        }
        return ordered.mapIndexed { index, box -> box.copy(orderIndex = index) }
    }

    private fun splitDoubleSpread(panels: List<PanelBox>, isRtl: Boolean): List<PanelBox>? {
        val xs = panels.flatMap { listOf(it.left, it.right) }.distinct().sorted()
        var bestSplit: Pair<List<PanelBox>, List<PanelBox>>? = null
        var bestDist = Float.MAX_VALUE

        for (i in 0 until xs.lastIndex) {
            val xMid = (xs[i] + xs[i + 1]) * 0.5f
            if (xMid !in 0.44f..0.56f) continue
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
                val dist = kotlin.math.abs(xMid - 0.5f)
                if (dist < bestDist) {
                    bestDist = dist
                    bestSplit = leftGroup to rightGroup
                }
            }
        }

        val (leftGroup, rightGroup) = bestSplit ?: return null
        val (first, second) = if (isRtl) rightGroup to leftGroup else leftGroup to rightGroup
        return recursiveSort(first, isRtl, isDoubleSpread = false) + recursiveSort(second, isRtl, isDoubleSpread = false)
    }

    private fun recursiveSort(
        panels: List<PanelBox>,
        isRtl: Boolean,
        isDoubleSpread: Boolean = false,
    ): List<PanelBox> {
        if (panels.size <= 1) return panels

        // On double-page spreads, once any cross-spine banner has been peeled off above,
        // prefer splitting at the center spine before slicing horizontally across both pages.
        if (isDoubleSpread &&
            panels.any { it.right <= 0.52f } &&
            panels.any { it.left >= 0.48f }
        ) {
            splitDoubleSpread(panels, isRtl)?.let { return it }
        }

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
                return recursiveSort(above, isRtl, isDoubleSpread) + recursiveSort(below, isRtl, isDoubleSpread)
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
                return recursiveSort(first, isRtl, false) + recursiveSort(second, isRtl, false)
            }
        }

        // 3. Minimum-crossing split fallback for staggered rows / single overlapping panel
        if (panels.size >= 3) {
            findSingleCrossingSplit(panels, isRtl, ys, xs)?.let { (first, second) ->
                return recursiveSort(first, isRtl, isDoubleSpread) + recursiveSort(second, isRtl, isDoubleSpread)
            }
        }

        // 4. Fallback for genuinely overlapping / nested inset panels:
        //    First guarantee any corner inset panel (>=75% contained inside a much larger splash,
        //    area <= 45% of splash) is read BEFORE the splash — eliminating 0.06f bucket-boundary
        //    cliffs (e.g. "nine... eight... seven..." before "ENOUGH, PEPPER! GO AWAY!!!").
        val baseSorted = if (isRtl) {
            panels.sortedWith(
                compareBy<PanelBox>(
                    { ((it.top + 0.015f) / 0.08f).toInt() },
                    { -(it.right / 0.04f).toInt() },
                    { it.width * it.height },
                ),
            )
        } else {
            panels.sortedWith(
                compareBy<PanelBox>(
                    { ((it.top + 0.015f) / 0.08f).toInt() },
                    { (it.left / 0.04f).toInt() },
                    { it.width * it.height },
                ),
            )
        }
        return promoteNestedInsetsBeforeSplashes(baseSorted)
    }

    private fun promoteNestedInsetsBeforeSplashes(sorted: List<PanelBox>): List<PanelBox> {
        if (sorted.size < 2) return sorted
        val result = sorted.toMutableList()
        var changed = true
        var passes = 0
        while (changed && passes < result.size) {
            changed = false
            passes++
            for (i in result.indices) {
                val inset = result[i]
                val insetArea = (inset.width * inset.height).coerceAtLeast(1e-6f)
                for (j in 0 until i) {
                    val splash = result[j]
                    val splashArea = (splash.width * splash.height).coerceAtLeast(1e-6f)
                    if (insetArea <= splashArea * 0.45f) {
                        val interL = maxOf(inset.left, splash.left)
                        val interT = maxOf(inset.top, splash.top)
                        val interR = minOf(inset.right, splash.right)
                        val interB = minOf(inset.bottom, splash.bottom)
                        val interArea = (interR - interL).coerceAtLeast(0f) * (interB - interT).coerceAtLeast(0f)
                        if (interArea / insetArea >= 0.75f && inset.top <= splash.top + 0.12f) {
                            result.removeAt(i)
                            result.add(j, inset)
                            changed = true
                            break
                        }
                    }
                }
                if (changed) break
            }
        }
        return result
    }

    private fun findSingleCrossingSplit(
        panels: List<PanelBox>,
        isRtl: Boolean,
        ys: List<Float>,
        xs: List<Float>,
    ): Pair<List<PanelBox>, List<PanelBox>>? {
        var bestPair: Pair<List<PanelBox>, List<PanelBox>>? = null
        var bestScore = Int.MIN_VALUE

        // Prefer horizontal splits first, then vertical splits
        for (i in 0 until ys.lastIndex) {
            val yMid = (ys[i] + ys[i + 1]) * 0.5f
            val above = mutableListOf<PanelBox>()
            val below = mutableListOf<PanelBox>()
            var crossing = 0
            var crosser: PanelBox? = null
            for (p in panels) {
                val tol = min(0.025f, p.height.coerceAtLeast(0.01f) * 0.18f)
                when {
                    p.bottom <= yMid + tol -> above += p
                    p.top >= yMid - tol -> below += p
                    else -> {
                        crossing++
                        crosser = p
                    }
                }
            }
            if (crossing == 1 && crosser != null) {
                val a = above.toMutableList()
                val b = below.toMutableList()
                if (crosser.centerY <= yMid) a += crosser else b += crosser
                if (a.isNotEmpty() && b.isNotEmpty() && a.size < panels.size && b.size < panels.size) {
                    val balance = min(a.size, b.size) * 10 + 1
                    if (balance > bestScore) {
                        bestScore = balance
                        bestPair = a to b
                    }
                }
            }
        }

        for (i in 0 until xs.lastIndex) {
            val xMid = (xs[i] + xs[i + 1]) * 0.5f
            val leftGroup = mutableListOf<PanelBox>()
            val rightGroup = mutableListOf<PanelBox>()
            var crossing = 0
            var crosser: PanelBox? = null
            for (p in panels) {
                val tol = min(0.025f, p.width.coerceAtLeast(0.01f) * 0.18f)
                when {
                    p.right <= xMid + tol -> leftGroup += p
                    p.left >= xMid - tol -> rightGroup += p
                    else -> {
                        crossing++
                        crosser = p
                    }
                }
            }
            if (crossing == 1 && crosser != null) {
                val l = leftGroup.toMutableList()
                val r = rightGroup.toMutableList()
                if (crosser.centerX <= xMid) l += crosser else r += crosser
                if (l.isNotEmpty() && r.isNotEmpty() && l.size < panels.size && r.size < panels.size) {
                    val balance = min(l.size, r.size) * 10
                    if (balance > bestScore) {
                        bestScore = balance
                        bestPair = if (isRtl) r to l else l to r
                    }
                }
            }
        }

        return bestPair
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
