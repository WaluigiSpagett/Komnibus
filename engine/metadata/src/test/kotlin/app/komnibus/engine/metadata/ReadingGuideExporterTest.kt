package app.komnibus.engine.metadata

import app.komnibus.core.model.CanonicalIssueRef
import app.komnibus.core.model.GuideItemTier
import app.komnibus.core.model.ReadingGuide
import app.komnibus.core.model.ReadingGuideItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class ReadingGuideExporterTest {

    @Test
    fun `exportToCblXml round-trips cleanly with XML escaping`() {
        val guide = ReadingGuide(
            id = "g1",
            repoId = "local",
            title = "Cloak & Dagger: Light & Shadow",
            subtitle = "Core mini-series",
            totalItems = 2,
            completedItems = 1,
        )
        val items = listOf(
            ReadingGuideItem(
                id = "i1",
                guideId = "g1",
                orderIndex = 1,
                canonical = CanonicalIssueRef(
                    seriesTitle = "Cloak & Dagger",
                    startYear = 1983,
                    publisher = "Marvel",
                    issueNumber = "1",
                ),
                tier = GuideItemTier.CORE,
                isCompleted = true,
            ),
            ReadingGuideItem(
                id = "i2",
                guideId = "g1",
                orderIndex = 2,
                canonical = CanonicalIssueRef(
                    seriesTitle = "Spider-Man",
                    startYear = 1984,
                    publisher = "Marvel",
                    issueNumber = "12",
                ),
                tier = GuideItemTier.TIE_IN,
                isCompleted = false,
            ),
        )

        val xml = ReadingGuideExporter.exportToCblXml(guide, items)
        assertTrue(xml.contains("Cloak &amp; Dagger"))

        val parsed = CblReadingListParser.parse(xml, fallbackTitle = "Fallback")
        assertEquals("Cloak & Dagger: Light & Shadow", parsed.title)
        assertEquals(2, parsed.items.size)
        assertEquals("Cloak & Dagger", parsed.items[0].canonical.seriesTitle)
        assertEquals("1", parsed.items[0].canonical.issueNumber)
        assertEquals("Spider-Man", parsed.items[1].canonical.seriesTitle)
        assertEquals("12", parsed.items[1].canonical.issueNumber)
    }

    @Test
    fun `exportToJson produces structured reading guide JSON`() {
        val guide = ReadingGuide(
            id = "g2",
            repoId = "local",
            title = "Secret Wars",
            tags = listOf("Marvel", "Event"),
            totalItems = 1,
        )
        val items = listOf(
            ReadingGuideItem(
                id = "i1",
                guideId = "g2",
                orderIndex = 1,
                canonical = CanonicalIssueRef(
                    seriesTitle = "Secret Wars",
                    startYear = 2015,
                    publisher = "Marvel",
                    issueNumber = "1",
                ),
                tier = GuideItemTier.CORE,
                note = "Start here",
            ),
        )

        val json = ReadingGuideExporter.exportToJson(guide, items)
        assertTrue(json.contains("\"id\": \"g2\""))
        assertTrue(json.contains("\"title\": \"Secret Wars\""))
        assertTrue(json.contains("\"seriesTitle\": \"Secret Wars\""))
        assertTrue(json.contains("\"note\": \"Start here\""))
        val decoded = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
            .decodeFromString<ReadingGuidePackDto>(json)
        assertEquals("g2", decoded.id)
        assertEquals(1, decoded.items.size)
        assertEquals("Secret Wars", decoded.items.single().canonical.seriesTitle)
    }

    @Test
    fun `exportToCblXml preserves subtitle as Summary`() {
        val guide = ReadingGuide(
            id = "g3",
            repoId = "local",
            title = "Event Guide",
            subtitle = "Core reading order summary",
            totalItems = 1,
        )
        val items = listOf(
            ReadingGuideItem(
                id = "i1",
                guideId = "g3",
                orderIndex = 1,
                canonical = CanonicalIssueRef(seriesTitle = "Avengers", issueNumber = "1"),
                tier = GuideItemTier.CORE,
            ),
        )
        val xml = ReadingGuideExporter.exportToCblXml(guide, items)
        assertTrue(xml.contains("<Summary>Core reading order summary</Summary>"))
        val parsed = CblReadingListParser.parse(xml, fallbackTitle = "Fallback")
        assertEquals("Core reading order summary", parsed.subtitle)
    }
}
