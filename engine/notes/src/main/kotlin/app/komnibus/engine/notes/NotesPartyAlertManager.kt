package app.komnibus.engine.notes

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
import app.komnibus.core.datastore.UserPreferencesRepository
import app.komnibus.core.model.AuthorPartyProgressFile
import app.komnibus.core.model.ComicReadProgress
import app.komnibus.core.model.PageNote
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class PartyAlertNotification(
    val id: Int,
    val title: String,
    val body: String,
    val notifiedNoteIds: Set<String> = emptySet(),
    val notifiedProgressKeys: Set<String> = emptySet(),
)

/**
 * Pure-Kotlin evaluator that generates **100% spoiler-free** alerts when a party partner
 * reads ahead on a shared comic and/or drops new sticky notes.
 * NEVER includes `note.body` inside notification titles or bodies!
 */
object PartyAlertEvaluator {

    fun evaluate(
        myAuthorId: String,
        localProgressByKey: Map<String, ComicReadProgress>,
        partnerProgressFiles: List<AuthorPartyProgressFile>,
        newPartnerNotes: List<PageNote>,
        alreadyNotifiedNoteIds: Set<String>,
        alreadyNotifiedProgressKeys: Set<String>,
    ): List<PartyAlertNotification> {
        val alerts = mutableListOf<PartyAlertNotification>()

        val freshNotes = newPartnerNotes.filter { note ->
            note.authorId != myAuthorId &&
                note.deletedAtEpochMs == null &&
                note.id !in alreadyNotifiedNoteIds
        }
        val notesByIssue = freshNotes.groupBy { it.canonicalIssueKey }
        val handledNoteIssues = mutableSetOf<String>()

        for (partnerFile in partnerProgressFiles) {
            if (partnerFile.authorId == myAuthorId) continue
            for (pComic in partnerFile.comics) {
                val mine = localProgressByKey[pComic.canonicalIssueKey] ?: continue
                val partnerAhead = (pComic.isRead && !mine.isRead) || pComic.maxPageRead > mine.maxPageRead
                if (!partnerAhead) continue

                val progressKey = "${partnerFile.authorId}:${pComic.canonicalIssueKey}:${pComic.maxPageRead}:${pComic.isRead}"
                val issueNotes = notesByIssue[pComic.canonicalIssueKey].orEmpty()
                if (progressKey in alreadyNotifiedProgressKeys && issueNotes.isEmpty()) continue

                handledNoteIssues += pComic.canonicalIssueKey
                val whereLabel = if (pComic.isRead) {
                    "finished ${pComic.issueLabel}"
                } else {
                    "reached p.${pComic.maxPageRead + 1} of ${pComic.issueLabel}"
                }
                val noteSuffix = if (issueNotes.isNotEmpty()) {
                    " and left ${issueNotes.size} new sticky note${if (issueNotes.size == 1) "" else "s"}!"
                } else {
                    " — catch up to avoid spoilers!"
                }
                alerts += PartyAlertNotification(
                    id = "party_prog_${pComic.canonicalIssueKey}_${partnerFile.authorId}".hashCode(),
                    title = "${partnerFile.authorName} read ahead on ${pComic.seriesTitle}",
                    body = "${partnerFile.authorName} $whereLabel$noteSuffix",
                    notifiedNoteIds = issueNotes.map { it.id }.toSet(),
                    notifiedProgressKeys = setOf(progressKey),
                )
            }
        }

        // Also alert for any new partner sticky notes on issues without a separate read-ahead event
        for ((issueKey, notes) in notesByIssue) {
            if (issueKey in handledNoteIssues) continue
            val sample = notes.first()
            val pages = notes.map { it.pageIndex + 1 }.distinct().sorted()
            val pageSummary = if (pages.size == 1) "page ${pages.first()}" else "pages ${pages.joinToString(", ")}"
            alerts += PartyAlertNotification(
                id = "party_notes_${issueKey}_${sample.authorId}".hashCode(),
                title = "${sample.authorName} added notes on ${sample.seriesTitle}",
                body = "${notes.size} new sticky note${if (notes.size == 1) "" else "s"} on ${sample.issueLabel} ($pageSummary) — spoiler hidden until you read!",
                notifiedNoteIds = notes.map { it.id }.toSet(),
            )
        }

        return alerts
    }
}

@Singleton
class NotesPartyAlertManager @Inject constructor(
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
                "Comic Notes Party Alerts",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Spoiler-free alerts when someone in your reading party reads ahead or adds sticky notes."
            }
            manager.createNotificationChannel(channel)
        }
    }

    suspend fun setAlertsEnabled(enabled: Boolean, hasActiveParty: Boolean) {
        preferencesRepository.setPartyAlertsEnabled(enabled)
        if (enabled && hasActiveParty) {
            ensureChannel()
            schedulePeriodicCheck()
        } else {
            cancelPeriodicCheck()
        }
    }

    fun schedulePeriodicCheck() {
        runCatching {
            val request = PeriodicWorkRequestBuilder<NotesPartyAlertWorker>(15, TimeUnit.MINUTES)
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
    }

    fun cancelPeriodicCheck() {
        runCatching {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }

    suspend fun processSyncReport(
        myAuthorId: String,
        localProgress: List<ComicReadProgress>,
        report: NotesSyncReport,
    ) {
        val prefs = preferencesRepository.preferences.first()
        if (!prefs.partyAlertsEnabled || !hasNotificationPermission()) return
        if (report.newlyPulledPartnerNotes.isEmpty() && report.partnerProgress.isEmpty()) return

        val alerts = PartyAlertEvaluator.evaluate(
            myAuthorId = myAuthorId,
            localProgressByKey = localProgress.associateBy { it.canonicalIssueKey },
            partnerProgressFiles = report.partnerProgress,
            newPartnerNotes = report.newlyPulledPartnerNotes,
            alreadyNotifiedNoteIds = prefs.notifiedPartyNoteIds,
            alreadyNotifiedProgressKeys = prefs.notifiedPartyProgressKeys,
        )
        if (alerts.isEmpty()) return

        val newNoteIds = mutableSetOf<String>()
        val newProgressKeys = mutableSetOf<String>()
        alerts.forEach { alert ->
            postNotification(alert.title, alert.body, alert.id)
            newNoteIds += alert.notifiedNoteIds
            newProgressKeys += alert.notifiedProgressKeys
        }
        preferencesRepository.markPartyNotesNotified(newNoteIds)
        preferencesRepository.markPartyProgressNotified(newProgressKeys)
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
        title = "Komnibus Party Alerts Ready",
        body = "You'll get spoiler-free alerts when your partner reads ahead or leaves sticky notes.",
        notificationId = 99201,
    )

    companion object {
        const val CHANNEL_ID = "komnibus_party_alerts"
        private const val WORK_NAME = "komnibus_party_alerts_worker"
    }
}

@HiltWorker
class NotesPartyAlertWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val syncCoordinator: NotesSyncCoordinator,
    private val preferencesRepository: UserPreferencesRepository,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = preferencesRepository.preferences.first()
        if (!prefs.partyAlertsEnabled) return Result.success()
        syncCoordinator.syncNow(minIntervalMs = 60_000L, scheduleRetryOnFailure = false)
        return Result.success()
    }
}
