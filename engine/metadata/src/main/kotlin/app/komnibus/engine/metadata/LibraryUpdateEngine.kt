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
import app.komnibus.core.database.dao.EntryDao
import app.komnibus.core.database.dao.PullListDao
import app.komnibus.core.database.dao.WorkDao
import app.komnibus.core.database.entity.toDomain
import app.komnibus.core.database.entity.toEntity
import app.komnibus.core.datastore.UserPreferencesRepository
import app.komnibus.core.model.CanonicalIssueRef
import app.komnibus.core.model.DownloadState
import app.komnibus.core.model.Entry
import app.komnibus.core.model.EntryType
import app.komnibus.core.model.PullRule
import app.komnibus.core.model.stableEntryId
import app.komnibus.engine.downloader.KomnibusDownloadManager
import app.komnibus.source.api.EntryStub
import app.komnibus.source.api.SourceCapability
import app.komnibus.source.api.SourceRegistry
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class LibraryUpdateItem(
    val entryId: String,
    val workId: String,
    val sourceId: String,
    val workKey: String,
    val workTitle: String,
    val coverUrl: String? = null,
    val entryTitle: String,
    val entryKey: String,
    val detectedAtEpochMs: Long,
    val autoDownloaded: Boolean = false,
)

data class LibraryUpdateSummary(
    val checkedSeriesCount: Int,
    val newChapterCount: Int,
    val autoDownloadedCount: Int,
    val errorCount: Int,
)

/**
 * Pure-Kotlin helper for detecting newly released issues/chapters & matching auto-download Pull Rules.
 */
object LibraryUpdateDiff {
    fun findNewEntries(
        existingSourceKeys: Set<String>,
        fetchedEntries: List<EntryStub>,
    ): List<EntryStub> {
        if (fetchedEntries.isEmpty()) return emptyList()
        return fetchedEntries.filter { stub ->
            stub.sourceKey.isNotBlank() && stub.sourceKey !in existingSourceKeys
        }
    }

    fun shouldAutoDownload(
        workTitle: String,
        publisher: String?,
        entryTitle: String,
        entryNumber: Float?,
        rules: List<PullRule>,
    ): Boolean {
        val autoRules = rules.filter { it.autoDownload }
        if (autoRules.isEmpty()) return false
        val ref = CanonicalIssueRef(
            seriesTitle = workTitle,
            issueNumber = entryNumber?.toString() ?: entryTitle,
            publisher = publisher,
        )
        return PullRuleMatcher.findMatchingRule(ref, autoRules) != null
    }
}

