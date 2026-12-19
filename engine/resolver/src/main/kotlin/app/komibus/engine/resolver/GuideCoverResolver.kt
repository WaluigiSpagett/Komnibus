package app.komibus.engine.resolver

import app.komibus.core.database.dao.EntryDao
import app.komibus.core.database.dao.PullListDao
import app.komibus.core.database.dao.ReadingGuideDao
import app.komibus.core.database.dao.WorkDao
import app.komibus.source.api.SourceRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Resolves real comic cover artwork for Reading Guides (Browse Catalog, My Guides,
 * Guide Detail hero banners, and Home Active Reading Guides):
 * 1. First checks any comic the user already chose/bound in the guide.
 * 2. Next checks the user's Library/cached works in Room (instant).
 * 3. Next checks cached live Pull List releases (instant, 600+ covers).
 * 4. Finally queries enabled sources (e.g. BatCave / Komga / Mihon extensions) for the first issue's series.
 */
@Singleton
class GuideCoverResolver @Inject constructor(
    private val readingGuideDao: ReadingGuideDao,
    private val entryDao: EntryDao,
    private val workDao: WorkDao,
    private val pullListDao: PullListDao,
    private val sourceRegistry: SourceRegistry,
) {
    private val memoryCache = ConcurrentHashMap<String, String>()
    private val missedQueries = ConcurrentHashMap.newKeySet<String>()

    fun cachedCoverForQuery(query: String): String? {
        val key = normalizeKey(query)
        return memoryCache[key]
    }

    suspend fun ensureGuideCover(guideId: String): String? = withContext(Dispatchers.IO) {
        val guide = readingGuideDao.observeGuide(guideId).first() ?: return@withContext null
        if (!guide.coverUrl.isNullOrBlank()) return@withContext guide.coverUrl

        val items = readingGuideDao.observeGuideItems(guideId).first()
        if (items.isEmpty()) return@withContext null

        // 1. Prefer the cover of the first chosen/bound comic in the guide!
        for (item in items) {
            val boundId = item.boundEntryId ?: continue
            val entry = entryDao.getById(boundId) ?: continue
            val work = workDao.observeWork(entry.workId).first()
            val url = work?.coverUrl?.takeIf { isValidCoverUrl(it) }
            if (url != null) {
                readingGuideDao.updateCoverUrl(guideId, url)
                return@withContext url
            }
        }

        // 2. Otherwise resolve from the first issues' series titles or guide title
        val candidates = buildList {
            items.take(3).forEach { add(it.canonical.seriesTitle) }
            add(guide.title.substringBefore(':').substringBefore('(').trim())
        }.distinct()
        val resolved = candidates.firstNotNullOfOrNull { resolveCoverForSeries(it) }
        if (!resolved.isNullOrBlank()) {
            readingGuideDao.updateCoverUrl(guideId, resolved)
        }
        resolved
    }

    private fun isValidCoverUrl(url: String?): Boolean {
        val u = url?.trim() ?: return false
        return (u.startsWith("https://") || u.startsWith("http://") || u.startsWith("content://") || u.startsWith("file://")) &&
            u.length > 10
    }

    suspend fun bindCoverFromWorkIfMissing(guideId: String, workId: String, fallbackCoverUrl: String? = null) =
        withContext(Dispatchers.IO) {
            val guide = readingGuideDao.observeGuide(guideId).first() ?: return@withContext
            val url = fallbackCoverUrl?.takeIf { it.isNotBlank() }
                ?: workDao.observeWork(workId).first()?.coverUrl?.takeIf { it.isNotBlank() }
                ?: return@withContext
            if (guide.coverUrl.isNullOrBlank()) {
                readingGuideDao.updateCoverUrl(guideId, url)
            }
        }

    suspend fun resolveCoverForSeries(seriesTitle: String): String? = withContext(Dispatchers.IO) {
        val cleaned = seriesTitle.trim()
        if (cleaned.isEmpty()) return@withContext null
        val key = normalizeKey(cleaned)
        memoryCache[key]?.let { return@withContext it }
        if (key in missedQueries) return@withContext null

        // Tier 1: Local Room Works (instant)
        val works = runCatching { workDao.getAll() }.getOrDefault(emptyList())
        val workMatch = works
            .asSequence()
            .filter { isValidCoverUrl(it.coverUrl) }
            .map { it to titleScore(key, normalizeKey(it.title)) }
            .filter { it.second >= 0.65f }
            .maxByOrNull { it.second }
            ?.first
        val workCover = workMatch?.coverUrl?.takeIf { isValidCoverUrl(it) }
        if (workCover != null) {
            memoryCache[key] = workCover
            return@withContext workCover
        }

        // Tier 2: Cached live Pull List releases (instant)
        val releases = runCatching { pullListDao.observeReleases().first() }.getOrDefault(emptyList())
        val releaseMatch = releases
            .asSequence()
            .filter { isValidCoverUrl(it.coverUrl) }
            .map { it to titleScore(key, normalizeKey(it.canonical.seriesTitle)) }
            .filter { it.second >= 0.72f }
            .maxByOrNull { it.second }
            ?.first
        val releaseCover = releaseMatch?.coverUrl?.takeIf { isValidCoverUrl(it) }
        if (releaseCover != null) {
            memoryCache[key] = releaseCover
            return@withContext releaseCover
        }

        // Tier 3: Installed remote/local sources (prioritize English comic sources)
        val sources = sourceRegistry.sources.value
            .sortedByDescending { src ->
                val n = src.name.lowercase()
                when {
                    n.contains("batcave") || n.contains("readcomics") || n.contains("getcomics") -> 3
                    src.language.equals("en", ignoreCase = true) -> 2
                    else -> 1
                }
            }
            .take(2)

        for (src in sources) {
            val found = runCatching {
                src.search(cleaned, page = 1).items
                    .asSequence()
                    .filter { isValidCoverUrl(it.coverUrl) }
                    .map { it to titleScore(key, normalizeKey(it.title)) }
                    .filter { it.second >= 0.55f }
                    .maxByOrNull { it.second }
                    ?.first
                    ?.coverUrl
            }.getOrNull()
            if (isValidCoverUrl(found)) {
                memoryCache[key] = found!!
                return@withContext found
            }
        }

        missedQueries += key
        null
    }

    private fun normalizeKey(raw: String): String =
        raw.lowercase()
            .replace(Regex("\\([^)]*\\)"), " ")
            .replace(Regex("^the\\s+"), "")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()

    private fun titleScore(query: String, candidate: String): Float {
        if (query.isBlank() || candidate.isBlank()) return 0f
        if (query == candidate) return 1f
        if (candidate.startsWith(query) || query.startsWith(candidate)) return 0.88f
        val qTokens = query.split(' ').filter { it.length > 1 }.toSet()
        val cTokens = candidate.split(' ').filter { it.length > 1 }.toSet()
        if (qTokens.isEmpty() || cTokens.isEmpty()) return 0f
        val overlap = qTokens.intersect(cTokens).size.toFloat()
        return overlap / maxOf(qTokens.size, cTokens.size)
    }
}
