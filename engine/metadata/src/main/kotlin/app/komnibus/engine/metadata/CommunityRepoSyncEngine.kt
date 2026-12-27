package app.komnibus.engine.metadata

import app.komnibus.core.database.dao.PullListDao
import app.komnibus.core.database.dao.ReadingGuideDao
import app.komnibus.core.database.dao.SubscribedRepoDao
import app.komnibus.core.database.entity.PullReleaseItemEntity
import app.komnibus.core.database.entity.ReadingGuideEntity
import app.komnibus.core.database.entity.ReadingGuideItemEntity
import app.komnibus.core.database.entity.toDomain
import app.komnibus.core.model.RepoKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Syncs open static JSON repositories for:
 * 1. Community Metadata & Weekly Release Calendars (`RepoKind.COMMUNITY_METADATA`)
 * 2. Portable Cross-Series Reading Guide Packs (`RepoKind.READING_GUIDES`)
 */
@Singleton
class CommunityRepoSyncEngine @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val repoDao: SubscribedRepoDao,
    private val pullListDao: PullListDao,
    private val readingGuideDao: ReadingGuideDao,
    private val builtInCalendarFetcher: BuiltInCalendarFetcher,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun rematchCachedReleases(): Int = withContext(Dispatchers.IO) {
        val rules = pullListDao.observeRules().first().map { it.toDomain() }
        val existing = pullListDao.observeReleases().first()
        if (existing.isEmpty()) return@withContext 0
        val rulesById = rules.associateBy { it.id }
        val rematched = existing.map { entity ->
            val syntheticDto = WeeklyReleaseDto(
                id = entity.id,
                title = entity.title,
                seriesTitle = entity.canonical.seriesTitle,
                startYear = entity.canonical.startYear,
                publisher = entity.canonical.publisher,
                issueNumber = entity.canonical.issueNumber,
                releaseDateIso = entity.releaseDateIso,
                coverUrl = entity.coverUrl,
                aliases = entity.canonical.aliases,
            )
            val updated = PullRuleMatcher.toPullReleaseItem(syntheticDto, rules)
            val existingRule = entity.matchedRuleId?.let { rulesById[it] }
            val preservedRuleId = if (
                updated.matchedRuleId == null &&
                existingRule != null &&
                (existingRule.kind == app.komnibus.core.model.PullRuleKind.CHARACTER ||
                    existingRule.kind == app.komnibus.core.model.PullRuleKind.CREATOR)
            ) {
                existingRule.id
            } else {
                updated.matchedRuleId
            }
            entity.copy(matchedRuleId = preservedRuleId)
        }
        pullListDao.upsertReleases(rematched)
        rematched.count { it.matchedRuleId != null }
    }

    suspend fun syncMetadataRepos(): Int = withContext(Dispatchers.IO) {
        val rules = pullListDao.observeRules().first().map { it.toDomain() }
        val existingById = pullListDao.observeReleases().first().associateBy { it.id }
        var totalImported = 0

        // 1. Prune expired releases older than 30 days so the live calendar stays crisp
        runCatching {
            val cutoff = java.time.LocalDate.now().minusDays(30).toString()
            pullListDao.deleteReleasesBefore(cutoff)
        }

        // 2. Built-in live calendar (League of Comic Geeks NCBD + AniList Releasing Manga/Manhwa)
        runCatching {
            val liveReleases = builtInCalendarFetcher.fetchLiveReleases()
            if (liveReleases.isNotEmpty()) {
                val entities = liveReleases.map { dto ->
                    val item = PullRuleMatcher.toPullReleaseItem(dto, rules)
                    val prev = existingById[item.id]
                    PullReleaseItemEntity(
                        id = item.id,
                        canonical = item.canonical,
                        title = item.title,
                        coverUrl = item.coverUrl ?: prev?.coverUrl,
                        releaseDateIso = item.releaseDateIso,
                        matchedRuleId = item.matchedRuleId,
                        resolvedEntryId = prev?.resolvedEntryId ?: item.resolvedEntryId,
                        isRead = prev?.isRead ?: item.isRead,
                    )
                }
                pullListDao.upsertReleases(entities)
                totalImported += entities.size
            }
        }

        // 3. Any additional user-subscribed custom Community Metadata repos
        val repos = repoDao.observeByKind(RepoKind.COMMUNITY_METADATA).first().filter { it.enabled }
        for (repo in repos) {
            runCatching {
                val raw = fetchString(repo.indexUrl)
                val releases = parseReleasesOrIndex(raw, repo.indexUrl)
                val entities = releases.map { dto ->
                    val item = PullRuleMatcher.toPullReleaseItem(dto, rules)
                    val prev = existingById[item.id]
                    PullReleaseItemEntity(
                        id = item.id,
                        canonical = item.canonical,
                        title = item.title,
                        coverUrl = item.coverUrl ?: prev?.coverUrl,
                        releaseDateIso = item.releaseDateIso,
                        matchedRuleId = item.matchedRuleId,
                        resolvedEntryId = prev?.resolvedEntryId ?: item.resolvedEntryId,
                        isRead = prev?.isRead ?: item.isRead,
                    )
                }
                pullListDao.upsertReleases(entities)
                totalImported += entities.size
            }
        }
        totalImported
    }

    suspend fun syncReadingGuideRepos(): Int = withContext(Dispatchers.IO) {
        val repos = repoDao.observeByKind(RepoKind.READING_GUIDES).first().filter { it.enabled }
        var importedCount = 0
        for (repo in repos) {
            runCatching {
                val raw = fetchString(repo.indexUrl)
                val packs = parseReadingGuidesJson(raw)
                packs.forEach { pack ->
                    persistGuidePack(pack, repoId = repo.id)
                    importedCount++
                }
            }
        }
        importedCount
    }

    suspend fun importGuideJson(rawJson: String, repoId: String = "manual"): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val packs = parseReadingGuidesJson(rawJson)
            require(packs.isNotEmpty()) { "No valid reading guides found in JSON." }
            packs.forEach { persistGuidePack(it, repoId = repoId) }
            packs.size
        }
    }

    suspend fun importGuidePack(pack: ReadingGuidePackDto, repoId: String = "builtin") = withContext(Dispatchers.IO) {
        persistGuidePack(pack, repoId = repoId)
    }

    internal fun parseReadingGuidesJson(rawJson: String): List<ReadingGuidePackDto> {
        val trimmed = rawJson.trim()
        // Support either a Repo Index ({ "guides": [...] }), a JSON array of packs, or a single guide pack
        runCatching {
            val index = json.decodeFromString<ReadingGuideRepoIndexDto>(trimmed)
            if (index.guides.isNotEmpty()) return index.guides
        }
        runCatching {
            return json.decodeFromString<List<ReadingGuidePackDto>>(trimmed)
        }
        return listOf(json.decodeFromString<ReadingGuidePackDto>(trimmed))
    }

    private fun parseReleasesOrIndex(rawJson: String, indexUrl: String): List<WeeklyReleaseDto> {
        runCatching {
            val feed = json.decodeFromString<WeeklyReleaseFeedDto>(rawJson)
            if (feed.releases.isNotEmpty()) return feed.releases
        }
        val repo = json.decodeFromString<CommunityMetadataRepoDto>(rawJson)
        val releasesUrl = repo.weeklyReleasesUrl ?: return emptyList()
        val resolved = if (releasesUrl.startsWith("http://") || releasesUrl.startsWith("https://")) {
            releasesUrl
        } else {
            "${indexUrl.substringBeforeLast('/')}/${releasesUrl.trimStart('/')}"
        }
        val releasesRaw = fetchString(resolved)
        return json.decodeFromString<WeeklyReleaseFeedDto>(releasesRaw).releases
    }

    private suspend fun persistGuidePack(pack: ReadingGuidePackDto, repoId: String) {
        val existingGuide = readingGuideDao.observeGuide(pack.id).first()
        val existingItems = readingGuideDao.observeGuideItems(pack.id).first().associateBy { it.id }

        readingGuideDao.upsertGuide(
            ReadingGuideEntity(
                id = pack.id,
                repoId = repoId,
                title = pack.title,
                subtitle = pack.subtitle,
                coverUrl = pack.coverUrl,
                tags = pack.tags,
                isPinned = existingGuide?.isPinned ?: false,
                currentOrderIndex = existingGuide?.currentOrderIndex ?: 0,
                totalItems = pack.items.size,
                completedItems = existingGuide?.completedItems ?: 0,
            ),
        )

        val items = pack.items.sortedBy { it.order }.map { dto ->
            val itemId = "${pack.id}::${dto.order}"
            val prev = existingItems[itemId]
            ReadingGuideItemEntity(
                id = itemId,
                guideId = pack.id,
                orderIndex = dto.order,
                tier = dto.tier,
                canonical = dto.canonical,
                note = dto.note,
                boundEntryId = prev?.boundEntryId,
                isCompleted = prev?.isCompleted ?: false,
            )
        }
        readingGuideDao.upsertItems(items)
        readingGuideDao.recomputeProgress(pack.id)
    }

    private fun fetchString(url: String): String {
        val req = Request.Builder().url(url).build()
        okHttpClient.newCall(req).execute().use { resp ->
            check(resp.isSuccessful) { "HTTP ${resp.code} fetching $url" }
            return resp.body?.string().orEmpty()
        }
    }
}
