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
import app.komnibus.core.model.NoteReaction
import app.komnibus.core.model.NoteReply
import app.komnibus.core.model.PageNote
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
enum class PartyActivityType {
    NEW_NOTE,
    NEW_REPLY,
    NEW_REACTION,
    READ_AHEAD,
}

@Serializable
data class PartyActivityItem(
    val id: String,
    val type: PartyActivityType,
    val authorId: String,
    val authorName: String,
    val seriesTitle: String,
    val issueLabel: String,
    val canonicalIssueKey: String,
    val pageIndex: Int? = null,
    val noteId: String? = null,
    val title: String,
    val body: String,
    val createdAtEpochMs: Long,
    val isRead: Boolean = false,
)

data class PartyAlertNotification(
    val id: Int,
    val title: String,
    val body: String,
    val notifiedNoteIds: Set<String> = emptySet(),
    val notifiedProgressKeys: Set<String> = emptySet(),
    val notifiedEventIds: Set<String> = emptySet(),
    val activityItem: PartyActivityItem? = null,
)

/**
 * Pure-Kotlin evaluator that generates **100% spoiler-free** alerts when a party partner
 * reads ahead on a shared comic/series, drops new sticky notes, replies, or reacts.
 * NEVER includes `note.body` or `reply.body` inside notification titles or bodies!
 */
object PartyAlertEvaluator {