@Singleton
class LibraryUpdateEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val workDao: WorkDao,
    private val entryDao: EntryDao,
    private val pullListDao: PullListDao,
    private val sourceRegistry: SourceRegistry,
    private val downloadManager: KomnibusDownloadManager,
    private val preferencesRepository: UserPreferencesRepository,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val feedFile: File get() = File(context.filesDir, "library_updates.json")

    private val _updates = MutableStateFlow(loadFeedFromDisk())
    val updates: StateFlow<List<LibraryUpdateItem>> = _updates.asStateFlow()

    private val _isChecking = MutableStateFlow(false)
    val isChecking: StateFlow<Boolean> = _isChecking.asStateFlow()

    suspend fun checkLibraryForUpdates(
        triggerAutoDownload: Boolean = true,
        sendNotification: Boolean = true,
    ): LibraryUpdateSummary = withContext(Dispatchers.IO) {
        if (_isChecking.value) {
            return@withContext LibraryUpdateSummary(0, 0, 0, 0)
        }
        _isChecking.value = true
        var checked = 0
        var addedTotal = 0
        var autoDownloaded = 0
        var errors = 0
        val freshItems = mutableListOf<LibraryUpdateItem>()

        try {
            val libraryWorks = workDao.observeLibrary().first().map { it.toDomain() }
            val rules = pullListDao.observeRules().first().map { it.toDomain() }
            val now = System.currentTimeMillis()

            for (work in libraryWorks) {
                val source = sourceRegistry.getSourceById(work.sourceId) ?: continue
                if (SourceCapability.OFFLINE_LOCAL in source.capabilities) continue
                checked += 1

                runCatching {
                    val existingEntities = entryDao.observeEntriesForWork(work.id).first()
                    val existingKeys = existingEntities.map { it.sourceKey }.toSet()
                    val fetchedEntries = source.getEntries(work.sourceKey)
                    val newStubs = LibraryUpdateDiff.findNewEntries(existingKeys, fetchedEntries)
                    if (newStubs.isNotEmpty()) {
                        val toInsert = newStubs.map { stub ->
                            Entry(
                                id = stableEntryId(work.id, stub.sourceKey),
                                workId = work.id,
                                sourceKey = stub.sourceKey,
                                title = stub.title.ifBlank { "New Issue" },
                                number = stub.number,
                                type = EntryType.ISSUE,
                                scanlatorOrImprint = stub.scanlatorOrImprint,
                                downloadState = DownloadState.NOT_DOWNLOADED,
                                publishedAtEpochMs = stub.publishedAtEpochMs,
                            ).toEntity()
                        }
                        entryDao.upsertAll(toInsert)
                        addedTotal += toInsert.size

                        for (entryEntity in toInsert) {
                            val doAutoDl = triggerAutoDownload && LibraryUpdateDiff.shouldAutoDownload(
                                workTitle = work.title,
                                publisher = work.publisher,
                                entryTitle = entryEntity.title,
                                entryNumber = entryEntity.number,
                                rules = rules,
                            )
                            if (doAutoDl) {
                                runCatching {
                                    downloadManager.enqueueDownload(
                                        sourceId = work.sourceId,
                                        workId = work.id,
                                        entryId = entryEntity.id,
                                        entryKey = entryEntity.sourceKey,
                                    )
                                    autoDownloaded += 1
                                }
                            }
                            freshItems += LibraryUpdateItem(
                                entryId = entryEntity.id,
                                workId = work.id,
                                sourceId = work.sourceId,
                                workKey = work.sourceKey,
                                workTitle = work.title,
                                coverUrl = work.coverUrl,
                                entryTitle = entryEntity.title,
                                entryKey = entryEntity.sourceKey,
                                detectedAtEpochMs = now,
                                autoDownloaded = doAutoDl,
                            )
                        }
                    }
                }.onFailure {
                    errors += 1
                }
            }

            if (freshItems.isNotEmpty()) {
                val merged = (freshItems + _updates.value)
                    .distinctBy { it.entryId }
                    .take(100)
                _updates.value = merged
                saveFeedToDisk(merged)

                val prefs = preferencesRepository.preferences.first()
                if (sendNotification && prefs.libraryUpdateAlertsEnabled) {
                    postUpdatesNotification(freshItems)
                }
            }
        } finally {
            _isChecking.value = false
        }

        LibraryUpdateSummary(
            checkedSeriesCount = checked,
            newChapterCount = addedTotal,
            autoDownloadedCount = autoDownloaded,
            errorCount = errors,
        )
    }

    fun clearUpdatesFeed() {
        _updates.value = emptyList()
        runCatching { if (feedFile.exists()) feedFile.delete() }
    }

    suspend fun setAutoUpdateEnabled(enabled: Boolean) {
        preferencesRepository.setLibraryAutoUpdateEnabled(enabled)
        if (enabled) {
            ensureChannel()
            schedulePeriodicCheck()
        } else {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }

    fun schedulePeriodicCheck() {
        runCatching {
            val request = PeriodicWorkRequestBuilder<LibraryUpdateWorker>(12, TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.UNMETERED)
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

    private fun ensureChannel() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Library Chapter Updates",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Notifies you when new issues or chapters are found in your library."
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun postUpdatesNotification(newItems: List<LibraryUpdateItem>) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannel()
        val seriesCount = newItems.map { it.workId }.distinct().size
        val title = if (newItems.size == 1) {
            "New Issue: ${newItems.first().workTitle}"
        } else {
            "${newItems.size} New Chapters in $seriesCount Series"
        }
        val body = newItems.take(4).joinToString(", ") { "${it.workTitle} (${it.entryTitle})" }
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val pendingIntent = launchIntent?.let {
            PendingIntent.getActivity(
                context,
                88401,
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
        if (pendingIntent != null) builder.setContentIntent(pendingIntent)
        runCatching { NotificationManagerCompat.from(context).notify(88401, builder.build()) }
    }

    private fun loadFeedFromDisk(): List<LibraryUpdateItem> = runCatching {
        if (!feedFile.exists()) return emptyList()
        json.decodeFromString<List<LibraryUpdateItem>>(feedFile.readText())
    }.getOrDefault(emptyList())

    private fun saveFeedToDisk(items: List<LibraryUpdateItem>) {
        runCatching { feedFile.writeText(json.encodeToString(items)) }
    }

    companion object {
        const val CHANNEL_ID = "komnibus_library_updates"
        private const val WORK_NAME = "komnibus_library_updates_worker"
    }
}

@HiltWorker
class LibraryUpdateWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val updateEngine: LibraryUpdateEngine,
    private val preferencesRepository: UserPreferencesRepository,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = preferencesRepository.preferences.first()
        if (!prefs.libraryAutoUpdateEnabled) return Result.success()
        updateEngine.checkLibraryForUpdates(triggerAutoDownload = true, sendNotification = true)
        return Result.success()
    }
}
