package app.komnibus.core.datastore

import app.komnibus.core.model.ComicFormat
import app.komnibus.core.model.Entry
import app.komnibus.core.model.Work
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ReadingStatsCalculatorTest {

    @Test
    fun compute_calculatesCurrentLongestStreakAndFormatCounts() {
        val today = LocalDate.of(2026, 12, 26)
        val buckets = mapOf(
            "2026-12-20" to DailyReadingBucket("2026-12-20", pagesRead = 10, issuesFinished = 1),
            "2026-12-21" to DailyReadingBucket("2026-12-21", pagesRead = 12),
            "2026-12-22" to DailyReadingBucket("2026-12-22", pagesRead = 8),
            // Gap on Dec 23
            "2026-12-24" to DailyReadingBucket("2026-12-24", pagesRead = 15, issuesFinished = 1),
            "2026-12-25" to DailyReadingBucket("2026-12-25", pagesRead = 20),
        )
        val works = listOf(
            Work("w1", "s", "k1", "Comic A", ComicFormat.WESTERN_COMIC, inLibrary = true),
            Work("w2", "s", "k2", "Manga B", ComicFormat.MANGA, inLibrary = true),
            Work("w3", "s", "k3", "Webtoon C", ComicFormat.WEBTOON, inLibrary = true),
        )
        val stats = ReadingStatsCalculator.compute(buckets, works, emptyList<Entry>(), today = today)

        assertEquals(2, stats.currentStreakDays) // Dec 24 & Dec 25 still active today
        assertEquals(3, stats.longestStreakDays) // Dec 20..22
        assertEquals(65, stats.totalPagesRead)
        assertEquals(2, stats.totalIssuesFinished)
        assertEquals(1, stats.comicsCount)
        assertEquals(1, stats.mangaCount)
        assertEquals(1, stats.webtoonsCount)
        assertEquals(7, stats.last7Days.size)
    }
}
