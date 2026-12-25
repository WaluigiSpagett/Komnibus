package app.komnibus.engine.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.komnibus.engine.metadata.CommunityRepoSyncEngine
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Periodic background worker (every 12 hours on connected network):
 * 1. Syncs subscribed Community Metadata & Weekly Release Calendar repos
 * 2. Syncs subscribed Portable Reading Guide repos
 * 3. Runs two-way BYO WebDAV sync when configured
 * (Release-day notifications are handled solely by [app.komnibus.engine.metadata.ReleaseNotificationWorker]
 * so users only receive alerts when opted in, with zero duplicate pings.)
 */
@HiltWorker
class KomnibusPeriodicSyncWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted params: WorkerParameters,
    private val communityRepoSyncEngine: CommunityRepoSyncEngine,
    private val syncManager: KomnibusSyncManager,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        runCatching { communityRepoSyncEngine.syncMetadataRepos() }
        runCatching { communityRepoSyncEngine.syncReadingGuideRepos() }

        val webDavCfg = runCatching { syncManager.webDavConfig.first() }.getOrNull()
        if (webDavCfg != null && webDavCfg.endpointUrl.isNotBlank()) {
            runCatching { syncManager.syncWithWebDav() }
        }
        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "komnibus_periodic_sync"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<KomnibusPeriodicSyncWorker>(12, TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
