package app.komnibus.engine.resolver

import app.komnibus.core.database.dao.EntryDao
import app.komnibus.core.database.dao.WorkDao
import app.komnibus.core.model.CanonicalIssueRef
import app.komnibus.source.api.ComicSource
import app.komnibus.source.api.SourceCapability
import app.komnibus.source.api.SourceRegistry
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

data class ResolvedIssueCandidate(
    val sourceId: String,
    val sourceName: String,
    val workKey: String,
    val workTitle: String,
    val entryKey: String,
    val entryTitle: String,
    val confidence: Float,
    val isLocalOrLibrary: Boolean,
    val existingWorkId: String? = null,
    val existingEntryId: String? = null,
    val coverUrl: String? = null,
)

/**
 * Deterministic cross-source waterfall resolver for Reading Guides and Pull Lists:
 * 1. Existing in-library Room entries (instant, offline-friendly)
 * 2. Installed local/offline sources (`OFFLINE_LOCAL`)
 * 3. Self-hosted & extension sources searched lazily in parallel
 */
@Singleton
class SmartSourceResolver @Inject constructor(
    private val workDao: WorkDao,
    private val entryDao: EntryDao,
    private val sourceRegistry: SourceRegistry,
) {
    suspend fun resolve(
        ref: CanonicalIssueRef,
        minTitleSimilarity: Float = 0.65f,
    ): List<ResolvedIssueCandidate> = coroutineScope {
        val candidates = mutableListOf<ResolvedIssueCandidate>()

        // 1. Check existing library works & entries in Room first
        val libraryWorks = workDao.observeLibrary().first()
        for (work in libraryWorks) {
            val sim = TitleAndIssueMatcher.titleSimilarity(work.title, ref)
            if (sim < minTitleSimilarity) continue
            val entries = entryDao.observeEntriesForWork(work.id).first()
            val matchedEntry = entries.firstOrNull { entry ->
                TitleAndIssueMatcher.issueMatches(entry.title, entry.number, ref.issueNumber)
            }
            if (matchedEntry != null) {
                candidates += ResolvedIssueCandidate(
                    sourceId = work.sourceId,
                    sourceName = "In Library",
                    workKey = work.sourceKey,
                    workTitle = work.title,
                    entryKey = matchedEntry.sourceKey,
                    entryTitle = matchedEntry.title,
                    confidence = (sim + 0.15f).coerceAtMost(1f),
                    isLocalOrLibrary = true,
                    existingWorkId = work.id,
                    existingEntryId = matchedEntry.id,
                    coverUrl = work.coverUrl,
                )
            }
        }

        // 2. Search installed ComicSources (local first, then EN/all self-hosted & extensions)
        val allSources = sourceRegistry.sources.value
        val prioritized = allSources.filter {
            SourceCapability.OFFLINE_LOCAL in it.capabilities ||
                it.language.equals("en", ignoreCase = true) ||
                it.language.equals("all", ignoreCase = true)
        }.ifEmpty { allSources }
        val sortedSources = prioritized
            .sortedByDescending { source ->
                if (SourceCapability.OFFLINE_LOCAL in source.capabilities) 1 else 0
            }
            .take(18)

        val sourceMatches = sortedSources.map { source ->
            async {
                withTimeoutOrNull(7_000L) {
                    searchSingleSource(source, ref, minTitleSimilarity)
                }.orEmpty()
            }
        }.awaitAll().flatten()

        // Deduplicate by (sourceId, entryKey) preferring library/local highest confidence
        (candidates + sourceMatches)
            .distinctBy { it.sourceId to it.entryKey }
            .sortedWith(
                compareByDescending<ResolvedIssueCandidate> { it.isLocalOrLibrary }
                    .thenByDescending { it.confidence },
            )
    }

    private suspend fun searchSingleSource(
        source: ComicSource,
        ref: CanonicalIssueRef,
        minTitleSimilarity: Float,
    ): List<ResolvedIssueCandidate> = runCatching {
        val searchResult = source.search(ref.seriesTitle, page = 1)
        val isLocal = SourceCapability.OFFLINE_LOCAL in source.capabilities

        val bestWorks = searchResult.items
            .map { stub -> stub to TitleAndIssueMatcher.titleSimilarity(stub.title, ref) }
            .filter { (_, sim) -> sim >= minTitleSimilarity }
            .sortedByDescending { (_, sim) -> sim }
            .take(2)

        bestWorks.mapNotNull { (stub, sim) ->
            val entries = source.getEntries(stub.sourceKey)
            val matched = entries.firstOrNull { entry ->
                TitleAndIssueMatcher.issueMatches(entry.title, entry.number, ref.issueNumber)
            } ?: return@mapNotNull null

            ResolvedIssueCandidate(
                sourceId = source.id,
                sourceName = source.name,
                workKey = stub.sourceKey,
                workTitle = stub.title,
                entryKey = matched.sourceKey,
                entryTitle = matched.title,
                confidence = if (isLocal) (sim + 0.10f).coerceAtMost(1f) else sim,
                isLocalOrLibrary = isLocal,
                coverUrl = stub.coverUrl,
            )
        }
    }.getOrDefault(emptyList())
}
