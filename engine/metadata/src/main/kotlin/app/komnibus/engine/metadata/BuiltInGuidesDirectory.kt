package app.komnibus.engine.metadata

import android.content.Context
import app.komnibus.core.model.CanonicalIssueRef
import app.komnibus.core.model.GuideItemTier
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
    val isMovieGuide: Boolean = false,
    val movieReleaseBadge: String? = null,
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
 * `DieselTech/CBL-ReadingLists` on GitHub, plus 40+ handcrafted offline Staff-Pick Runs,
 * Upcoming Movie Prep guides, Movie-Based reading orders & Complete Character Histories
 * complete with "Why You Should Read It" pitches, vibes, eras, and automatic cover resolution.
 */
@Singleton
class BuiltInGuidesDirectory @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val syncEngine: CommunityRepoSyncEngine,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val cacheFile: File by lazy { File(context.cacheDir, "cbl_directory_cache_v4.json") }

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
                    .header("User-Agent", "Komnibus")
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
                    .header("User-Agent", "Komnibus")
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
            "Movies & TV",
            "Modern Entry",
            "Street-Level Noir",
            "Cosmic & Sci-Fi",
            "Classic Origins",
            "Mega Event",
        )

        fun publisherEditorialPitch(publisher: String): String = when (publisher) {
            "Marvel" -> "Mutant epics & street-level icons"
            "DC" -> "Gotham noir & mythic multiverses"
            "Image" -> "Creator-owned sci-fi & indie hits"
            "Star Wars" -> "Canon & Legends galactic sagas"
            "Dark Horse" -> "Hellboy, noir & cult classics"
            "IDW" -> "TMNT, Transformers & bold runs"
            "Boom! Studios" -> "Horror hits & modern indies"
            "Valiant" -> "Tight, high-stakes shared lore"
            else -> "Crossovers & standalone gems"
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
                segments.size >= 3 -> segments.subList(1, segments.size - 1)
                    .mapNotNull { CblReadingListParser.cleanFolderLabel(it).takeIf(String::isNotBlank) }
                    .distinct()
                    .joinToString(" › ")
                    .ifBlank { section }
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
                "Movie Prep" -> "Read the key comics behind the big-screen adaptation—hand-picked so every reference, villain, and twist hits harder."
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
            else -> CblReadingListParser.cleanFolderLabel(raw).ifBlank { "Reading Orders" }
        }

        private fun resolveSubgroup(rawSubgroup: String, title: String, section: String): String {
            val cleanedFolder = CblReadingListParser.cleanFolderLabel(rawSubgroup)
            if (cleanedFolder.isNotEmpty() && !cleanedFolder.equals("unsorted", ignoreCase = true)) {
                return cleanedFolder
            }
            val bracket = BRACKET_PREFIX_REGEX.find(title)?.groupValues?.getOrNull(1)?.trim()
            if (!bracket.isNullOrBlank()) {
                val cleanedBracket = CblReadingListParser.cleanFolderLabel(bracket)
                if (cleanedBracket.isNotBlank() &&
                    !cleanedBracket.equals("Marvel", ignoreCase = true) &&
                    !cleanedBracket.equals("DC", ignoreCase = true) &&
                    !cleanedBracket.equals("Marvel Comics", ignoreCase = true) &&
                    !cleanedBracket.equals("DC Comics", ignoreCase = true) &&
                    !cleanedBracket.matches(Regex("\\d{4}.*"))
                ) {
                    return cleanedBracket
                }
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
            "Movie Prep" -> 0
            "Character Histories" -> 1
            "Major Events" -> 2
            "Teams" -> 3
            "Master Reading Order" -> 4
            "Creator Runs" -> 5
            else -> 6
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
            isMovieGuide: Boolean = false,
            movieReleaseBadge: String? = null,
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
                isMovieGuide = isMovieGuide,
                movieReleaseBadge = movieReleaseBadge,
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
            // UPCOMING MOVIE PREP & SCREEN-TO-PAGE READING ORDERS
            // =========================================================================
            buildCuratedPack(
                id = "curated-movie-avengers-doomsday",
                title = "Before Avengers: Doomsday — Hickman's Time Runs Out & Doom",
                subtitle = "Doctor Doom's defining rise, the Illuminati's Incursion crisis, and Jonathan Hickman's relentless countdown to Secret Wars.",
                whyRead = "The single most recommended comic prep before Avengers: Doomsday—pairing Victor von Doom's essential origin and magic classics with Hickman's taut Avengers / New Avengers Incursion saga leading straight into Battleworld.",
                eraLabel = "1989–2015",
                vibeTag = "Movies & TV",
                accentColorHex = 0xFF15803DL,
                coverSearchQuery = "New Avengers",
                publisher = "Marvel",
                section = "Movie Prep",
                subgroup = "Avengers: Doomsday",
                isCharacterHistory = false,
                isMovieGuide = true,
                movieReleaseBadge = "BEFORE DOOMSDAY",
                tags = listOf("Marvel", "Movies & TV", "Avengers", "Doctor Doom", "Jonathan Hickman"),
                items = listOf(
                    curatedItem(1, "Books of Doom", "1", "Marvel", 2005, note = "Victor von Doom's definitive tragedy, ambition, and rise in Latveria."),
                    curatedItem(2, "Doctor Strange & Doctor Doom: Triumph and Torment", "1", "Marvel", 1989, note = "Doom and Strange descend into Hell together—classic Doom at his finest."),
                    curatedItem(3, "Fantastic Four", "605", "Marvel", 2012, note = "Hickman sets up Doom's cosmic ambition and rivalry with Reed Richards."),
                    curatedItem(4, "New Avengers", "1", "Marvel", 2013, note = "Everything Dies—the Illuminati discover the Incursions collapsing Earths."),
                    curatedItem(5, "New Avengers", "2", "Marvel", 2013, note = "Rebuilding the Infinity Gauntlet to hold back a colliding universe."),
                    curatedItem(6, "New Avengers", "3", "Marvel", 2013, note = "Captain America crosses the line and fractures the Illuminati."),
                    curatedItem(7, "Avengers", "1", "Marvel", 2012, note = "Hickman's Avengers World—big-idea sci-fi mirroring New Avengers."),
                    curatedItem(8, "New Avengers", "6", "Marvel", 2013, note = "First glimpse of the Black Swans and the coming multiversal collapse."),
                    curatedItem(9, "New Avengers", "16", "Marvel", 2014, note = "The Great Society forces impossible moral choices."),
                    curatedItem(10, "New Avengers", "21", "Marvel", 2014, note = "Doctor Strange sells a piece of his soul to save Earth."),
                    curatedItem(11, "Avengers", "35", "Marvel", 2014, note = "Time Runs Out begins—eight months forward, heroes hunted as fugitives."),
                    curatedItem(12, "New Avengers", "24", "Marvel", 2014, note = "Namor's ruthless Cabal takes over the dirty work of surviving."),
                    curatedItem(13, "New Avengers", "27", "Marvel", 2014, note = "Doom uncovers the mystery of Rabum Alal, the Great Destroyer."),
                    curatedItem(14, "Avengers", "40", "Marvel", 2015, note = "Tony Stark and Steve Rogers collide while worlds keep dying."),
                    curatedItem(15, "New Avengers", "30", "Marvel", 2015, note = "Thor, Hyperion & the Multiversal Avengers face the Beyonders."),
                    curatedItem(16, "New Avengers", "33", "Marvel", 2015, note = "Doom's audacious gambit against the Beyonders changes everything."),
                    curatedItem(17, "Avengers", "44", "Marvel", 2015, note = "Time Runs Out finale—Steve vs. Tony at the literal end of Earth-616."),
                    curatedItem(18, "Secret Wars", "1", "Marvel", 2015, note = "The final Incursion detonates and the multiverse becomes Battleworld."),
                ),
            ),
            buildCuratedPack(
                id = "curated-movie-secret-wars",
                title = "Before Avengers: Secret Wars — Battleworld & The 1984 Classic",
                subtitle = "From the original 1984 crossover that launched the symbiote suit to Hickman's mythic 2015 multiversal finale.",
                whyRead = "Understand both pillars inspiring Avengers: Secret Wars—the nostalgic 1984 action showcase and the operatic 2015 God Emperor Doom saga widely hailed as Marvel's greatest event.",
                eraLabel = "1984–2015",
                vibeTag = "Movies & TV",
                accentColorHex = 0xFF9333EAL,
                coverSearchQuery = "Secret Wars",
                publisher = "Marvel",
                section = "Movie Prep",
                subgroup = "Avengers: Secret Wars",
                isCharacterHistory = false,
                isMovieGuide = true,
                movieReleaseBadge = "UPCOMING • 2027",
                tags = listOf("Marvel", "Movies & TV", "Secret Wars", "Mega Event"),
                items = listOf(
                    curatedItem(1, "Marvel Super Heroes Secret Wars", "1", "Marvel", 1984, note = "The Beyonder pulls Earth's heroes and villains onto the original Battleworld."),
                    curatedItem(2, "Marvel Super Heroes Secret Wars", "8", "Marvel", 1984, note = "Spider-Man discovers the black alien symbiote suit."),
                    curatedItem(3, "Marvel Super Heroes Secret Wars", "10", "Marvel", 1984, note = "Doctor Doom defies the Beyonder in one of comics' bravest issues."),
                    curatedItem(4, "Marvel Super Heroes Secret Wars", "12", "Marvel", 1985, note = "Conclusion of the classic 1984 crossover."),
                    curatedItem(5, "Ultimate Fallout", "4", "Marvel", 2011, note = "Introduces Miles Morales, a key survivor of the Ultimate Universe."),
                    curatedItem(6, "Secret Wars", "1", "Marvel", 2015, note = "Earth-616 and Earth-1610 collide in the final Incursion."),
                    curatedItem(7, "Secret Wars", "2", "Marvel", 2015, note = "Welcome to God Emperor Doom's patchwork planet Battleworld."),
                    curatedItem(8, "Thors", "1", "Marvel", 2015, note = "Best Battleworld tie-in—multiversal Thor Corps policing Doom's realms."),
                    curatedItem(9, "Secret Wars", "4", "Marvel", 2015, note = "The life raft opens and Stephen Strange makes a tragic stand."),
                    curatedItem(10, "Secret Wars", "6", "Marvel", 2015, note = "Thanos sparks rebellion across Battleworld's Shield wall."),
                    curatedItem(11, "Secret Wars", "8", "Marvel", 2015, note = "Black Panther and the Infinity Gauntlet challenge Doom."),
                    curatedItem(12, "Secret Wars", "9", "Marvel", 2015, note = "Reed Richards vs. Victor von Doom—everything lives."),
                ),
            ),
            buildCuratedPack(
                id = "curated-movie-man-of-tomorrow",
                title = "Before Man of Tomorrow — Superman & Lex vs. Brainiac",
                subtitle = "The iconic rivalries, uneasy alliances, and world-shrinking Brainiac battles behind the Man of Steel's next chapter.",
                whyRead = "Spotlights the sharpest Superman vs. Brainiac and Lex Luthor stories across seven decades—so every psychological duel and sci-fi escalation hits straight from the page.",
                eraLabel = "1958–2024",
                vibeTag = "Movies & TV",
                accentColorHex = 0xFF0284C7L,
                coverSearchQuery = "Action Comics",
                publisher = "DC",
                section = "Movie Prep",
                subgroup = "Man of Tomorrow",
                isCharacterHistory = false,
                isMovieGuide = true,
                movieReleaseBadge = "UPCOMING • 2027",
                tags = listOf("DC", "Movies & TV", "Superman", "Brainiac", "Lex Luthor"),
                items = listOf(
                    curatedItem(1, "Action Comics", "242", "DC", 1958, note = "First appearance of Brainiac and the bottle city of Kandor."),
                    curatedItem(2, "Superman: Whatever Happened to the Man of Tomorrow?", "1", "DC", 1986, note = "Alan Moore's legendary Silver Age farewell featuring Brainiac & Luthor."),
                    curatedItem(3, "Lex Luthor: Man of Steel", "1", "DC", 2005, note = "Brian Azzarello's chilling inside look at why Lex hates Superman."),
                    curatedItem(4, "Action Comics", "866", "DC", 2008, note = "Geoff Johns & Gary Frank's Superman: Brainiac begins."),
                    curatedItem(5, "Action Comics", "867", "DC", 2008, note = "The terror of the real Brainiac arrives on Earth."),
                    curatedItem(6, "Action Comics", "868", "DC", 2008, note = "Brainiac targets the Kent farm."),
                    curatedItem(7, "Action Comics", "869", "DC", 2008, note = "Inside Brainiac's collector ship above Metropolis."),
                    curatedItem(8, "Action Comics", "870", "DC", 2008, note = "Devastating climax and lasting fallout for Clark Kent."),
                    curatedItem(9, "All-Star Superman", "12", "DC", 2008, note = "Superman and Lex's unforgettable final debate about humanity."),
                    curatedItem(10, "Action Comics", "1064", "DC", 2024, note = "House of Brainiac—modern Superman & Lex forced onto the same side."),
                ),
            ),
            buildCuratedPack(
                id = "curated-movie-batman-part-2",
                title = "Before The Batman Part II — Gotham's Frozen & Secret Underworld",
                subtitle = "Detective noir, winter mysteries, secret societies, and grounded character studies tailor-made for Matt Reeves' Gotham.",
                whyRead = "Curated for fans craving moody, rain-soaked mystery over cosmic spectacle—featuring the Court of Owls, Hush, Ego, and Mr. Freeze's tragic winter noir.",
                eraLabel = "1996–2012",
                vibeTag = "Movies & TV",
                accentColorHex = 0xFF1D4ED8L,
                coverSearchQuery = "Batman",
                publisher = "DC",
                section = "Movie Prep",
                subgroup = "The Batman Part II",
                isCharacterHistory = false,
                isMovieGuide = true,
                movieReleaseBadge = "UPCOMING • 2028",
                tags = listOf("DC", "Movies & TV", "Batman", "Noir"),
                items = listOf(
                    curatedItem(1, "Batman: The Long Halloween", "1", "DC", 1996, note = "Year-long detective mystery with Gotham's mob families."),
                    curatedItem(2, "Batman: Dark Victory", "1", "DC", 1999, note = "Two-Face's rise and the chilling Hangman murders."),
                    curatedItem(3, "Batman: Ego", "1", "DC", 2000, note = "Darwyn Cooke's raw psychological confrontation—huge inspiration on Reeves."),
                    curatedItem(4, "Batman: No Man's Land", "1", "DC", 1999, note = "Flooded, cut-off Gotham ruled by rival gangs."),
                    curatedItem(5, "Batman: Legends of the Dark Knight", "192", "DC", 2005, note = "Snow—a grounded, tragic winter retelling of Mr. Freeze."),
                    curatedItem(6, "Batman", "1", "DC", 2011, note = "Scott Snyder's Court of Owls conspiracy hides inside Gotham's skyline."),
                    curatedItem(7, "Batman", "5", "DC", 2012, note = "Lost inside the Owls' subterranean labyrinth."),
                    curatedItem(8, "Batman", "6", "DC", 2012, note = "Batman breaks out against the Talons."),
                    curatedItem(9, "Batman", "608", "DC", 2002, note = "Hush—a masked childhood friend manipulates Batman's entire city."),
                    curatedItem(10, "Batman: Earth One", "1", "DC", 2012, note = "Flawed, grounded rookie Batman learning the hard way."),
                ),
            ),
            buildCuratedPack(
                id = "curated-movie-spiderman-brand-new-day",
                title = "Spider-Man: Brand New Day — Street-Level Reset",
                subtitle = "Back to basics: broke, unmasked to no one, juggling rent, villains, and New York's everyday heart.",
                whyRead = "Captures the grounded, scrappy neighborhood vibe of Spider-Man starting completely fresh—packed with memorable new foes, sharp humor, and classic street-level heart.",
                eraLabel = "2002–2019",
                vibeTag = "Movies & TV",
                accentColorHex = 0xFFE62429L,
                coverSearchQuery = "Amazing Spider-Man",
                publisher = "Marvel",
                section = "Movie Prep",
                subgroup = "Spider-Man: Brand New Day",
                isCharacterHistory = false,
                isMovieGuide = true,
                movieReleaseBadge = "SCREEN TO PAGE",
                tags = listOf("Marvel", "Movies & TV", "Spider-Man", "Modern Entry"),
                items = listOf(
                    curatedItem(1, "The Amazing Spider-Man", "546", "Marvel", 2008, note = "Brand New Day opens with Mister Negative's debut and a fresh start."),
                    curatedItem(2, "The Amazing Spider-Man", "547", "Marvel", 2008, note = "Crime waves erupt across Chinatown and the Daily Bugle."),
                    curatedItem(3, "The Amazing Spider-Man", "548", "Marvel", 2008, note = "Confronting the menace of the Inner Demons."),
                    curatedItem(4, "The Amazing Spider-Man", "569", "Marvel", 2008, note = "New Ways to Die—Anti-Venom and the Thunderbolts close in."),
                    curatedItem(5, "The Amazing Spider-Man", "595", "Marvel", 2009, note = "American Son—high-stakes espionage in New York."),
                    curatedItem(6, "The Amazing Spider-Man", "618", "Marvel", 2010, note = "Mysterioso—Mysterio returns to manipulate gang warfare."),
                    curatedItem(7, "Spider-Man: Blue", "1", "Marvel", 2002, note = "Loeb & Sale's heartfelt love letter to Peter's college years."),
                    curatedItem(8, "Friendly Neighborhood Spider-Man", "1", "Marvel", 2019, note = "Tom Taylor celebrates Spider-Man saving ordinary neighbors."),
                    curatedItem(9, "Daredevil", "1", "Marvel", 2019, note = "Street-level NYC crossover tone with Matt Murdock."),
                    curatedItem(10, "The Amazing Spider-Man", "1", "Marvel", 2018, note = "Back to Basics—Peter starts over with humor and heart."),
                ),
            ),
            buildCuratedPack(
                id = "curated-movie-xmen-mcu",
                title = "Before The X-Men — Mutant Essentials for the Reboot",
                subtitle = "The iconic arcs, team dynamics, and modern sci-fi reinventions setting the stage for the mutants' big-screen reboot.",
                whyRead = "Everything you need to love mutantkind before they officially arrive—blending Claremont's emotional heart, Morrison & Whedon's sharp blockbuster wit, and Hickman's Krakoan leap.",
                eraLabel = "1975–2024",
                vibeTag = "Movies & TV",
                accentColorHex = 0xFF2563EBL,
                coverSearchQuery = "Uncanny X-Men",
                publisher = "Marvel",
                section = "Movie Prep",
                subgroup = "The X-Men",
                isCharacterHistory = false,
                isMovieGuide = true,
                movieReleaseBadge = "UPCOMING • 2028",
                tags = listOf("Marvel", "Movies & TV", "X-Men", "Essential"),
                items = listOf(
                    curatedItem(1, "Giant-Size X-Men", "1", "Marvel", 1975, note = "The global team that defined modern X-Men."),
                    curatedItem(2, "Uncanny X-Men", "129", "Marvel", 1980, note = "Kitty Pryde, Emma Frost & the Hellfire Club arrive."),
                    curatedItem(3, "Uncanny X-Men", "141", "Marvel", 1981, note = "Days of Future Past—Sentinels and dystopian stakes."),
                    curatedItem(4, "X-Men: God Loves, Man Kills", "1", "Marvel", 1982, note = "The emotional core of why mutants matter."),
                    curatedItem(5, "New X-Men", "114", "Marvel", 2001, note = "Grant Morrison drags the X-Men into bold 21st-century sci-fi."),
                    curatedItem(6, "Astonishing X-Men", "1", "Marvel", 2004, note = "Gifted—sharp, cinematic superhero team storytelling."),
                    curatedItem(7, "Astonishing X-Men", "6", "Marvel", 2004, note = "Cyclops cuts loose in an unforgettable finale."),
                    curatedItem(8, "House of X", "1", "Marvel", 2019, note = "Welcome to Krakoa."),
                    curatedItem(9, "Powers of X", "1", "Marvel", 2019, note = "Four timelines reshape mutant destiny."),
                    curatedItem(10, "X-Men", "1", "Marvel", 2024, note = "Jed MacKay's accessible modern relaunch."),
                ),
            ),
            buildCuratedPack(
                id = "curated-movie-supergirl",
                title = "Supergirl: Woman of Tomorrow — Cosmic Revenge Odyssey",
                subtitle = "True Grit in deep space: Kara Zor-El crosses alien worlds with a grieving girl and a loyal superdog.",
                whyRead = "Tom King and Bilquis Evely crafted an instant modern classic—lush painted sci-fi vistas, razor-sharp narration, and the complete 8-issue story directly behind the film.",
                eraLabel = "1959–2022",
                vibeTag = "Movies & TV",
                accentColorHex = 0xFFDC2626L,
                coverSearchQuery = "Supergirl",
                publisher = "DC",
                section = "Movie Prep",
                subgroup = "Supergirl: Woman of Tomorrow",
                isCharacterHistory = false,
                isMovieGuide = true,
                movieReleaseBadge = "SCREEN TO PAGE",
                tags = listOf("DC", "Movies & TV", "Supergirl", "Cosmic"),
                items = listOf(
                    curatedItem(1, "Action Comics", "252", "DC", 1959, note = "First appearance of Kara Zor-El, the Girl of Steel."),
                    curatedItem(2, "Supergirl: Being Super", "1", "DC", 2016, note = "Warm, grounded coming-of-age origin."),
                    curatedItem(3, "Supergirl: Woman of Tomorrow", "1", "DC", 2021, note = "Under a red sun, Ruthye seeks Kara's help for revenge."),
                    curatedItem(4, "Supergirl: Woman of Tomorrow", "2", "DC", 2021, note = "The hunt begins across the stars."),
                    curatedItem(5, "Supergirl: Woman of Tomorrow", "3", "DC", 2021, note = "A quiet, haunting alien world under a dying star."),
                    curatedItem(6, "Supergirl: Woman of Tomorrow", "4", "DC", 2021, note = "Memories of Argo City and Krypton's long goodbye."),
                    curatedItem(7, "Supergirl: Woman of Tomorrow", "5", "DC", 2021, note = "A brutal siege on a hostile desert planet."),
                    curatedItem(8, "Supergirl: Woman of Tomorrow", "6", "DC", 2021, note = "Krem of the Yellow Hills pushes Kara to the edge."),
                    curatedItem(9, "Supergirl: Woman of Tomorrow", "7", "DC", 2022, note = "The truth behind Krypto and the poison."),
                    curatedItem(10, "Supergirl: Woman of Tomorrow", "8", "DC", 2022, note = "One of modern DC's most unforgettable endings."),
                ),
            ),
            buildCuratedPack(
                id = "curated-movie-clayface",
                title = "Clayface: Gotham Body Horror Essentials",
                subtitle = "From 1940s masked actor Basil Karlo to tragic sci-fi monsters and Detective Comics redemption.",
                whyRead = "Traces Gotham's most unsettling tragedy—blending classic Hollywood horror, tragic monster drama, and James Tynion IV's deeply moving modern arc.",
                eraLabel = "1940–2023",
                vibeTag = "Movies & TV",
                accentColorHex = 0xFF92400EL,
                coverSearchQuery = "Detective Comics",
                publisher = "DC",
                section = "Movie Prep",
                subgroup = "Clayface",
                isCharacterHistory = false,
                isMovieGuide = true,
                movieReleaseBadge = "SCREEN TO PAGE",
                tags = listOf("DC", "Movies & TV", "Batman", "Horror"),
                items = listOf(
                    curatedItem(1, "Detective Comics", "40", "DC", 1940, note = "Original debut of actor Basil Karlo, the first Clayface."),
                    curatedItem(2, "Detective Comics", "298", "DC", 1961, note = "Matt Hagen becomes the shapeshifting Silver Age Clayface."),
                    curatedItem(3, "Batman Annual", "11", "DC", 1987, note = "Mortal Clay—Alan Moore's haunting, poetic tragedy."),
                    curatedItem(4, "Batman: Shadow of the Bat", "75", "DC", 1998, note = "Mud Pack legacy inside quake-torn Gotham."),
                    curatedItem(5, "Detective Comics", "934", "DC", 2016, note = "Batman recruits Basil Karlo into the Gotham Knights."),
                    curatedItem(6, "Detective Comics", "973", "DC", 2018, note = "The heartbreaking fall of the Victim Syndicate's target."),
                    curatedItem(7, "Detective Comics", "974", "DC", 2018, note = "Cassandra Cain tries to save her closest friend."),
                    curatedItem(8, "Batman: One Bad Day - Clayface", "1", "DC", 2023, note = "Chilling standalone Hollywood body-horror spotlight."),
                ),
            ),
            buildCuratedPack(
                id = "curated-movie-spiderverse",
                title = "Before Beyond the Spider-Verse — Miles Morales & The Web",
                subtitle = "Miles Morales's debut, Spider-Gwen, Miguel O'Hara, The Spot & the multiverse event that sparked the trilogy.",
                whyRead = "Meet the comic versions of every fan-favorite Spider-Verse hero and villain—sharp, emotional, and full of wild multiverse creativity.",
                eraLabel = "1985–2022",
                vibeTag = "Movies & TV",
                accentColorHex = 0xFFE62429L,
                coverSearchQuery = "Miles Morales",
                publisher = "Marvel",
                section = "Movie Prep",
                subgroup = "Beyond the Spider-Verse",
                isCharacterHistory = false,
                isMovieGuide = true,
                movieReleaseBadge = "UPCOMING • SPIDER-VERSE",
                tags = listOf("Marvel", "Movies & TV", "Spider-Man", "Miles Morales"),
                items = listOf(
                    curatedItem(1, "Ultimate Fallout", "4", "Marvel", 2011, note = "Miles Morales puts on the mask for the very first time."),
                    curatedItem(2, "Ultimate Comics Spider-Man", "1", "Marvel", 2011, note = "Bendis & Pichelli's electric origin for Miles."),
                    curatedItem(3, "Ultimate Comics Spider-Man", "13", "Marvel", 2012, note = "The heartbreaking clash with Uncle Aaron (The Prowler)."),
                    curatedItem(4, "Spider-Men", "1", "Marvel", 2012, note = "Miles Morales meets Earth-616's Peter Parker."),
                    curatedItem(5, "Edge of Spider-Verse", "2", "Marvel", 2014, note = "First appearance of Spider-Gwen (Gwen Stacy of Earth-65)."),
                    curatedItem(6, "Spider-Verse", "1", "Marvel", 2014, note = "Every Spider-hero across the multiverse unites."),
                    curatedItem(7, "Spider-Man 2099", "1", "Marvel", 1992, note = "Miguel O'Hara's cyber-noir debut in Nueva York."),
                    curatedItem(8, "The Spectacular Spider-Man", "98", "Marvel", 1985, note = "Classic origin of The Spot."),
                    curatedItem(9, "Miles Morales: Spider-Man", "1", "Marvel", 2022, note = "Cody Ziglar & Federico Vicentini's kinetic modern run."),
                ),
            ),
            buildCuratedPack(
                id = "curated-movie-dark-knight-trilogy",
                title = "The Dark Knight Trilogy: Comic Blueprints",
                subtitle = "Every key story Christopher Nolan drew from for Batman Begins, The Dark Knight & The Dark Knight Rises.",
                whyRead = "Loved the trilogy? These nine iconic Batman issues reveal the exact scenes, dialogue, and villains that inspired one of cinema's greatest superhero sagas.",
                eraLabel = "1986–2005",
                vibeTag = "Movies & TV",
                accentColorHex = 0xFF334155L,
                coverSearchQuery = "Batman",
                publisher = "DC",
                section = "Movie Prep",
                subgroup = "The Dark Knight Trilogy",
                isCharacterHistory = false,
                isMovieGuide = true,
                movieReleaseBadge = "MOVIE ESSENTIALS",
                tags = listOf("DC", "Movies & TV", "Batman", "Noir"),
                items = listOf(
                    curatedItem(1, "Batman", "404", "DC", 1987, note = "Year One—direct blueprint for Batman Begins' Gotham and Gordon."),
                    curatedItem(2, "Secret Origins of the World's Greatest Super-Heroes", "1", "DC", 1989, note = "The Man Who Falls—Bruce Wayne's global training."),
                    curatedItem(3, "Batman: The Long Halloween", "1", "DC", 1996, note = "Harvey Dent, Gordon & Batman's rooftop alliance."),
                    curatedItem(4, "Batman: The Man Who Laughs", "1", "DC", 2005, note = "The Joker's terrifying first arrival in Gotham."),
                    curatedItem(5, "Batman: The Killing Joke", "1", "DC", 1988, note = "One bad day—philosophical heart of The Dark Knight."),
                    curatedItem(6, "Batman", "497", "DC", 1993, note = "Knightfall—Bane breaks the Bat."),
                    curatedItem(7, "Batman: No Man's Land", "1", "DC", 1999, note = "Walled-off Gotham inspiration for Rises."),
                    curatedItem(8, "Batman: The Dark Knight Returns", "1", "DC", 1986, note = "Retired Bruce Wayne returns to the cowl."),
                    curatedItem(9, "Batman: The Dark Knight Returns", "4", "DC", 1986, note = "Legacy and final symbol of hope."),
                ),
            ),
            buildCuratedPack(
                id = "curated-movie-infinity-saga",
                title = "The Infinity Saga: Comics Behind the Movies",
                subtitle = "Extremis, Winter Soldier, Civil War, Planet Hulk, Guardians & Thanos—the classic issues behind Phases 1–3.",
                whyRead = "A high-energy tour through the landmark Marvel runs that shaped the modern superhero blockbuster era—perfect for movie fans jumping into comics for the first time.",
                eraLabel = "1991–2013",
                vibeTag = "Movies & TV",
                accentColorHex = 0xFFEA580CL,
                coverSearchQuery = "Infinity Gauntlet",
                publisher = "Marvel",
                section = "Movie Prep",
                subgroup = "The Infinity Saga",
                isCharacterHistory = false,
                isMovieGuide = true,
                movieReleaseBadge = "MOVIE ESSENTIALS",
                tags = listOf("Marvel", "Movies & TV", "Avengers", "Mega Event"),
                items = listOf(
                    curatedItem(1, "Iron Man", "1", "Marvel", 2005, note = "Extremis—redefined Tony Stark for the modern screen."),
                    curatedItem(2, "Captain America", "1", "Marvel", 2005, note = "Ed Brubaker's espionage thriller introduces the Winter Soldier."),
                    curatedItem(3, "Captain America", "8", "Marvel", 2005, note = "The Winter Soldier's identity unmasked."),
                    curatedItem(4, "Civil War", "1", "Marvel", 2006, note = "Iron Man vs. Captain America splits Earth's heroes."),
                    curatedItem(5, "The Incredible Hulk", "92", "Marvel", 2006, note = "Planet Hulk—direct inspiration for Thor: Ragnarok."),
                    curatedItem(6, "Guardians of the Galaxy", "1", "Marvel", 2008, note = "Star-Lord, Gamora, Rocket, Groot & Drax assemble."),
                    curatedItem(7, "The Infinity Gauntlet", "1", "Marvel", 1991, note = "The Snap that shocked the universe."),
                    curatedItem(8, "The Infinity Gauntlet", "4", "Marvel", 1991, note = "Earth's heroes stand against Thanos."),
                    curatedItem(9, "Infinity", "1", "Marvel", 2013, note = "Thanos & the Black Order invade Earth."),
                    curatedItem(10, "Avengers", "1", "Marvel", 2012, note = "Go bigger—Hickman's expansive Avengers roster."),
                ),
            ),
            buildCuratedPack(
                id = "curated-movie-fantastic-four-first-steps",
                title = "Fantastic Four: First Steps — Galactus & Retro-Futurism",
                subtitle = "The Galactus Trilogy, Silver Surfer, retro-future optimism, and Marvel's First Family at their very best.",
                whyRead = "Captures the joyful space-age wonder and family heart behind Fantastic Four: First Steps—featuring Lee & Kirby's immortal Galactus Trilogy and modern sci-fi gems.",
                eraLabel = "1961–2022",
                vibeTag = "Movies & TV",
                accentColorHex = 0xFF0284C7L,
                coverSearchQuery = "Fantastic Four",
                publisher = "Marvel",
                section = "Movie Prep",
                subgroup = "Fantastic Four: First Steps",
                isCharacterHistory = false,
                isMovieGuide = true,
                movieReleaseBadge = "MOVIE ESSENTIALS",
                tags = listOf("Marvel", "Movies & TV", "Fantastic Four", "Cosmic"),
                items = listOf(
                    curatedItem(1, "Fantastic Four", "1", "Marvel", 1961, note = "The iconic cosmic-ray flight that started it all."),
                    curatedItem(2, "Fantastic Four", "48", "Marvel", 1966, note = "The Coming of Galactus & the Silver Surfer."),
                    curatedItem(3, "Fantastic Four", "49", "Marvel", 1966, note = "If This Be Doomsday!"),
                    curatedItem(4, "Fantastic Four", "50", "Marvel", 1966, note = "The Ultimate Nullifier turns back the Devourer of Worlds."),
                    curatedItem(5, "Fantastic Four", "51", "Marvel", 1966, note = "This Man... This Monster!—Ben Grimm's timeless classic."),
                    curatedItem(6, "Fantastic Four: Life Story", "1", "Marvel", 2021, note = "60s space-race retro-futurism at its finest."),
                    curatedItem(7, "Fantastic Four", "60", "Marvel", 2002, note = "Mark Waid & Mike Wieringo's joyful modern entry point."),
                    curatedItem(8, "Fantastic Four", "1", "Marvel", 2022, note = "Ryan North's clever, heartwarming sci-fi revival."),
                ),
            ),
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
            // =========================================================================
            // EXPANDED MARVEL EVENTS & CHARACTER HISTORIES
            // =========================================================================
            buildCuratedPack(
                id = "curated-civil-war",
                title = "Civil War: Whose Side Are You On?",
                subtitle = "Iron Man vs. Captain America—the Superhero Registration Act tears the Marvel Universe in two.",
                whyRead = "Mark Millar and Steve McNiven's explosive ideological clash turns lifelong allies into bitter rivals, delivering unforgettable twists including Spider-Man's live unmasking.",
                eraLabel = "2006–2007",
                vibeTag = "Mega Event",
                accentColorHex = 0xFFE62429L,
                coverSearchQuery = "Civil War",
                publisher = "Marvel",
                section = "Major Events",
                subgroup = "Marvel Events",
                isCharacterHistory = false,
                tags = listOf("Marvel", "Event", "Mega Event", "Essential"),
                items = listOf(
                    curatedItem(1, "Civil War", "1", "Marvel", 2006, note = "Tragedy in Stamford ignites the Superhuman Registration Act."),
                    curatedItem(2, "The Amazing Spider-Man", "532", "Marvel", 2006, note = "Peter Parker weighs Tony Stark's dangerous request."),
                    curatedItem(3, "Civil War", "2", "Marvel", 2006, note = "Spider-Man unmasks before the entire world."),
                    curatedItem(4, "The Amazing Spider-Man", "533", "Marvel", 2006, note = "The immediate fallout at Peter's front door."),
                    curatedItem(5, "Civil War", "3", "Marvel", 2006, note = "The first ambush—and a shocking return."),
                    curatedItem(6, "Civil War", "4", "Marvel", 2006, note = "The war claims its first major casualty."),
                    curatedItem(7, "Civil War", "5", "Marvel", 2006, note = "Spider-Man defects and runs for his life."),
                    curatedItem(8, "Civil War", "6", "Marvel", 2006, note = "Prison 42 erupts into an all-out superhuman brawl."),
                    curatedItem(9, "Civil War", "7", "Marvel", 2007, note = "Midtown Manhattan finale—and Captain America's choice."),
                    curatedItem(10, "Captain America", "25", "Marvel", 2007, note = "The Death of Captain America—an earth-shattering epilogue."),
                ),
            ),
            buildCuratedPack(
                id = "curated-infinity-gauntlet",
                title = "The Infinity Gauntlet: Thanos Ascendant",
                subtitle = "Six Gems, one snap, and half the universe gone—the cosmic event that defined modern Marvel.",
                whyRead = "Jim Starlin and George Pérez invent the ultimate cosmic stakes: watch Thanos outsmart the Elders of the Universe, seize godhood, and face Earth's desperate last stand.",
                eraLabel = "1990–1991",
                vibeTag = "Cosmic & Sci-Fi",
                accentColorHex = 0xFF9333EAL,
                coverSearchQuery = "Infinity Gauntlet",
                publisher = "Marvel",
                section = "Major Events",
                subgroup = "Marvel Events",
                isCharacterHistory = false,
                tags = listOf("Marvel", "Cosmic", "Mega Event", "Classic Origins"),
                items = listOf(
                    curatedItem(1, "Thanos Quest", "1", "Marvel", 1990, note = "Thanos schemes to steal the six Soul Gems from the Elders."),
                    curatedItem(2, "Thanos Quest", "2", "Marvel", 1990, note = "The Infinity Gauntlet is forged."),
                    curatedItem(3, "Silver Surfer", "44", "Marvel", 1990, note = "Norrin Radd discovers Thanos's terrifying new power."),
                    curatedItem(4, "The Infinity Gauntlet", "1", "Marvel", 1991, note = "The Snap—half of all life in the universe vanishes."),
                    curatedItem(5, "The Infinity Gauntlet", "2", "Marvel", 1991, note = "Adam Warlock rallies Earth's surviving heroes."),
                    curatedItem(6, "The Infinity Gauntlet", "3", "Marvel", 1991, note = "The impossible assault plan takes shape."),
                    curatedItem(7, "The Infinity Gauntlet", "4", "Marvel", 1991, note = "Earth's heroes make their iconic stand against a god."),
                    curatedItem(8, "The Infinity Gauntlet", "5", "Marvel", 1991, note = "Galactus, Eternity & the cosmic pantheon strike back."),
                    curatedItem(9, "The Infinity Gauntlet", "6", "Marvel", 1991, note = "Nebula claims the Gauntlet—final reckoning."),
                    curatedItem(10, "Warlock and the Infinity Watch", "1", "Marvel", 1992, note = "Dividing the six Infinity Gems across the cosmos."),
                ),
            ),
            buildCuratedPack(
                id = "curated-annihilation",
                title = "Annihilation: Cosmic Marvel Reborn",
                subtitle = "Annihilus floods the galaxy with the Annihilation Wave—and only Nova, Star-Lord & Drax stand in his way.",
                whyRead = "The gritty space-war masterpiece that resurrected cosmic Marvel and directly inspired the modern Guardians of the Galaxy. Zero Earth distractions—pure galactic warfare.",
                eraLabel = "2005–2008",
                vibeTag = "Cosmic & Sci-Fi",
                accentColorHex = 0xFF0284C7L,
                coverSearchQuery = "Annihilation",
                publisher = "Marvel",
                section = "Major Events",
                subgroup = "Cosmic Marvel",
                isCharacterHistory = false,
                tags = listOf("Marvel", "Cosmic", "Mega Event", "Sci-Fi"),
                items = listOf(
                    curatedItem(1, "Drax the Destroyer", "1", "Marvel", 2005, note = "Drax crashes on Earth and is reborn for war."),
                    curatedItem(2, "Annihilation: Prologue", "1", "Marvel", 2006, note = "Xandar falls in seconds—Richard Rider becomes the last Nova."),
                    curatedItem(3, "Annihilation: Nova", "1", "Marvel", 2006, note = "Nova inherits the full Nova Force and Worldmind."),
                    curatedItem(4, "Annihilation: Silver Surfer", "1", "Marvel", 2006, note = "Heralds of Galactus hunted across deep space."),
                    curatedItem(5, "Annihilation", "1", "Marvel", 2006, note = "The United Front takes shape against the Annihilation Wave."),
                    curatedItem(6, "Annihilation", "2", "Marvel", 2006, note = "Thanos makes an uneasy pact with Annihilus."),
                    curatedItem(7, "Annihilation", "4", "Marvel", 2006, note = "Drax fulfills his single-minded destiny."),
                    curatedItem(8, "Annihilation", "6", "Marvel", 2007, note = "Nova vs. Annihilus—one of Marvel's fiercest finales."),
                    curatedItem(9, "Annihilation: Conquest", "1", "Marvel", 2007, note = "The Phalanx strike the Kree Empire."),
                    curatedItem(10, "Guardians of the Galaxy", "1", "Marvel", 2008, note = "Star-Lord assembles the iconic modern Guardians squad."),
                ),
            ),
            buildCuratedPack(
                id = "curated-history-wolverine",
                title = "Wolverine: Weapon X to Old Man Logan",
                subtitle = "From his feral Hulk debut and samurai honor in Japan to Weapon X and the Wastelands.",
                whyRead = "Samurai romance, secret-lab horror, and post-apocalyptic western grit—every essential chapter that made Logan Marvel's toughest antihero.",
                eraLabel = "1974–2017",
                vibeTag = "Street-Level Noir",
                accentColorHex = 0xFFD97706L,
                coverSearchQuery = "Wolverine",
                publisher = "Marvel",
                section = "Character Histories",
                subgroup = "Wolverine",
                isCharacterHistory = true,
                tags = listOf("Marvel", "Wolverine", "X-Men", "Essential"),
                items = listOf(
                    curatedItem(1, "The Incredible Hulk", "181", "Marvel", 1974, note = "First full appearance—Logan clashes with the Hulk in Canada."),
                    curatedItem(2, "Wolverine", "1", "Marvel", 1982, note = "Chris Claremont & Frank Miller's legendary Japan miniseries."),
                    curatedItem(3, "Wolverine", "4", "Marvel", 1982, note = "Honor, Mariko, and the duel with Lord Shingen."),
                    curatedItem(4, "Marvel Comics Presents", "72", "Marvel", 1991, note = "Barry Windsor-Smith's haunting Weapon X origin begins."),
                    curatedItem(5, "Wolverine: Origin", "1", "Marvel", 2001, note = "Uncovering James Howlett's Victorian childhood."),
                    curatedItem(6, "Wolverine", "20", "Marvel", 2004, note = "Enemy of the State—Hydra brainwashes the ultimate assassin."),
                    curatedItem(7, "Wolverine", "66", "Marvel", 2008, note = "Old Man Logan—a road trip across supervillain-ruled America."),
                    curatedItem(8, "Wolverine: Old Man Logan Giant-Size", "1", "Marvel", 2009, note = "Logan pops his claws one last time."),
                    curatedItem(9, "Uncanny X-Force", "1", "Marvel", 2010, note = "Rick Remender's morally tangled black-ops mutant team."),
                    curatedItem(10, "Death of Wolverine", "1", "Marvel", 2014, note = "Without his healing factor, every enemy comes calling."),
                    curatedItem(11, "All-New Wolverine", "1", "Marvel", 2015, note = "Laura Kinney claims the mantle with heart and ferocity."),
                ),
            ),
            buildCuratedPack(
                id = "curated-history-thor",
                title = "Thor: The God Butcher to War of the Realms",
                subtitle = "Jason Aaron's sweeping seven-year Norse epic—three Thors, Gorr the God Butcher, and Jane Foster.",
                whyRead = "Heavy-metal fantasy meets mythic tragedy. Esad Ribic and Russell Dauterman deliver jaw-dropping art across one of the best modern superhero runs Marvel ever published.",
                eraLabel = "2012–2019",
                vibeTag = "Cosmic & Sci-Fi",
                accentColorHex = 0xFF0284C7L,
                coverSearchQuery = "Thor God of Thunder",
                publisher = "Marvel",
                section = "Character Histories",
                subgroup = "Thor",
                isCharacterHistory = true,
                tags = listOf("Marvel", "Thor", "Fantasy", "Modern Entry"),
                items = listOf(
                    curatedItem(1, "Thor: God of Thunder", "1", "Marvel", 2012, note = "Three Thors across time hunt Gorr the God Butcher."),
                    curatedItem(2, "Thor: God of Thunder", "6", "Marvel", 2013, note = "The heartbreaking origin of Gorr and the Necrosword."),
                    curatedItem(3, "Thor: God of Thunder", "9", "Marvel", 2013, note = "The Godbomb—young, present, and King Thor unite."),
                    curatedItem(4, "Thor: God of Thunder", "11", "Marvel", 2013, note = "Thunder across the cosmos—Godbomb finale."),
                    curatedItem(5, "Original Sin", "7", "Marvel", 2014, note = "Nick Fury's whisper leaves Odinson unworthy of Mjolnir."),
                    curatedItem(6, "Thor", "1", "Marvel", 2014, note = "A mysterious new hero lifts the hammer on the Moon."),
                    curatedItem(7, "The Mighty Thor", "1", "Marvel", 2015, note = "Jane Foster balances mortal illness with divine thunder."),
                    curatedItem(8, "The Mighty Thor", "705", "Marvel", 2018, note = "The Death of the Mighty Thor vs. Mangog."),
                    curatedItem(9, "War of the Realms", "1", "Marvel", 2019, note = "Malekith's armies invade Midgard in full force."),
                    curatedItem(10, "War of the Realms", "6", "Marvel", 2019, note = "Four Thors bring the seven-year saga to a thunderous close."),
                ),
            ),
            buildCuratedPack(
                id = "curated-history-moonknight",
                title = "Moon Knight: Fist of Khonshu",
                subtitle = "Bill Sienkiewicz, Warren Ellis, Jeff Lemire & Jed MacKay—surreal noir beneath a crescent moon.",
                whyRead = "A razor-sharp blend of John Wick rooftop brawls, psychological mystery, and ancient Egyptian myth—easy to jump into and totally unlike any other superhero book.",
                eraLabel = "1980–2023",
                vibeTag = "Street-Level Noir",
                accentColorHex = 0xFF475569L,
                coverSearchQuery = "Moon Knight",
                publisher = "Marvel",
                section = "Character Histories",
                subgroup = "Moon Knight",
                isCharacterHistory = true,
                tags = listOf("Marvel", "Moon Knight", "Noir", "Modern Entry"),
                items = listOf(
                    curatedItem(1, "Moon Knight", "1", "Marvel", 1980, note = "Doug Moench & Bill Sienkiewicz forge Marc Spector's origin."),
                    curatedItem(2, "Moon Knight", "1", "Marvel", 2006, note = "The Bottom—Marc hits rock bottom and rises again."),
                    curatedItem(3, "Moon Knight", "1", "Marvel", 2014, note = "Warren Ellis & Declan Shalvey introduce Mr. Knight."),
                    curatedItem(4, "Moon Knight", "5", "Marvel", 2014, note = "Scarlet—the iconic silent six-floor tenement Raid issue."),
                    curatedItem(5, "Moon Knight", "1", "Marvel", 2016, note = "Jeff Lemire's mind-bending asylum mystery begins."),
                    curatedItem(6, "Moon Knight", "14", "Marvel", 2017, note = "Marc, Steven & Jake confront Khonshu together."),
                    curatedItem(7, "Moon Knight", "1", "Marvel", 2021, note = "Jed MacKay opens the Midnight Mission for travelers of the night."),
                    curatedItem(8, "Moon Knight", "25", "Marvel", 2023, note = "The Black Spectre returns to strike the Mission."),
                    curatedItem(9, "Moon Knight", "30", "Marvel", 2023, note = "The Last Days of Moon Knight."),
                ),
            ),
            buildCuratedPack(
                id = "curated-history-venom",
                title = "Venom: Lethal Protector to King in Black",
                subtitle = "From Eddie Brock's 90s antihero chaos to Donny Cates's symbiote god Knull.",
                whyRead = "Starts as a scrappy Spider-Man rival and evolves into heavy-metal cosmic horror—Donny Cates & Ryan Stegman's modern run is pure adrenaline.",
                eraLabel = "1988–2021",
                vibeTag = "Modern Entry",
                accentColorHex = 0xFF1E293BL,
                coverSearchQuery = "Venom",
                publisher = "Marvel",
                section = "Character Histories",
                subgroup = "Venom",
                isCharacterHistory = true,
                tags = listOf("Marvel", "Venom", "Symbiote", "Modern Entry"),
                items = listOf(
                    curatedItem(1, "The Amazing Spider-Man", "300", "Marvel", 1988, note = "Eddie Brock & the symbiote become Venom."),
                    curatedItem(2, "Venom: Lethal Protector", "1", "Marvel", 1993, note = "Venom moves to San Francisco to become a brutal protector."),
                    curatedItem(3, "The Amazing Spider-Man", "361", "Marvel", 1992, note = "First full appearance of Carnage (Cletus Kasady)."),
                    curatedItem(4, "Venom", "1", "Marvel", 2011, note = "Flash Thompson bonds with the symbiote as Agent Venom."),
                    curatedItem(5, "Venom", "1", "Marvel", 2018, note = "Donny Cates & Ryan Stegman awaken an ancient symbiote god."),
                    curatedItem(6, "Venom", "3", "Marvel", 2018, note = "Knull—the King in Black—reveals the symbiotes' dark origin."),
                    curatedItem(7, "Absolute Carnage", "1", "Marvel", 2019, note = "Carnage hunts every former symbiote host on Earth."),
                    curatedItem(8, "Venom", "26", "Marvel", 2020, note = "Venom Beyond—Dylan Brock's hidden power."),
                    curatedItem(9, "King in Black", "1", "Marvel", 2020, note = "Knull shrouds Earth in living darkness."),
                    curatedItem(10, "King in Black", "5", "Marvel", 2021, note = "Eddie Brock's astonishing final transformation."),
                ),
            ),
            buildCuratedPack(
                id = "curated-history-fantasticfour",
                title = "Fantastic Four: Solve Everything",
                subtitle = "Lee & Kirby's Galactus Trilogy, Mark Waid's heart, Hickman's grand design & Ryan North's sci-fi fun.",
                whyRead = "Marvel's First Family is the beating heart of superhero sci-fi—equal parts warm family adventure, wild cosmic ideas, and Doctor Doom drama.",
                eraLabel = "1961–2022",
                vibeTag = "Cosmic & Sci-Fi",
                accentColorHex = 0xFF2563EBL,
                coverSearchQuery = "Fantastic Four",
                publisher = "Marvel",
                section = "Teams",
                subgroup = "Fantastic Four",
                isCharacterHistory = true,
                tags = listOf("Marvel", "Fantastic Four", "Sci-Fi", "Essential"),
                items = listOf(
                    curatedItem(1, "Fantastic Four", "1", "Marvel", 1961, note = "The cosmic ray flight that launched the Marvel Universe."),
                    curatedItem(2, "Fantastic Four", "48", "Marvel", 1966, note = "The Coming of Galactus & the Silver Surfer."),
                    curatedItem(3, "Fantastic Four", "49", "Marvel", 1966, note = "If This Be Doomsday!"),
                    curatedItem(4, "Fantastic Four", "50", "Marvel", 1966, note = "The Ultimate Nullifier turns back the Devourer of Worlds."),
                    curatedItem(5, "Fantastic Four", "51", "Marvel", 1966, note = "This Man... This Monster!—Ben Grimm's finest hour."),
                    curatedItem(6, "Fantastic Four", "60", "Marvel", 2002, note = "Mark Waid & Mike Wieringo's joyous modern jumping-on point."),
                    curatedItem(7, "Dark Reign: Fantastic Four", "1", "Marvel", 2009, note = "Jonathan Hickman introduces the Bridge to the Multiverse."),
                    curatedItem(8, "Fantastic Four", "570", "Marvel", 2009, note = "Solve Everything—Reed meets the Interdimensional Council of Reeds."),
                    curatedItem(9, "Fantastic Four", "587", "Marvel", 2011, note = "Three—Johnny Storm's unforgettable heroic stand."),
                    curatedItem(10, "Fantastic Four", "1", "Marvel", 2022, note = "Ryan North's clever, standalone road-trip sci-fi revival."),
                ),
            ),
            // =========================================================================
            // EXPANDED DC EVENTS & CHARACTER HISTORIES
            // =========================================================================
            buildCuratedPack(
                id = "curated-crisis-infinite-earths",
                title = "Crisis on Infinite Earths: Worlds Will Die",
                subtitle = "The Anti-Monitor erases entire universes—and every hero across DC's Multiverse rallies for survival.",
                whyRead = "Marv Wolfman and George Pérez invented the modern superhero crossover event, packed with legendary sacrifices and breathtaking panoramic spreads.",
                eraLabel = "1985–1986",
                vibeTag = "Mega Event",
                accentColorHex = 0xFF0476F2L,
                coverSearchQuery = "Crisis on Infinite Earths",
                publisher = "DC",
                section = "Major Events",
                subgroup = "DC Events",
                isCharacterHistory = false,
                tags = listOf("DC", "Crisis", "Mega Event", "Classic Origins"),
                items = listOf(
                    curatedItem(1, "Crisis on Infinite Earths", "1", "DC", 1985, note = "The Summoning—antimatter consumes Earth-Three."),
                    curatedItem(2, "Crisis on Infinite Earths", "2", "DC", 1985, note = "Time and Time Again—heroes scattered across eras."),
                    curatedItem(3, "Crisis on Infinite Earths", "4", "DC", 1985, note = "The Monitor falls as the Anti-Monitor rises."),
                    curatedItem(4, "Crisis on Infinite Earths", "7", "DC", 1985, note = "Beyond the Silent Night—Supergirl's iconic sacrifice."),
                    curatedItem(5, "Crisis on Infinite Earths", "8", "DC", 1985, note = "A Flash of the Lightning—Barry Allen's greatest run."),
                    curatedItem(6, "Crisis on Infinite Earths", "10", "DC", 1986, note = "Death at the Dawn of Time."),
                    curatedItem(7, "Crisis on Infinite Earths", "11", "DC", 1986, note = "Aftershock—one unified Earth awakens."),
                    curatedItem(8, "Crisis on Infinite Earths", "12", "DC", 1986, note = "Final Crisis—the dawn of modern DC continuity."),
                ),
            ),
            buildCuratedPack(
                id = "curated-flashpoint",
                title = "Flashpoint: The World That Broke",
                subtitle = "Barry Allen saves his mother—and wakes up in a fractured timeline where Thomas Wayne is Batman.",
                whyRead = "Fast, emotional, and full of jaw-dropping alternate-reality twists—from Wonder Woman vs. Aquaman to a darker, gun-toting Batman.",
                eraLabel = "2011",
                vibeTag = "Mega Event",
                accentColorHex = 0xFFDC2626L,
                coverSearchQuery = "Flashpoint",
                publisher = "DC",
                section = "Major Events",
                subgroup = "DC Events",
                isCharacterHistory = false,
                tags = listOf("DC", "Flash", "Mega Event", "Modern Entry"),
                items = listOf(
                    curatedItem(1, "The Flash", "9", "DC", 2011, note = "Road to Flashpoint—cracks appear in the Speed Force."),
                    curatedItem(2, "The Flash", "12", "DC", 2011, note = "Barry makes an impossible split-second choice."),
                    curatedItem(3, "Flashpoint", "1", "DC", 2011, note = "Barry wakes powerless in a world without the Justice League."),
                    curatedItem(4, "Flashpoint: Batman - Knight of Vengeance", "1", "DC", 2011, note = "Brian Azzarello's brutal portrait of Thomas Wayne as Batman."),
                    curatedItem(5, "Flashpoint", "2", "DC", 2011, note = "Recreating the lightning bolt in Wayne Manor."),
                    curatedItem(6, "Flashpoint", "3", "DC", 2011, note = "Rescuing an emaciated Kal-El from Project Superman."),
                    curatedItem(7, "Flashpoint", "4", "DC", 2011, note = "Atlantis and Themyscira bring Earth to the brink."),
                    curatedItem(8, "Flashpoint", "5", "DC", 2011, note = "Reverse-Flash reveals the truth—and Thomas Wayne's letter."),
                ),
            ),
            buildCuratedPack(
                id = "curated-history-wonderwoman",
                title = "Wonder Woman: Spirit of Truth to Absolute",
                subtitle = "George Pérez, Greg Rucka, Dead Earth, Historia & Absolute Wonder Woman.",
                whyRead = "Mythic Greek fantasy, fierce warrior grace, and towering compassion—these essential runs show why Diana is one of comics' greatest legends.",
                eraLabel = "1987–2024",
                vibeTag = "Classic Origins",
                accentColorHex = 0xFFD97706L,
                coverSearchQuery = "Wonder Woman",
                publisher = "DC",
                section = "Character Histories",
                subgroup = "Wonder Woman",
                isCharacterHistory = true,
                tags = listOf("DC", "Wonder Woman", "Mythology", "Essential"),
                items = listOf(
                    curatedItem(1, "Wonder Woman", "1", "DC", 1987, note = "George Pérez's definitive post-Crisis origin on Themyscira."),
                    curatedItem(2, "Wonder Woman: The Hiketeia", "1", "DC", 2002, note = "Greg Rucka pits Diana's sacred oath directly against Batman."),
                    curatedItem(3, "Wonder Woman", "195", "DC", 2003, note = "Rucka's acclaimed embassy & mythological politics run."),
                    curatedItem(4, "Wonder Woman", "1", "DC", 2011, note = "Brian Azzarello & Cliff Chiang's gripping Greek-gods thriller."),
                    curatedItem(5, "Wonder Woman", "2", "DC", 2016, note = "Wonder Woman: Year One—Nicola Scott's luminous modern origin."),
                    curatedItem(6, "Wonder Woman: Dead Earth", "1", "DC", 2019, note = "Daniel Warren Johnson's jaw-dropping post-apocalyptic epic."),
                    curatedItem(7, "Wonder Woman Historia: The Amazons", "1", "DC", 2021, note = "Eisner-winning painted mythology of the Amazons' creation."),
                    curatedItem(8, "Wonder Woman", "1", "DC", 2023, note = "Tom King & Daniel Sampere's high-stakes Outlaw Diana saga."),
                    curatedItem(9, "Absolute Wonder Woman", "1", "DC", 2024, note = "Kelly Thompson's Hell-raised witch-warrior reinvention."),
                ),
            ),
            buildCuratedPack(
                id = "curated-history-flash",
                title = "The Flash: Born to Run to Flash War",
                subtitle = "From the Silver Age multiverse to Mark Waid's Wally West classics and DC Rebirth.",
                whyRead = "No other hero balances joyful superhero heart, time-bending sci-fi, and legacy storytelling like the Scarlet Speedster.",
                eraLabel = "1956–2023",
                vibeTag = "Classic Origins",
                accentColorHex = 0xFFE62429L,
                coverSearchQuery = "The Flash",
                publisher = "DC",
                section = "Character Histories",
                subgroup = "Flash",
                isCharacterHistory = true,
                tags = listOf("DC", "Flash", "Speed Force", "Essential"),
                items = listOf(
                    curatedItem(1, "Showcase", "4", "DC", 1956, note = "Barry Allen gets struck by lightning—birth of the Silver Age."),
                    curatedItem(2, "The Flash", "123", "DC", 1961, note = "Flash of Two Worlds—Barry meets Jay Garrick on Earth-Two."),
                    curatedItem(3, "The Flash", "62", "DC", 1992, note = "Mark Waid's Born to Run—Wally West's unforgettable origin."),
                    curatedItem(4, "The Flash", "74", "DC", 1993, note = "The Return of Barry Allen—one of DC's best plot twists."),
                    curatedItem(5, "The Flash", "95", "DC", 1994, note = "Terminal Velocity—discovering the Speed Force."),
                    curatedItem(6, "The Flash", "197", "DC", 2003, note = "Geoff Johns's Blitz—Hunter Zolomon becomes Zoom."),
                    curatedItem(7, "The Flash: Rebirth", "1", "DC", 2009, note = "Barry Allen returns to the modern DC Universe."),
                    curatedItem(8, "DC Universe: Rebirth", "1", "DC", 2016, note = "Wally West races back from the Speed Force to restore hope."),
                    curatedItem(9, "The Flash", "47", "DC", 2018, note = "Flash War—Barry Allen vs. Wally West."),
                ),
            ),
            buildCuratedPack(
                id = "curated-history-nightwing",
                title = "Nightwing: Leaping Into the Light",
                subtitle = "Dick Grayson steps out of Batman's shadow—from The Judas Contract to Tom Taylor's Eisner winner.",
                whyRead = "Pure kinetic acrobatics, charm, and heart. Tom Taylor and Bruno Redondo's modern Blüdhaven run (including the continuous-page issue #87) is pure visual magic.",
                eraLabel = "1984–2024",
                vibeTag = "Modern Entry",
                accentColorHex = 0xFF0284C7L,
                coverSearchQuery = "Nightwing",
                publisher = "DC",
                section = "Character Histories",
                subgroup = "Nightwing",
                isCharacterHistory = true,
                tags = listOf("DC", "Nightwing", "Bat-Family", "Modern Entry"),
                items = listOf(
                    curatedItem(1, "Tales of the Teen Titans", "44", "DC", 1984, note = "The Judas Contract—Dick Grayson debuts as Nightwing."),
                    curatedItem(2, "Nightwing", "1", "DC", 1996, note = "Chuck Dixon moves Dick to the gritty city of Blüdhaven."),
                    curatedItem(3, "Batman and Robin", "1", "DC", 2009, note = "Dick Grayson steps up as Batman alongside Damian Wayne."),
                    curatedItem(4, "Grayson", "1", "DC", 2014, note = "Agent 37—globe-trotting superspy thrills."),
                    curatedItem(5, "Nightwing", "1", "DC", 2016, note = "Better Than Batman kicks off the Rebirth era."),
                    curatedItem(6, "Nightwing", "78", "DC", 2021, note = "Leaping Into the Light—Tom Taylor & Bruno Redondo's masterpiece begins."),
                    curatedItem(7, "Nightwing", "87", "DC", 2021, note = "Get Grayson—the Eisner-winning continuous single-shot issue!"),
                    curatedItem(8, "Nightwing", "100", "DC", 2023, note = "The Titans make Blüdhaven their new home."),
                ),
            ),
            buildCuratedPack(
                id = "curated-dceased",
                title = "DCeased: The Anti-Life Outbreak",
                subtitle = "A corrupted Anti-Life Equation spreads through screens—and no hero is safe.",
                whyRead = "Tom Taylor turns a wild horror premise into a genuinely moving, edge-of-your-seat page-turner where every death hurts and every heroic sacrifice hits hard.",
                eraLabel = "2019–2020",
                vibeTag = "Mega Event",
                accentColorHex = 0xFF16A34AL,
                coverSearchQuery = "DCeased",
                publisher = "DC",
                section = "Major Events",
                subgroup = "DC Events",
                isCharacterHistory = false,
                tags = listOf("DC", "Horror", "Mega Event", "Modern Entry"),
                items = listOf(
                    curatedItem(1, "DCeased", "1", "DC", 2019, note = "Patient Zero—the techno-organic virus goes global in minutes."),
                    curatedItem(2, "DCeased", "2", "DC", 2019, note = "Gotham and Metropolis fall into chaos."),
                    curatedItem(3, "DCeased", "3", "DC", 2019, note = "Lois, Jon & Damian fight to survive."),
                    curatedItem(4, "DCeased", "4", "DC", 2019, note = "The survivors build arks for humanity's last hope."),
                    curatedItem(5, "DCeased", "5", "DC", 2019, note = "Superman faces an unstoppable infected threat."),
                    curatedItem(6, "DCeased", "6", "DC", 2019, note = "The final battle for Earth—and a new generation rises."),
                    curatedItem(7, "DCeased: Unkillables", "1", "DC", 2020, note = "Red Hood, Deathstroke & villains protect an orphanage."),
                    curatedItem(8, "DCeased: Dead Planet", "1", "DC", 2020, note = "Five years later—a distress signal draws the new Justice League back."),
                ),
            ),
            // =========================================================================
            // EXPANDED INDIE, DARK HORSE, STAR WARS & IDW ESSENTIALS
            // =========================================================================
            buildCuratedPack(
                id = "curated-watchmen",
                title = "Watchmen: Who Watches the Watchmen?",
                subtitle = "A murdered vigilante, a ticking Doomsday Clock, and the 12-issue masterpiece that changed comics forever.",
                whyRead = "Alan Moore and Dave Gibbons's razor-sharp murder mystery reads like a classic literary thriller—completely self-contained, zero prior knowledge required.",
                eraLabel = "1986–1987",
                vibeTag = "Street-Level Noir",
                accentColorHex = 0xFFEAB308L,
                coverSearchQuery = "Watchmen",
                publisher = "DC",
                section = "Creator Runs",
                subgroup = "Watchmen",
                isCharacterHistory = false,
                tags = listOf("DC", "Noir", "Classic Origins", "Essential"),
                items = listOf(
                    curatedItem(1, "Watchmen", "1", "DC", 1986, note = "At Midnight, All the Agents—Rorschach investigates the Comedian's murder."),
                    curatedItem(2, "Watchmen", "2", "DC", 1986, note = "Absent Friends—echoes of the Minutemen."),
                    curatedItem(3, "Watchmen", "3", "DC", 1986, note = "The Judge of All the Earth—Doctor Manhattan leaves Earth."),
                    curatedItem(4, "Watchmen", "4", "DC", 1986, note = "Watchmaker—Jon Osterman's nonlinear origin on Mars."),
                    curatedItem(5, "Watchmen", "5", "DC", 1987, note = "Fearful Symmetry—famous mirror-layout chapter."),
                    curatedItem(6, "Watchmen", "6", "DC", 1987, note = "The Abyss Gazes Also—inside Rorschach's mind."),
                    curatedItem(7, "Watchmen", "9", "DC", 1987, note = "The Darkness of Mere Being—Silk Spectre on Mars."),
                    curatedItem(8, "Watchmen", "11", "DC", 1987, note = "Look on My Works, Ye Mighty...—Karnak's chilling reveal."),
                    curatedItem(9, "Watchmen", "12", "DC", 1987, note = "A Stronger Loving World—nothing ever ends."),
                ),
            ),
            buildCuratedPack(
                id = "curated-saga",
                title = "Saga: Forbidden Love Across the Galaxy",
                subtitle = "Two soldiers from warring alien worlds flee across the cosmos with their newborn daughter.",
                whyRead = "Brian K. Vaughan and Fiona Staples blend Star Wars scale with wildly funny, heartbreaking family drama—easily the most beloved creator-owned comic of the 21st century.",
                eraLabel = "2012–Present",
                vibeTag = "Cosmic & Sci-Fi",
                accentColorHex = 0xFF0F8A43L,
                coverSearchQuery = "Saga",
                publisher = "Image",
                section = "Creator Runs",
                subgroup = "Saga",
                isCharacterHistory = false,
                tags = listOf("Image", "Sci-Fi", "Modern Entry", "Staff Pick"),
                items = listOf(
                    curatedItem(1, "Saga", "1", "Image", 2012, note = "Hazel is born—Alana and Marko go on the run."),
                    curatedItem(2, "Saga", "6", "Image", 2012, note = "Blasting off Cleave aboard a living rocketship."),
                    curatedItem(3, "Saga", "12", "Image", 2013, note = "Prince Robot IV closes in on Quietus."),
                    curatedItem(4, "Saga", "18", "Image", 2014, note = "Escape from the lighthouse—a brutal turning point."),
                    curatedItem(5, "Saga", "24", "Image", 2014, note = "Gardenia—family fractured across space."),
                    curatedItem(6, "Saga", "36", "Image", 2016, note = "Hazel's kindergarten prison break."),
                    curatedItem(7, "Saga", "42", "Image", 2017, note = "The War for Phang reaches its devastating climax."),
                    curatedItem(8, "Saga", "54", "Image", 2018, note = "The unforgettable halfway cliffhanger."),
                    curatedItem(9, "Saga", "55", "Image", 2022, note = "The triumphant return for the second half of the epic."),
                ),
            ),
            buildCuratedPack(
                id = "curated-hellboy",
                title = "Hellboy: Seed of Destruction to Hell",
                subtitle = "Mike Mignola's gothic folklore masterpiece—summoned to end the world, choosing to save it instead.",
                whyRead = "Unmatched shadow-drenched artwork, eerie European folktales, and dry deadpan humor. Start with Seed of Destruction and get pulled into one of comics' richest universes.",
                eraLabel = "1994–2016",
                vibeTag = "Street-Level Noir",
                accentColorHex = 0xFFDC2626L,
                coverSearchQuery = "Hellboy",
                publisher = "Dark Horse",
                section = "Character Histories",
                subgroup = "Hellboy",
                isCharacterHistory = true,
                tags = listOf("Dark Horse", "Hellboy", "Horror", "Essential"),
                items = listOf(
                    curatedItem(1, "Hellboy: Seed of Destruction", "1", "Dark Horse", 1994, note = "1944 summoning & Rasputin's return."),
                    curatedItem(2, "Hellboy: Wake the Devil", "1", "Dark Horse", 1996, note = "Vampires, iron maidens, and Hellboy's hidden destiny."),
                    curatedItem(3, "Hellboy: The Chained Coffin", "1", "Dark Horse", 1998, note = "Classic folklore short stories including Pancakes."),
                    curatedItem(4, "Hellboy: Conqueror Worm", "1", "Dark Horse", 2001, note = "Lobster Johnson & a spaceborne Lovecraftian terror."),
                    curatedItem(5, "Hellboy: The Crooked Man", "1", "Dark Horse", 2008, note = "Richard Corben illustrates an eerie Appalachian ghost story."),
                    curatedItem(6, "Hellboy: Darkness Calls", "1", "Dark Horse", 2007, note = "Baba Yaga drags Hellboy into mythic fairy-tale war."),
                    curatedItem(7, "Hellboy: The Wild Hunt", "1", "Dark Horse", 2008, note = "Giants, Arthurian bloodlines, and the Blood Queen."),
                    curatedItem(8, "Hellboy: The Storm", "1", "Dark Horse", 2010, note = "The final clash with Nimue begins."),
                    curatedItem(9, "Hellboy in Hell", "1", "Dark Horse", 2012, note = "Mike Mignola returns to draw Hellboy's quiet, haunting afterlife."),
                    curatedItem(10, "Hellboy in Hell", "10", "Dark Horse", 2016, note = "For Whom the Bell Tolls—a poetic finale."),
                ),
            ),
            buildCuratedPack(
                id = "curated-starwars-vader",
                title = "Star Wars: Darth Vader — Dark Lord of the Sith",
                subtitle = "Charles Soule & Kieron Gillen chart Vader's terrifying rise right after Revenge of the Sith and A New Hope.",
                whyRead = "The single greatest modern Star Wars comic run—witness Vader bleed his red kyber crystal, hunt surviving Jedi, and prove why the entire galaxy fears his breathing.",
                eraLabel = "2015–2018",
                vibeTag = "Cosmic & Sci-Fi",
                accentColorHex = 0xFFF59E0BL,
                coverSearchQuery = "Darth Vader",
                publisher = "Star Wars",
                section = "Character Histories",
                subgroup = "Darth Vader",
                isCharacterHistory = true,
                tags = listOf("Star Wars", "Darth Vader", "Sci-Fi", "Modern Entry"),
                items = listOf(
                    curatedItem(1, "Darth Vader", "1", "Marvel", 2017, note = "Seconds after Episode III—Vader hunts a Jedi to forge his crimson saber."),
                    curatedItem(2, "Darth Vader", "5", "Marvel", 2017, note = "Bleeding the kyber crystal on Mustafar."),
                    curatedItem(3, "Darth Vader", "12", "Marvel", 2018, note = "Jocasta Nu's last stand inside the Jedi Archives."),
                    curatedItem(4, "Darth Vader", "18", "Marvel", 2018, note = "Burning Seas—Vader vs. the Jedi on Mon Cala."),
                    curatedItem(5, "Darth Vader", "25", "Marvel", 2018, note = "Fortress Vader—vision through the Dark Side portal."),
                    curatedItem(6, "Darth Vader", "1", "Marvel", 2015, note = "After the Death Star falls, Vader hires Doctor Aphra."),
                    curatedItem(7, "Star Wars: Vader Down", "1", "Marvel", 2015, note = "\"All I am surrounded by is fear. And dead men.\""),
                    curatedItem(8, "Darth Vader", "25", "Marvel", 2016, note = "Vader reclaims his rightful place at the Emperor's side."),
                ),
            ),
            buildCuratedPack(
                id = "curated-tmnt-idw",
                title = "Teenage Mutant Ninja Turtles: The IDW Saga",
                subtitle = "100+ issues of sharp ninja drama blending Mirage grit, classic villains, and The Last Ronin.",
                whyRead = "Widely hailed as the definitive Turtles storytelling—emotional brotherhood, Shredder & Krang power struggles, and the bestselling dystopian classic The Last Ronin.",
                eraLabel = "2011–2020",
                vibeTag = "Modern Entry",
                accentColorHex = 0xFF06B6D4L,
                coverSearchQuery = "Teenage Mutant Ninja Turtles",
                publisher = "IDW",
                section = "Teams",
                subgroup = "Teenage Mutant Ninja Turtles",
                isCharacterHistory = true,
                tags = listOf("IDW", "TMNT", "Action", "Modern Entry"),
                items = listOf(
                    curatedItem(1, "Teenage Mutant Ninja Turtles", "1", "IDW", 2011, note = "Change Is Constant—reincarnated brothers searching for Raphael."),
                    curatedItem(2, "Teenage Mutant Ninja Turtles", "5", "IDW", 2011, note = "The secret feudal Japan origin of Splinter and the Turtles."),
                    curatedItem(3, "Teenage Mutant Ninja Turtles", "12", "IDW", 2012, note = "Shredder returns to New York City."),
                    curatedItem(4, "Teenage Mutant Ninja Turtles", "21", "IDW", 2013, note = "City Fall—the Foot Clan captures Leonardo."),
                    curatedItem(5, "Teenage Mutant Ninja Turtles", "44", "IDW", 2015, note = "Attack on Technodrome—shocking fallout for Donatello."),
                    curatedItem(6, "Teenage Mutant Ninja Turtles", "50", "IDW", 2015, note = "Vengeance—Splinter vs. Shredder in a showdown for the ages."),
                    curatedItem(7, "Teenage Mutant Ninja Turtles", "73", "IDW", 2017, note = "The Trial of Krang across Dimension X."),
                    curatedItem(8, "Teenage Mutant Ninja Turtles", "100", "IDW", 2019, note = "City at War—milestone finale of Tom Waltz's 100-issue epic."),
                    curatedItem(9, "Teenage Mutant Ninja Turtles: The Last Ronin", "1", "IDW", 2020, note = "One lone surviving Turtle seeks justice in future NYC."),
                ),
            ),
        )
    }
}
