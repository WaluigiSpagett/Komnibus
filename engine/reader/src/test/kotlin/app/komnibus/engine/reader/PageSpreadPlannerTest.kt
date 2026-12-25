package app.komnibus.engine.reader

import app.komnibus.core.model.ReadingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageSpreadPlannerTest {

    @Test
    fun `two page ltr mode keeps cover solo and detects interior double page splash`() {
        val dims = mapOf(
            0 to PageDimensions(1000, 1500),
            1 to PageDimensions(1000, 1500),
            2 to PageDimensions(1000, 1500),
            3 to PageDimensions(2400, 1500), // wide splash!
            4 to PageDimensions(1000, 1500),
            5 to PageDimensions(1000, 1500),
        )

        val spreads = PageSpreadPlanner.plan(
            pageCount = 6,
            mode = ReadingMode.TWO_PAGE_SPREAD_LTR,
            dimensionsByPage = dims,
            autoDetectSpreads = true,
            soloCoverPage = true,
        )

        assertEquals(4, spreads.size)
        assertEquals(listOf(0), spreads[0].visualPageIndices)
        assertEquals(listOf(1, 2), spreads[1].visualPageIndices)
        assertEquals(listOf(3), spreads[2].visualPageIndices)
        assertTrue(spreads[2].isWideSplash)
        assertEquals(listOf(4, 5), spreads[3].visualPageIndices)
        assertEquals(3, PageSpreadPlanner.spreadIndexForPage(spreads, 5))
    }

    @Test
    fun `two page rtl mode orders paired pages right to left visually`() {
        val spreads = PageSpreadPlanner.plan(
            pageCount = 5,
            mode = ReadingMode.TWO_PAGE_SPREAD_RTL,
            soloCoverPage = true,
        )

        assertEquals(3, spreads.size)
        assertEquals(listOf(0), spreads[0].visualPageIndices)
        assertEquals(listOf(2, 1), spreads[1].visualPageIndices)
        assertEquals(listOf(4, 3), spreads[2].visualPageIndices)
    }
}
