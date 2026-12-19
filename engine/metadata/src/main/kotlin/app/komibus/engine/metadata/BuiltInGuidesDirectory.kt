package app.komibus.engine.metadata

import android.content.Context
import app.komibus.core.model.CanonicalIssueRef
import app.komibus.core.model.GuideItemTier
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.URLEncoder
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class GuideDirectoryEntry(
    val id: String,
    val title: String,
    val publisher: String,
    val category: String,
    val section: String = "Reading Orders",
    val subgroup: String = "",
    val path: String,
    val downloadUrl: String,
    val isCuratedOffline: Boolean = false,
    val isCharacterHistory: Boolean = false,
    val issueCountHint: Int? = null,
    val subtitle: String? = null,
)

@Serializable
private data class CachedGuideDirectory(
    val fetchedAtEpochMs: Long,
    val entries: List<GuideDirectoryEntry>,
)

@Serializable
private data class GitHubTreeResponseDto(
    val tree: List<GitHubTreeNodeDto> = emptyList(),
)

@Serializable
private data class GitHubTreeNodeDto(
    val path: String = "",
    val type: String = "",
)

/**
 * Built-in structured catalog of 1,700+ community comic reading orders powered by
 * `DieselTech/CBL-ReadingLists` on GitHub, organized hierarchically by
 * Publisher -> Section (Character Histories, Events, Master Reading Order, Teams, Creator Runs) -> Character/Subgroup,
 * plus 12 curated offline Complete Character Histories & Major Events.
 */
