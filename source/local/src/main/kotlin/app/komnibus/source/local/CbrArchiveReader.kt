package app.komnibus.source.local

import app.komnibus.source.api.ImageStream
import app.komnibus.source.api.PageSource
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
            if (header.fullUnpackSize > MAX_XML_BYTES) return null
            val out = BoundedByteArrayOutputStream(MAX_XML_BYTES)
            rar.extractFile(header, out)
            ComicInfoParser.parse(ByteArrayInputStream(out.toByteArray()))
        }
    }.getOrNull()

    fun openPageStream(archiveFile: File, entryName: String): ImageStream {
        Archive(archiveFile).use { rar ->
            val header = rar.fileHeaders.firstOrNull {
                !it.isDirectory && it.fileName.replace('\\', '/') == entryName
            } ?: throw IllegalArgumentException("Entry '$entryName' not found in ${archiveFile.name}")
            if (header.fullUnpackSize > MAX_PAGE_BYTES) {
                throw java.io.IOException("CBR entry exceeds 50 MB safety limit")
            }
            val out = BoundedByteArrayOutputStream(MAX_PAGE_BYTES)
            rar.extractFile(header, out)
            val bytes = out.toByteArray()
            return ImageStream(
                stream = ByteArrayInputStream(bytes),
                mimeType = LocalFileRules.mimeTypeForFileName(entryName),
                contentLength = bytes.size.toLong(),
            )
        }
    }

    private const val MAX_PAGE_BYTES = 50 * 1024 * 1024
    private const val MAX_XML_BYTES = 2 * 1024 * 1024

    private class BoundedByteArrayOutputStream(private val maxBytes: Int) : ByteArrayOutputStream() {
        override fun write(b: Int) {
            if (count + 1 > maxBytes) throw java.io.IOException("CBR entry exceeds safety limit")
            super.write(b)
        }
        override fun write(b: ByteArray, off: Int, len: Int) {
            if (count + len > maxBytes) throw java.io.IOException("CBR entry exceeds safety limit")
            super.write(b, off, len)
        }
    }
}
