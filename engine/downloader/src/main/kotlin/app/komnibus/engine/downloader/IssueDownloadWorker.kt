package app.komnibus.engine.downloader

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.komnibus.core.database.dao.EntryDao
import app.komnibus.core.database.dao.NotesDao
import app.komnibus.core.database.dao.WorkDao
import app.komnibus.core.database.entity.toDomain
import app.komnibus.core.datastore.UserPreferencesRepository
import app.komnibus.core.model.DownloadState
import app.komnibus.core.model.Entry
import app.komnibus.source.api.SourceRegistry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@HiltWorker
class IssueDownloadWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val sourceRegistry: SourceRegistry,
    private val entryDao: EntryDao,
    private val downloadStore: OfflineDownloadStore,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val sourceId = inputData.getString(KEY_SOURCE_ID) ?: return Result.failure()
        val workId = inputData.getString(KEY_WORK_ID) ?: return Result.failure()
        val entryId = inputData.getString(KEY_ENTRY_ID) ?: return Result.failure()
        val entryKey = inputData.getString(KEY_ENTRY_KEY) ?: return Result.failure()

        val source = sourceRegistry.getSourceById(sourceId)
        if (source == null) {
            // Cold-start race: drivers load installed extensions asynchronously, so retry briefly before failing
            return if (runAttemptCount < 2) {
                Result.retry()
            } else {
                entryDao.updateDownloadState(entryId, DownloadState.ERROR)
                Result.failure()
            }
        }

        entryDao.updateDownloadState(entryId, DownloadState.DOWNLOADING)

        val target = downloadStore.targetArchive(workId, entryId)
        val temp = File(target.parentFile, "${target.name}.tmp.${System.nanoTime()}")

        return try {
            val pages = source.getPageList(entryKey)
            require(pages.isNotEmpty()) { "No pages returned for entry $entryKey" }

            ZipOutputStream(FileOutputStream(temp)).use { zos ->
                pages.forEachIndexed { idx, page ->
                    check(!isStopped) { "Download cancelled" }
                    val rawExt = page.imageUrl
                        ?.substringBefore('?')
                        ?.substringAfterLast('.', "jpg")
                        ?.lowercase()
                    val ext = if (rawExt in ALLOWED_IMAGE_EXTS) rawExt!! else "jpg"
                    val pageBytes = source.fetchPageStream(page).use { imgStream ->
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(16 * 1024)
                        var total = 0
                        while (true) {
                            val r = imgStream.stream.read(buf)
                            if (r < 0) break
                            total += r
                            check(total <= MAX_PAGE_BYTES) { "Page $idx exceeded 50 MB limit" }
                            out.write(buf, 0, r)
                        }
                        out.toByteArray()
                    }
                    val entryName = "page_%04d.%s".format(idx + 1, ext)
                    zos.putNextEntry(ZipEntry(entryName))
                    zos.write(pageBytes)
                    zos.closeEntry()
                }
            }

            if (isStopped) {
                temp.delete()
                return Result.failure()
            }
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            entryDao.updateDownloadState(entryId, DownloadState.DOWNLOADED)
            Result.success()
        } catch (ce: kotlinx.coroutines.CancellationException) {
            temp.delete()
            throw ce
        } catch (_: Throwable) {
            temp.delete()
            if (isStopped) {
                Result.failure()
            } else {
                entryDao.updateDownloadState(entryId, DownloadState.ERROR)
                if (runAttemptCount < 2) Result.retry() else Result.failure()
            }
        }
    }

    companion object {
        const val KEY_SOURCE_ID = "source_id"
        const val KEY_WORK_ID = "work_id"
        const val KEY_ENTRY_ID = "entry_id"
        const val KEY_ENTRY_KEY = "entry_key"
        private const val MAX_PAGE_BYTES = 50 * 1024 * 1024
        private val ALLOWED_IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp", "avif", "gif")
    }
}