@Singleton
class BuiltInGuidesDirectory @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val syncEngine: CommunityRepoSyncEngine,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val cacheFile: File by lazy { File(context.cacheDir, "cbl_directory_cache_v2.json") }

    fun getCuratedOfflineEntries(): List<GuideDirectoryEntry> =
        CURATED_PACKS.map { (entry, _) -> entry }

    suspend fun loadDirectory(forceRefresh: Boolean = false): Result<List<GuideDirectoryEntry>> =
        withContext(Dispatchers.IO) {
            val curated = getCuratedOfflineEntries()

            if (!forceRefresh) {
                readValidCache()?.let { cached ->
                    return@withContext Result.success(mergeCuratedAndRemote(curated, cached))
                }
            }

            runCatching {
                val req = Request.Builder()
                    .url(GITHUB_TREE_URL)
                    .header("User-Agent", "Komibus")
                    .header("Accept", "application/vnd.github+json")
                    .build()

                val body = okHttpClient.newCall(req).execute().use { resp ->
                    check(resp.isSuccessful) { "GitHub catalog returned HTTP ${resp.code}" }
                    resp.body?.string().orEmpty()
                }
                val remoteEntries = parseGitHubTreeJson(body)
                if (remoteEntries.isNotEmpty()) {
                    writeCache(remoteEntries)
                }
                mergeCuratedAndRemote(curated, remoteEntries)
            }.recoverCatching { err ->
                val stale = readCacheIgnoringTtl()
                if (!stale.isNullOrEmpty()) {
                    mergeCuratedAndRemote(curated, stale)
                } else {
                    throw err
                }
            }
        }

    suspend fun importEntry(entry: GuideDirectoryEntry): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (entry.isCuratedOffline) {
                val pack = CURATED_PACKS.firstOrNull { it.first.id == entry.id }?.second
                    ?: error("Curated guide '${entry.title}' not found.")
                syncEngine.importGuidePack(pack, repoId = "builtin-curated")
                return@runCatching pack.id
            }

            val req = Request.Builder()
                .url(entry.downloadUrl)
                .header("User-Agent", "Komibus")
                .build()

            val rawXml = okHttpClient.newCall(req).execute().use { resp ->
                check(resp.isSuccessful) { "Failed to download reading list (HTTP ${resp.code})" }
                resp.body?.string().orEmpty()
            }
            val pack = CblReadingListParser.parse(
                rawXml = rawXml,
                fallbackTitle = entry.title,
                publisherHint = entry.publisher,
                categoryHint = entry.category,
                stableIdSeed = entry.path,
            )
            syncEngine.importGuidePack(pack, repoId = "builtin-cbl")
            pack.id
        }
    }

    suspend fun importRawCbl(
        rawXml: String,
        fallbackTitle: String,
        publisherHint: String? = null,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val pack = CblReadingListParser.parse(
                rawXml = rawXml,
                fallbackTitle = fallbackTitle,
                publisherHint = publisherHint,
            )
            syncEngine.importGuidePack(pack, repoId = "manual-cbl")
            pack.id
        }
    }

    private fun mergeCuratedAndRemote(
        curated: List<GuideDirectoryEntry>,
        remote: List<GuideDirectoryEntry>,
    ): List<GuideDirectoryEntry> = curated + remote

    private fun readValidCache(): List<GuideDirectoryEntry>? {
        val cached = readCacheObject() ?: return null
        val ageMs = System.currentTimeMillis() - cached.fetchedAtEpochMs
        return if (ageMs in 0..CACHE_TTL_MS && cached.entries.isNotEmpty()) cached.entries else null
    }

    private fun readCacheIgnoringTtl(): List<GuideDirectoryEntry>? =
        readCacheObject()?.entries?.takeIf { it.isNotEmpty() }

    private fun readCacheObject(): CachedGuideDirectory? = runCatching {
        if (!cacheFile.exists()) return null
        json.decodeFromString<CachedGuideDirectory>(cacheFile.readText())
    }.getOrNull()

    private fun writeCache(entries: List<GuideDirectoryEntry>) {
        runCatching {
            val payload = CachedGuideDirectory(
                fetchedAtEpochMs = System.currentTimeMillis(),
                entries = entries,
            )
            cacheFile.writeText(json.encodeToString(payload))
        }
    }

    companion object {
        private const val GITHUB_TREE_URL =
            "https://api.github.com/repos/DieselTech/CBL-ReadingLists/git/trees/main?recursive=1"
        private const val RAW_BASE_URL =
            "https://raw.githubusercontent.com/DieselTech/CBL-ReadingLists/main/"
        private const val CACHE_TTL_MS = 24L * 60L * 60L * 1000L
        private val BRACKET_PREFIX_REGEX = Regex("^\\[([^\\]]+)]\\s*")

        internal fun parseGitHubTreeJson(rawJson: String): List<GuideDirectoryEntry> {
            val parser = Json { ignoreUnknownKeys = true }
            val response = parser.decodeFromString<GitHubTreeResponseDto>(rawJson)
            return response.tree
                .asSequence()
                .filter { it.type == "blob" && it.path.endsWith(".cbl", ignoreCase = true) }
                .mapNotNull { node -> toDirectoryEntry(node.path) }
                .sortedWith(
                    compareBy<GuideDirectoryEntry> { publisherPriority(it.publisher) }
                        .thenBy { sectionPriority(it.section) }
                        .thenBy { it.subgroup.lowercase() }
                        .thenBy { it.title.lowercase() },
                )
                .toList()
        }

        internal fun toDirectoryEntry(path: String): GuideDirectoryEntry? {
            val segments = path.split('/').filter { it.isNotBlank() }
            if (segments.isEmpty()) return null
            val fileName = segments.last()
            val displayTitle = CblReadingListParser.cleanDisplayTitle(fileName)
            if (displayTitle.isBlank()) return null

            // Promote Star Wars out of "Other" so it appears cleanly as its own publisher/universe
            val isStarWars = segments.size >= 2 && segments[0].equals("Other", ignoreCase = true) &&
                segments[1].equals("Star Wars", ignoreCase = true)

            val rawPublisher = if (isStarWars) "Star Wars" else if (segments.size >= 2) segments.first() else "Indie"
            val publisher = normalizePublisher(rawPublisher)

            val rawSection = when {
                isStarWars -> if (segments.size >= 4) segments[2] else "Complete Series"
                segments.size >= 3 -> segments[1]
                else -> "Reading Orders"
            }
            val section = normalizeSection(rawSection)

            val rawSubgroup = when {
                isStarWars -> if (segments.size >= 4) segments[2] else "Star Wars"
                segments.size >= 4 -> segments[2]
                else -> ""
            }
            val subgroup = resolveSubgroup(rawSubgroup, displayTitle, section)

            val category = when {
                segments.size >= 3 -> segments.subList(1, segments.size - 1).joinToString(" › ")
                else -> section
            }

            val encodedPath = segments.joinToString("/") { segment ->
                URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
            }

            return GuideDirectoryEntry(
                id = "cbl-${sha1Short(path)}",
                title = displayTitle,
                publisher = publisher,
                category = category,
                section = section,
                subgroup = subgroup,
                path = path,
                downloadUrl = "$RAW_BASE_URL$encodedPath",
                isCuratedOffline = false,
                isCharacterHistory = section == "Character Histories",
                subtitle = "$publisher • $category",
            )
        }

        private fun normalizeSection(raw: String): String = when {
            raw.equals("Characters", ignoreCase = true) -> "Character Histories"
            raw.equals("Events", ignoreCase = true) -> "Major Events"
            raw.contains("Master Reading Order", ignoreCase = true) -> "Master Reading Order"
            raw.equals("Teams", ignoreCase = true) -> "Teams"
            raw.contains("Creator", ignoreCase = true) -> "Creator Runs"
            raw.equals("unsorted", ignoreCase = true) -> "Reading Orders"
            else -> raw
        }

        private fun resolveSubgroup(rawSubgroup: String, title: String, section: String): String {
            val cleanedFolder = rawSubgroup.trim()
            if (cleanedFolder.isNotEmpty() && !cleanedFolder.equals("unsorted", ignoreCase = true)) {
                return cleanedFolder
            }
            // Extract "[Spider-Man]" / "[Wonder Woman]" / "[Nightwing]" from unsorted character filenames
            val bracket = BRACKET_PREFIX_REGEX.find(title)?.groupValues?.getOrNull(1)?.trim()
            if (!bracket.isNullOrBlank() &&
                !bracket.equals("Marvel", ignoreCase = true) &&
                !bracket.equals("DC", ignoreCase = true) &&
                !bracket.matches(Regex("\\d{4}.*"))
            ) {
                return bracket
            }
            return if (section == "Character Histories") "More Characters" else ""
        }

        private fun normalizePublisher(raw: String): String = when {
            raw.equals("DC", ignoreCase = true) || raw.equals("DC Comics", ignoreCase = true) -> "DC"
            raw.equals("Marvel", ignoreCase = true) || raw.equals("Marvel Comics", ignoreCase = true) -> "Marvel"
            raw.equals("Image", ignoreCase = true) || raw.equals("Image Comics", ignoreCase = true) -> "Image"
            raw.equals("Star Wars", ignoreCase = true) -> "Star Wars"
            raw.contains("Dark Horse", ignoreCase = true) -> "Dark Horse"
            raw.contains("Boom", ignoreCase = true) -> "Boom! Studios"
            raw.equals("IDW", ignoreCase = true) || raw.contains("IDW", ignoreCase = true) -> "IDW"
            raw.contains("Archie", ignoreCase = true) -> "Archie"
            raw.contains("Valiant", ignoreCase = true) -> "Valiant"
            raw.contains("Dynamite", ignoreCase = true) -> "Dynamite"
            raw.contains("Vertigo", ignoreCase = true) -> "Vertigo"
            raw.contains("Master", ignoreCase = true) || raw.contains("Other", ignoreCase = true) -> "Indie & Crossovers"
            else -> raw
        }

        private fun publisherPriority(publisher: String): Int = when (publisher) {
            "Marvel" -> 0
            "DC" -> 1
            "Image" -> 2
            "Star Wars" -> 3
            "Dark Horse" -> 4
            "IDW" -> 5
            "Boom! Studios" -> 6
            "Valiant" -> 7
            else -> 8
        }

        private fun sectionPriority(section: String): Int = when (section) {
            "Character Histories" -> 0
            "Major Events" -> 1
            "Teams" -> 2
            "Master Reading Order" -> 3
            "Creator Runs" -> 4
            else -> 5
        }

        private fun sha1Short(input: String): String =
            MessageDigest.getInstance("SHA-1")
                .digest(input.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
                .take(16)

        private fun curatedItem(
            order: Int,
            series: String,
            issue: String,
            publisher: String,
            year: Int,
            tier: GuideItemTier = GuideItemTier.CORE,
            note: String? = null,
        ) = ReadingGuideItemDto(
            order = order,
            tier = tier,
            canonical = CanonicalIssueRef(
                seriesTitle = series,
                publisher = publisher,
                startYear = year,
                issueNumber = issue,
            ),
            note = note,
        )

        private fun buildCuratedPack(
            id: String,
            title: String,
            subtitle: String,
            publisher: String,
            section: String,
            subgroup: String,
            isCharacterHistory: Boolean,
            tags: List<String>,
            items: List<ReadingGuideItemDto>,
        ): Pair<GuideDirectoryEntry, ReadingGuidePackDto> {
            val pack = ReadingGuidePackDto(
                id = id,
                title = title,
                subtitle = subtitle,
                tags = tags,
                items = items,
            )
            val entry = GuideDirectoryEntry(
                id = pack.id,
                title = pack.title,
                publisher = publisher,
                category = "$section › $subgroup",
                section = section,
                subgroup = subgroup,
                path = pack.id,
                downloadUrl = "",
                isCuratedOffline = true,
                isCharacterHistory = isCharacterHistory,
                issueCountHint = items.size,
                subtitle = subtitle,
            )
            return entry to pack
        }

        internal val CURATED_PACKS: List<Pair<GuideDirectoryEntry, ReadingGuidePackDto>> = listOf(
            // =========================================================================
            // COMPLETE CHARACTER HISTORIES (Multi-Era Chronologies)
            // =========================================================================
            buildCuratedPack(
                id = "curated-history-spiderman",
                title = "Spider-Man: Complete Essential History (1962–2024)",
                subtitle = "From Amazing Fantasy #15 through Master Planner, Gwen Stacy, Kraven's Last Hunt, JMS, Superior & Ultimate 2024",
                publisher = "Marvel",
                section = "Character Histories",
                subgroup = "Spider-Man",
                isCharacterHistory = true,
                tags = listOf("Marvel", "Spider-Man", "Character History", "Essential"),
                items = listOf(
                    curatedItem(1, "Amazing Fantasy", "15", "Marvel", 1962, note = "Origin of Spider-Man — With Great Power."),
                    curatedItem(2, "The Amazing Spider-Man", "1", "Marvel", 1963, note = "Meets the Fantastic Four & Chameleon."),
                    curatedItem(3, "The Amazing Spider-Man", "31", "Marvel", 1965, note = "If This Be My Destiny — Master Planner Saga Part 1."),
                    curatedItem(4, "The Amazing Spider-Man", "33", "Marvel", 1965, note = "Iconic lifting of the rubble climax."),
                    curatedItem(5, "The Amazing Spider-Man", "50", "Marvel", 1967, note = "Spider-Man No More! Debut of Kingpin."),
                    curatedItem(6, "The Amazing Spider-Man", "121", "Marvel", 1973, note = "The Night Gwen Stacy Died."),
                    curatedItem(7, "The Amazing Spider-Man", "122", "Marvel", 1973, note = "The Goblin's Last Stand."),
                    curatedItem(8, "The Amazing Spider-Man", "252", "Marvel", 1984, note = "Return from Secret Wars in the Black Symbiote Suit."),
                    curatedItem(9, "Web of Spider-Man", "31", "Marvel", 1987, note = "Kraven's Last Hunt — Part 1."),
                    curatedItem(10, "The Amazing Spider-Man", "293", "Marvel", 1987, note = "Kraven's Last Hunt — Part 2."),
                    curatedItem(11, "The Amazing Spider-Man", "300", "Marvel", 1988, note = "First full appearance of Venom (Eddie Brock)."),
                    curatedItem(12, "Ultimate Spider-Man", "1", "Marvel", 2000, note = "Bendis & Bagley modern origin retelling."),
                    curatedItem(13, "The Amazing Spider-Man", "30", "Marvel", 1999, note = "JMS & Romita Jr. run begins — Morlun & Spider-Totems."),
                    curatedItem(14, "The Amazing Spider-Man", "539", "Marvel", 2007, note = "Back in Black — Post-Civil War fallout."),
                    curatedItem(15, "Superior Spider-Man", "1", "Marvel", 2013, note = "Otto Octavius takes over as Spider-Man."),
                    curatedItem(16, "Ultimate Spider-Man", "1", "Marvel", 2024, note = "Jonathan Hickman & Marco Checchetto's married Peter Parker era."),
                ),
            ),
            buildCuratedPack(
                id = "curated-history-batman",
                title = "Batman: Complete Career History (Year One → Absolute)",
                subtitle = "The Dark Knight's full evolution from Year One, Long Halloween, Killing Joke, Knightfall, Hush & Court of Owls to Absolute Batman",
                publisher = "DC",
                section = "Character Histories",
                subgroup = "Batman",
                isCharacterHistory = true,
                tags = listOf("DC", "Batman", "Character History", "Essential"),
                items = listOf(
                    curatedItem(1, "Batman", "404", "DC", 1987, note = "Batman: Year One — Frank Miller & David Mazzucchelli."),
                    curatedItem(2, "Batman", "407", "DC", 1987, note = "Year One finale — Gordon & Batman's alliance."),
                    curatedItem(3, "Batman: The Man Who Laughs", "1", "DC", 2005, note = "First modern clash with the Joker."),
                    curatedItem(4, "Batman: The Long Halloween", "1", "DC", 1996, note = "Year-long Holiday Killer mystery & Two-Face's origin."),
                    curatedItem(5, "Batman: Dark Victory", "1", "DC", 1999, note = "Introduction of Dick Grayson as Robin."),
                    curatedItem(6, "Batman: The Killing Joke", "1", "DC", 1988, note = "Alan Moore & Brian Bolland's defining Joker story."),
                    curatedItem(7, "Batman", "426", "DC", 1988, note = "A Death in the Family — Jason Todd."),
                    curatedItem(8, "Batman", "497", "DC", 1993, note = "Knightfall — Bane breaks the Bat."),
                    curatedItem(9, "Batman: No Man's Land", "1", "DC", 1999, note = "Gotham cut off from the US after the Cataclysm."),
                    curatedItem(10, "Batman", "608", "DC", 2002, note = "Hush — Jeph Loeb & Jim Lee mystery."),
                    curatedItem(11, "Batman", "635", "DC", 2005, note = "Under the Red Hood — Jason Todd returns."),
                    curatedItem(12, "Batman", "655", "DC", 2006, note = "Grant Morrison's run begins — Damian Wayne debuts."),
                    curatedItem(13, "Batman", "1", "DC", 2011, note = "Scott Snyder & Greg Capullo — The Court of Owls."),
                    curatedItem(14, "Batman", "13", "DC", 2012, note = "Death of the Family."),
                    curatedItem(15, "Absolute Batman", "1", "DC", 2024, note = "Absolute Universe reinvention — working-class Bruce Wayne."),
                ),
            ),
            buildCuratedPack(
                id = "curated-history-xmen",
                title = "X-Men: Complete Era-by-Era History (1975–Krakoa)",
                subtitle = "Giant-Size X-Men, Dark Phoenix, Days of Future Past, Age of Apocalypse, Morrison, Whedon, Messiah Complex & Krakoa",
                publisher = "Marvel",
                section = "Character Histories",
                subgroup = "X-Men",
                isCharacterHistory = true,
                tags = listOf("Marvel", "X-Men", "Character History", "Essential"),
                items = listOf(
                    curatedItem(1, "Giant-Size X-Men", "1", "Marvel", 1975, note = "Storm, Wolverine, Nightcrawler & Colossus join the team."),
                    curatedItem(2, "Uncanny X-Men", "129", "Marvel", 1980, note = "Dark Phoenix Saga begins — Kitty Pryde & Emma Frost debut."),
                    curatedItem(3, "Uncanny X-Men", "137", "Marvel", 1980, note = "Fate of the Phoenix climax on the Blue Area of the Moon."),
                    curatedItem(4, "Uncanny X-Men", "141", "Marvel", 1981, note = "Days of Future Past — Part 1."),
                    curatedItem(5, "X-Men: God Loves, Man Kills", "1", "Marvel", 1982, note = "Chris Claremont's landmark graphic novel."),
                    curatedItem(6, "X-Men", "1", "Marvel", 1991, note = "Jim Lee's record-breaking 90s relaunch."),
                    curatedItem(7, "X-Men: Alpha", "1", "Marvel", 1995, note = "Age of Apocalypse alternate-timeline epic."),
                    curatedItem(8, "New X-Men", "114", "Marvel", 2001, note = "Grant Morrison's E Is for Extinction — Genosha."),
                    curatedItem(9, "Astonishing X-Men", "1", "Marvel", 2004, note = "Joss Whedon & John Cassaday — Gifted."),
                    curatedItem(10, "House of M", "1", "Marvel", 2005, note = "Scarlet Witch reshapes reality — No More Mutants."),
                    curatedItem(11, "X-Men: Messiah Complex", "1", "Marvel", 2007, note = "First mutant born after M-Day."),
                    curatedItem(12, "House of X", "1", "Marvel", 2019, note = "Jonathan Hickman launches the Krakoan Age."),
                    curatedItem(13, "Powers of X", "1", "Marvel", 2019, note = "Four timelines of mutantkind's destiny."),
                ),
            ),
            buildCuratedPack(
                id = "curated-history-daredevil",
                title = "Daredevil: Complete Character Saga (Miller → Zdarsky)",
                subtitle = "Comics' most consistently acclaimed run: Frank Miller, Bendis, Brubaker, Waid & Chip Zdarsky",
                publisher = "Marvel",
                section = "Character Histories",
                subgroup = "Daredevil",
                isCharacterHistory = true,
                tags = listOf("Marvel", "Daredevil", "Character History", "Essential"),
                items = listOf(
                    curatedItem(1, "Daredevil: The Man Without Fear", "1", "Marvel", 1993, note = "Frank Miller & John Romita Jr.'s definitive origin."),
                    curatedItem(2, "Daredevil", "168", "Marvel", 1981, note = "Frank Miller takes over writing — Elektra debuts."),
                    curatedItem(3, "Daredevil", "181", "Marvel", 1982, note = "Bullseye vs Elektra."),
                    curatedItem(4, "Daredevil", "227", "Marvel", 1986, note = "Born Again — Kingpin destroys Matt Murdock's life."),
                    curatedItem(5, "Daredevil", "1", "Marvel", 1998, note = "Guardian Devil — Kevin Smith & Joe Quesada relaunch."),
                    curatedItem(6, "Daredevil", "26", "Marvel", 2001, note = "Brian Michael Bendis & Alex Maleev — Out & identity leak."),
                    curatedItem(7, "Daredevil", "82", "Marvel", 2006, note = "Ed Brubaker & Michael Lark — The Devil in Cell-Block D."),
                    curatedItem(8, "Daredevil", "1", "Marvel", 2011, note = "Mark Waid & Paolo Rivera's swashbuckling Eisner-winning run."),
                    curatedItem(9, "Daredevil", "1", "Marvel", 2019, note = "Chip Zdarsky & Marco Checchetto — Know Fear."),
                    curatedItem(10, "Devil's Reign", "1", "Marvel", 2021, note = "Mayor Wilson Fisk outlaws superheroes in NYC."),
                ),
            ),
            buildCuratedPack(
                id = "curated-history-superman",
                title = "Superman: Complete Essential History",
                subtitle = "Birthright, For All Seasons, Death of Superman, Kingdom Come, Red Son, All-Star Superman, Warworld & Absolute",
                publisher = "DC",
                section = "Character Histories",
                subgroup = "Superman",
                isCharacterHistory = true,
                tags = listOf("DC", "Superman", "Character History", "Essential"),
                items = listOf(
                    curatedItem(1, "Superman: Birthright", "1", "DC", 2003, note = "Mark Waid's definitive modern origin."),
                    curatedItem(2, "Superman for All Seasons", "1", "DC", 1998, note = "Jeph Loeb & Tim Sale's Smallville to Metropolis year."),
                    curatedItem(3, "Superman", "75", "DC", 1992, note = "The Death of Superman vs Doomsday."),
                    curatedItem(4, "Kingdom Come", "1", "DC", 1996, note = "Mark Waid & Alex Ross's legendary Elseworlds epic."),
                    curatedItem(5, "Superman: Red Son", "1", "DC", 2003, note = "What if Kal-El's rocket landed in the Soviet Union?"),
                    curatedItem(6, "All-Star Superman", "1", "DC", 2005, note = "Grant Morrison & Frank Quitely's timeless masterpiece."),
                    curatedItem(7, "Action Comics", "775", "DC", 2001, note = "What's So Funny About Truth, Justice & the American Way?"),
                    curatedItem(8, "Superman", "1", "DC", 2016, note = "Peter Tomasi & Patrick Gleason — Rebirth family era."),
                    curatedItem(9, "Action Comics", "1030", "DC", 2021, note = "Phillip Kennedy Johnson's Warworld Saga begins."),
                    curatedItem(10, "Absolute Superman", "1", "DC", 2024, note = "Jason Aaron's Absolute Universe reinvention."),
                ),
            ),
            buildCuratedPack(
                id = "curated-history-avengers",
                title = "Avengers: Complete Modern Saga (Disassembled → Secret Wars)",
                subtitle = "The grand 11-year Marvel narrative connecting Bendis's New Avengers and Hickman's Multiversal Avengers into Secret Wars",
                publisher = "Marvel",
                section = "Teams",
                subgroup = "Avengers",
                isCharacterHistory = true,
                tags = listOf("Marvel", "Avengers", "Team History", "Essential"),
                items = listOf(
                    curatedItem(1, "Avengers", "500", "Marvel", 2004, note = "Avengers Disassembled — the worst day in Avengers history."),
                    curatedItem(2, "New Avengers", "1", "Marvel", 2005, note = "Breakout at the Raft forms the new team."),
                    curatedItem(3, "Civil War", "1", "Marvel", 2006, note = "Iron Man vs Captain America splits the Avengers."),
                    curatedItem(4, "Secret Invasion", "1", "Marvel", 2008, note = "Skrulls infiltrate Earth's Mightiest Heroes."),
                    curatedItem(5, "Siege", "1", "Marvel", 2010, note = "Norman Osborn's Dark Avengers assault Asgard."),
                    curatedItem(6, "Avengers", "1", "Marvel", 2012, note = "Jonathan Hickman's Avengers World begins."),
                    curatedItem(7, "New Avengers", "1", "Marvel", 2013, note = "The Illuminati confront the Incursions."),
                    curatedItem(8, "Infinity", "1", "Marvel", 2013, note = "Thanos & the Black Order invade Earth."),
                    curatedItem(9, "Avengers", "35", "Marvel", 2014, note = "Time Runs Out — 8 months later."),
                    curatedItem(10, "Secret Wars", "1", "Marvel", 2015, note = "Final Incursion & Battleworld climax."),
                ),
            ),
            buildCuratedPack(
                id = "curated-history-greenlantern",
                title = "Green Lantern: Geoff Johns Complete Saga",
                subtitle = "Rebirth, Sinestro Corps War, Secret Origin, Blackest Night, Brightest Day & War of the Green Lanterns",
                publisher = "DC",
                section = "Character Histories",
                subgroup = "Green Lantern",
                isCharacterHistory = true,
                tags = listOf("DC", "Green Lantern", "Character History", "Essential"),
                items = listOf(
                    curatedItem(1, "Green Lantern: Rebirth", "1", "DC", 2004, note = "Hal Jordan returns and Parallax is revealed."),
                    curatedItem(2, "Green Lantern", "1", "DC", 2005, note = "No Fear — Hal rebuilds his life on Earth."),
                    curatedItem(3, "Green Lantern: Sinestro Corps Special", "1", "DC", 2007, note = "The Yellow Lantern Corps declares war."),
                    curatedItem(4, "Green Lantern", "21", "DC", 2007, note = "Sinestro Corps War battle across the cosmos."),
                    curatedItem(5, "Green Lantern", "29", "DC", 2008, note = "Secret Origin — Hal Jordan's definitive origin."),
                    curatedItem(6, "Green Lantern", "36", "DC", 2008, note = "Rage of the Red Lanterns & the Emotional Spectrum."),
                    curatedItem(7, "Blackest Night", "1", "DC", 2009, note = "The Black Lantern Corps rises across the DC Universe."),
                    curatedItem(8, "Blackest Night", "8", "DC", 2010, note = "The White Lantern climax."),
                    curatedItem(9, "Green Lantern", "63", "DC", 2011, note = "War of the Green Lanterns."),
                    curatedItem(10, "Green Lantern", "20", "DC", 2013, note = "Wrath of the First Lantern — Geoff Johns's epic finale."),
                ),
            ),
            buildCuratedPack(
                id = "curated-history-invincible",
                title = "Invincible: Complete Key Milestones",
                subtitle = "Mark Grayson's complete journey from high school debut to Omni-Man, Conquest, Viltrumite War & Thragg",
                publisher = "Image",
                section = "Character Histories",
                subgroup = "Invincible",
                isCharacterHistory = true,
                tags = listOf("Image", "Invincible", "Character History", "Essential"),
                items = listOf(
                    curatedItem(1, "Invincible", "1", "Image", 2003, note = "Mark Grayson finally gets his powers."),
                    curatedItem(2, "Invincible", "7", "Image", 2003, note = "The Guardians of the Globe twist."),
                    curatedItem(3, "Invincible", "11", "Image", 2004, note = "Omni-Man reveals the truth about Viltrum."),
                    curatedItem(4, "Invincible", "12", "Image", 2004, note = "Father vs Son — Think, Mark!"),
                    curatedItem(5, "Invincible", "33", "Image", 2006, note = "Angstrom Levy & Multiverse battle."),
                    curatedItem(6, "Invincible", "60", "Image", 2009, note = "The Invincible War."),
                    curatedItem(7, "Invincible", "61", "Image", 2009, note = "Conquest arrives on Earth."),
                    curatedItem(8, "Invincible", "71", "Image", 2010, note = "The Viltrumite War begins."),
                    curatedItem(9, "Invincible", "100", "Image", 2013, note = "The Death of Everyone — Dinosaurus."),
                    curatedItem(10, "Invincible", "144", "Image", 2018, note = "The End of All Things — series finale."),
                ),
            ),

            // =========================================================================
            // FEATURED MAJOR EVENTS & MODERN LAUNCHES
            // =========================================================================
            buildCuratedPack(
                id = "curated-hox-pox",
                title = "House of X / Powers of X (Complete)",
                subtitle = "Jonathan Hickman's complete 12-issue alternating X-Men relaunch",
                publisher = "Marvel",
                section = "Major Events",
                subgroup = "X-Men Events",
                isCharacterHistory = false,
                tags = listOf("Marvel", "Event", "X-Men", "Essential"),
                items = listOf(
                    curatedItem(1, "House of X", "1", "Marvel", 2019, note = "Introduces Krakoa and the new mutant status quo."),
                    curatedItem(2, "Powers of X", "1", "Marvel", 2019, note = "Jumps across Year 1, Year 10, Year 100, and Year 1000."),
                    curatedItem(3, "House of X", "2", "Marvel", 2019, note = "The Many Lives of Moira X."),
                    curatedItem(4, "Powers of X", "2", "Marvel", 2019, note = "Connects Krakoa's mission to the Year 100 timeline."),
                    curatedItem(5, "Powers of X", "3", "Marvel", 2019, note = "Nimrod and the fall of the Year 100 X-Men."),
                    curatedItem(6, "House of X", "3", "Marvel", 2019, note = "The Mother Mold strike team launches."),
                    curatedItem(7, "House of X", "4", "Marvel", 2019, note = "No More — assault on the Orchis Forge."),
                    curatedItem(8, "Powers of X", "4", "Marvel", 2019, note = "Sinister Secrets and Krakoa's origins."),
                    curatedItem(9, "House of X", "5", "Marvel", 2019, note = "The Five and Mutant Resurrection."),
                    curatedItem(10, "Powers of X", "5", "Marvel", 2019, note = "Cerebro backup protocols and the Quiet Council."),
                    curatedItem(11, "House of X", "6", "Marvel", 2019, note = "The Quiet Council passes the Laws of Krakoa."),
                    curatedItem(12, "Powers of X", "6", "Marvel", 2019, note = "Finale — the dawn of the Krakoan Age."),
                ),
            ),
            buildCuratedPack(
                id = "curated-absolute-dc",
                title = "Absolute DC Universe (Starter Order)",
                subtitle = "DC's 2024–2025 Absolute line kickoff across Batman, Wonder Woman, Superman & Flash",
                publisher = "DC",
                section = "Major Events",
                subgroup = "Absolute DC",
                isCharacterHistory = false,
                tags = listOf("DC", "Absolute", "Essential"),
                items = listOf(
                    curatedItem(1, "DC All In Special", "1", "DC", 2024, note = "Kickoff special establishing the Absolute Universe."),
                    curatedItem(2, "Absolute Batman", "1", "DC", 2024, note = "Working-class Bruce Wayne without his fortune."),
                    curatedItem(3, "Absolute Wonder Woman", "1", "DC", 2024, note = "Diana raised in Hell by Circe."),
                    curatedItem(4, "Absolute Superman", "1", "DC", 2024, note = "A wandering Kal-El arriving older on Earth."),
                    curatedItem(5, "Absolute Batman", "2", "DC", 2024),
                    curatedItem(6, "Absolute Wonder Woman", "2", "DC", 2024),
                    curatedItem(7, "Absolute Superman", "2", "DC", 2024),
                    curatedItem(8, "Absolute Flash", "1", "DC", 2025, note = "Teenage Wally West on the run."),
                    curatedItem(9, "Absolute Martian Manhunter", "1", "DC", 2025),
                    curatedItem(10, "Absolute Green Lantern", "1", "DC", 2025),
                ),
            ),
            buildCuratedPack(
                id = "curated-ultimate-2024",
                title = "New Ultimate Universe (Earth-6160)",
                subtitle = "Ultimate Invasion into Ultimate Spider-Man, Black Panther, X-Men & The Ultimates",
                publisher = "Marvel",
                section = "Major Events",
                subgroup = "Ultimate Universe",
                isCharacterHistory = false,
                tags = listOf("Marvel", "Ultimate", "Essential"),
                items = listOf(
                    curatedItem(1, "Ultimate Invasion", "1", "Marvel", 2023, note = "The Maker reshapes Earth-6160."),
                    curatedItem(2, "Ultimate Invasion", "2", "Marvel", 2023),
                    curatedItem(3, "Ultimate Invasion", "3", "Marvel", 2023),
                    curatedItem(4, "Ultimate Invasion", "4", "Marvel", 2023),
                    curatedItem(5, "Ultimate Universe", "1", "Marvel", 2023, note = "One-shot launching the new Ultimate line."),
                    curatedItem(6, "Ultimate Spider-Man", "1", "Marvel", 2024, note = "Married Peter Parker chooses his destiny."),
                    curatedItem(7, "Ultimate Black Panther", "1", "Marvel", 2024),
                    curatedItem(8, "Ultimate X-Men", "1", "Marvel", 2024),
                    curatedItem(9, "The Ultimates", "1", "Marvel", 2024, note = "Iron Lad and Doom rebuild Earth's heroes."),
                ),
            ),
            buildCuratedPack(
                id = "curated-secret-wars-2015",
                title = "Secret Wars (2015)",
                subtitle = "Jonathan Hickman & Esad Ribic's Battleworld epic",
                publisher = "Marvel",
                section = "Major Events",
                subgroup = "Marvel Events",
                isCharacterHistory = false,
                tags = listOf("Marvel", "Event", "Essential"),
                items = listOf(
                    curatedItem(1, "Secret Wars", "1", "Marvel", 2015, note = "The final incursion destroys Earth-616 and Earth-1610."),
                    curatedItem(2, "Secret Wars", "2", "Marvel", 2015, note = "Welcome to Battleworld."),
                    curatedItem(3, "Secret Wars", "3", "Marvel", 2015),
                    curatedItem(4, "Secret Wars", "4", "Marvel", 2015),
                    curatedItem(5, "Secret Wars", "5", "Marvel", 2015),
                    curatedItem(6, "Secret Wars", "6", "Marvel", 2015),
                    curatedItem(7, "Secret Wars", "7", "Marvel", 2015),
                    curatedItem(8, "Secret Wars", "8", "Marvel", 2015),
                    curatedItem(9, "Secret Wars", "9", "Marvel", 2015, note = "Everything lives."),
                ),
            ),
        )
    }
}
