package app.komnibus.source.local

import app.komnibus.source.api.ImageStream
import app.komnibus.source.api.PageSource
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipFile

/**
 * Streams pages and ComicInfo.xml directly out of `.cbz`/`.zip` comic archives
 * without unpacking the entire archive to disk.
 */
object CbzArchiveReader {

    fun listPages(archiveFile: File): List<PageSource> {
        ZipFile(archiveFile).use { zip ->
            val imageNames = zip.entries()
                .asSequence()
                .filter { !it.isDirectory && LocalFileRules.isSupportedImage(it.name.replace('\\', '/')) }
                .map { it.name }
                .sortedWith(NaturalOrderComparator)
                .toList()

            return imageNames.mapIndexed { index, entryName ->
                PageSource(
                    index = index,
                    archiveEntryPath = "${archiveFile.absolutePath}::$entryName",
                )
            }
        }
    }

    fun readComicInfo(archiveFile: File): ComicInfoMetadata? = runCatching {
        ZipFile(archiveFile).use { zip ->
            val entry = zip.entries()
                .asSequence()
                .firstOrNull {
                    !it.isDirectory &&
                        it.name.replace('\\', '/').substringAfterLast('/').equals("ComicInfo.xml", ignoreCase = true)
                }
                ?: return null
            val bytes = zip.getInputStream(entry).use { readBounded(it, MAX_XML_BYTES) }
            ComicInfoParser.parse(ByteArrayInputStream(bytes))
        }
    }.getOrNull()

    fun openPageStream(archiveFile: File, entryName: String): ImageStream {
        ZipFile(archiveFile).use { zip ->
            val entry = zip.getEntry(entryName)
                ?: throw IllegalArgumentException("Entry '$entryName' not found in ${archiveFile.name}")
            val bytes = zip.getInputStream(entry).use { readBounded(it, MAX_PAGE_BYTES) }
            return ImageStream(
                stream = ByteArrayInputStream(bytes),
                mimeType = LocalFileRules.mimeTypeForFileName(entryName),
                contentLength = bytes.size.toLong(),
            )
        }
    }

    private const val MAX_PAGE_BYTES = 50 * 1024 * 1024
    private const val MAX_XML_BYTES = 2 * 1024 * 1024

    private fun readBounded(input: java.io.InputStream, maxBytes: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read < 0) break
            total += read
            if (total > maxBytes) {
                throw java.io.IOException("Archive entry exceeds safety limit of ${maxBytes / (1024 * 1024)} MB")
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }
}