    fun evaluate(
        myAuthorId: String,
        localProgressByKey: Map<String, ComicReadProgress>,
        partnerProgressFiles: List<AuthorPartyProgressFile>,
        newPartnerNotes: List<PageNote>,
        alreadyNotifiedNoteIds: Set<String>,
        alreadyNotifiedProgressKeys: Set<String>,
        newPartnerReplies: List<NoteReply> = emptyList(),
        newPartnerReactions: List<NoteReaction> = emptyList(),
        notesById: Map<String, PageNote> = emptyMap(),
        alreadyNotifiedEventIds: Set<String> = emptySet(),
        nowEpochMs: Long = System.currentTimeMillis(),
    ): List<PartyAlertNotification> {
        val alerts = mutableListOf<PartyAlertNotification>()

        val freshNotes = newPartnerNotes.filter { note ->
            note.authorId != myAuthorId &&
                note.deletedAtEpochMs == null &&
                note.id !in alreadyNotifiedNoteIds
        }
        val notesByIssue = freshNotes.groupBy { it.canonicalIssueKey }
        val handledNoteIssues = mutableSetOf<String>()
        val myStartedSeriesKeys = localProgressByKey.keys
            .map { it.substringBefore("#") }
            .filter { it.isNotBlank() }
            .toSet()

        for (partnerFile in partnerProgressFiles) {
            if (partnerFile.authorId == myAuthorId) continue
            for (pComic in partnerFile.comics) {
                val mine = localProgressByKey[pComic.canonicalIssueKey]
                val seriesKey = pComic.canonicalIssueKey.substringBefore("#")
                val partnerAhead = if (mine != null) {
                    !mine.isRead && (pComic.isRead || pComic.maxPageRead > mine.maxPageRead)
                } else {
                    seriesKey.isNotBlank() && seriesKey in myStartedSeriesKeys
                }
                if (!partnerAhead) continue

                val progressKey = "${partnerFile.authorId}:${pComic.canonicalIssueKey}:${pComic.maxPageRead}:${pComic.isRead}"
                val issueNotes = notesByIssue[pComic.canonicalIssueKey].orEmpty()
                if (progressKey in alreadyNotifiedProgressKeys && issueNotes.isEmpty()) continue

                handledNoteIssues += pComic.canonicalIssueKey
                val whereLabel = if (pComic.isRead) {
                    "finished ${pComic.issueLabel}"
                } else if (mine == null) {
                    "started ${pComic.issueLabel} (p.${pComic.maxPageRead + 1})"
                } else {
                    "reached p.${pComic.maxPageRead + 1} of ${pComic.issueLabel}"
                }
                val noteSuffix = if (issueNotes.isNotEmpty()) {
                    " and left ${issueNotes.size} new sticky note${if (issueNotes.size == 1) "" else "s"}!"
                } else {
                    " — catch up to avoid spoilers!"
                }
                val title = "${partnerFile.authorName} read ahead on ${pComic.seriesTitle}"
                val body = "${partnerFile.authorName} $whereLabel$noteSuffix"
                val firstNote = issueNotes.firstOrNull()
                val activityId = if (firstNote != null) {
                    "prog_note_${partnerFile.authorId}_${pComic.canonicalIssueKey}_${firstNote.id}"
                } else {
                    "prog_$progressKey"
                }
                alerts += PartyAlertNotification(
                    id = "party_prog_${pComic.canonicalIssueKey}_${partnerFile.authorId}".hashCode(),
                    title = title,
                    body = body,
                    notifiedNoteIds = issueNotes.map { it.id }.toSet(),
                    notifiedProgressKeys = setOf(progressKey),
                    activityItem = PartyActivityItem(
                        id = activityId,
                        type = if (issueNotes.isNotEmpty()) PartyActivityType.NEW_NOTE else PartyActivityType.READ_AHEAD,
                        authorId = partnerFile.authorId,
                        authorName = partnerFile.authorName,
                        seriesTitle = pComic.seriesTitle,
                        issueLabel = pComic.issueLabel,
                        canonicalIssueKey = pComic.canonicalIssueKey,
                        pageIndex = firstNote?.pageIndex ?: pComic.maxPageRead,
                        noteId = firstNote?.id,
                        title = title,
                        body = body,
                        createdAtEpochMs = maxOf(pComic.updatedAtEpochMs, firstNote?.updatedAtEpochMs ?: 0L).takeIf { it > 0L } ?: nowEpochMs,
                        isRead = false,
                    ),
                )
            }
        }

        // Also alert for any new partner sticky notes on issues without a separate read-ahead event
        for ((issueKey, notes) in notesByIssue) {
            if (issueKey in handledNoteIssues) continue
            val sample = notes.first()
            val pages = notes.map { it.pageIndex + 1 }.distinct().sorted()
            val pageSummary = if (pages.size == 1) "page ${pages.first()}" else "pages ${pages.joinToString(", ")}"
            val title = "${sample.authorName} added notes on ${sample.seriesTitle}"
            val body = "${notes.size} new sticky note${if (notes.size == 1) "" else "s"} on ${sample.issueLabel} ($pageSummary) — spoiler hidden until you read!"
            alerts += PartyAlertNotification(
                id = "party_notes_${issueKey}_${sample.authorId}".hashCode(),
                title = title,
                body = body,
                notifiedNoteIds = notes.map { it.id }.toSet(),
                activityItem = PartyActivityItem(
                    id = "notes_${sample.authorId}_${issueKey}_${sample.id}",
                    type = PartyActivityType.NEW_NOTE,
                    authorId = sample.authorId,
                    authorName = sample.authorName,
                    seriesTitle = sample.seriesTitle,
                    issueLabel = sample.issueLabel,
                    canonicalIssueKey = issueKey,
                    pageIndex = sample.pageIndex,
                    noteId = sample.id,
                    title = title,
                    body = body,
                    createdAtEpochMs = notes.maxOfOrNull { it.updatedAtEpochMs }?.takeIf { it > 0L } ?: nowEpochMs,
                    isRead = false,
                ),
            )
        }

        // Alert for new partner replies (100% spoiler-free: NEVER include reply.body or parent note.body)
        val freshReplies = newPartnerReplies.filter { reply ->
            reply.authorId != myAuthorId &&
                reply.deletedAtEpochMs == null &&
                "reply:${reply.id}" !in alreadyNotifiedEventIds
        }
        for ((groupKey, list) in freshReplies.groupBy { it.authorId to it.noteId }) {
            val (authorId, noteId) = groupKey
            val sample = list.first()
            val parentNote = notesById[noteId]
            val seriesTitle = parentNote?.seriesTitle?.takeIf { it.isNotBlank() } ?: "Comic Notes"
            val issueLabel = parentNote?.issueLabel.orEmpty()
            val pageIndex = parentNote?.pageIndex
            val title = "${sample.authorName} replied on $seriesTitle"
            val countWord = if (list.size == 1) "reply" else "replies"
            val issuePart = if (issueLabel.isNotBlank()) " on $issueLabel" else ""
            val pagePart = pageIndex?.let { " (page ${it + 1})" } ?: ""
            val body = "${list.size} new $countWord$issuePart$pagePart — spoiler hidden until you open!"
            alerts += PartyAlertNotification(
                id = "party_reply_${noteId}_$authorId".hashCode(),
                title = title,
                body = body,
                notifiedEventIds = list.map { "reply:${it.id}" }.toSet(),
                activityItem = PartyActivityItem(
                    id = "reply_${authorId}_${noteId}_${sample.id}",
                    type = PartyActivityType.NEW_REPLY,
                    authorId = authorId,
                    authorName = sample.authorName,
                    seriesTitle = seriesTitle,
                    issueLabel = issueLabel,
                    canonicalIssueKey = parentNote?.canonicalIssueKey.orEmpty(),
                    pageIndex = pageIndex,
                    noteId = noteId,
                    title = title,
                    body = body,
                    createdAtEpochMs = list.maxOfOrNull { it.updatedAtEpochMs }?.takeIf { it > 0L } ?: nowEpochMs,
                    isRead = false,
                ),
            )
        }

        // Alert for new partner emoji reactions (100% spoiler-free: NEVER include parent note.body)
        val freshReactions = newPartnerReactions.filter { rx ->
            rx.authorId != myAuthorId &&
                !rx.removed &&
                "rx:${NotesMergeEngine.reactionKey(rx)}" !in alreadyNotifiedEventIds
        }
        for ((groupKey, list) in freshReactions.groupBy { it.authorId to it.noteId }) {
            val (authorId, noteId) = groupKey
            val sample = list.first()
            val parentNote = notesById[noteId]
            val seriesTitle = parentNote?.seriesTitle?.takeIf { it.isNotBlank() } ?: "Comic Notes"
            val issueLabel = parentNote?.issueLabel.orEmpty()
            val pageIndex = parentNote?.pageIndex
            val emojis = list.map { it.emoji }.distinct().joinToString(" ")
            val title = "${sample.authorName} reacted $emojis on $seriesTitle"
            val pagePart = pageIndex?.let { " (page ${it + 1})" } ?: ""
            val body = "Reacted on ${issueLabel.ifBlank { "a sticky note" }}$pagePart"
            val maxUpdated = list.maxOfOrNull { it.updatedAtEpochMs }?.takeIf { it > 0L } ?: nowEpochMs
            alerts += PartyAlertNotification(
                id = "party_rx_${noteId}_$authorId".hashCode(),
                title = title,
                body = body,
                notifiedEventIds = list.map { "rx:${NotesMergeEngine.reactionKey(it)}" }.toSet(),
                activityItem = PartyActivityItem(
                    id = "rx_${authorId}_${noteId}_$maxUpdated",
                    type = PartyActivityType.NEW_REACTION,
                    authorId = authorId,
                    authorName = sample.authorName,
                    seriesTitle = seriesTitle,
                    issueLabel = issueLabel,
                    canonicalIssueKey = parentNote?.canonicalIssueKey.orEmpty(),
                    pageIndex = pageIndex,
                    noteId = noteId,
                    title = title,
                    body = body,
                    createdAtEpochMs = maxUpdated,
                    isRead = false,
                ),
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
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val activityFile: File get() = File(context.filesDir, "party_activity_feed.json")
    private val _activityFeed = MutableStateFlow(loadActivityFeed())
    val activityFeed: StateFlow<List<PartyActivityItem>> = _activityFeed.asStateFlow()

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
                description = "Spoiler-free alerts when someone in your reading party reads ahead, adds sticky notes, replies, or reacts."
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

    fun ensurePeriodicCheckScheduled() {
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
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }

    fun cancelPeriodicCheck() {
        runCatching {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }

    private val feedLock = Any()

    fun markAllActivityRead() {
        synchronized(feedLock) {
            val updated = _activityFeed.value.map { if (it.isRead) it else it.copy(isRead = true) }
            _activityFeed.value = updated
            saveActivityFeed(updated)
        }
    }

    fun markActivityRead(activityId: String) {
        synchronized(feedLock) {
            val updated = _activityFeed.value.map {
                if (it.id == activityId && !it.isRead) it.copy(isRead = true) else it
            }
            _activityFeed.value = updated
            saveActivityFeed(updated)
        }
    }

    fun clearActivityFeed() {
        synchronized(feedLock) {
            _activityFeed.value = emptyList()
            runCatching { activityFile.delete() }
        }
    }

    suspend fun processSyncReport(
        myAuthorId: String,
        localProgress: List<ComicReadProgress>,
        report: NotesSyncReport,
    ) {
        val prefs = preferencesRepository.preferences.first()
        if (!prefs.partyAlertsEnabled) return
        if (
            report.newlyPulledPartnerNotes.isEmpty() &&
            report.newlyPulledPartnerReplies.isEmpty() &&
            report.newlyPulledPartnerReactions.isEmpty() &&
            report.partnerProgress.isEmpty()
        ) {
            return
        }

        val mergedLocalByKey = localProgress
            .groupBy { it.canonicalIssueKey }
            .mapValues { (_, list) ->
                list.reduce { a, b ->
                    a.copy(
                        isRead = a.isRead || b.isRead,
                        maxPageRead = maxOf(a.maxPageRead, b.maxPageRead),
                        totalPages = maxOf(a.totalPages, b.totalPages),
                        updatedAtEpochMs = maxOf(a.updatedAtEpochMs, b.updatedAtEpochMs),
                    )
                }
            }
        val alerts = PartyAlertEvaluator.evaluate(
            myAuthorId = myAuthorId,
            localProgressByKey = mergedLocalByKey,
            partnerProgressFiles = report.partnerProgress,
            newPartnerNotes = report.newlyPulledPartnerNotes,
            alreadyNotifiedNoteIds = prefs.notifiedPartyNoteIds,
            alreadyNotifiedProgressKeys = prefs.notifiedPartyProgressKeys,
            newPartnerReplies = report.newlyPulledPartnerReplies,
            newPartnerReactions = report.newlyPulledPartnerReactions,
            notesById = report.relatedNotesById,
            alreadyNotifiedEventIds = prefs.notifiedPartyEventIds,
            nowEpochMs = report.syncedAtEpochMs,
        )
        if (alerts.isEmpty()) return

        val canPostSystem = hasNotificationPermission()
        val newNoteIds = mutableSetOf<String>()
        val newProgressKeys = mutableSetOf<String>()
        val newEventIds = mutableSetOf<String>()
        val newActivityItems = mutableListOf<PartyActivityItem>()
        alerts.forEach { alert ->
            if (canPostSystem) {
                postNotification(alert.title, alert.body, alert.id)
            }
            newNoteIds += alert.notifiedNoteIds
            newProgressKeys += alert.notifiedProgressKeys
            newEventIds += alert.notifiedEventIds
            alert.activityItem?.let { newActivityItems += it }
        }
        if (newActivityItems.isNotEmpty()) {
            synchronized(feedLock) {
                val merged = (newActivityItems + _activityFeed.value)
                    .distinctBy { it.id }
                    .sortedByDescending { it.createdAtEpochMs }
                    .take(MAX_ACTIVITY_ITEMS)
                _activityFeed.value = merged
                saveActivityFeed(merged)
            }
        }
        preferencesRepository.markPartyNotesNotified(newNoteIds)
        preferencesRepository.markPartyProgressNotified(newProgressKeys)
        preferencesRepository.markPartyEventsNotified(newEventIds)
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
        body = "You'll get spoiler-free alerts when your partner reads ahead, leaves sticky notes, replies, or reacts.",
        notificationId = 99201,
    )

    private fun loadActivityFeed(): List<PartyActivityItem> = runCatching {
        if (!activityFile.exists()) return emptyList()
        json.decodeFromString<List<PartyActivityItem>>(activityFile.readText())
    }.getOrDefault(emptyList())

    private fun saveActivityFeed(items: List<PartyActivityItem>) {
        runCatching {
            val tmp = File(activityFile.parentFile, "${activityFile.name}.tmp.${System.nanoTime()}")
            tmp.writeText(json.encodeToString(items))
            if (!tmp.renameTo(activityFile)) {
                tmp.copyTo(activityFile, overwrite = true)
                tmp.delete()
            }
        }
    }

    companion object {
        const val CHANNEL_ID = "komnibus_party_alerts"
        private const val WORK_NAME = "komnibus_party_alerts_worker"
        private const val MAX_ACTIVITY_ITEMS = 40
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
