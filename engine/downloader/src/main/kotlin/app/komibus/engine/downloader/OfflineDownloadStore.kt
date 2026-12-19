package app.komibus.engine.downloader

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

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
        return File(dir, "$safeEntry.cbz")
    }

    fun getDownloadedArchiveOrNull(workId: String, entryId: String): File? {
        val file = targetArchive(workId, entryId)
        return file.takeIf { it.exists() && it.length() > 0L }
    }

    fun deleteArchive(workId: String, entryId: String): Boolean =
        targetArchive(workId, entryId).delete()

    fun totalDownloadedBytes(): Long =
        rootDir.walkTopDown().filter { it.isFile && it.extension == "cbz" }.sumOf { it.length() }

    private fun String.sanitize(): String = replace(Regex("[^a-zA-Z0-9._-]"), "_")
}
