package app.komnibus.source.local

import app.komnibus.source.api.ImageStream
import app.komnibus.source.api.PageSource
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import java.io.ByteArrayInputStream
import java.io.File

/**
 * Streams pages and ComicInfo.xml from `.cb7` / `.7z` comic archives.
 */
object Cb7ArchiveReader {

    fun listPages(archiveFile: File): List<PageSource> {
        SevenZFile.builder().setFile(archiveFile).get().use { sevenZ ->
            val names = mutableListOf<String>()
            var entry = sevenZ.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val normalized = entry.name.replace('\\', '/')
                    if (LocalFileRules.isSupportedImage(normalized)) {
                        names += normalized
                    }
                }
                entry = sevenZ.nextEntry
            }
            return names.sortedWith(NaturalOrderComparator).mapIndexed { idx, entryName ->
                PageSource(
                    index = idx,
                    archiveEntryPath = "${archiveFile.absolutePath}::cb7:$entryName",
                )
            }
        }
    }

    fun readComicInfo(archiveFile: File): ComicInfoMetadata? = runCatching {
        SevenZFile.builder().setFile(archiveFile).get().use { sevenZ ->
            var entry = sevenZ.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && entry.name.replace('\\', '/').substringAfterLast('/').equals("ComicInfo.xml", ignoreCase = true)) {
                    val bytes = readCurrentEntryBytes(sevenZ, entry.size, MAX_XML_BYTES)
                    return ComicInfoParser.parse(ByteArrayInputStream(bytes))
                }
                entry = sevenZ.nextEntry
            }
            null
        }
    }.getOrNull()

    fun openPageStream(archiveFile: File, entryName: String): ImageStream {
        SevenZFile.builder().setFile(archiveFile).get().use { sevenZ ->
            var entry = sevenZ.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && entry.name.replace('\\', '/') == entryName) {
                    val bytes = readCurrentEntryBytes(sevenZ, entry.size, MAX_PAGE_BYTES)
                    return ImageStream(
                        stream = ByteArrayInputStream(bytes),
                        mimeType = LocalFileRules.mimeTypeForFileName(entryName),
                        contentLength = bytes.size.toLong(),
                    )
                }
                entry = sevenZ.nextEntry
            }
            throw IllegalArgumentException("Entry '$entryName' not found in ${archiveFile.name}")
        }
    }

    private const val MAX_PAGE_BYTES = 50 * 1024 * 1024
    private const val MAX_XML_BYTES = 2 * 1024 * 1024

    private fun readCurrentEntryBytes(sevenZ: SevenZFile, expectedSize: Long, maxBytes: Int): ByteArray {
        if (expectedSize > maxBytes.toLong()) {
            throw java.io.IOException("CB7 entry exceeds safety limit of ${maxBytes / (1024 * 1024)} MB")
        }
        val initialCap = expectedSize.coerceIn(4096L, 1024L * 1024L).toInt()
        val out = java.io.ByteArrayOutputStream(initialCap)
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = sevenZ.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw java.io.IOException("CB7 entry exceeds safety limit of ${maxBytes / (1024 * 1024)} MB")
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }
}
