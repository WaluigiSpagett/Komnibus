package app.komnibus.engine.reader

import app.komnibus.core.model.ReadingMode

data class PageDimensions(
    val width: Int,
    val height: Int,
) {
    val isWideSpread: Boolean
        get() = height > 0 && (width.toFloat() / height.toFloat()) >= WIDE_SPREAD_ASPECT_THRESHOLD

    companion object {
        const val WIDE_SPREAD_ASPECT_THRESHOLD = 1.15f
    }
}

/**
 * A single visual screen slot in paged or spread reader modes.
 * [visualPageIndices] is ordered left-to-right on screen (so RTL spreads put the higher index on the left).
 */
data class ReaderSpread(
    val spreadIndex: Int,
    val visualPageIndices: List<Int>,
    val isWideSplash: Boolean = false,
) {
    val primaryPageIndex: Int get() = visualPageIndices.min()
}

/**
 * Plans single-page and two-page spread slots with automatic double-page splash detection
 * and cover-page solo alignment (so interior spreads pair naturally).
 */
object PageSpreadPlanner {

    fun plan(
        pageCount: Int,
        mode: ReadingMode,
        dimensionsByPage: Map<Int, PageDimensions> = emptyMap(),
        autoDetectSpreads: Boolean = true,
        soloCoverPage: Boolean = true,
    ): List<ReaderSpread> {
        if (pageCount <= 0) return emptyList()

        val isTwoPageMode = mode == ReadingMode.TWO_PAGE_SPREAD_LTR || mode == ReadingMode.TWO_PAGE_SPREAD_RTL
        if (!isTwoPageMode) {
            return (0 until pageCount).map { idx ->
                ReaderSpread(
                    spreadIndex = idx,
                    visualPageIndices = listOf(idx),
                    isWideSplash = autoDetectSpreads && dimensionsByPage[idx]?.isWideSpread == true,
                )
            }
        }

        val spreads = mutableListOf<ReaderSpread>()
        var cursor = 0
        while (cursor < pageCount) {
            val currentWide = autoDetectSpreads && dimensionsByPage[cursor]?.isWideSpread == true
            val nextWide = autoDetectSpreads && dimensionsByPage[cursor + 1]?.isWideSpread == true

            val mustBeSolo = currentWide ||
                (soloCoverPage && cursor == 0) ||
                cursor + 1 >= pageCount ||
                nextWide

            if (mustBeSolo) {
                spreads += ReaderSpread(
                    spreadIndex = spreads.size,
                    visualPageIndices = listOf(cursor),
                    isWideSplash = currentWide,
                )
                cursor += 1
            } else {
                val pair = if (mode.isRtl) listOf(cursor + 1, cursor) else listOf(cursor, cursor + 1)
                spreads += ReaderSpread(
                    spreadIndex = spreads.size,
                    visualPageIndices = pair,
                    isWideSplash = false,
                )
                cursor += 2
            }
        }
        return spreads
    }

    fun spreadIndexForPage(spreads: List<ReaderSpread>, pageIndex: Int): Int {
        if (spreads.isEmpty()) return 0
        return spreads.indexOfFirst { pageIndex in it.visualPageIndices }
            .takeIf { it >= 0 }
            ?: 0
    }
}
