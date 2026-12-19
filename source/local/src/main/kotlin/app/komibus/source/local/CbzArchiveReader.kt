package app.komibus.source.local

import app.komibus.source.api.ImageStream
import app.komibus.source.api.PageSource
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
                .filter { !it.isDirectory && LocalFileRules.isSupportedImage(it.name) }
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
                .firstOrNull { !it.isDirectory && it.name.substringAfterLast('/').equals("ComicInfo.xml", ignoreCase = true) }
                ?: return null
            zip.getInputStream(entry).use { ComicInfoParser.parse(it) }
        }
    }.getOrNull()

    fun openPageStream(archiveFile: File, entryName: String): ImageStream {
        ZipFile(archiveFile).use { zip ->
            val entry = zip.getEntry(entryName)
                ?: throw IllegalArgumentException("Entry '$entryName' not found in ${archiveFile.name}")
            val bytes = zip.getInputStream(entry).use { it.readBytes() }
            return ImageStream(
                stream = ByteArrayInputStream(bytes),
                mimeType = LocalFileRules.mimeTypeForFileName(entryName),
                contentLength = bytes.size.toLong(),
            )
        }
    }
}
