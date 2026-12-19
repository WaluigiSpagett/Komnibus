package app.komibus.engine.smartpanel

import app.komibus.core.model.PanelBox

/**
 * Sorts comic panels into natural reading order:
 * - Western LTR: row-band top-to-bottom, left-to-right
 * - Manga RTL: row-band top-to-bottom, right-to-left
 */
object PanelOrderSorter {

    fun sort(panels: List<PanelBox>, isRtl: Boolean): List<PanelBox> {
        if (panels.size <= 1) return panels.mapIndexed { i, b -> b.copy(orderIndex = i) }

        // Group into horizontal row bands based on vertical overlap
        val byTop = panels.sortedBy { it.top }
        val rows = mutableListOf<MutableList<PanelBox>>()

        for (panel in byTop) {
            val matchingRow = rows.firstOrNull { row ->
                val bandTop = row.minOf { it.top }
                val bandBottom = row.maxOf { it.bottom }
                val overlap = minOf(panel.bottom, bandBottom) - maxOf(panel.top, bandTop)
                val minHeight = minOf(panel.height, bandBottom - bandTop).coerceAtLeast(0.01f)
                overlap / minHeight >= 0.45f
            }
            if (matchingRow != null) {
                matchingRow += panel
            } else {
                rows += mutableListOf(panel)
            }
        }

        val ordered = rows
            .sortedBy { row -> row.minOf { it.top } }
            .flatMap { row ->
                if (isRtl) {
                    row.sortedByDescending { it.centerX }
                } else {
                    row.sortedBy { it.centerX }
                }
            }

        return ordered.mapIndexed { index, box -> box.copy(orderIndex = index) }
    }

    /**
     * Clean quadrant/strip fallback for borderless full-bleed pages when no ML model is installed.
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
