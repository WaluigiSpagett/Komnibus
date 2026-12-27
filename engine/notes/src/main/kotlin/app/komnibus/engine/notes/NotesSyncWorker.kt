package app.komnibus.engine.notes

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class NotesSyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val syncCoordinator: NotesSyncCoordinator,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val outcome = syncCoordinator.syncNow(minIntervalMs = 0L, scheduleRetryOnFailure = false)
        return when {
            outcome.isSuccess -> Result.success()
            outcome.exceptionOrNull() is NotesSyncException.AuthError ||
                outcome.exceptionOrNull() is NotesSyncException.RepoNotFound ||
                outcome.exceptionOrNull() is NotesSyncException.TokenSafetyViolation -> Result.failure()
            else -> Result.retry()
        }
    }
}
