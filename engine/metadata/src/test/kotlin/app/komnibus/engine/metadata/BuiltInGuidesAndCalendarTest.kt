package app.komnibus.engine.metadata

import app.komnibus.core.model.CanonicalIssueRef
import app.komnibus.core.model.PullReleaseItem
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
    fun `strips cryptic reading order acronyms from titles and folder labels`() {
        assertEquals(
            "Core Reading Order — Part 01",
            CblReadingListParser.cleanDisplayTitle("[Marvel] CMRO Core Reading Order-Part 01.cbl"),
        )
        assertEquals(
            "Aquaman (No Events)",
            CblReadingListParser.cleanDisplayTitle("[DC Comics] Aquaman no events (WEB-CBRO).cbl"),
        )
        assertEquals(
            "X-Men Era One The Silver Age (1963–1974)",
            CblReadingListParser.cleanDisplayTitle("[1963-1974] X-Men Era One The Silver Age (UXRO).cbl"),
        )
        assertEquals(
            "Absolute Universe (2024–2026)",
            CblReadingListParser.cleanDisplayTitle("[DC Comics] [2024-2026] Absolute Universe (CBH).cbl"),
        )
        assertEquals(
            "Blood Hunt (2024)",
            CblReadingListParser.cleanDisplayTitle("[Marvel] [2024] Blood Hunt (CBT).cbl"),
        )
        assertEquals(
            "Part 1.1 Birth of a Superhero (1939–1956)",
            CblReadingListParser.cleanDisplayTitle("[Marvel] 1939-1956 Part 1.1 Birth of a Superhero (MG).cbl"),
        )
        assertEquals(
            "Teenage Mutant Ninja Turtles (2011–Present)",
            CblReadingListParser.cleanDisplayTitle("[IDW] [2011-Present] Teenage Mutant Ninja Turtles (HTLC).cbl"),
        )
        assertEquals(
            "Invincible Universe",
            CblReadingListParser.cleanDisplayTitle("[Image] Invincible Universe (WEB-KCV).cbl"),
        )
        assertEquals(
            "Buffy The Vampire Slayer - Hellmouth (2019–2020)",
            CblReadingListParser.cleanDisplayTitle("[LOCG] [2019-2020] Buffy The Vampire Slayer - Hellmouth.cbl"),
        )
        assertEquals(
            "Complete Universe Order",
            CblReadingListParser.cleanFolderLabel("CMRO"),
        )
        assertEquals(
            "Chronological Orders",
            CblReadingListParser.cleanFolderLabel("CBRO"),
        )
        assertEquals(
            "With Tie-In Events",
            CblReadingListParser.cleanFolderLabel("CBRO - With Events"),
        )
        assertEquals(
            "2015-2018 All-New, All-Different Marvel",
            CblReadingListParser.cleanFolderLabel("2015-2018 ANAD Marvel"),
        )

        val cmroEntry = BuiltInGuidesDirectory.toDirectoryEntry(
            "Marvel/Master Reading Order/CMRO/Core/[Marvel] CMRO Core Reading Order-Part 01.cbl",
        )
        assertEquals("Complete Universe Order", cmroEntry?.subgroup)
        assertFalse(cmroEntry?.title.orEmpty().contains("CMRO", ignoreCase = true))
        assertFalse(cmroEntry?.category.orEmpty().contains("CMRO", ignoreCase = true))
    }

    @Test
    fun `curated offline reading orders cover expanded events and characters cleanly`() {
        val packs = BuiltInGuidesDirectory.CURATED_PACKS
        assertTrue("Expected at least 30 curated packs, got ${packs.size}", packs.size >= 30)
        assertEquals(packs.size, packs.map { it.first.id }.toSet().size)
        val bannedAcronyms = Regex("\\b(CMRO|CBRO|UXRO|DCRO|SWRO|COGU|LOCG|CBH|CBT|HTLC|NCBD)\\b", RegexOption.IGNORE_CASE)
        for ((entry, pack) in packs) {
            assertTrue("Pack ${entry.id} must have issues", pack.items.isNotEmpty())
            assertFalse("Entry title has cryptic acronym: ${entry.title}", bannedAcronyms.containsMatchIn(entry.title))
            assertFalse("Subgroup has cryptic acronym: ${entry.subgroup}", bannedAcronyms.containsMatchIn(entry.subgroup))
        }
    }

    @Test
    fun `curated movie prep and movie-based reading guides include Doomsday Time Runs Out and clean badges`() {
        val packs = BuiltInGuidesDirectory.CURATED_PACKS
        val movieEntries = packs.filter { it.first.isMovieGuide }
        assertTrue("Expected at least 10 curated movie guides, got ${movieEntries.size}", movieEntries.size >= 10)
        assertTrue("VIBE_FILTERS must include Movies & TV", "Movies & TV" in BuiltInGuidesDirectory.VIBE_FILTERS)
        for ((entry, pack) in movieEntries) {
            assertFalse("Movie guide ${entry.id} needs a release badge", entry.movieReleaseBadge.isNullOrBlank())
            assertEquals("Movie guide ${entry.id} should use Movie Prep section", "Movie Prep", entry.section)
            assertEquals("Movie guide ${entry.id} should use Movies & TV vibe", "Movies & TV", entry.vibeTag)
            assertTrue("Movie guide ${entry.id} must have issues", pack.items.size >= 8)
        }

        val doomsdayPair = packs.firstOrNull { it.first.id == "curated-movie-avengers-doomsday" }
        assertTrue("Expected Doomsday guide to exist", doomsdayPair != null)
        val doomsdayItems = doomsdayPair!!.second.items
        val seriesTitles = doomsdayItems.map { it.canonical.seriesTitle }
        assertTrue("Doomsday guide should include Books of Doom", "Books of Doom" in seriesTitles)
        assertTrue("Doomsday guide should include New Avengers", "New Avengers" in seriesTitles)
        assertTrue("Doomsday guide should include Avengers #35 (Time Runs Out start)", doomsdayItems.any { it.canonical.seriesTitle == "Avengers" && it.canonical.issueNumber == "35" })
        assertTrue("Doomsday guide should include Avengers #44 (Time Runs Out finale)", doomsdayItems.any { it.canonical.seriesTitle == "Avengers" && it.canonical.issueNumber == "44" })
        assertTrue("Doomsday guide should culminate in Secret Wars #1", doomsdayItems.last().canonical.seriesTitle == "Secret Wars" && doomsdayItems.last().canonical.issueNumber == "1")
        // Verify strictly increasing order numbers
        assertEquals((1..doomsdayItems.size).toList(), doomsdayItems.map { it.order })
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

    @Test
    fun `parses FreshComics NCBD html deduplicating variants and skipping reprints`() {
        val html = """
            <div class="col-12 bg-white rounded-2 shadow text-dark px-4 py-4 mb-4">
              <h2>DC Comics</h2>
              <div class="card bg-light">
                <a href="/issue/LUNAR-1/absolute-catwoman-6-bengal"><img src="https://freshcomics.s3.amazonaws.com/cache/cw6a.jpg" alt="Absolute Catwoman #6 (Bengal Cover)" /></a>
                <div class="card-body"><p><a href="/issue/LUNAR-1/absolute-catwoman-6-bengal"><small>Absolute Catwoman #6 (Bengal Cover)</small></a></p></div>
              </div>
              <div class="card bg-light">
                <a href="/issue/LUNAR-2/absolute-catwoman-6-1-25"><img src="https://freshcomics.s3.amazonaws.com/cache/cw6b.jpg" alt="Absolute Catwoman #6 (1:25 Variant Cover)" /></a>
                <div class="card-body"><p><a href="/issue/LUNAR-2/absolute-catwoman-6-1-25"><small>Absolute Catwoman #6 (1:25 Variant Cover)</small></a></p></div>
              </div>
              <div class="card bg-light">
                <a href="/issue/LUNAR-3/batman-1-2nd-print"><img src="https://freshcomics.s3.amazonaws.com/cache/bat1.jpg" alt="Batman #1 (2nd Printing)" /></a>
                <div class="card-body"><p><a href="/issue/LUNAR-3/batman-1-2nd-print"><small>Batman #1 (2nd Printing)</small></a></p><p>Reprint</p></div>
              </div>
            </div>
            <div class="col-12 bg-white rounded-2 shadow text-dark px-4 py-4 mb-4">
              <h2>Marvel Comics</h2>
              <div class="card bg-light">
                <a href="/issue/PRH-1/daredevil-10"><img src="https://freshcomics.s3.amazonaws.com/cache/dd10.jpg" alt="Daredevil #10" /></a>
                <div class="card-body"><p><a href="/issue/PRH-1/daredevil-10"><small>Daredevil #10</small></a></p></div>
              </div>
              <div class="card bg-light">
                <a href="/issue/PRH-2/daredevil-10-variant"><img src="https://freshcomics.s3.amazonaws.com/cache/dd10v.jpg" alt="Daredevil #10 (Todd Nauck Iconic Cover)" /></a>
                <div class="card-body"><p><a href="/issue/PRH-2/daredevil-10-variant"><small>Daredevil #10 (Todd Nauck Iconic Cover)</small></a></p></div>
              </div>
            </div>
        """.trimIndent()

        val releases = BuiltInCalendarFetcher.parseFreshComicsHtml(html, releaseDateIso = "2026-12-23")
        assertEquals(2, releases.size)
        val titles = releases.map { it.title }.toSet()
        assertEquals(setOf("Absolute Catwoman #6", "Daredevil #10"), titles)
        assertTrue(releases.all { it.id.startsWith("fc-2026-12-23-") })
        val dd = releases.first { it.title == "Daredevil #10" }
        assertEquals("Marvel Comics", dd.publisher)
        assertEquals("Daredevil", dd.seriesTitle)
        assertEquals("10", dd.issueNumber)
        assertEquals("https://freshcomics.s3.amazonaws.com/cache/dd10.jpg", dd.coverUrl)
    }

    @Test
    fun `HomePullHighlightsSelector prioritizes mainstream Western comics over manga reprints and obscure press`() {
        val today = LocalDate.of(2026, 12, 23)
        fun item(id: String, title: String, series: String, issue: String, pub: String, date: String, ruleId: String? = null) =
            PullReleaseItem(
                id = id,
                canonical = CanonicalIssueRef(seriesTitle = series, issueNumber = issue, publisher = pub),
                title = title,
                coverUrl = "https://example.com/$id.jpg",
                releaseDateIso = date,
                matchedRuleId = ruleId,
            )

        val list = listOf(
            item("anilist-1", "Random Manga", "Random Manga", "12", "Manga (JP)", "2026-12-23"),
            item("anilist-2", "Pulled Manga", "Pulled Manga", "5", "Manga (JP)", "2026-12-23", ruleId = "rule-manga"),
            item("fc-rep", "Batman #1 Facsimile Edition", "Batman", "1", "DC Comics", "2026-12-23"),
            item("fc-tpb", "Daredevil Vol. 1: Tomorrow's Devil", "Daredevil", "1", "Marvel Comics", "2026-12-23"),
            item("fc-art", "Avengers: Doomsday - The Art of the Movie", "Avengers", "1", "Marvel Comics", "2026-12-23"),
            item("fc-obs", "Tiny Indie Zine #1", "Tiny Indie Zine", "1", "Small Press", "2026-12-23"),
            item("fc-dc1", "Absolute Wonder Woman #27", "Absolute Wonder Woman", "27", "DC Comics", "2026-12-23"),
            item("fc-dc2", "Absolute Catwoman #6", "Absolute Catwoman", "6", "DC Comics", "2026-12-23"),
            item("fc-mv1", "Daredevil #10", "Daredevil", "10", "Marvel Comics", "2026-12-23"),
            item("fc-mv2", "Fantastic Four: Incursions #1", "Fantastic Four: Incursions", "1", "Marvel Comics", "2026-12-23"),
            item("fc-idw", "Teenage Mutant Ninja Turtles: Shredder #15", "Teenage Mutant Ninja Turtles: Shredder", "15", "IDW Publishing", "2026-12-23"),
            item("fc-img", "Spawn #370", "Spawn", "370", "Image Comics", "2026-12-23"),
        )

        val picked = HomePullHighlightsSelector.select(list, today = today, limit = 12)
        // Explicitly pulled manga MUST appear first
        assertEquals("anilist-2", picked.first().id)
        // Unpulled AniList manga, reprints/facsimiles, TPBs, and art books must be excluded
        assertFalse(picked.any { it.id == "anilist-1" })
        assertFalse(picked.any { it.id == "fc-rep" })
        assertFalse(picked.any { it.id == "fc-tpb" })
        assertFalse(picked.any { it.id == "fc-art" })
        // Since >= 6 mainstream publisher comics exist this week, obscure small press is excluded
        assertFalse(picked.any { it.id == "fc-obs" })
        assertEquals(7, picked.size)
        // Big Two issues should rank above Image/IDW
        assertTrue(picked.subList(1, 5).all { it.canonical.publisher in setOf("DC Comics", "Marvel Comics") })
    }
}
