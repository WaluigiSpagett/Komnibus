package app.komnibus.engine.notes

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import app.komnibus.core.database.dao.NotesDao
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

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
    private val transport: GitHubNotesTransport,
) {
    private val mutex = Mutex()
    private val _status = MutableStateFlow<NotesSyncStatus>(NotesSyncStatus.Idle)
    val status: StateFlow<NotesSyncStatus> = _status.asStateFlow()

    @Volatile
    private var lastAttemptEpochMs: Long = 0L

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

            lastAttemptEpochMs = now
            _status.value = NotesSyncStatus.Syncing
            val result = transport.syncParty(party)
            result.onSuccess { report ->
                _status.value = NotesSyncStatus.Synced(report)
            }.onFailure { err ->
                _status.value = NotesSyncStatus.Error(err.message ?: "Sync failed — saved locally.")
                if (scheduleRetryOnFailure) {
                    enqueueRetryWorker()
                }
            }
            result
        }

    suspend fun syncOnComicOpen(): Result<NotesSyncReport> =
        syncNow(minIntervalMs = 5_000L, scheduleRetryOnFailure = false)

    suspend fun syncOnSessionEnd(): Result<NotesSyncReport> =
        syncNow(minIntervalMs = 0L, scheduleRetryOnFailure = true)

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
