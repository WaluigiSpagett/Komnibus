package app.komnibus.engine.resolver

import app.komnibus.core.database.KomnibusTransactionRunner
import app.komnibus.core.database.dao.EntryDao
import app.komnibus.core.database.dao.ReadingGuideDao
import app.komnibus.core.database.dao.WorkDao
import app.komnibus.core.database.entity.toDomain
import app.komnibus.core.database.entity.toEntity
import app.komnibus.core.model.CanonicalIssueRef
import app.komnibus.core.model.DownloadState
import app.komnibus.core.model.Entry
import app.komnibus.core.model.PublicationStatus
import app.komnibus.core.model.Work
import app.komnibus.core.model.stableEntryId
import app.komnibus.core.model.stableWorkId
import app.komnibus.source.api.EntryStub
import app.komnibus.source.api.SourceRegistry
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

data class MigrationCandidate(
    val sourceId: String,
    val sourceName: String,
    val sourceLanguage: String,
    val workKey: String,
    val title: String,
    val coverUrl: String?,
    val publisher: String?,
    val startYear: Int?,
    val similarity: Float,
)

data class MigrationOptions(
    val copyReadProgress: Boolean = true,
    val copyReadingMode: Boolean = true,
    val rebindReadingGuides: Boolean = true,
    val removeOldWork: Boolean = true,
)

data class MigrationResult(
    val oldWorkId: String,
    val newWorkId: String,
    val newSourceId: String,
    val newWorkKey: String,
    val newTitle: String,
    val totalTargetEntries: Int,
    val matchedEntriesCount: Int,
    val readEntriesTransferred: Int,
    val guideBindingsUpdated: Int,
)

data class BatchMigrationProgress(
    val completedCount: Int,
    val totalCount: Int,
    val currentTitle: String,
    val succeededCount: Int,
    val skippedCount: Int,
)

data class BatchMigrationItemOutcome(
    val workId: String,
    val title: String,
    val succeeded: Boolean,
    val targetSourceName: String? = null,
    val readTransferred: Int = 0,
    val reason: String? = null,
)

data class BatchMigrationSummary(
    val totalCount: Int,
    val succeededCount: Int,
    val skippedCount: Int,
    val totalReadTransferred: Int,
    val outcomes: List<BatchMigrationItemOutcome>,
)

/**
 * Pure deterministic matcher that maps old library entries to a target source's entry list
 * by chapter/issue number first and normalized title fallback second.
 */
object MigrationEntryMatcher {

    fun matchEntries(
        oldEntries: List<Entry>,
        targetStubs: List<EntryStub>,
    ): Map<String, Entry> {
        if (oldEntries.isEmpty() || targetStubs.isEmpty()) return emptyMap()

        // Prefer entries with read progress when multiple scanlators share the same chapter number.
        val prioritizedOld = oldEntries.sortedWith(
            compareByDescending<Entry> { it.isRead }
                .thenByDescending { it.lastPageRead }
                .thenByDescending { it.lastReadAtEpochMs ?: 0L },
        )

        val oldWithNumber = prioritizedOld.mapNotNull { entry ->
            val num = effectiveNumber(entry.number, entry.title) ?: return@mapNotNull null
            num to entry
        }
        val oldByNormalizedTitle = linkedMapOf<String, Entry>()
        for (entry in prioritizedOld) {
            val norm = TitleAndIssueMatcher.normalizeTitle(entry.title)
            if (norm.isNotEmpty() && norm !in oldByNormalizedTitle) {
                oldByNormalizedTitle[norm] = entry
            }
        }

        val matches = linkedMapOf<String, Entry>()
        for (stub in targetStubs) {
            val targetNum = effectiveNumber(stub.number, stub.title)
            val byNumber = if (targetNum != null) {
                oldWithNumber.firstOrNull { (oldNum, _) -> abs(oldNum - targetNum) < 0.001f }?.second
            } else {
                null
            }
            if (byNumber != null) {
                matches[stub.sourceKey] = byNumber
                continue
            }

            val normTarget = TitleAndIssueMatcher.normalizeTitle(stub.title)
            if (normTarget.isNotEmpty()) {
                oldByNormalizedTitle[normTarget]?.let { matched ->
                    matches[stub.sourceKey] = matched
                }
            }
        }
        return matches
    }

    internal fun effectiveNumber(explicitNumber: Float?, title: String): Float? {
        if (explicitNumber != null && explicitNumber >= 0f) return explicitNumber
        return TitleAndIssueMatcher.parseNumericIssue(title)
    }
}

/**
 * Transfers a saved Library comic/manga from one source to another, carrying over:
 * - Library membership & original added date
 * - Per-issue/chapter read flags, page progress, Smart Panel index, and last-read timestamps
 * - Per-work reading mode override
 * - Reading Guide entry bindings
 */
