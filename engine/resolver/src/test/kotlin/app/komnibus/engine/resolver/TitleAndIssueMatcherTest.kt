package app.komnibus.engine.resolver

import app.komnibus.core.model.CanonicalIssueRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleAndIssueMatcherTest {

    @Test
    fun `normalizes titles stripping years volumes articles and punctuation`() {
        assertEquals("house of x", TitleAndIssueMatcher.normalizeTitle("House of X (2019)"))
        assertEquals("amazing spider man", TitleAndIssueMatcher.normalizeTitle("The Amazing Spider-Man Vol. 5"))
    }

    @Test
    fun `computes high similarity with aliases and start year boost`() {
        val ref = CanonicalIssueRef(
            seriesTitle = "House of X",
            startYear = 2019,
            publisher = "Marvel",
            issueNumber = "1",
            aliases = listOf("HoX"),
        )

        val exact = TitleAndIssueMatcher.titleSimilarity("House of X (2019)", ref)
        val alias = TitleAndIssueMatcher.titleSimilarity("HoX", ref)
        val unrelated = TitleAndIssueMatcher.titleSimilarity("Batman: Year One", ref)

        assertTrue(exact >= 0.99f)
        assertTrue(alias >= 0.99f)
        assertTrue(unrelated < 0.25f)
    }

    @Test
    fun `matches issue numbers across padded and hash formats`() {
        assertTrue(TitleAndIssueMatcher.issueMatches("House of X #001", null, "1"))
        assertTrue(TitleAndIssueMatcher.issueMatches("Komnibus_Chronicles_01", 1f, "1"))
        assertTrue(TitleAndIssueMatcher.issueMatches("Issue 12.5 Special", 12.5f, "12.5"))
        assertFalse(TitleAndIssueMatcher.issueMatches("House of X #002", 2f, "1"))
        // Regression: issue #1 must NEVER falsely match #10, #11, or #100
        assertFalse(TitleAndIssueMatcher.issueMatches("Civil War #10", 10f, "1"))
        assertFalse(TitleAndIssueMatcher.issueMatches("Civil War #11", null, "1"))
        assertFalse(TitleAndIssueMatcher.issueMatches("Amazing Spider-Man #100", 100f, "1"))
        assertTrue(TitleAndIssueMatcher.issueMatches("Batman Annual", null, "Annual"))
        assertFalse(TitleAndIssueMatcher.issueMatches("Batman Annually", null, "Annual"))
    }

    @Test
    fun `does not mistake four digit years in titles for issue numbers`() {
        assertEquals(null, TitleAndIssueMatcher.parseNumericIssue("2024 Annual"))
        assertEquals(null, TitleAndIssueMatcher.parseNumericIssue("Blade Runner 2049"))
        assertEquals(1f, TitleAndIssueMatcher.parseNumericIssue("Blade Runner 2049 #1"))
        assertEquals(2024f, TitleAndIssueMatcher.parseNumericIssue("2024"))
    }
}
