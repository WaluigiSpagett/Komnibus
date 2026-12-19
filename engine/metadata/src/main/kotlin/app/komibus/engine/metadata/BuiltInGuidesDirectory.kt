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
    val whyRead: String = "",
    val eraLabel: String? = null,
    val vibeTag: String = "Essential",
    val accentColorHex: Long = 0xFFE62429L,
    val coverSearchQuery: String = "",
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
 * Built-in structured & editorial catalog of 1,700+ community comic reading orders powered by
 * `DieselTech/CBL-ReadingLists` on GitHub, plus 14 handcrafted offline Staff-Pick Runs &
 * Complete Character Histories complete with "Why You Should Read It" pitches, vibes, eras,
 * and automatic first-comic cover art resolution.
 */
@Singleton
class BuiltInGuidesDirectory @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val syncEngine: CommunityRepoSyncEngine,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val cacheFile: File by lazy { File(context.cacheDir, "cbl_directory_cache_v3.json") }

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

    suspend fun importEntry(entry: GuideDirectoryEntry, resolvedCoverUrl: String? = null): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (entry.isCuratedOffline) {
                    val basePack = CURATED_PACKS.firstOrNull { it.first.id == entry.id }?.second
                        ?: error("Curated guide '${entry.title}' not found.")
                    val pack = if (!resolvedCoverUrl.isNullOrBlank() && basePack.coverUrl.isNullOrBlank()) {
                        basePack.copy(coverUrl = resolvedCoverUrl)
                    } else {
                        basePack
                    }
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
                val parsed = CblReadingListParser.parse(
                    rawXml = rawXml,
                    fallbackTitle = entry.title,
                    publisherHint = entry.publisher,
                    categoryHint = entry.category,
                    stableIdSeed = entry.path,
                )
                val enrichedSubtitle = buildString {
                    if (entry.whyRead.isNotBlank()) {
                        append(entry.whyRead)
                    } else {
                        append(parsed.subtitle.orEmpty())
                    }
                }
                val pack = parsed.copy(
                    title = entry.title,
                    subtitle = enrichedSubtitle.ifBlank { parsed.subtitle },
                    coverUrl = resolvedCoverUrl ?: parsed.coverUrl,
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
        private val YEAR_EXTRACT_REGEX = Regex("\\b((?:19|20)\\d{2}(?:[–-](?:19|20)\\d{2})?)\\b")

        val VIBE_FILTERS: List<String> = listOf(
            "All Runs",
            "Modern Entry",
            "Street-Level Noir",
            "Cosmic & Sci-Fi",
            "Classic Origins",
            "Mega Event",
        )

        fun publisherEditorialPitch(publisher: String): String = when (publisher) {
            "Marvel" -> "Interconnected sagas, mutant epics & street-level masterpieces"
            "DC" -> "Mythic heroes, Gotham noir mysteries & multiverse crises"
            "Image" -> "Creator-owned blockbusters, sci-fi operas & indie icons"
            "Star Wars" -> "Canon & Legends galactic chronicles across every era"
            "Dark Horse" -> "Hellboy, Sin City, noir thrillers & cult classics"
            "IDW" -> "TMNT, Transformers & bold licensed comic reimaginings"
            "Boom! Studios" -> "Power Rangers, horror hits & modern creator-driven runs"
            "Valiant" -> "Tight, high-stakes shared superhero continuity"
            else -> "Crossovers, hidden gems & standalone reading orders"
        }

        fun publisherAccentColor(publisher: String): Long = when (publisher) {
            "Marvel" -> 0xFFE62429L
            "DC" -> 0xFF0476F2L
            "Image" -> 0xFF0F8A43L
            "Star Wars" -> 0xFFF59E0BL
            "Dark Horse" -> 0xFF7C3AEDL
            "IDW" -> 0xFF06B6D4L
            "Boom! Studios" -> 0xFFEA580CL
            "Valiant" -> 0xFFDB2777L
            else -> 0xFF475569L
        }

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
            val rawNoExt = fileName.removeSuffix(".cbl").removeSuffix(".CBL").replace('_', ' ').trim()
            val displayTitle = CblReadingListParser.cleanDisplayTitle(fileName)
            if (displayTitle.isBlank()) return null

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
            val subgroup = resolveSubgroup(rawSubgroup, rawNoExt, section)

            val category = when {
                segments.size >= 3 -> segments.subList(1, segments.size - 1).joinToString(" › ")
                else -> section
            }

            val encodedPath = segments.joinToString("/") { segment ->
                URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
            }

            val era = YEAR_EXTRACT_REGEX.find(displayTitle)?.groupValues?.getOrNull(1)
            val vibe = inferVibe(displayTitle, section, subgroup)
            val why = synthesizeEditorialPitch(displayTitle, publisher, section, subgroup, era)
            val coverQuery = subgroup.takeIf { it.isNotBlank() && it != "More Characters" }
                ?: displayTitle.substringBefore('(').substringBefore(':').trim()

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
                subtitle = why,
                whyRead = why,
                eraLabel = era,
                vibeTag = vibe,
                accentColorHex = publisherAccentColor(publisher),
                coverSearchQuery = coverQuery,
            )
        }

        private fun inferVibe(title: String, section: String, subgroup: String): String {
            val lower = "$title $section $subgroup".lowercase()
            return when {
                section == "Major Events" || lower.contains("war") || lower.contains("crisis") || lower.contains("secret") -> "Mega Event"
                lower.contains("batman") || lower.contains("daredevil") || lower.contains("punisher") || lower.contains("moon knight") || lower.contains("noir") -> "Street-Level Noir"
                lower.contains("cosmic") || lower.contains("lantern") || lower.contains("star wars") || lower.contains("guardians") || lower.contains("silver surfer") || lower.contains("annihilation") -> "Cosmic & Sci-Fi"
                lower.contains("ultimate") || lower.contains("absolute") || lower.contains("2023") || lower.contains("2024") || lower.contains("2025") || lower.contains("rebirth") -> "Modern Entry"
                else -> "Classic Origins"
            }
        }

        private fun synthesizeEditorialPitch(
            title: String,
            publisher: String,
            section: String,
            subgroup: String,
            era: String?,
        ): String {
            val subject = subgroup.takeIf { it.isNotBlank() && it != "More Characters" } ?: title.substringBefore('(').trim()
            val eraBit = era?.let { " ($it)" }.orEmpty()
            return when (section) {
                "Major Events" -> "Every core issue and essential tie-in of $publisher's landmark $title event, sequenced so every twist lands in order."
                "Character Histories" -> "Follow $subject$eraBit issue-by-issue without getting lost in reboots or crossovers—ideal for bingeing a complete arc."
                "Teams" -> "The complete team chronology for $subject$eraBit, uniting flagship issues, annuals, and crossover chapters into one smooth run."
                "Creator Runs" -> "Experience this acclaimed creator run from issue #1 to its finale—no external wiki required."
                "Master Reading Order" -> "The big-picture $publisher universe timeline$eraBit, weaving parallel titles together in exact reading order."
                else -> "A curated $publisher reading order for $title—built to jump right in and read seamlessly from start to finish."
            }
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
            whyRead: String,
            eraLabel: String,
            vibeTag: String,
            accentColorHex: Long,
            coverSearchQuery: String,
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
                subtitle = "$subtitle\n\nWhy Read It: $whyRead",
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
                whyRead = whyRead,
                eraLabel = eraLabel,
                vibeTag = vibeTag,
                accentColorHex = accentColorHex,
                coverSearchQuery = coverSearchQuery,
            )
            return entry to pack
        }

        internal val CURATED_PACKS: List<Pair<GuideDirectoryEntry, ReadingGuidePackDto>> = listOf(
            // =========================================================================
            // SPOTLIGHT MODERN ENTRY POINTS & COMPLETE CHARACTER SAGAS
            // =========================================================================
            buildCuratedPack(
                id = "curated-absolute-dc",
                title = "Absolute DC: A Darker New Universe",
                subtitle = "No billionaires. No safety nets. DC's biggest icons rebuilt from scratch with razor-sharp stakes.",
                whyRead = "The single best modern jumping-on point in comics right now—zero decades of homework required, packed with jaw-dropping artwork and bold reinventions of Batman, Wonder Woman & Superman.",
                eraLabel = "2024–Present",
                vibeTag = "Modern Entry",
                accentColorHex = 0xFF0476F2L,
                coverSearchQuery = "Absolute Batman",
                publisher = "DC",
                section = "Major Events",
                subgroup = "Absolute DC",
                isCharacterHistory = false,
                tags = listOf("DC", "Absolute", "Modern Entry", "Staff Pick"),
                items = listOf(
                    curatedItem(1, "Absolute Batman", "1", "DC", 2024, note = "Working-class Bruce Wayne without his fortune—pure kinetic action."),
                    curatedItem(2, "DC All In Special", "1", "DC", 2024, note = "The cosmic catalyst that forged the Absolute Universe."),
                    curatedItem(3, "Absolute Wonder Woman", "1", "DC", 2024, note = "Diana raised in Hell by Circe, wielding dark magic and a giant sword."),
                    curatedItem(4, "Absolute Superman", "1", "DC", 2024, note = "A haunted, wandering Kal-El arriving older on a hostile Earth."),
                    curatedItem(5, "Absolute Batman", "2", "DC", 2024),
                    curatedItem(6, "Absolute Wonder Woman", "2", "DC", 2024),
                    curatedItem(7, "Absolute Superman", "2", "DC", 2024),
                    curatedItem(8, "Absolute Flash", "1", "DC", 2025, note = "Teenage Wally West on the run with unstable speed."),
                    curatedItem(9, "Absolute Martian Manhunter", "1", "DC", 2025, note = "Psychedelic mind-bending noir."),
                    curatedItem(10, "Absolute Green Lantern", "1", "DC", 2025),
                ),
            ),
            buildCuratedPack(
                id = "curated-ultimate-2024",
                title = "The New Ultimate Universe: Rewriting Destiny",
                subtitle = "A stolen world where Peter Parker is a married father of two—and chooses to become Spider-Man at 35.",
                whyRead = "Jonathan Hickman and Marco Checchetto craft an electric, ground-floor Marvel universe where every issue surprises you and every hero is fighting to take their future back.",
                eraLabel = "2023–Present",
                vibeTag = "Modern Entry",
                accentColorHex = 0xFFE62429L,
                coverSearchQuery = "Ultimate Spider-Man",
                publisher = "Marvel",
                section = "Major Events",
                subgroup = "Ultimate Universe",
                isCharacterHistory = false,
                tags = listOf("Marvel", "Ultimate", "Modern Entry", "Staff Pick"),
                items = listOf(
                    curatedItem(1, "Ultimate Spider-Man", "1", "Marvel", 2024, note = "Married Peter Parker chooses his destiny—an instant modern classic."),
                    curatedItem(2, "Ultimate Invasion", "1", "Marvel", 2023, note = "The Maker reshapes Earth-6160 from the shadows."),
                    curatedItem(3, "Ultimate Invasion", "2", "Marvel", 2023),
                    curatedItem(4, "Ultimate Invasion", "3", "Marvel", 2023),
                    curatedItem(5, "Ultimate Invasion", "4", "Marvel", 2023),
                    curatedItem(6, "Ultimate Universe", "1", "Marvel", 2023, note = "One-shot lighting the fuse for Earth-6160."),
                    curatedItem(7, "Ultimate Black Panther", "1", "Marvel", 2024),
                    curatedItem(8, "Ultimate X-Men", "1", "Marvel", 2024, note = "Peach Momoko's haunting Japanese-folklore X-Men reinvention."),
                    curatedItem(9, "The Ultimates", "1", "Marvel", 2024, note = "Tony Stark and Doom assemble a rebel Avengers cell."),
                ),
            ),
            buildCuratedPack(
                id = "curated-history-daredevil",
                title = "Daredevil: The Devil of Hell's Kitchen",
                subtitle = "Frank Miller, Bendis, Brubaker, Waid & Zdarsky—the greatest unbroken streak of crime noir in superhero comics.",
                whyRead = "If you want gritty rooftop fights, courtroom drama, and genuinely tense character stakes, Daredevil has arguably the highest hit-rate of any hero in comic history.",
                eraLabel = "1981–2022",
                vibeTag = "Street-Level Noir",
                accentColorHex = 0xFFDC2626L,
                coverSearchQuery = "Daredevil",
                publisher = "Marvel",
                section = "Character Histories",
                subgroup = "Daredevil",
                isCharacterHistory = true,
                tags = listOf("Marvel", "Daredevil", "Noir", "Essential"),
                items = listOf(
                    curatedItem(1, "Daredevil: The Man Without Fear", "1", "Marvel", 1993, note = "Frank Miller & John Romita Jr.'s lightning-in-a-bottle origin."),
                    curatedItem(2, "Daredevil", "168", "Marvel", 1981, note = "Frank Miller takes the wheel—Elektra enters Matt's life."),
                    curatedItem(3, "Daredevil", "181", "Marvel", 1982, note = "Bullseye vs Elektra—one of comics' most unforgettable showdowns."),
                    curatedItem(4, "Daredevil", "227", "Marvel", 1986, note = "Born Again—Kingpin systematically dismantles Matt Murdock's world."),
                    curatedItem(5, "Daredevil", "1", "Marvel", 1998, note = "Guardian Devil kicks off the modern Marvel Knights era."),
                    curatedItem(6, "Daredevil", "26", "Marvel", 2001, note = "Bendis & Maleev's moody noir classic when Matt's secret identity leaks."),
                    curatedItem(7, "Daredevil", "82", "Marvel", 2006, note = "Ed Brubaker throws Matt Murdock into Ryker's Island."),
                    curatedItem(8, "Daredevil", "1", "Marvel", 2011, note = "Mark Waid's swashbuckling, sunlit Eisner-winning reinvention."),
                    curatedItem(9, "Daredevil", "1", "Marvel", 2019, note = "Chip Zdarsky & Marco Checchetto's modern street-level tour de force."),
                    curatedItem(10, "Devil's Reign", "1", "Marvel", 2021, note = "Mayor Wilson Fisk outlaws superheroes across New York."),
                ),
            ),
            buildCuratedPack(
                id = "curated-history-batman",
                title = "Batman: Shadows of Gotham",
                subtitle = "From Year One and The Long Halloween through Knightfall, Court of Owls & Absolute Batman.",
                whyRead = "Every iconic Gotham mystery, Joker showdown, and turning point in the Dark Knight's career—handpicked so you experience the best detective noir without filler.",
                eraLabel = "1987–2024",
                vibeTag = "Street-Level Noir",
                accentColorHex = 0xFF1D4ED8L,
                coverSearchQuery = "Batman",
                publisher = "DC",
                section = "Character Histories",
                subgroup = "Batman",
                isCharacterHistory = true,
                tags = listOf("DC", "Batman", "Noir", "Essential"),
                items = listOf(
                    curatedItem(1, "Batman", "404", "DC", 1987, note = "Batman: Year One—the gold standard of gritty superhero origins."),
                    curatedItem(2, "Batman", "407", "DC", 1987, note = "Year One finale—Gordon and Batman forge their alliance."),
                    curatedItem(3, "Batman: The Man Who Laughs", "1", "DC", 2005, note = "First chilling clash with the Joker."),
                    curatedItem(4, "Batman: The Long Halloween", "1", "DC", 1996, note = "A year-long mob whodunit and the tragic birth of Two-Face."),
                    curatedItem(5, "Batman: Dark Victory", "1", "DC", 1999, note = "Dick Grayson steps into the light as Robin."),
                    curatedItem(6, "Batman: The Killing Joke", "1", "DC", 1988, note = "Alan Moore & Brian Bolland's haunting psychological duel."),
                    curatedItem(7, "Batman", "426", "DC", 1988, note = "A Death in the Family—the tragedy that changed Batman forever."),
                    curatedItem(8, "Batman", "497", "DC", 1993, note = "Knightfall—Bane breaks the Bat."),
                    curatedItem(9, "Batman: No Man's Land", "1", "DC", 1999, note = "Earthquake-shattered Gotham becomes a lawless walled city."),
                    curatedItem(10, "Batman", "608", "DC", 2002, note = "Hush—Jim Lee's blockbuster tour through Batman's entire rogues gallery."),
                    curatedItem(11, "Batman", "635", "DC", 2005, note = "Under the Red Hood—a ghost from Batman's past returns."),
                    curatedItem(12, "Batman", "655", "DC", 2006, note = "Grant Morrison introduces Damian Wayne."),
                    curatedItem(13, "Batman", "1", "DC", 2011, note = "Scott Snyder & Greg Capullo's Court of Owls conspiracy."),
                    curatedItem(14, "Batman", "13", "DC", 2012, note = "Death of the Family—Joker targets the Bat-Family."),
                    curatedItem(15, "Absolute Batman", "1", "DC", 2024, note = "Modern reinvention—a massive, working-class Bruce Wayne."),
                ),
            ),
            buildCuratedPack(
                id = "curated-history-invincible",
                title = "Invincible: Growing Up Invincible",
                subtitle = "One writer, one unbroken 144-issue saga—the superhero epic that refuses to hit the reset button.",
                whyRead = "Starts like a fun teen superhero coming-of-age story, then detonates into one of the most emotional, brutal, and genuinely surprising sci-fi epics ever drawn.",
                eraLabel = "2003–2018",
                vibeTag = "Cosmic & Sci-Fi",
                accentColorHex = 0xFF0F8A43L,
                coverSearchQuery = "Invincible",
                publisher = "Image",
                section = "Character Histories",
                subgroup = "Invincible",
                isCharacterHistory = true,
                tags = listOf("Image", "Invincible", "Sci-Fi", "Essential"),
                items = listOf(
                    curatedItem(1, "Invincible", "1", "Image", 2003, note = "Mark Grayson finally develops his Viltrumite powers."),
                    curatedItem(2, "Invincible", "7", "Image", 2003, note = "The Guardians of the Globe twist that hooks every reader."),
                    curatedItem(3, "Invincible", "11", "Image", 2004, note = "Omni-Man reveals the terrifying truth about Viltrum."),
                    curatedItem(4, "Invincible", "12", "Image", 2004, note = "Father vs Son—\"Think, Mark!\""),
                    curatedItem(5, "Invincible", "33", "Image", 2006, note = "Angstrom Levy fractures the multiverse."),
                    curatedItem(6, "Invincible", "60", "Image", 2009, note = "The Invincible War unleashes evil Marks across Earth."),
                    curatedItem(7, "Invincible", "61", "Image", 2009, note = "Conquest arrives—one of the greatest fights in comics."),
                    curatedItem(8, "Invincible", "71", "Image", 2010, note = "The Viltrumite War erupts across deep space."),
                    curatedItem(9, "Invincible", "100", "Image", 2013, note = "The Death of Everyone—impossible moral choices."),
                    curatedItem(10, "Invincible", "144", "Image", 2018, note = "The End of All Things—a deeply earned finale."),
                ),
            ),
            buildCuratedPack(
                id = "curated-hox-pox",
                title = "House of X / Powers of X: Dawn of Krakoa",
                subtitle = "12 alternating issues that completely reinvented the X-Men as a high-concept sci-fi thriller.",
                whyRead = "Even if you haven't touched an X-Men comic in 20 years, Hickman's mind-bending 4-timeline mystery reads like prestige sci-fi cinema and hooks you from page one.",
                eraLabel = "2019",
                vibeTag = "Cosmic & Sci-Fi",
                accentColorHex = 0xFF7C3AEDL,
                coverSearchQuery = "House of X",
                publisher = "Marvel",
                section = "Major Events",
                subgroup = "X-Men Events",
                isCharacterHistory = false,
                tags = listOf("Marvel", "Event", "X-Men", "Sci-Fi"),
                items = listOf(
                    curatedItem(1, "House of X", "1", "Marvel", 2019, note = "Welcome to Krakoa—mutantkind declares sovereignty."),
                    curatedItem(2, "Powers of X", "1", "Marvel", 2019, note = "Four timelines: Year 1, Year 10, Year 100, and Year 1000."),
                    curatedItem(3, "House of X", "2", "Marvel", 2019, note = "The Many Lives of Moira X—a jaw-dropping retcon."),
                    curatedItem(4, "Powers of X", "2", "Marvel", 2019, note = "Connects Krakoa's mission to the Year 100 war."),
                    curatedItem(5, "Powers of X", "3", "Marvel", 2019, note = "Nimrod and the last stand of the Year 100 X-Men."),
                    curatedItem(6, "House of X", "3", "Marvel", 2019, note = "The suicide strike team launches toward the sun."),
                    curatedItem(7, "House of X", "4", "Marvel", 2019, note = "No More—assault on the Orchis Mother Mold."),
                    curatedItem(8, "Powers of X", "4", "Marvel", 2019, note = "Sinister Secrets and Krakoa's hidden past."),
                    curatedItem(9, "House of X", "5", "Marvel", 2019, note = "The Five reveal the miracle of Mutant Resurrection."),
                    curatedItem(10, "Powers of X", "5", "Marvel", 2019, note = "Cerebro backup protocols and the Quiet Council."),
                    curatedItem(11, "House of X", "6", "Marvel", 2019, note = "The Quiet Council passes the three Laws of Krakoa."),
                    curatedItem(12, "Powers of X", "6", "Marvel", 2019, note = "Finale—the dawn of a brand-new mutant era."),
                ),
            ),
            buildCuratedPack(
                id = "curated-history-spiderman",
                title = "Spider-Man: From High School to the Multiverse",
                subtitle = "Amazing Fantasy #15, Gwen Stacy, Kraven's Last Hunt, Venom, Superior & Ultimate 2024.",
                whyRead = "Heartbreak, wit, and impossible odds—this essential roadmap hits every milestone that turned Peter Parker into the most relatable hero on Earth.",
                eraLabel = "1962–2024",
                vibeTag = "Classic Origins",
                accentColorHex = 0xFFE62429L,
                coverSearchQuery = "Amazing Spider-Man",
                publisher = "Marvel",
                section = "Character Histories",
                subgroup = "Spider-Man",
                isCharacterHistory = true,
                tags = listOf("Marvel", "Spider-Man", "Classic Origins", "Essential"),
                items = listOf(
                    curatedItem(1, "Amazing Fantasy", "15", "Marvel", 1962, note = "Origin of Spider-Man—With Great Power."),
                    curatedItem(2, "The Amazing Spider-Man", "1", "Marvel", 1963, note = "Meets the Fantastic Four & Chameleon."),
                    curatedItem(3, "The Amazing Spider-Man", "31", "Marvel", 1965, note = "If This Be My Destiny—Master Planner Saga begins."),
                    curatedItem(4, "The Amazing Spider-Man", "33", "Marvel", 1965, note = "Steve Ditko's legendary rubble-lifting climax."),
                    curatedItem(5, "The Amazing Spider-Man", "50", "Marvel", 1967, note = "Spider-Man No More! Debut of the Kingpin."),
                    curatedItem(6, "The Amazing Spider-Man", "121", "Marvel", 1973, note = "The Night Gwen Stacy Died."),
                    curatedItem(7, "The Amazing Spider-Man", "122", "Marvel", 1973, note = "The Goblin's Last Stand."),
                    curatedItem(8, "The Amazing Spider-Man", "252", "Marvel", 1984, note = "Return from Secret Wars in the Black Symbiote Suit."),
                    curatedItem(9, "Web of Spider-Man", "31", "Marvel", 1987, note = "Kraven's Last Hunt—psychological horror masterpiece."),
                    curatedItem(10, "The Amazing Spider-Man", "293", "Marvel", 1987, note = "Kraven's Last Hunt—Part 2."),
                    curatedItem(11, "The Amazing Spider-Man", "300", "Marvel", 1988, note = "First full appearance of Venom (Eddie Brock)."),
                    curatedItem(12, "Ultimate Spider-Man", "1", "Marvel", 2000, note = "Bendis & Bagley's bingeable modern origin."),
                    curatedItem(13, "The Amazing Spider-Man", "30", "Marvel", 1999, note = "JMS & Romita Jr.—Morlun hunts Peter across NYC."),
                    curatedItem(14, "The Amazing Spider-Man", "539", "Marvel", 2007, note = "Back in Black—Peter stops holding back."),
                    curatedItem(15, "Superior Spider-Man", "1", "Marvel", 2013, note = "Doc Ock takes over Peter's body and vows to be \"superior\"."),
                    curatedItem(16, "Ultimate Spider-Man", "1", "Marvel", 2024, note = "Hickman & Checchetto's married Peter Parker era."),
                ),
            ),
            buildCuratedPack(
                id = "curated-immortal-hulk",
                title = "Immortal Hulk: Monsters in the Dark",
                subtitle = "Al Ewing & Joe Bennett turn Bruce Banner's curse into cosmic body horror and gothic mystery.",
                whyRead = "Forget mindless smashing—this critically adored modern run feels like John Carpenter's The Thing meets classic EC Horror, with unforgettable twists behind the Green Door.",
                eraLabel = "2018–2021",
                vibeTag = "Street-Level Noir",
                accentColorHex = 0xFF16A34AL,
                coverSearchQuery = "Immortal Hulk",
                publisher = "Marvel",
                section = "Creator Runs",
                subgroup = "Hulk",
                isCharacterHistory = true,
                tags = listOf("Marvel", "Hulk", "Horror", "Modern Entry"),
                items = listOf(
                    curatedItem(1, "Immortal Hulk", "1", "Marvel", 2018, note = "Or Is He Both? Bruce Banner can die—the Hulk gets back up at night."),
                    curatedItem(2, "Immortal Hulk", "2", "Marvel", 2018, note = "The Green Door opens for the first time."),
                    curatedItem(3, "Immortal Hulk", "7", "Marvel", 2018, note = "The Avengers try to stop the Devil Hulk."),
                    curatedItem(4, "Immortal Hulk", "11", "Marvel", 2019, note = "Hulk in Hell—descending into the Below-Place."),
                    curatedItem(5, "Immortal Hulk", "16", "Marvel", 2019, note = "Shadow Base and the horrific return of Abomination."),
                    curatedItem(6, "Immortal Hulk", "25", "Marvel", 2019, note = "The cosmic Ninth Cosmos flash-forward."),
                    curatedItem(7, "Immortal Hulk", "33", "Marvel", 2020, note = "The Leader infiltrates Banner's mind."),
                    curatedItem(8, "Immortal Hulk", "50", "Marvel", 2021, note = "Giant-sized finale answering the mystery of the One Below All."),
                ),
            ),
            buildCuratedPack(
                id = "curated-history-xmen",
                title = "X-Men: Mutants, Phoenix & Krakoa",
                subtitle = "Giant-Size X-Men, Dark Phoenix, Days of Future Past, Morrison, Whedon & the Krakoan Revolution.",
                whyRead = "Soap-opera passion meets high-stakes sci-fi rebellion—experience five decades of mutant history distilled into the 13 issues every comic fan talks about.",
                eraLabel = "1975–2019",
                vibeTag = "Classic Origins",
                accentColorHex = 0xFF2563EBL,
                coverSearchQuery = "Uncanny X-Men",
                publisher = "Marvel",
                section = "Character Histories",
                subgroup = "X-Men",
                isCharacterHistory = true,
                tags = listOf("Marvel", "X-Men", "Classic Origins", "Essential"),
                items = listOf(
                    curatedItem(1, "Giant-Size X-Men", "1", "Marvel", 1975, note = "Storm, Wolverine, Nightcrawler & Colossus join the team."),
                    curatedItem(2, "Uncanny X-Men", "129", "Marvel", 1980, note = "Dark Phoenix Saga begins—Kitty Pryde & Emma Frost debut."),
                    curatedItem(3, "Uncanny X-Men", "137", "Marvel", 1980, note = "Fate of the Phoenix climax on the Blue Area of the Moon."),
                    curatedItem(4, "Uncanny X-Men", "141", "Marvel", 1981, note = "Days of Future Past—the iconic dystopian time-travel classic."),
                    curatedItem(5, "X-Men: God Loves, Man Kills", "1", "Marvel", 1982, note = "Chris Claremont's emotional, timely graphic novel."),
                    curatedItem(6, "X-Men", "1", "Marvel", 1991, note = "Jim Lee's record-shattering 90s relaunch."),
                    curatedItem(7, "X-Men: Alpha", "1", "Marvel", 1995, note = "Age of Apocalypse alternate-timeline epic."),
                    curatedItem(8, "New X-Men", "114", "Marvel", 2001, note = "Grant Morrison's E Is for Extinction shocks mutantkind."),
                    curatedItem(9, "Astonishing X-Men", "1", "Marvel", 2004, note = "Whedon & Cassaday's sharp, cinematic blockbuster run."),
                    curatedItem(10, "House of M", "1", "Marvel", 2005, note = "Scarlet Witch reshapes reality—No More Mutants."),
                    curatedItem(11, "X-Men: Messiah Complex", "1", "Marvel", 2007, note = "The race to save the first mutant born after M-Day."),
                    curatedItem(12, "House of X", "1", "Marvel", 2019, note = "Jonathan Hickman launches the Krakoan Age."),
                    curatedItem(13, "Powers of X", "1", "Marvel", 2019, note = "Four timelines of mutantkind's destiny."),
                ),
            ),
            buildCuratedPack(
                id = "curated-history-greenlantern",
                title = "Green Lantern: The War of Light",
                subtitle = "Geoff Johns's sprawling cosmic opera—Rebirth, Sinestro Corps War & Blackest Night.",
                whyRead = "Think Star Wars meets Lord of the Rings with superhero rings of emotion. One of the most satisfying, escalation-packed space operas ever written in comics.",
                eraLabel = "2004–2013",
                vibeTag = "Cosmic & Sci-Fi",
                accentColorHex = 0xFF059669L,
                coverSearchQuery = "Green Lantern",
                publisher = "DC",
                section = "Character Histories",
                subgroup = "Green Lantern",
                isCharacterHistory = true,
                tags = listOf("DC", "Green Lantern", "Cosmic", "Essential"),
                items = listOf(
                    curatedItem(1, "Green Lantern: Rebirth", "1", "DC", 2004, note = "Hal Jordan returns and the truth of Parallax is revealed."),
                    curatedItem(2, "Green Lantern", "1", "DC", 2005, note = "No Fear—Hal rebuilds his life on Earth."),
                    curatedItem(3, "Green Lantern: Sinestro Corps Special", "1", "DC", 2007, note = "The Yellow Lantern Corps declares total galactic war."),
                    curatedItem(4, "Green Lantern", "21", "DC", 2007, note = "Sinestro Corps War battle across the cosmos."),
                    curatedItem(5, "Green Lantern", "29", "DC", 2008, note = "Secret Origin—Hal Jordan's definitive origin."),
                    curatedItem(6, "Green Lantern", "36", "DC", 2008, note = "Rage of the Red Lanterns & the Emotional Spectrum."),
                    curatedItem(7, "Blackest Night", "1", "DC", 2009, note = "The dead rise as Black Lanterns across the DC Universe."),
                    curatedItem(8, "Blackest Night", "8", "DC", 2010, note = "The White Lantern climax."),
                    curatedItem(9, "Green Lantern", "63", "DC", 2011, note = "War of the Green Lanterns."),
                    curatedItem(10, "Green Lantern", "20", "DC", 2013, note = "Wrath of the First Lantern—Geoff Johns's triumphant finale."),
                ),
            ),
            buildCuratedPack(
                id = "curated-history-superman",
                title = "Superman: Hope Across Every Era",
                subtitle = "For All Seasons, Kingdom Come, All-Star Superman, Warworld & Absolute Superman.",
                whyRead = "Anyone who thinks Superman is boring hasn't read these stories—heartfelt, mythic, visually breathtaking tales that prove kindness is the ultimate superpower.",
                eraLabel = "1992–2024",
                vibeTag = "Classic Origins",
                accentColorHex = 0xFF0284C7L,
                coverSearchQuery = "Superman",
                publisher = "DC",
                section = "Character Histories",
                subgroup = "Superman",
                isCharacterHistory = true,
                tags = listOf("DC", "Superman", "Classic Origins", "Essential"),
                items = listOf(
                    curatedItem(1, "All-Star Superman", "1", "DC", 2005, note = "Grant Morrison & Frank Quitely's timeless love letter to Superman."),
                    curatedItem(2, "Superman: Birthright", "1", "DC", 2003, note = "Mark Waid's vibrant, modern origin."),
                    curatedItem(3, "Superman for All Seasons", "1", "DC", 1998, note = "Tim Sale's warm, painterly coming-of-age classic."),
                    curatedItem(4, "Superman", "75", "DC", 1992, note = "The Death of Superman vs Doomsday."),
                    curatedItem(5, "Kingdom Come", "1", "DC", 1996, note = "Alex Ross's painted Elseworlds masterpiece."),
                    curatedItem(6, "Superman: Red Son", "1", "DC", 2003, note = "What if Kal-El's rocket landed in the Soviet Union?"),
                    curatedItem(7, "Action Comics", "775", "DC", 2001, note = "What's So Funny About Truth, Justice & the American Way?"),
                    curatedItem(8, "Superman", "1", "DC", 2016, note = "Rebirth—Clark and Lois raise their son Jon."),
                    curatedItem(9, "Action Comics", "1030", "DC", 2021, note = "Gladiator Superman in the gripping Warworld Saga."),
                    curatedItem(10, "Absolute Superman", "1", "DC", 2024, note = "Jason Aaron's bold Absolute Universe reinvention."),
                ),
            ),
            buildCuratedPack(
                id = "curated-history-avengers",
                title = "Avengers: The Road to Secret Wars",
                subtitle = "11 years of escalating conspiracies from Disassembled & Civil War to Hickman's Multiversal Collapse.",
                whyRead = "The ultimate long-form blockbuster binge—watch friendships fracture, secret cabals cross moral lines, and the entire Marvel Multiverse collide into Battleworld.",
                eraLabel = "2004–2015",
                vibeTag = "Mega Event",
                accentColorHex = 0xFFEA580CL,
                coverSearchQuery = "Avengers",
                publisher = "Marvel",
                section = "Teams",
                subgroup = "Avengers",
                isCharacterHistory = true,
                tags = listOf("Marvel", "Avengers", "Mega Event", "Essential"),
                items = listOf(
                    curatedItem(1, "Avengers", "500", "Marvel", 2004, note = "Avengers Disassembled—the worst day in team history."),
                    curatedItem(2, "New Avengers", "1", "Marvel", 2005, note = "A supervillain jailbreak forges an unexpected new roster."),
                    curatedItem(3, "Civil War", "1", "Marvel", 2006, note = "Iron Man vs Captain America splits the hero community."),
                    curatedItem(4, "Secret Invasion", "1", "Marvel", 2008, note = "Who do you trust when Skrulls wear your friends' faces?"),
                    curatedItem(5, "Siege", "1", "Marvel", 2010, note = "Norman Osborn's Dark Avengers lay siege to Asgard."),
                    curatedItem(6, "Avengers", "1", "Marvel", 2012, note = "Jonathan Hickman expands the Avengers to a cosmic scale."),
                    curatedItem(7, "New Avengers", "1", "Marvel", 2013, note = "The Illuminati face impossible choices as Earths collide."),
                    curatedItem(8, "Infinity", "1", "Marvel", 2013, note = "Thanos & the Black Order invade Earth."),
                    curatedItem(9, "Avengers", "35", "Marvel", 2014, note = "Time Runs Out—the final countdown begins."),
                    curatedItem(10, "Secret Wars", "1", "Marvel", 2015, note = "The final Incursion & the dawn of Battleworld."),
                ),
            ),
            buildCuratedPack(
                id = "curated-secret-wars-2015",
                title = "Secret Wars: Battleworld",
                subtitle = "Two universes die. Doctor Doom builds a patchwork planet from the ashes—and rules as a god.",
                whyRead = "Esad Ribic's painted art and Jonathan Hickman's mythic Reed Richards vs. Doctor Doom rivalry make this the greatest modern event comic Marvel has ever published.",
                eraLabel = "2015",
                vibeTag = "Mega Event",
                accentColorHex = 0xFF9333EAL,
                coverSearchQuery = "Secret Wars",
                publisher = "Marvel",
                section = "Major Events",
                subgroup = "Marvel Events",
                isCharacterHistory = false,
                tags = listOf("Marvel", "Event", "Mega Event", "Essential"),
                items = listOf(
                    curatedItem(1, "Secret Wars", "1", "Marvel", 2015, note = "The final incursion destroys Earth-616 and Earth-1610."),
                    curatedItem(2, "Secret Wars", "2", "Marvel", 2015, note = "Welcome to God Emperor Doom's Battleworld."),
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
