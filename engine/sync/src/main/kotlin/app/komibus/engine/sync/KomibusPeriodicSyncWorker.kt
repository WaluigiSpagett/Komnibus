package app.komibus.engine.sync

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.komibus.core.database.dao.PullListDao
import app.komibus.engine.metadata.CommunityRepoSyncEngine
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Periodic background worker (every 12 hours on connected network):
 * 1. Syncs subscribed Community Metadata & Weekly Release Calendar repos
 * 2. Syncs subscribed Portable Reading Guide repos
 * 3. Runs two-way BYO WebDAV sync when configured
 * 4. Posts an Android notification summarizing matched Pull List drops (when permitted)
 */
@HiltWorker
class KomibusPeriodicSyncWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted params: WorkerParameters,
    private val communityRepoSyncEngine: CommunityRepoSyncEngine,
    private val syncManager: KomibusSyncManager,
    private val pullListDao: PullListDao,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val syncedReleases = runCatching { communityRepoSyncEngine.syncMetadataRepos() }.getOrDefault(0)
        runCatching { communityRepoSyncEngine.syncReadingGuideRepos() }

        val webDavCfg = runCatching { syncManager.webDavConfig.first() }.getOrNull()
        if (webDavCfg != null && webDavCfg.endpointUrl.isNotBlank()) {
            runCatching { syncManager.syncWithWebDav() }
        }

        if (syncedReleases > 0) {
            val matchedDrops = pullListDao.observeReleases().first().count { it.matchedRuleId != null && !it.isRead }
            if (matchedDrops > 0) {
                notifyPullDrops(matchedDrops)
            }
        }
        return Result.success()
    }

    private fun notifyPullDrops(matchedCount: Int) {
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Pull List Releases",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Notifications when followed comic or manga issues drop on your Pull List"
        }
        val nm = appContext.getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(channel)

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_today)
            .setContentTitle("New Pull List Drops Available")
            .setContentText("$matchedCount followed issue(s) matched on your Komibus Pull List.")
            .setAutoCancel(true)
            .build()

        runCatching {
            NotificationManagerCompat.from(appContext).notify(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "komibus_periodic_sync"
        private const val CHANNEL_ID = "komibus_pull_drops"
        private const val NOTIFICATION_ID = 4102

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<KomibusPeriodicSyncWorker>(12, TimeUnit.HOURS)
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
