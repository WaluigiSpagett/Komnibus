package app.komibus.source.local

import app.komibus.source.api.ImageStream
import app.komibus.source.api.PageSource
import com.github.junrar.Archive
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Streams pages and ComicInfo.xml from `.cbr` / `.rar` comic archives.
 */
object CbrArchiveReader {

    fun listPages(archiveFile: File): List<PageSource> {
        Archive(archiveFile).use { rar ->
            val names = rar.fileHeaders
                .asSequence()
                .filter { !it.isDirectory }
                .map { it.fileName.replace('\\', '/') }
                .filter { LocalFileRules.isSupportedImage(it) }
                .sortedWith(NaturalOrderComparator)
                .toList()

            return names.mapIndexed { idx, entryName ->
                PageSource(
                    index = idx,
                    archiveEntryPath = "${archiveFile.absolutePath}::cbr:$entryName",
                )
            }
        }
    }

    fun readComicInfo(archiveFile: File): ComicInfoMetadata? = runCatching {
        Archive(archiveFile).use { rar ->
            val header = rar.fileHeaders.firstOrNull { h ->
                !h.isDirectory && h.fileName.replace('\\', '/').substringAfterLast('/').equals("ComicInfo.xml", ignoreCase = true)
            } ?: return null
            val out = ByteArrayOutputStream()
            rar.extractFile(header, out)
            ComicInfoParser.parse(ByteArrayInputStream(out.toByteArray()))
        }
    }.getOrNull()

    fun openPageStream(archiveFile: File, entryName: String): ImageStream {
        Archive(archiveFile).use { rar ->
            val header = rar.fileHeaders.firstOrNull {
                !it.isDirectory && it.fileName.replace('\\', '/') == entryName
            } ?: throw IllegalArgumentException("Entry '$entryName' not found in ${archiveFile.name}")
            val out = ByteArrayOutputStream()
            rar.extractFile(header, out)
            val bytes = out.toByteArray()
            return ImageStream(
                stream = ByteArrayInputStream(bytes),
                mimeType = LocalFileRules.mimeTypeForFileName(entryName),
                contentLength = bytes.size.toLong(),
            )
        }
    }
}
