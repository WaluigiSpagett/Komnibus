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
    val path: String,
    val downloadUrl: String,
    val isCuratedOffline: Boolean = false,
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
 * Built-in searchable catalog of 1,700+ community comic reading orders powered by
 * the open-source `DieselTech/CBL-ReadingLists` repository on GitHub, plus curated
 * offline starter essentials so browsing works instantaneously even without network.
 */
@Singleton
class BuiltInGuidesDirectory @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val syncEngine: CommunityRepoSyncEngine,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val cacheFile: File by lazy { File(context.cacheDir, "cbl_directory_cache.json") }

    fun getCuratedOfflineEntries(): List<GuideDirectoryEntry> =
        CURATED_PACKS.map { (entry, _) -> entry }

    /**
     * Loads the full directory (curated essentials + 1,700+ GitHub CBL reading lists).
     * Uses a 24-hour on-disk cache so searching is instant and avoids GitHub API rate limits.
     */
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
                // Fall back to stale disk cache if available, otherwise surface error while UI still shows curated guides.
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

        internal fun parseGitHubTreeJson(rawJson: String): List<GuideDirectoryEntry> {
            val parser = Json { ignoreUnknownKeys = true }
            val response = parser.decodeFromString<GitHubTreeResponseDto>(rawJson)
            return response.tree
                .asSequence()
                .filter { it.type == "blob" && it.path.endsWith(".cbl", ignoreCase = true) }
                .mapNotNull { node -> toDirectoryEntry(node.path) }
                .sortedWith(compareBy<GuideDirectoryEntry> { publisherPriority(it.publisher) }.thenBy { it.title.lowercase() })
                .toList()
        }

        internal fun toDirectoryEntry(path: String): GuideDirectoryEntry? {
            val segments = path.split('/').filter { it.isNotBlank() }
            if (segments.isEmpty()) return null
            val fileName = segments.last()
            val rawPublisher = if (segments.size >= 2) segments.first() else "Indie"
            val publisher = normalizePublisher(rawPublisher)
            val category = when {
                segments.size >= 3 -> segments.subList(1, segments.size - 1).joinToString(" › ")
                else -> "Reading Order"
            }
            val displayTitle = CblReadingListParser.cleanDisplayTitle(fileName)
            if (displayTitle.isBlank()) return null

            val encodedPath = segments.joinToString("/") { segment ->
                URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
            }

            return GuideDirectoryEntry(
                id = "cbl-${sha1Short(path)}",
                title = displayTitle,
                publisher = publisher,
                category = category,
                path = path,
                downloadUrl = "$RAW_BASE_URL$encodedPath",
                isCuratedOffline = false,
                subtitle = "$publisher • $category",
            )
        }

        private fun normalizePublisher(raw: String): String = when {
            raw.equals("DC", ignoreCase = true) || raw.equals("DC Comics", ignoreCase = true) -> "DC"
            raw.equals("Marvel", ignoreCase = true) || raw.equals("Marvel Comics", ignoreCase = true) -> "Marvel"
            raw.equals("Image", ignoreCase = true) || raw.equals("Image Comics", ignoreCase = true) -> "Image"
            raw.contains("Dark Horse", ignoreCase = true) -> "Dark Horse"
            raw.contains("Boom", ignoreCase = true) -> "Boom! Studios"
            raw.equals("IDW", ignoreCase = true) || raw.contains("IDW", ignoreCase = true) -> "IDW"
            raw.contains("Archie", ignoreCase = true) -> "Archie"
            raw.contains("Valiant", ignoreCase = true) -> "Valiant"
            raw.contains("Dynamite", ignoreCase = true) -> "Dynamite"
            raw.contains("Master", ignoreCase = true) || raw.contains("Other", ignoreCase = true) -> "Indie & Crossovers"
            else -> raw
        }

        private fun publisherPriority(publisher: String): Int = when (publisher) {
            "Marvel" -> 0
            "DC" -> 1
            "Image" -> 2
            "Dark Horse" -> 3
            "Boom! Studios" -> 4
            "IDW" -> 5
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

        internal val CURATED_PACKS: List<Pair<GuideDirectoryEntry, ReadingGuidePackDto>> = listOf(
            run {
                val items = listOf(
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
                )
                val pack = ReadingGuidePackDto(
                    id = "curated-hox-pox",
                    title = "House of X / Powers of X (Complete)",
                    subtitle = "Jonathan Hickman's complete 12-issue alternating X-Men relaunch",
                    tags = listOf("Marvel", "Event", "X-Men", "Essential"),
                    items = items,
                )
                GuideDirectoryEntry(
                    id = pack.id,
                    title = pack.title,
                    publisher = "Marvel",
                    category = "Essential Starter",
                    path = pack.id,
                    downloadUrl = "",
                    isCuratedOffline = true,
                    issueCountHint = items.size,
                    subtitle = pack.subtitle,
                ) to pack
            },
            run {
                val items = listOf(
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
                )
                val pack = ReadingGuidePackDto(
                    id = "curated-absolute-dc",
                    title = "Absolute DC Universe (Starter Order)",
                    subtitle = "DC's 2024–2025 Absolute line kickoff across Batman, Wonder Woman, Superman & Flash",
                    tags = listOf("DC", "Absolute", "Essential"),
                    items = items,
                )
                GuideDirectoryEntry(
                    id = pack.id,
                    title = pack.title,
                    publisher = "DC",
                    category = "Essential Starter",
                    path = pack.id,
                    downloadUrl = "",
                    isCuratedOffline = true,
                    issueCountHint = items.size,
                    subtitle = pack.subtitle,
                ) to pack
            },
            run {
                val items = listOf(
                    curatedItem(1, "Ultimate Invasion", "1", "Marvel", 2023, note = "The Maker reshapes Earth-6160."),
                    curatedItem(2, "Ultimate Invasion", "2", "Marvel", 2023),
                    curatedItem(3, "Ultimate Invasion", "3", "Marvel", 2023),
                    curatedItem(4, "Ultimate Invasion", "4", "Marvel", 2023),
                    curatedItem(5, "Ultimate Universe", "1", "Marvel", 2023, note = "One-shot launching the new Ultimate line."),
                    curatedItem(6, "Ultimate Spider-Man", "1", "Marvel", 2024, note = "Married Peter Parker chooses his destiny."),
                    curatedItem(7, "Ultimate Black Panther", "1", "Marvel", 2024),
                    curatedItem(8, "Ultimate X-Men", "1", "Marvel", 2024),
                    curatedItem(9, "The Ultimates", "1", "Marvel", 2024, note = "Iron Lad and Doom rebuild Earth's heroes."),
                )
                val pack = ReadingGuidePackDto(
                    id = "curated-ultimate-2024",
                    title = "New Ultimate Universe (Earth-6160)",
                    subtitle = "Ultimate Invasion into Ultimate Spider-Man, Black Panther, X-Men & The Ultimates",
                    tags = listOf("Marvel", "Ultimate", "Essential"),
                    items = items,
                )
                GuideDirectoryEntry(
                    id = pack.id,
                    title = pack.title,
                    publisher = "Marvel",
                    category = "Essential Starter",
                    path = pack.id,
                    downloadUrl = "",
                    isCuratedOffline = true,
                    issueCountHint = items.size,
                    subtitle = pack.subtitle,
                ) to pack
            },
            run {
                val items = listOf(
                    curatedItem(1, "Batman", "404", "DC", 1987, note = "Batman: Year One Part 1"),
                    curatedItem(2, "Batman", "405", "DC", 1987, note = "Batman: Year One Part 2"),
                    curatedItem(3, "Batman", "406", "DC", 1987, note = "Batman: Year One Part 3"),
                    curatedItem(4, "Batman", "407", "DC", 1987, note = "Batman: Year One Part 4"),
                    curatedItem(5, "Batman: The Man Who Laughs", "1", "DC", 2005, tier = GuideItemTier.TIE_IN, note = "First encounter with the Joker."),
                    curatedItem(6, "Batman: The Long Halloween", "1", "DC", 1996, note = "Holiday Killer mystery begins."),
                    curatedItem(7, "Batman: The Long Halloween", "2", "DC", 1996),
                    curatedItem(8, "Batman: The Long Halloween", "3", "DC", 1996),
                    curatedItem(9, "Batman: Dark Victory", "1", "DC", 1999, note = "Direct sequel introducing Robin."),
                )
                val pack = ReadingGuidePackDto(
                    id = "curated-batman-early",
                    title = "Batman: Year One → Long Halloween",
                    subtitle = "Essential early-career Dark Knight saga",
                    tags = listOf("DC", "Batman", "Essential"),
                    items = items,
                )
                GuideDirectoryEntry(
                    id = pack.id,
                    title = pack.title,
                    publisher = "DC",
                    category = "Essential Starter",
                    path = pack.id,
                    downloadUrl = "",
                    isCuratedOffline = true,
                    issueCountHint = items.size,
                    subtitle = pack.subtitle,
                ) to pack
            },
            run {
                val items = listOf(
                    curatedItem(1, "Civil War", "1", "Marvel", 2006, note = "The Stamford tragedy ignites the Registration Act."),
                    curatedItem(2, "The Amazing Spider-Man", "532", "Marvel", 2006, tier = GuideItemTier.TIE_IN),
                    curatedItem(3, "Civil War", "2", "Marvel", 2006, note = "Spider-Man unmasks live on television."),
                    curatedItem(4, "The Amazing Spider-Man", "533", "Marvel", 2006, tier = GuideItemTier.TIE_IN),
                    curatedItem(5, "Civil War", "3", "Marvel", 2006, note = "First clash — Iron Man vs Captain America."),
                    curatedItem(6, "Civil War", "4", "Marvel", 2006),
                    curatedItem(7, "Civil War", "5", "Marvel", 2006),
                    curatedItem(8, "Civil War", "6", "Marvel", 2006),
                    curatedItem(9, "Civil War", "7", "Marvel", 2006, note = "Final battle in Manhattan."),
                )
                val pack = ReadingGuidePackDto(
                    id = "curated-civil-war",
                    title = "Marvel Civil War (Core Event)",
                    subtitle = "Mark Millar & Steve McNiven's iconic hero-vs-hero crossover",
                    tags = listOf("Marvel", "Event", "Essential"),
                    items = items,
                )
                GuideDirectoryEntry(
                    id = pack.id,
                    title = pack.title,
                    publisher = "Marvel",
                    category = "Essential Starter",
                    path = pack.id,
                    downloadUrl = "",
                    isCuratedOffline = true,
                    issueCountHint = items.size,
                    subtitle = pack.subtitle,
                ) to pack
            },
            run {
                val items = listOf(
                    curatedItem(1, "Secret Wars", "1", "Marvel", 2015, note = "The final incursion destroys Earth-616 and Earth-1610."),
                    curatedItem(2, "Secret Wars", "2", "Marvel", 2015, note = "Welcome to Battleworld."),
                    curatedItem(3, "Secret Wars", "3", "Marvel", 2015),
                    curatedItem(4, "Secret Wars", "4", "Marvel", 2015),
                    curatedItem(5, "Secret Wars", "5", "Marvel", 2015),
                    curatedItem(6, "Secret Wars", "6", "Marvel", 2015),
                    curatedItem(7, "Secret Wars", "7", "Marvel", 2015),
                    curatedItem(8, "Secret Wars", "8", "Marvel", 2015),
                    curatedItem(9, "Secret Wars", "9", "Marvel", 2015, note = "Everything lives."),
                )
                val pack = ReadingGuidePackDto(
                    id = "curated-secret-wars-2015",
                    title = "Secret Wars (2015)",
                    subtitle = "Jonathan Hickman & Esad Ribic's Battleworld epic",
                    tags = listOf("Marvel", "Event", "Essential"),
                    items = items,
                )
                GuideDirectoryEntry(
                    id = pack.id,
                    title = pack.title,
                    publisher = "Marvel",
                    category = "Essential Starter",
                    path = pack.id,
                    downloadUrl = "",
                    isCuratedOffline = true,
                    issueCountHint = items.size,
                    subtitle = pack.subtitle,
                ) to pack
            },
        )
    }
}