@Singleton
class KomnibusDownloadManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val entryDao: EntryDao,
    private val workDao: WorkDao,
    private val notesDao: NotesDao,
    private val preferencesRepository: UserPreferencesRepository,
    private val downloadStore: OfflineDownloadStore,
) {
    private val _isQueuePaused = MutableStateFlow(false)
    val isQueuePaused: StateFlow<Boolean> = _isQueuePaused.asStateFlow()

    private val priorityEntryIds = java.util.Collections.synchronizedList(mutableListOf<String>())

    suspend fun enqueueDownload(
        sourceId: String,
        workId: String,
        entryId: String,
        entryKey: String,
    ) {
        entryDao.updateDownloadState(entryId, DownloadState.QUEUED)
        if (_isQueuePaused.value) {
            return
        }
        enqueueWorkerInternal(sourceId, workId, entryId, entryKey)
    }

    private fun enqueueWorkerInternal(
        sourceId: String,
        workId: String,
        entryId: String,
        entryKey: String,
        policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP,
    ) {
        val input = Data.Builder()
            .putString(IssueDownloadWorker.KEY_SOURCE_ID, sourceId)
            .putString(IssueDownloadWorker.KEY_WORK_ID, workId)
            .putString(IssueDownloadWorker.KEY_ENTRY_ID, entryId)
            .putString(IssueDownloadWorker.KEY_ENTRY_KEY, entryKey)
            .build()

        val request = OneTimeWorkRequestBuilder<IssueDownloadWorker>()
            .setInputData(input)
            .addTag(DOWNLOAD_WORK_TAG)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .build()

        WorkManager.getInstance(context)
            .enqueueUniqueWork("download_$entryId", policy, request)
    }

    suspend fun pauseQueue() {
        _isQueuePaused.value = true
        WorkManager.getInstance(context).cancelAllWorkByTag(DOWNLOAD_WORK_TAG)
        val active = entryDao.observeDownloadQueueEntries().first()
            .filter { it.downloadState == DownloadState.DOWNLOADING }
        active.forEach { entryDao.updateDownloadState(it.id, DownloadState.QUEUED) }
    }

    suspend fun resumeQueue(sourceIdByWorkId: Map<String, String>) {
        _isQueuePaused.value = false
        val queued = entryDao.observeDownloadQueueEntries().first()
            .filter { it.downloadState == DownloadState.QUEUED }
        val prioritySnapshot = synchronized(priorityEntryIds) { priorityEntryIds.toList() }
        val ordered = queued.sortedBy { entry ->
            val idx = prioritySnapshot.indexOf(entry.id)
            if (idx >= 0) idx else Int.MAX_VALUE
        }
        for (entry in ordered) {
            val sourceId = sourceIdByWorkId[entry.workId] ?: continue
            enqueueWorkerInternal(sourceId, entry.workId, entry.id, entry.sourceKey, policy = ExistingWorkPolicy.REPLACE)
        }
    }

    suspend fun moveToFront(entryId: String, sourceId: String, workId: String, entryKey: String) {
        synchronized(priorityEntryIds) {
            priorityEntryIds.remove(entryId)
            priorityEntryIds.add(0, entryId)
        }
        entryDao.updateDownloadState(entryId, DownloadState.QUEUED)
        if (!_isQueuePaused.value) {
            enqueueWorkerInternal(sourceId, workId, entryId, entryKey, policy = ExistingWorkPolicy.REPLACE)
        }
    }

    suspend fun autoCleanupReadDownloadsIfEnabled(
        workId: String,
        isLocalOfflineSource: Boolean,
    ): Int {
        if (isLocalOfflineSource) return 0
        val prefs = preferencesRepository.preferences.first()
        val entries = entryDao.observeEntriesForWork(workId).first().map { it.toDomain() }
        val bookmarkedIds = prefs.pageBookmarks.keys
        val noteProtectedIds = protectedEntryIdsFromNotes(entries)
        val toDelete = AutoDeleteReadPlanner.selectEntryIdsToDelete(
            policy = prefs.autoDeleteReadPolicy,
            isLocalOfflineSource = false,
            entries = entries,
            bookmarkedEntryIds = bookmarkedIds,
            entryIdsWithNotes = noteProtectedIds,
        )
        toDelete.forEach { entryId -> deleteDownload(workId, entryId) }
        return toDelete.size
    }

    suspend fun clearAllReadDownloads(
        localWorkIds: Set<String>,
    ): Int {
        val prefs = preferencesRepository.preferences.first()
        val bookmarkedIds = prefs.pageBookmarks.keys
        val allEntries = entryDao.getAll().map { it.toDomain() }
        val noteProtectedIds = protectedEntryIdsFromNotes(allEntries)
        val candidates = allEntries.filter { entry ->
            entry.workId !in localWorkIds &&
                entry.isRead &&
                entry.downloadState == DownloadState.DOWNLOADED &&
                entry.id !in bookmarkedIds &&
                entry.id !in noteProtectedIds
        }
        candidates.forEach { deleteDownload(it.workId, it.id) }
        return candidates.size
    }

    private suspend fun protectedEntryIdsFromNotes(entries: List<Entry>): Set<String> {
        if (entries.isEmpty()) return emptySet()
        val activeNotes = runCatching {
            notesDao.getAllNotes().filter { it.deletedAtEpochMs == null }
        }.getOrDefault(emptyList())
        if (activeNotes.isEmpty()) return emptySet()
        val worksById = runCatching { workDao.getAll().associateBy { it.id } }.getOrDefault(emptyMap())
        val notedTokens = activeNotes.flatMap { listOfNotNull(it.comicSlug, it.canonicalIssueKey, it.fileFingerprint) }.toSet()
        val trailingNumRegex = Regex("(\\d+(?:\\.\\d+)?)\\s*$")
        val yearSuffixRegex = Regex("\\s*\\((?:19|20)\\d{2}\\)\\s*$")
        val volSuffixRegex = Regex("\\s*(?:vol(?:ume)?\\.?\\s*\\d+)\\s*$", RegexOption.IGNORE_CASE)
        val nonAlnumRegex = Regex("[^a-z0-9]+")
        fun normSeries(raw: String): String = raw.trim().lowercase()
            .let { yearSuffixRegex.replace(it, "") }
            .let { volSuffixRegex.replace(it, "") }
            .removePrefix("the ").removePrefix("a ").removePrefix("an ")
            .let { nonAlnumRegex.replace(it, " ").trim() }

        return entries.filter { entry ->
            if (entry.id in notedTokens) return@filter true
            val workTitle = worksById[entry.workId]?.title?.let(::normSeries) ?: return@filter false
            activeNotes.any { note ->
                val noteSeries = normSeries(note.seriesTitle)
                if (noteSeries.isBlank() || noteSeries != workTitle) return@any false
                if (note.issueLabel.equals(entry.title, ignoreCase = true)) return@any true
                val entryNum = entry.number ?: return@any false
                val noteNum = trailingNumRegex.find(note.canonicalIssueKey)?.groupValues?.getOrNull(1)?.toFloatOrNull()
                    ?: trailingNumRegex.find(note.issueLabel)?.groupValues?.getOrNull(1)?.toFloatOrNull()
                noteNum != null && kotlin.math.abs(noteNum - entryNum) < 0.001f
            }
        }.map { it.id }.toSet()
    }

    fun computePerSeriesStorage(): List<SeriesStorageUsage> =
        downloadStore.computePerSeriesUsage()

    suspend fun deleteAllDownloadsForWork(workId: String): Int {
        val entries = entryDao.observeEntriesForWork(workId).first()
            .filter { it.downloadState == DownloadState.DOWNLOADED || it.downloadState == DownloadState.QUEUED || it.downloadState == DownloadState.DOWNLOADING }
        entries.forEach { deleteDownload(workId, it.id) }
        return entries.size
    }

    suspend fun cancelDownload(entryId: String) {
        WorkManager.getInstance(context).cancelUniqueWork("download_$entryId")
        val existing = entryDao.getById(entryId)
        if (existing != null && existing.downloadState != DownloadState.DOWNLOADED) {
            entryDao.updateDownloadState(entryId, DownloadState.NOT_DOWNLOADED)
        }
    }

    suspend fun cancelAllActiveDownloads() {
        WorkManager.getInstance(context).cancelAllWorkByTag(DOWNLOAD_WORK_TAG)
        entryDao.resetActiveDownloadStates()
    }

    suspend fun deleteDownload(workId: String, entryId: String) {
        WorkManager.getInstance(context).cancelUniqueWork("download_$entryId")
        downloadStore.deleteArchive(workId, entryId)
        entryDao.updateDownloadState(entryId, DownloadState.NOT_DOWNLOADED)
    }

    suspend fun deleteAllDownloads(): Int {
        WorkManager.getInstance(context).cancelAllWorkByTag(DOWNLOAD_WORK_TAG)
        val count = downloadStore.deleteAllArchives()
        entryDao.resetAllDownloadStates()
        return count
    }

    fun getArchiveSizeBytes(workId: String, entryId: String): Long =
        downloadStore.fileSizeBytes(workId, entryId)

    fun computeStorageBreakdown(): StorageBreakdown =
        downloadStore.computeStorageBreakdown()

    fun clearTemporaryCaches(): Long =
        downloadStore.clearTemporaryCaches()

    fun getOfflineArchive(workId: String, entryId: String): File? =
        downloadStore.getDownloadedArchiveOrNull(workId, entryId)

    companion object {
        const val DOWNLOAD_WORK_TAG = "komnibus_download"
    }
}