@Singleton
class SourceMigrationEngine @Inject constructor(
    private val sourceRegistry: SourceRegistry,
    private val workDao: WorkDao,
    private val entryDao: EntryDao,
    private val readingGuideDao: ReadingGuideDao,
    private val transactionRunner: KomnibusTransactionRunner,
) {
    suspend fun searchCandidates(
        sourceWork: Work,
        customQuery: String? = null,
        targetSourceIds: Set<String>? = null,
    ): List<MigrationCandidate> = coroutineScope {
        val query = customQuery?.trim()?.takeIf { it.isNotEmpty() } ?: sourceWork.title.trim()
        if (query.isEmpty()) return@coroutineScope emptyList()

        val canonicalRef = CanonicalIssueRef(
            seriesTitle = query,
            publisher = sourceWork.publisher,
            startYear = sourceWork.startYear,
            issueNumber = "1",
            aliases = listOf(sourceWork.title).filter { !it.equals(query, ignoreCase = true) },
        )

        val candidateSources = if (!targetSourceIds.isNullOrEmpty()) {
            sourceRegistry.sources.value.filter { it.id in targetSourceIds }
        } else {
            // Avoid flooding 70+ non-English multi-language sub-sources (e.g. MangaDex locales) when searching All Sources.
            val all = sourceRegistry.sources.value
            val preferred = all.filter {
                it.language.equals("en", ignoreCase = true) ||
                    it.language.equals("all", ignoreCase = true) ||
                    it.id == sourceWork.sourceId
            }
            preferred.ifEmpty { all }.take(20)
        }

        candidateSources.map { source ->
            async {
                withTimeoutOrNull(7_000L) {
                    runCatching {
                        val page = source.search(query, page = 1)
                        page.items
                            .filterNot { stub ->
                                source.id == sourceWork.sourceId && stub.sourceKey == sourceWork.sourceKey
                            }
                            .take(8)
                            .map { stub ->
                                MigrationCandidate(
                                    sourceId = source.id,
                                    sourceName = source.name,
                                    sourceLanguage = source.language,
                                    workKey = stub.sourceKey,
                                    title = stub.title,
                                    coverUrl = stub.coverUrl,
                                    publisher = null,
                                    startYear = null,
                                    similarity = TitleAndIssueMatcher.titleSimilarity(stub.title, canonicalRef),
                                )
                            }
                    }.getOrDefault(emptyList())
                }.orEmpty()
            }
        }.awaitAll()
            .flatten()
            .distinctBy { it.sourceId to it.workKey }
            .sortedWith(
                compareByDescending<MigrationCandidate> { it.similarity }
                    .thenBy {
                        when {
                            it.sourceLanguage.equals("en", ignoreCase = true) -> 0
                            it.sourceLanguage.equals("all", ignoreCase = true) -> 1
                            else -> 2
                        }
                    }
                    .thenBy { it.title.lowercase() },
            )
    }

    suspend fun migrateWork(
        sourceWorkId: String,
        target: MigrationCandidate,
        options: MigrationOptions = MigrationOptions(),
    ): Result<MigrationResult> = runCatching {
        val oldWork = workDao.observeWork(sourceWorkId).firstOrNull()?.toDomain()
            ?: error("Source comic is no longer in your library.")
        val oldEntries = entryDao.observeEntriesForWork(sourceWorkId).first().map { it.toDomain() }

        val targetSource = sourceRegistry.getSourceById(target.sourceId)
            ?: error("Target source '${target.sourceName}' is not installed or enabled.")

        val details = runCatching { targetSource.getWorkDetails(target.workKey) }.getOrNull()
        val remoteEntries = targetSource.getEntries(target.workKey)
        if (remoteEntries.isEmpty() && oldEntries.isNotEmpty()) {
            error("Target source '${target.sourceName}' returned no issues/chapters for '${target.title}'. Migration aborted to protect your progress.")
        }

        val newWorkId = stableWorkId(target.sourceId, target.workKey)
        val existingTargetWork = workDao.observeWork(newWorkId).firstOrNull()?.toDomain()
        val existingTargetEntries = entryDao.observeEntriesForWork(newWorkId).first()
            .map { it.toDomain() }
            .associateBy { it.sourceKey }

        val now = System.currentTimeMillis()
        val mergedWork = Work(
            id = newWorkId,
            sourceId = target.sourceId,
            sourceKey = target.workKey,
            title = details?.title?.takeIf { it.isNotBlank() }
                ?: target.title.ifBlank { oldWork.title },
            format = details?.formatHint ?: existingTargetWork?.format ?: oldWork.format,
            coverUrl = details?.coverUrl?.takeIf { it.isNotBlank() }
                ?: target.coverUrl?.takeIf { it.isNotBlank() }
                ?: existingTargetWork?.coverUrl
                ?: oldWork.coverUrl,
            summary = details?.summary?.takeIf { it.isNotBlank() }
                ?: existingTargetWork?.summary
                ?: oldWork.summary,
            publisher = details?.publisher?.takeIf { it.isNotBlank() }
                ?: target.publisher?.takeIf { it.isNotBlank() }
                ?: existingTargetWork?.publisher
                ?: oldWork.publisher,
            startYear = details?.startYear
                ?: target.startYear
                ?: existingTargetWork?.startYear
                ?: oldWork.startYear,
            authors = details?.authors?.takeIf { it.isNotEmpty() }
                ?: existingTargetWork?.authors?.takeIf { it.isNotEmpty() }
                ?: oldWork.authors,
            artists = details?.artists?.takeIf { it.isNotEmpty() }
                ?: existingTargetWork?.artists?.takeIf { it.isNotEmpty() }
                ?: oldWork.artists,
            characters = details?.characters?.takeIf { it.isNotEmpty() }
                ?: existingTargetWork?.characters?.takeIf { it.isNotEmpty() }
                ?: oldWork.characters,
            genres = details?.genres?.takeIf { it.isNotEmpty() }
                ?: existingTargetWork?.genres?.takeIf { it.isNotEmpty() }
                ?: oldWork.genres,
            status = when {
                details != null && details.status != PublicationStatus.UNKNOWN -> details.status
                existingTargetWork != null && existingTargetWork.status != PublicationStatus.UNKNOWN -> existingTargetWork.status
                else -> oldWork.status
            },
            readingModeOverride = if (options.copyReadingMode) {
                oldWork.readingModeOverride ?: existingTargetWork?.readingModeOverride
            } else {
                existingTargetWork?.readingModeOverride
            },
            inLibrary = true,
            addedAtEpochMs = minOf(oldWork.addedAtEpochMs, existingTargetWork?.addedAtEpochMs ?: now),
            updatedAtEpochMs = now,
        )

        val matchedByTargetKey = MigrationEntryMatcher.matchEntries(oldEntries, remoteEntries)
        var readTransferred = 0
        val guideRebinds = mutableListOf<Pair<String, String>>()

        val mergedEntries = remoteEntries.map { stub ->
            val prevTarget = existingTargetEntries[stub.sourceKey]
            val newEntryId = prevTarget?.id ?: stableEntryId(newWorkId, stub.sourceKey)
            val matchedOld = matchedByTargetKey[stub.sourceKey]

            if (matchedOld != null) {
                guideRebinds += matchedOld.id to newEntryId
            }

            val carryRead = options.copyReadProgress && matchedOld != null
            val mergedIsRead = (prevTarget?.isRead == true) || (carryRead && matchedOld!!.isRead)
            val mergedLastPage = if (carryRead) {
                maxOf(prevTarget?.lastPageRead ?: 0, matchedOld!!.lastPageRead)
            } else {
                prevTarget?.lastPageRead ?: 0
            }
            val mergedTotalPages = if (carryRead) {
                maxOf(prevTarget?.totalPages ?: 0, matchedOld!!.totalPages)
            } else {
                prevTarget?.totalPages ?: 0
            }
            val mergedLastPanel = if (carryRead) {
                maxOf(prevTarget?.lastPanelIndex ?: 0, matchedOld!!.lastPanelIndex)
            } else {
                prevTarget?.lastPanelIndex ?: 0
            }
            val mergedLastReadAt = listOfNotNull(
                prevTarget?.lastReadAtEpochMs,
                if (carryRead) matchedOld?.lastReadAtEpochMs else null,
            ).maxOrNull()

            if (carryRead && (matchedOld!!.isRead || matchedOld.lastPageRead > 0)) {
                readTransferred++
            }

            Entry(
                id = newEntryId,
                workId = newWorkId,
                sourceKey = stub.sourceKey,
                title = stub.title.ifBlank { prevTarget?.title ?: stub.sourceKey },
                number = stub.number ?: prevTarget?.number ?: matchedOld?.number,
                type = stub.type,
                scanlatorOrImprint = stub.scanlatorOrImprint ?: prevTarget?.scanlatorOrImprint,
                isRead = mergedIsRead,
                lastPageRead = mergedLastPage,
                totalPages = mergedTotalPages,
                lastPanelIndex = mergedLastPanel,
                downloadState = prevTarget?.downloadState ?: DownloadState.NOT_DOWNLOADED,
                publishedAtEpochMs = stub.publishedAtEpochMs ?: prevTarget?.publishedAtEpochMs,
                lastReadAtEpochMs = mergedLastReadAt,
            ).toEntity()
        }

        transactionRunner.runInTransaction {
            workDao.upsert(mergedWork.toEntity())
            if (mergedEntries.isNotEmpty()) {
                entryDao.upsertAll(mergedEntries)
            }
            if (options.rebindReadingGuides) {
                for ((oldEntryId, newEntryId) in guideRebinds) {
                    if (oldEntryId != newEntryId) {
                        readingGuideDao.rebindEntry(oldEntryId, newEntryId)
                    }
                }
            }
            if (options.removeOldWork && oldWork.id != newWorkId) {
                workDao.deleteById(oldWork.id)
            }
        }

        MigrationResult(
            oldWorkId = oldWork.id,
            newWorkId = newWorkId,
            newSourceId = mergedWork.sourceId,
            newWorkKey = mergedWork.sourceKey,
            newTitle = mergedWork.title,
            totalTargetEntries = mergedEntries.size,
            matchedEntriesCount = matchedByTargetKey.size,
            readEntriesTransferred = readTransferred,
            guideBindingsUpdated = if (options.rebindReadingGuides) guideRebinds.size else 0,
        )
    }

    /**
     * Migrates multiple saved library works in sequence, auto-matching each comic to the highest-confidence
     * candidate on the chosen target source(s) and preserving read progress, reading mode, and guide links.
     */
    suspend fun batchMigrateWorks(
        workIds: List<String>,
        targetSourceIds: Set<String> = emptySet(),
        minSimilarity: Float = 0.65f,
        options: MigrationOptions = MigrationOptions(),
        onProgress: (BatchMigrationProgress) -> Unit = {},
    ): BatchMigrationSummary {
        val uniqueIds = workIds.distinct()
        val outcomes = mutableListOf<BatchMigrationItemOutcome>()
        var succeeded = 0
        var skipped = 0
        var totalReadTransferred = 0

        for ((index, workId) in uniqueIds.withIndex()) {
            val work = workDao.observeWork(workId).firstOrNull()?.toDomain()
            if (work == null) {
                skipped++
                outcomes += BatchMigrationItemOutcome(
                    workId = workId,
                    title = workId,
                    succeeded = false,
                    reason = "Not found in library",
                )
                continue
            }

            onProgress(
                BatchMigrationProgress(
                    completedCount = index,
                    totalCount = uniqueIds.size,
                    currentTitle = work.title,
                    succeededCount = succeeded,
                    skippedCount = skipped,
                ),
            )

            val cleanQuery = work.title
                .replace(Regex("\\s*\\((?:19|20)\\d{2}(?:-\\d{0,4})?\\)\\s*$"), "")
                .trim()
                .ifEmpty { work.title }

            val candidates = searchCandidates(
                sourceWork = work,
                customQuery = cleanQuery,
                targetSourceIds = targetSourceIds.ifEmpty { null },
            ).filter { candidate ->
                // When auto-matching across all sources, prefer moving to a DIFFERENT source
                if (targetSourceIds.isEmpty()) candidate.sourceId != work.sourceId else true
            }

            val best = candidates.firstOrNull { it.similarity >= minSimilarity }
            if (best == null) {
                skipped++
                outcomes += BatchMigrationItemOutcome(
                    workId = work.id,
                    title = work.title,
                    succeeded = false,
                    reason = "No confident match found",
                )
                continue
            }

            val migrated = migrateWork(
                sourceWorkId = work.id,
                target = best,
                options = options,
            )
            if (migrated.isSuccess) {
                val res = migrated.getOrThrow()
                succeeded++
                totalReadTransferred += res.readEntriesTransferred
                outcomes += BatchMigrationItemOutcome(
                    workId = res.newWorkId,
                    title = work.title,
                    succeeded = true,
                    targetSourceName = best.sourceName,
                    readTransferred = res.readEntriesTransferred,
                )
            } else {
                skipped++
                outcomes += BatchMigrationItemOutcome(
                    workId = work.id,
                    title = work.title,
                    succeeded = false,
                    reason = migrated.exceptionOrNull()?.message ?: "Migration error",
                )
            }
        }

        onProgress(
            BatchMigrationProgress(
                completedCount = uniqueIds.size,
                totalCount = uniqueIds.size,
                currentTitle = "Done",
                succeededCount = succeeded,
                skippedCount = skipped,
            ),
        )

        return BatchMigrationSummary(
            totalCount = uniqueIds.size,
            succeededCount = succeeded,
            skippedCount = skipped,
            totalReadTransferred = totalReadTransferred,
            outcomes = outcomes,
        )
    }
}
