package app.komibus.engine.sync

import app.komibus.core.model.ComicFormat
import app.komibus.core.model.Entry
import app.komibus.core.model.EntryType
import app.komibus.core.model.PublicationStatus
import app.komibus.core.model.Work
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

data class ImportedMihonBackup(
    val works: List<Work>,
    val entries: List<Entry>,
)

/**
 * Lightweight zero-dependency Protobuf wire-format decoder for Mihon/Tachiyomi `.tachibk` backups.
 * Unzips gzip stream and decodes `Backup` (field 1: repeated BackupManga) -> `BackupManga` & `BackupChapter`
 * into Komibus domain [Work] and [Entry] records.
 */
object MihonBackupImporter {

    fun parseTachibk(inputStream: InputStream): ImportedMihonBackup {
        val rawBytes = inputStream.readBytes()
        val protoBytes = if (rawBytes.size >= 2 && rawBytes[0] == 0x1f.toByte() && rawBytes[1] == 0x8b.toByte()) {
            GZIPInputStream(ByteArrayInputStream(rawBytes)).use { it.readBytes() }
        } else {
            rawBytes
        }

        val works = mutableListOf<Work>()
        val entries = mutableListOf<Entry>()

        val reader = ProtoWireReader(protoBytes)
        while (reader.hasRemaining()) {
            val tag = reader.readVarint()
            val fieldNum = (tag ushr 3).toInt()
            val wireType = (tag and 0x7).toInt()
            if (fieldNum == 1 && wireType == 2) {
                val mangaBytes = reader.readBytes()
                val (work, mangaEntries) = parseBackupManga(mangaBytes)
                works += work
                entries += mangaEntries
            } else {
                reader.skip(wireType)
            }
        }
        return ImportedMihonBackup(works = works, entries = entries)
    }

    private fun parseBackupManga(bytes: ByteArray): Pair<Work, List<Entry>> {
        var sourceNum = 0L
        var url = ""
        var title = ""
        var artist: String? = null
        var author: String? = null
        var description: String? = null
        val genres = mutableListOf<String>()
        var status = 0
        var thumbUrl: String? = null
        var dateAdded = System.currentTimeMillis()
        val rawChapters = mutableListOf<ByteArray>()

        val r = ProtoWireReader(bytes)
        while (r.hasRemaining()) {
            val tag = r.readVarint()
            val field = (tag ushr 3).toInt()
            val wire = (tag and 0x7).toInt()
            when {
                field == 1 && wire == 0 -> sourceNum = r.readVarint()
                field == 2 && wire == 2 -> url = r.readString()
                field == 3 && wire == 2 -> title = r.readString()
                field == 4 && wire == 2 -> artist = r.readString()
                field == 5 && wire == 2 -> author = r.readString()
                field == 6 && wire == 2 -> description = r.readString()
                field == 7 && wire == 2 -> genres += r.readString()
                field == 8 && wire == 0 -> status = r.readVarint().toInt()
                field == 9 && wire == 2 -> thumbUrl = r.readString()
                field == 10 && wire == 0 -> dateAdded = r.readVarint()
                field == 16 && wire == 2 -> rawChapters += r.readBytes()
                else -> r.skip(wire)
            }
        }

        val sourceId = "mihon-apk:$sourceNum"
        val workId = "$sourceId::$url".stableId()
        val lowerGenres = genres.map { it.lowercase() }
        val format = when {
            lowerGenres.any { it.contains("webtoon") || it.contains("manhwa") || it.contains("long strip") } -> ComicFormat.WEBTOON
            lowerGenres.any { it.contains("comic") || it.contains("marvel") || it.contains("dc") } -> ComicFormat.WESTERN_COMIC
            else -> ComicFormat.MANGA
        }

        val work = Work(
            id = workId,
            sourceId = sourceId,
            sourceKey = url,
            title = title.ifBlank { url },
            format = format,
            coverUrl = thumbUrl?.takeIf { it.isNotBlank() },
            summary = description?.takeIf { it.isNotBlank() },
            authors = author?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList(),
            artists = artist?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList(),
            genres = genres,
            status = when (status) {
                1 -> PublicationStatus.ONGOING
                2, 4 -> PublicationStatus.COMPLETED
                5 -> PublicationStatus.CANCELLED
                6 -> PublicationStatus.HIATUS
                else -> PublicationStatus.UNKNOWN
            },
            inLibrary = true,
            addedAtEpochMs = dateAdded,
            updatedAtEpochMs = System.currentTimeMillis(),
        )

        val entries = rawChapters.map { chBytes -> parseBackupChapter(workId, chBytes) }
        return work to entries
    }

    private fun parseBackupChapter(workId: String, bytes: ByteArray): Entry {
        var url = ""
        var name = ""
        var scanlator: String? = null
        var read = false
        var lastPageRead = 0
        var dateUpload = 0L
        var chapterNumber = -1f

        val r = ProtoWireReader(bytes)
        while (r.hasRemaining()) {
            val tag = r.readVarint()
            val field = (tag ushr 3).toInt()
            val wire = (tag and 0x7).toInt()
            when {
                field == 1 && wire == 2 -> url = r.readString()
                field == 2 && wire == 2 -> name = r.readString()
                field == 3 && wire == 2 -> scanlator = r.readString()
                field == 4 && wire == 0 -> read = r.readVarint() != 0L
                field == 6 && wire == 0 -> lastPageRead = r.readVarint().toInt()
                field == 8 && wire == 0 -> dateUpload = r.readVarint()
                field == 9 && wire == 5 -> chapterNumber = r.readFloat32()
                else -> r.skip(wire)
            }
        }

        return Entry(
            id = "$workId::$url".stableId(),
            workId = workId,
            sourceKey = url,
            title = name.ifBlank { url },
            number = chapterNumber.takeIf { it >= 0f },
            type = EntryType.CHAPTER,
            scanlatorOrImprint = scanlator?.takeIf { it.isNotBlank() },
            isRead = read,
            lastPageRead = lastPageRead,
            publishedAtEpochMs = dateUpload.takeIf { it > 0L },
            lastReadAtEpochMs = if (read || lastPageRead > 0) System.currentTimeMillis() else null,
        )
    }

    private class ProtoWireReader(private val data: ByteArray) {
        private var pos = 0

        fun hasRemaining(): Boolean = pos < data.size

        fun readVarint(): Long {
            var result = 0L
            var shift = 0
            while (pos < data.size) {
                val b = data[pos++].toInt() and 0xFF
                result = result or ((b and 0x7F).toLong() shl shift)
                if ((b and 0x80) == 0) return result
                shift += 7
            }
            return result
        }

        fun readBytes(): ByteArray {
            val len = readVarint().toInt().coerceAtLeast(0)
            val end = (pos + len).coerceAtMost(data.size)
            val slice = data.copyOfRange(pos, end)
            pos = end
            return slice
        }

        fun readString(): String = readBytes().toString(Charsets.UTF_8)

        fun readFloat32(): Float {
            if (pos + 4 > data.size) return -1f
            val v = ByteBuffer.wrap(data, pos, 4).order(ByteOrder.LITTLE_ENDIAN).float
            pos += 4
            return v
        }

        fun skip(wireType: Int) {
            when (wireType) {
                0 -> readVarint()
                1 -> pos = (pos + 8).coerceAtMost(data.size)
                2 -> readBytes()
                5 -> pos = (pos + 4).coerceAtMost(data.size)
                else -> pos = data.size
            }
        }
    }

    private fun String.stableId(): String =
        MessageDigest.getInstance("SHA-1").digest(toByteArray()).joinToString("") { "%02x".format(it) }.take(20)
}
