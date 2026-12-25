package app.komnibus.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainModelsTest {

    @Test
    fun `work uses format default reading mode when no override is set`() {
        val western = Work(id = "1", sourceId = "local:fs", sourceKey = "w1", title = "Daredevil", format = ComicFormat.WESTERN_COMIC)
        val manga = Work(id = "2", sourceId = "mihon:ex", sourceKey = "m1", title = "Vagabond", format = ComicFormat.MANGA)
        val webtoon = Work(id = "3", sourceId = "quickjs:wt", sourceKey = "wt1", title = "Tower", format = ComicFormat.WEBTOON)

        assertEquals(ReadingMode.SINGLE_PAGE_LTR, western.effectiveReadingMode)
        assertEquals(ReadingMode.SINGLE_PAGE_RTL, manga.effectiveReadingMode)
        assertEquals(ReadingMode.WEBTOON_VERTICAL, webtoon.effectiveReadingMode)
    }

    @Test
    fun `entry progress computes accurately and clamps cleanly`() {
        val unread = Entry(id = "e1", workId = "1", sourceKey = "k1", title = "#1", totalPages = 24, lastPageRead = 11)
        assertEquals(0.5f, unread.progressFraction, 0.001f)

        val finished = unread.copy(isRead = true, lastPageRead = 0)
        assertEquals(1f, finished.progressFraction, 0.001f)
    }

    @Test
    fun `panel box validates normalized coordinates and center math`() {
        val box = PanelBox(left = 0.1f, top = 0.2f, right = 0.5f, bottom = 0.8f, orderIndex = 0)
        assertEquals(0.4f, box.width, 0.0001f)
        assertEquals(0.6f, box.height, 0.0001f)
        assertEquals(0.3f, box.centerX, 0.0001f)
        assertEquals(0.5f, box.centerY, 0.0001f)
        assertTrue(ReadingMode.SMART_PANEL_LTR.isSmartPanel)
    }
}
