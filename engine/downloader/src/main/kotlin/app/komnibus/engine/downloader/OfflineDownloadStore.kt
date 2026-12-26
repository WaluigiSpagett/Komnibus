package app.komnibus.engine.downloader

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class StorageBreakdown(
    val downloadsBytes: Long = 0L,
    val cacheBytes: Long = 0L,
    val modelsBytes: Long = 0L,
) {
    val totalBytes: Long get() = downloadsBytes + cacheBytes + modelsBytes
}

data class SeriesStorageUsage(
    val workId: String,
    val archiveCount: Int,
    val totalBytes: Long,
)

/**
 * Manages downloaded issues stored as portable, self-contained `.cbz` files
 * under `<externalFilesDir>/downloads/<workId>/<entryId>.cbz`.
 */
@Singleton
class OfflineDownloadStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val rootDir: File by lazy {
        File(context.getExternalFilesDir(null) ?: context.filesDir, "downloads").apply { mkdirs() }
    }

    fun targetArchive(workId: String, entryId: String): File {
        val safeWork = workId.sanitize()
        val safeEntry = entryId.sanitize()
        val dir = File(rootDir, safeWork).apply { mkdirs() }
        val target = File(dir, "$safeEntry.cbz")
        require(target.canonicalPath.startsWith(rootDir.canonicalPath + File.separator)) {
            "Invalid download archive path"
        }
        return target
    }

    fun getDownloadedArchiveOrNull(workId: String, entryId: String): File? {
        val file = targetArchive(workId, entryId)
        return file.takeIf { it.exists() && it.length() > 0L }
    }

    fun fileSizeBytes(workId: String, entryId: String): Long =
        getDownloadedArchiveOrNull(workId, entryId)?.length() ?: 0L

    fun deleteArchive(workId: String, entryId: String): Boolean =
        targetArchive(workId, entryId).delete()

    fun deleteAllArchives(): Int {
        var deleted = 0
        rootDir.walkBottomUp().forEach { file ->
            if (file == rootDir) return@forEach
            if (file.isFile && (file.extension == "cbz" || file.extension == "tmp")) {
                if (file.delete()) deleted++
            } else if (file.isDirectory && file.listFiles().isNullOrEmpty()) {
                file.delete()
            }
        }
        return deleted
    }

    fun totalDownloadedBytes(): Long =
        rootDir.walkTopDown().filter { it.isFile && it.extension == "cbz" }.sumOf { it.length() }

    fun computeStorageBreakdown(): StorageBreakdown = StorageBreakdown(
        downloadsBytes = totalDownloadedBytes(),
        cacheBytes = dirSize(context.cacheDir),
        modelsBytes = dirSize(File(context.filesDir, "models")),
    )

    fun computePerSeriesUsage(): List<SeriesStorageUsage> {
        val dirs = rootDir.listFiles()?.filter { it.isDirectory } ?: return emptyList()
        return dirs.mapNotNull { dir ->
            val archives = dir.listFiles()?.filter { it.isFile && it.extension == "cbz" }.orEmpty()
            if (archives.isEmpty()) return@mapNotNull null
            SeriesStorageUsage(
                workId = dir.name,
                archiveCount = archives.size,
                totalBytes = archives.sumOf { it.length() },
            )
        }.sortedByDescending { it.totalBytes }
    }

    fun clearTemporaryCaches(): Long {
        val targets = listOf(
            "image_cache",
            "komnibus_http_cache",
            "local_covers",
            "saf_archives",
            "app_updates",
        )
        var freed = 0L
        targets.forEach { name ->
            val dir = File(context.cacheDir, name)
            if (dir.exists()) {
                freed += dirSize(dir)
                dir.deleteRecursively()
            }
        }
        return freed
    }

    private fun dirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        return runCatching {
            dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }.getOrDefault(0L)
    }

    private fun String.sanitize(): String = replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "item" }
}
