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
import app.komnibus.core.model.DownloadState
import app.komnibus.source.api.SourceRegistry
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
        val temp = File(target.parentFile, "${target.name}.tmp")

        return runCatching {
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

            if (target.exists()) target.delete()
            check(temp.renameTo(target)) { "Failed to finalize offline CBZ archive" }
            entryDao.updateDownloadState(entryId, DownloadState.DOWNLOADED)
            Result.success()
        }.getOrElse {
            temp.delete()
            entryDao.updateDownloadState(entryId, DownloadState.ERROR)
            if (runAttemptCount < 2) Result.retry() else Result.failure()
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
    private val downloadStore: OfflineDownloadStore,
) {
    suspend fun enqueueDownload(
        sourceId: String,
        workId: String,
        entryId: String,
        entryKey: String,
    ) {
        entryDao.updateDownloadState(entryId, DownloadState.QUEUED)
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
            .enqueueUniqueWork("download_$entryId", ExistingWorkPolicy.KEEP, request)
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
