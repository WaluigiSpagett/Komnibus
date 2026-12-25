package app.komnibus.engine.metadata

import app.komnibus.core.model.PullRule
import app.komnibus.core.model.PullRuleKind
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class MetadataAndGuideParserTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `matches weekly releases against series character creator and publisher pull rules`() {
        val rules = listOf(
            PullRule(id = "r1", kind = PullRuleKind.CREATOR, targetKey = "Jonathan Hickman", displayName = "Jonathan Hickman"),
            PullRule(id = "r2", kind = PullRuleKind.CHARACTER, targetKey = "Daredevil", displayName = "Daredevil"),
        )

        val hickmanBook = WeeklyReleaseDto(
            id = "rel-1",
            title = "Ultimate Spider-Man #12",
            seriesTitle = "Ultimate Spider-Man",
            startYear = 2024,
            publisher = "Marvel",
            issueNumber = "12",
            releaseDateIso = "2026-12-23",
            creators = listOf("Jonathan Hickman", "Marco Checchetto"),
            characters = listOf("Spider-Man"),
        )
        val ddBook = WeeklyReleaseDto(
            id = "rel-2",
            title = "Daredevil #18",
            seriesTitle = "Daredevil",
            startYear = 2023,
            publisher = "Marvel",
            issueNumber = "18",
            releaseDateIso = "2026-12-23",
            creators = listOf("Saladin Ahmed"),
            characters = listOf("Daredevil", "Elektra"),
        )
        val otherBook = WeeklyReleaseDto(
            id = "rel-3",
            title = "Detective Comics #1100",
            seriesTitle = "Detective Comics",
            publisher = "DC",
            issueNumber = "1100",
            releaseDateIso = "2026-12-23",
            characters = listOf("Batman"),
        )

        assertEquals("r1", PullRuleMatcher.matchRelease(hickmanBook, rules)?.id)
        assertEquals("r2", PullRuleMatcher.matchRelease(ddBook, rules)?.id)
        assertNull(PullRuleMatcher.matchRelease(otherBook, rules))
    }

    @Test
    fun `parses cross-series reading guide pack json cleanly`() {
        val raw = """
            {
              "schemaVersion": 1,
              "id": "krakoa-launch",
              "title": "House of X / Powers of X",
              "subtitle": "The Krakoan Era Launch Event",
              "tags": ["X-Men", "Event"],
              "items": [
                {
                  "order": 1,
                  "tier": "CORE",
                  "canonical": {
                    "seriesTitle": "House of X",
                    "startYear": 2019,
                    "publisher": "Marvel",
                    "issueNumber": "1"
                  },
                  "note": "Start here."
                },
                {
                  "order": 2,
                  "tier": "CORE",
                  "canonical": {
                    "seriesTitle": "Powers of X",
                    "startYear": 2019,
                    "publisher": "Marvel",
                    "issueNumber": "1"
                  }
                }
              ]
            }
        """.trimIndent()

        val pack = json.decodeFromString<ReadingGuidePackDto>(raw)
        assertEquals("House of X / Powers of X", pack.title)
        assertEquals(2, pack.items.size)
        assertNotNull(pack.items[0].note)
        assertEquals("Powers of X", pack.items[1].canonical.seriesTitle)
    }
}
