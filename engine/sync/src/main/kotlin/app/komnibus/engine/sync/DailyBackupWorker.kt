package app.komnibus.engine.sync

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
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Automated daily backup worker (runs every 24 hours):
 * Exports standard Tachiyomi/Mihon `.tachibk` and Komnibus `.komnibus.json` backups
 * to Google Drive and/or the user's chosen SAF folder and prunes backups beyond retention count.
 */
@HiltWorker
class DailyBackupWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted params: WorkerParameters,
    private val syncManager: KomnibusSyncManager,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val cfg = runCatching { syncManager.googleDriveConfig.first() }.getOrNull()
            ?: return Result.success()
        if (!cfg.dailyBackupEnabled || !cfg.hasAnyDailyDestination) {
            return Result.success()
        }

        return syncManager.runDailyBackupNow().fold(
            onSuccess = { summary ->
                postBackupNotification(
                    title = "Komnibus Daily Backup Complete",
                    text = summary.summaryMessage(),
                )
                Result.success()
            },
            onFailure = { err ->
                if (runAttemptCount < 2) {
                    Result.retry()
                } else {
                    postBackupNotification(
                        title = "Komnibus Daily Backup Failed",
                        text = err.message ?: "Check your Google Drive connection in Sources → Sync & Backups.",
                    )
                    Result.failure()
                }
            },
        )
    }

    private fun postBackupNotification(title: String, text: String) {
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Daily Cloud & Local Backups",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Status updates for Komnibus automatic daily Google Drive and .tachibk backups"
        }
        appContext.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .build()

        runCatching {
            NotificationManagerCompat.from(appContext).notify(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "komnibus_daily_google_drive_backup"
        private const val CHANNEL_ID = "komnibus_daily_backup"
        private const val NOTIFICATION_ID = 4103

        fun syncSchedule(
            context: Context,
            enabled: Boolean,
            requiresNetwork: Boolean = true,
        ) {
            val wm = WorkManager.getInstance(context)
            if (!enabled) {
                wm.cancelUniqueWork(UNIQUE_WORK_NAME)
                return
            }
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (requiresNetwork) NetworkType.CONNECTED else NetworkType.NOT_REQUIRED)
                .setRequiresBatteryNotLow(true)
                .build()
            val request = PeriodicWorkRequestBuilder<DailyBackupWorker>(24, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()

            wm.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }
    }
}
