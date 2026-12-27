package app.komnibus.engine.notes

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import app.komnibus.core.database.dao.EntryDao
import app.komnibus.core.database.dao.NotesDao
import app.komnibus.core.database.dao.WorkDao
import app.komnibus.core.datastore.UserPreferencesRepository
import app.komnibus.core.model.ComicReadProgress
import app.komnibus.core.model.AuthorPartyProgressFile
import app.komnibus.core.model.PartyMemberProfile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class CachedPartyRoster(
    val members: List<PartyMemberProfile> = emptyList(),
    val partnerProgress: List<AuthorPartyProgressFile> = emptyList(),
)

sealed interface NotesSyncStatus {
    data object Idle : NotesSyncStatus
    data object Syncing : NotesSyncStatus
    data class Synced(val report: NotesSyncReport) : NotesSyncStatus
    data class Error(val message: String) : NotesSyncStatus
}

/**
 * Coordinates automatic session-based Comic Notes Party syncs:
 * - On comic open
 * - Every ~2 minutes while actively reading
 * - On comic close / app stop (with offline WorkManager retry if needed)
 */
@Singleton
class NotesSyncCoordinator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val notesDao: NotesDao,
    private val workDao: WorkDao,
    private val entryDao: EntryDao,
    private val preferencesRepository: UserPreferencesRepository,
    private val comicIdentityResolver: ComicIdentityResolver,
    private val alertManager: NotesPartyAlertManager,
    private val transport: GitHubNotesTransport,
) {
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val rosterFile: File get() = File(context.filesDir, "party_roster_cache.json")
    private val _status = MutableStateFlow<NotesSyncStatus>(NotesSyncStatus.Idle)
    val status: StateFlow<NotesSyncStatus> = _status.asStateFlow()

    private val _roster = MutableStateFlow(loadRosterCache())
    val roster: StateFlow<CachedPartyRoster> = _roster.asStateFlow()

    @Volatile
    private var lastAttemptEpochMs: Long = 0L

    @Volatile
    private var hydratedPartyIds: MutableSet<String> = mutableSetOf()

    suspend fun syncNow(minIntervalMs: Long = 0L, scheduleRetryOnFailure: Boolean = true): Result<NotesSyncReport> =
        mutex.withLock {
            val now = System.currentTimeMillis()
            if (minIntervalMs > 0L && (now - lastAttemptEpochMs) < minIntervalMs) {
                return Result.success(NotesSyncReport(notModifiedTree = true, syncedAtEpochMs = lastAttemptEpochMs))
            }
            val party = notesDao.getActiveParty()?.let {
                app.komnibus.core.model.NotesPartyMembership(
                    partyId = it.partyId,
                    partyName = it.partyName,
                    repoOwner = it.repoOwner,
                    repoName = it.repoName,
                    branch = it.branch,
                    githubToken = it.githubToken,
                    authorId = it.authorId,
                    rejoinCode = it.rejoinCode,
                    displayName = it.displayName,
                    pinColorHex = it.pinColorHex,
                    isActive = it.isActive,
                    lastSyncedAtEpochMs = it.lastSyncedAtEpochMs,
                    lastTreeEtag = it.lastTreeEtag,
                    sharedSources = it.sharedSources,
                    createdAtEpochMs = it.createdAtEpochMs,
                )
            } ?: return Result.success(NotesSyncReport(syncedAtEpochMs = now))

            if (party.githubToken.isBlank()) {
                val msg = "GitHub token missing on this device — paste your token or scan your Party QR in Comic Notes Party."
                _status.value = NotesSyncStatus.Error(msg)
                return Result.failure(NotesSyncException.AuthError(msg))
            }

            val prefs = runCatching { preferencesRepository.preferences.first() }.getOrNull()
            if (prefs?.partyAlertsEnabled != false) {
                alertManager.ensureChannel()
                alertManager.ensurePeriodicCheckScheduled()
            }
            val isIncognito = prefs?.incognitoMode ?: false
            val lockedShelves = prefs?.lockedShelves ?: emptySet()
            val workShelves = prefs?.workShelves ?: emptyMap()
            val localProgress = if (isIncognito) emptyList() else buildLocalProgressSnapshot(lockedShelves, workShelves)
            val needsRosterHydration = party.partyId !in hydratedPartyIds &&
                (_roster.value.members.isEmpty() || _roster.value.partnerProgress.isEmpty())
            lastAttemptEpochMs = now
            _status.value = NotesSyncStatus.Syncing
            val result = transport.syncParty(
                party = party,
                localProgress = localProgress,
                forceHydratePartnerProgress = needsRosterHydration,
            )
            result.onSuccess { report ->
                // Guard against race if user left or switched parties mid-sync
                val stillActive = notesDao.getActiveParty()
                if (stillActive == null || stillActive.partyId != party.partyId) {
                    return@onSuccess
                }
                hydratedPartyIds.add(party.partyId)
                _status.value = NotesSyncStatus.Synced(report)
                if (report.partnerProgress.isNotEmpty()) {
                    val prev = _roster.value
                    val mergedProg = (report.partnerProgress + prev.partnerProgress).distinctBy { it.authorId }
                    val next = prev.copy(partnerProgress = mergedProg)
                    _roster.value = next
                    saveRosterCache(next)
                }
                // Refresh manifest member roster when tree changed or roster cache is empty
                if (!report.notModifiedTree || _roster.value.members.isEmpty()) {
                    runCatching {
                        val manifest = transport.fetchPartyManifest(
                            party.repoOwner,
                            party.repoName,
                            party.branch,
                            party.githubToken,
                        ).getOrNull()
                        if (manifest != null) {
                            val next = _roster.value.copy(members = manifest.members)
                            _roster.value = next
                            saveRosterCache(next)
                        }
                    }
                }
                if (!isIncognito) {
                    runCatching {
                        alertManager.processSyncReport(party.authorId, localProgress, report)
                    }
                }
            }.onFailure { err ->
                _status.value = NotesSyncStatus.Error(err.message ?: "Sync failed — saved locally.")
                if (scheduleRetryOnFailure) {
                    enqueueRetryWorker()
                }
            }
            result
        }

    suspend fun syncOnAppOpen(): Result<NotesSyncReport> =
        syncNow(minIntervalMs = 15_000L, scheduleRetryOnFailure = true)

    suspend fun syncOnComicOpen(): Result<NotesSyncReport> =
        syncNow(minIntervalMs = 5_000L, scheduleRetryOnFailure = false)

    suspend fun syncOnSessionEnd(): Result<NotesSyncReport> =
        syncNow(minIntervalMs = 0L, scheduleRetryOnFailure = true)

    suspend fun clearRosterCache() = mutex.withLock {
        hydratedPartyIds.clear()
        _roster.value = CachedPartyRoster()
        runCatching { rosterFile.delete() }
    }

    private suspend fun buildLocalProgressSnapshot(
        lockedShelves: Set<String> = emptySet(),
        workShelves: Map<String, Set<String>> = emptyMap(),
    ): List<ComicReadProgress> = runCatching {
        val worksById = workDao.getAll().associateBy { it.id }
        entryDao.getAll()
            .filter { it.isRead || it.lastPageRead > 0 }
            .mapNotNull { entry ->
                val isHidden = lockedShelves.isNotEmpty() &&
                    (workShelves[entry.workId]?.any { it in lockedShelves } == true)
                if (isHidden) return@mapNotNull null
                val work = worksById[entry.workId] ?: return@mapNotNull null
                val key = comicIdentityResolver.computeCanonicalIssueKey(work.title, entry.title, entry.number)
                ComicReadProgress(
                    canonicalIssueKey = key,
                    seriesTitle = work.title,
                    issueLabel = entry.title.ifBlank { "#${entry.number?.toInt() ?: 1}" },
                    maxPageRead = entry.lastPageRead,
                    totalPages = entry.totalPages,
                    isRead = entry.isRead,
                    updatedAtEpochMs = entry.lastReadAtEpochMs ?: work.updatedAtEpochMs,
                )
            }
    }.getOrDefault(emptyList())

    private fun loadRosterCache(): CachedPartyRoster = runCatching {
        if (!rosterFile.exists()) return CachedPartyRoster()
        json.decodeFromString<CachedPartyRoster>(rosterFile.readText())
    }.getOrDefault(CachedPartyRoster())

    private fun saveRosterCache(data: CachedPartyRoster) {
        runCatching {
            val tmp = File(rosterFile.parentFile, "${rosterFile.name}.tmp.${System.nanoTime()}")
            tmp.writeText(json.encodeToString(data))
            if (!tmp.renameTo(rosterFile)) {
                tmp.copyTo(rosterFile, overwrite = true)
                tmp.delete()
            }
        }
    }

    fun enqueueRetryWorker() {
        runCatching {
            val request = OneTimeWorkRequestBuilder<NotesSyncWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_RETRY_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }
    }

    companion object {
        const val UNIQUE_RETRY_WORK_NAME = "komnibus_notes_sync_retry"
    }
}
