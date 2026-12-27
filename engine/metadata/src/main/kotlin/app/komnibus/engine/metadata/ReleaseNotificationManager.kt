package app.komnibus.engine.metadata

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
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
import app.komnibus.core.database.dao.PullListDao
import app.komnibus.core.datastore.UserPreferencesRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages Release-Day push notifications for followed Pull List series and individually-alerted issues.
 */
@Singleton
class ReleaseNotificationManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesRepository: UserPreferencesRepository,
) {
    fun hasNotificationPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    fun ensureChannel() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Comic & Manga Release Alerts",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Notifies you on release day when followed comics or armed upcoming issues drop."
            }
            manager.createNotificationChannel(channel)
        }
    }

    suspend fun setAlertsEnabled(enabled: Boolean) {
        preferencesRepository.setReleaseAlertsEnabled(enabled)
        if (enabled) {
            ensureChannel()
            schedulePeriodicCheck()
        } else {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }

    fun schedulePeriodicCheck() {
        val request = PeriodicWorkRequestBuilder<ReleaseNotificationWorker>(12, TimeUnit.HOURS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    fun postNotification(title: String, body: String, notificationId: Int): Boolean {
        if (!hasNotificationPermission()) return false
        ensureChannel()
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val pendingIntent = launchIntent?.let {
            PendingIntent.getActivity(
                context,
                notificationId,
                it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
        if (pendingIntent != null) {
            builder.setContentIntent(pendingIntent)
        }
        return runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
            true
        }.getOrDefault(false)
    }

    fun sendTestNotification(): Boolean = postNotification(
        title = "Komnibus Release Alerts Ready",
        body = "You'll be notified on release day whenever your followed comics or armed issues drop.",
        notificationId = 99001,
    )

    companion object {
        const val CHANNEL_ID = "komnibus_release_alerts"
        private const val WORK_NAME = "komnibus_release_alerts_worker"
    }
}

@HiltWorker
class ReleaseNotificationWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val syncEngine: CommunityRepoSyncEngine,
    private val pullListDao: PullListDao,
    private val preferencesRepository: UserPreferencesRepository,
    private val notificationManager: ReleaseNotificationManager,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = preferencesRepository.preferences.first()
        if (!prefs.releaseAlertsEnabled || !notificationManager.hasNotificationPermission()) {
            return Result.success()
        }

        runCatching { syncEngine.syncMetadataRepos() }

        val todayIso = LocalDate.now().toString()
        val releases = pullListDao.observeReleases().first()
        val dueToday = releases.filter { item ->
            item.releaseDateIso == todayIso &&
                (item.matchedRuleId != null || item.id in prefs.alertedReleaseIds) &&
                item.id !in prefs.notifiedReleaseIds
        }

        if (dueToday.isNotEmpty()) {
            val posted = if (dueToday.size == 1) {
                val item = dueToday.first()
                notificationManager.postNotification(
                    title = "Out Today: ${item.title}",
                    body = listOfNotNull(item.canonical.publisher, "Tap to find across your sources in Komnibus.")
                        .joinToString(" • "),
                    notificationId = ("release_item_${item.id}").hashCode(),
                )
            } else {
                val preview = dueToday.take(4).joinToString(", ") { it.title }
                val suffix = if (dueToday.size > 4) " +${dueToday.size - 4} more" else ""
                notificationManager.postNotification(
                    title = "${dueToday.size} New Comics Out Today!",
                    body = "$preview$suffix",
                    notificationId = ("release_day_$todayIso").hashCode(),
                )
            }
            if (posted) {
                preferencesRepository.markReleasesNotified(dueToday.map { it.id }.toSet())
            }
        }

        return Result.success()
    }
}
