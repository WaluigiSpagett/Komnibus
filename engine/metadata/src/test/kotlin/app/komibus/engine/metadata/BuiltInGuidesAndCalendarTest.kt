package app.komibus.engine.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class BuiltInGuidesAndCalendarTest {

    @Test
    fun `parses ComicRack cbl xml into ordered reading guide pack`() {
        val cbl = """
            <?xml version="1.0" encoding="utf-8"?>
            <ReadingList>
              <Name>[Spider-Man] 34 - Civil War</Name>
              <NumIssues>2</NumIssues>
              <Books>
                <Book Series="Friendly Neighborhood Spider-Man" Number="5" Volume="2005" Year="2006" />
                <Book Series="The Amazing Spider-Man" Number="532" Volume="1963" Year="2006" />
              </Books>
            </ReadingList>
        """.trimIndent()

        val pack = CblReadingListParser.parse(
            rawXml = cbl,
            fallbackTitle = "fallback",
            publisherHint = "Marvel",
            categoryHint = "Characters › Spider-Man",
            stableIdSeed = "Marvel/Characters/Spider-Man/Civil War.cbl",
        )

        assertEquals("Spider-Man: Civil War", pack.title)
        assertEquals(
            "Civil War (2006–2007)",
            CblReadingListParser.cleanDisplayTitle("[2006-2007] Civil War (Marvel Comics)(LoCG).cbl"),
        )
        assertEquals(2, pack.items.size)
        assertEquals(1, pack.items[0].order)
        assertEquals("Friendly Neighborhood Spider-Man", pack.items[0].canonical.seriesTitle)
        assertEquals("5", pack.items[0].canonical.issueNumber)
        assertEquals(2005, pack.items[0].canonical.startYear)
        assertEquals("Marvel", pack.items[0].canonical.publisher)
        assertEquals("The Amazing Spider-Man", pack.items[1].canonical.seriesTitle)
        assertEquals("532", pack.items[1].canonical.issueNumber)
        assertTrue(pack.id.startsWith("cbl-"))
    }

    @Test(expected = Exception::class)
    fun `rejects XXE doctype in cbl xml`() {
        val xxe = """
            <?xml version="1.0"?>
            <!DOCTYPE foo [ <!ENTITY xxe SYSTEM "file:///etc/passwd"> ]>
            <ReadingList><Name>&xxe;</Name><Books><Book Series="Test" Number="1"/></Books></ReadingList>
        """.trimIndent()
        CblReadingListParser.parse(xxe, fallbackTitle = "xxe")
    }

    @Test
    fun `parses GitHub tree json into publisher-categorized directory entries with encoded URLs`() {
        val treeJson = """
            {
              "tree": [
                { "path": "README.md", "type": "blob" },
                { "path": "Marvel/Events/Civil War (2006).cbl", "type": "blob" },
                { "path": "DC/Characters/Batman/[Batman] Year One.cbl", "type": "blob" },
                { "path": "Image/Invincible.cbl", "type": "blob" }
              ]
            }
        """.trimIndent()

        val entries = BuiltInGuidesDirectory.parseGitHubTreeJson(treeJson)
        assertEquals(3, entries.size)
        assertEquals("Marvel", entries[0].publisher)
        assertEquals("Major Events", entries[0].section)
        assertEquals("Civil War (2006)", entries[0].title)
        assertTrue(entries[0].downloadUrl.contains("Civil%20War%20%282006%29.cbl"))
        assertEquals("DC", entries[1].publisher)
        assertEquals("Character Histories", entries[1].section)
        assertEquals("Batman", entries[1].subgroup)
        assertEquals("Image", entries[2].publisher)
    }

    @Test
    fun `extracts character subgroup from unsorted bracketed filenames`() {
        val entry = BuiltInGuidesDirectory.toDirectoryEntry("DC/Characters/unsorted/[Wonder Woman] 01 - Rebirth.cbl")
        assertEquals("DC", entry?.publisher)
        assertEquals("Character Histories", entry?.section)
        assertEquals("Wonder Woman", entry?.subgroup)
    }

    @Test
    fun `parses AniList upcoming NOT_YET_RELEASED manga with startDate`() {
        val raw = """
            {
              "data": {
                "Page": {
                  "media": [
                    {
                      "id": 200001,
                      "title": { "english": "Future Shonen", "romaji": "Mirai Shonen" },
                      "coverImage": { "large": "https://s4.anilist.co/cover.jpg" },
                      "countryOfOrigin": "JP",
                      "startDate": { "year": 2027, "month": 5, "day": 14 }
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        val list = BuiltInCalendarFetcher.parseAniListResponseJson(raw, "2027-01-01", preferStartDate = true)
        assertEquals(1, list.size)
        assertEquals("2027-05-14", list[0].releaseDateIso)
        assertEquals("Future Shonen (Debut)", list[0].title)
    }

    @Test
    fun `parses League of Comic Geeks NCBD html skipping variant covers`() {
        val html = """
            <ul id="comic-list-issues">
              <li class="issue" data-comic="101" data-parent="0" data-pulls="540">
                <div class="cover"><img data-src="https://cdn.leagueofcomicgeeks.com/comics/abs-batman.jpg" src="data:image/gif;base64,R0lGOD"></div>
                <div class="title"><a href="/comic/101">Absolute Batman #20</a></div>
                <div class="publisher">DC Comics</div>
              </li>
              <li class="issue variant-collapsed hidden" data-comic="102" data-parent="101" data-pulls="12">
                <div class="title"><a href="/comic/102">Absolute Batman #20 (Cover B Variant)</a></div>
                <div class="publisher">DC Comics</div>
              </li>
              <li class="issue" data-comic="201" data-parent="0" data-pulls="820">
                <div class="cover"><img data-src="https://cdn.leagueofcomicgeeks.com/comics/spidey.jpg"></div>
                <div class="title"><a href="/comic/201">Ultimate Spider-Man #24</a></div>
                <div class="publisher">Marvel Comics</div>
              </li>
            </ul>
        """.trimIndent()

        val releases = BuiltInCalendarFetcher.parseLeagueOfComicGeeksHtml(html, releaseDateIso = "2026-12-23")
        assertEquals(2, releases.size)
        // Sorted by pulls descending
        assertEquals("Ultimate Spider-Man #24", releases[0].title)
        assertEquals("Ultimate Spider-Man", releases[0].seriesTitle)
        assertEquals("24", releases[0].issueNumber)
        assertEquals("Marvel Comics", releases[0].publisher)
        assertEquals("Absolute Batman #20", releases[1].title)
        assertEquals("https://cdn.leagueofcomicgeeks.com/comics/abs-batman.jpg", releases[1].coverUrl)
        assertFalse(releases.any { it.title.contains("Variant") })
    }

    @Test
    fun `parses AniList releasing manga GraphQL response`() {
        val raw = """
            {
              "data": {
                "Page": {
                  "media": [
                    {
                      "id": 30013,
                      "title": { "english": "One Piece", "romaji": "ONE PIECE" },
                      "coverImage": { "large": "https://s4.anilist.co/file/anilistcdn/media/manga/cover/onepiece.jpg" },
                      "countryOfOrigin": "JP",
                      "chapters": 1150,
                      "updatedAt": 1735000000
                    },
                    {
                      "id": 105398,
                      "title": { "english": null, "romaji": "Solo Leveling: Ragnarok" },
                      "coverImage": { "large": "https://s4.anilist.co/file/anilistcdn/media/manga/cover/sl.jpg" },
                      "countryOfOrigin": "KR",
                      "chapters": null,
                      "updatedAt": null
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val releases = BuiltInCalendarFetcher.parseAniListResponseJson(raw, fallbackDateIso = "2026-12-19")
        assertEquals(2, releases.size)
        assertEquals("One Piece", releases[0].title)
        assertEquals("Manga (JP)", releases[0].publisher)
        assertEquals("1150", releases[0].issueNumber)
        assertEquals("Solo Leveling: Ragnarok", releases[1].title)
        assertEquals("Manhwa (KR)", releases[1].publisher)
        assertEquals("2026-12-19", releases[1].releaseDateIso)
    }

    @Test
    fun `computes NCBD Wednesday properly across week days`() {
        // Mon Dec 21, 2026 -> upcoming Wed Dec 23
        assertEquals(LocalDate.of(2026, 12, 23), BuiltInCalendarFetcher.computeCurrentNcbdWednesday(LocalDate.of(2026, 12, 21)))
        // Sat Dec 19, 2026 -> this week's Wed Dec 16
        assertEquals(LocalDate.of(2026, 12, 16), BuiltInCalendarFetcher.computeCurrentNcbdWednesday(LocalDate.of(2026, 12, 19)))
    }
}
