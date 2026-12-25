package app.komnibus.engine.sync

import app.komnibus.core.model.ComicFormat
import app.komnibus.core.model.Entry
import app.komnibus.core.model.EntryType
import app.komnibus.core.model.PublicationStatus
import app.komnibus.core.model.ReadingMode
import app.komnibus.core.model.RepoKind
import app.komnibus.core.model.SubscribedRepo
import app.komnibus.core.model.Work
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

data class ImportedMihonBackup(
    val works: List<Work>,
    val entries: List<Entry>,
    val repos: List<SubscribedRepo> = emptyList(),
    val categoryNames: List<String> = emptyList(),
    val sourceNamesById: Map<Long, String> = emptyMap(),
)

/**
 * Zero-dependency Protobuf wire-format decoder for Tachiyomi / Mihon `.tachibk` and `.proto.gz` backups.
 * Carries over:
 * - Library works (`BackupManga`), metadata, `favorite` flag, and reading mode (`viewer_flags`)
 * - Chapters (`BackupChapter`) with `read`, `lastPageRead`, `chapterNumber`, `scanlator`, `dateUpload`
 * - Reading history timestamps (`BackupHistory`)
 * - User categories (`BackupCategory`) preserved as tags on imported works
 * - Source names (`BackupSource`)
 * - Extension repositories (`BackupExtensionRepos`) auto-imported into Komnibus's `SubscribedRepo` list
 */
object MihonBackupImporter {

    private data class RawCategory(val name: String, val order: Long)
    private data class RawMangaRecord(
        val work: Work,
        val entries: List<Entry>,
        val categoryOrders: List<Long>,
    )

    private const val MAX_BACKUP_BYTES = 50 * 1024 * 1024

    fun parseTachibk(inputStream: InputStream): ImportedMihonBackup {
        val rawBytes = readBounded(inputStream, MAX_BACKUP_BYTES)
        val protoBytes = if (rawBytes.size >= 2 && rawBytes[0] == 0x1f.toByte() && rawBytes[1] == 0x8b.toByte()) {
            GZIPInputStream(ByteArrayInputStream(rawBytes)).use { readBounded(it, MAX_BACKUP_BYTES) }
        } else {
            rawBytes
        }

        val rawMangas = mutableListOf<RawMangaRecord>()
        val rawCategories = mutableListOf<RawCategory>()
        val sourceNames = linkedMapOf<Long, String>()
        val repos = mutableListOf<SubscribedRepo>()

        val reader = ProtoWireReader(protoBytes)
        while (reader.hasRemaining()) {
            val tag = reader.readVarint()
            val fieldNum = (tag ushr 3).toInt()
            val wireType = (tag and 0x7).toInt()
            when {
                fieldNum == 1 && wireType == 2 -> rawMangas += parseBackupManga(reader.readBytes())
                fieldNum == 2 && wireType == 2 -> parseBackupCategory(reader.readBytes())?.let { rawCategories += it }
                fieldNum == 101 && wireType == 2 -> parseBackupSource(reader.readBytes())?.let { (id, name) ->
                    sourceNames[id] = name
                }
                fieldNum == 106 && wireType == 2 -> parseBackupExtensionRepo(reader.readBytes())?.let { repos += it }
                else -> reader.skip(wireType)
            }
        }

        val categoryByOrder = rawCategories.associate { it.order to it.name }
        val works = rawMangas.map { rec ->
            val mappedCats = rec.categoryOrders.mapNotNull { categoryByOrder[it] }
            if (mappedCats.isEmpty()) {
                rec.work
            } else {
                rec.work.copy(genres = (rec.work.genres + mappedCats).distinct())
            }
        }
        val entries = rawMangas.flatMap { it.entries }

        return ImportedMihonBackup(
            works = works,
            entries = entries,
            repos = repos.distinctBy { it.indexUrl },
            categoryNames = rawCategories.sortedBy { it.order }.map { it.name },
            sourceNamesById = sourceNames,
        )
    }

    private fun parseBackupCategory(bytes: ByteArray): RawCategory? {
        var name = ""
        var order = 0L
        val r = ProtoWireReader(bytes)
        while (r.hasRemaining()) {
            val tag = r.readVarint()
            val field = (tag ushr 3).toInt()
            val wire = (tag and 0x7).toInt()
            when {
                field == 1 && wire == 2 -> name = r.readString()
                field == 2 && wire == 0 -> order = r.readVarint()
                else -> r.skip(wire)
            }
        }
        return name.takeIf { it.isNotBlank() }?.let { RawCategory(it, order) }
    }

    private fun parseBackupSource(bytes: ByteArray): Pair<Long, String>? {
        var name = ""
        var sourceId = 0L
        val r = ProtoWireReader(bytes)
        while (r.hasRemaining()) {
            val tag = r.readVarint()
            val field = (tag ushr 3).toInt()
            val wire = (tag and 0x7).toInt()
            when {
                field == 1 && wire == 2 -> name = r.readString()
                field == 2 && wire == 0 -> sourceId = r.readVarint()
                else -> r.skip(wire)
            }
        }
        return if (sourceId != 0L && name.isNotBlank()) sourceId to name else null
    }

    private fun parseBackupExtensionRepo(bytes: ByteArray): SubscribedRepo? {
        var baseUrl = ""
        var name = ""
        var shortName = ""
        val r = ProtoWireReader(bytes)
        while (r.hasRemaining()) {
            val tag = r.readVarint()
            val field = (tag ushr 3).toInt()
            val wire = (tag and 0x7).toInt()
            when {
                field == 1 && wire == 2 -> baseUrl = r.readString()
                field == 2 && wire == 2 -> name = r.readString()
                field == 3 && wire == 2 -> shortName = r.readString()
                else -> r.skip(wire)
            }
        }
        val cleanBase = baseUrl.trim().trimEnd('/')
        if (!cleanBase.startsWith("http://") && !cleanBase.startsWith("https://")) return null
        val indexUrl = if (cleanBase.endsWith(".json")) cleanBase else "$cleanBase/index.min.json"
        val displayName = name.ifBlank { shortName }.ifBlank { cleanBase }
        return SubscribedRepo(
            id = "mihon-repo:${indexUrl.stableId()}",
            kind = RepoKind.MIHON_EXTENSIONS,
            name = displayName,
            indexUrl = indexUrl,
            enabled = true,
        )
    }

    private fun parseBackupManga(bytes: ByteArray): RawMangaRecord {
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
        var favorite = true
        var viewerFlags = 0
        val categoryOrders = mutableListOf<Long>()
        val rawChapters = mutableListOf<ByteArray>()
        val historyByChapterUrl = mutableMapOf<String, Long>()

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
                field == 17 && wire == 0 -> categoryOrders += r.readVarint()
                field == 17 && wire == 2 -> {
                    val packed = ProtoWireReader(r.readBytes())
                    while (packed.hasRemaining()) categoryOrders += packed.readVarint()
                }
                field == 100 && wire == 0 -> favorite = r.readVarint() != 0L
                field == 103 && wire == 0 -> viewerFlags = r.readVarint().toInt()
                field == 104 && wire == 2 -> parseBackupHistory(r.readBytes())?.let { (chUrl, lastRead) ->
                    val prev = historyByChapterUrl[chUrl] ?: 0L
                    if (lastRead > prev) historyByChapterUrl[chUrl] = lastRead
                }
                else -> r.skip(wire)
            }
        }

        val sourceId = "mihon-apk:$sourceNum"
        val workId = "$sourceId::$url".stableId()
        val lowerGenres = genres.map { it.lowercase() }
        val readingModeOverride = mapViewerFlags(viewerFlags)
        val format = when {
            readingModeOverride == ReadingMode.WEBTOON_VERTICAL -> ComicFormat.WEBTOON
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
            inLibrary = favorite,
            readingModeOverride = readingModeOverride,
            addedAtEpochMs = dateAdded,
            updatedAtEpochMs = System.currentTimeMillis(),
        )

        val entries = rawChapters.map { chBytes -> parseBackupChapter(workId, chBytes, historyByChapterUrl) }
        return RawMangaRecord(work = work, entries = entries, categoryOrders = categoryOrders)
    }

    private fun parseBackupHistory(bytes: ByteArray): Pair<String, Long>? {
        var url = ""
        var lastRead = 0L
        val r = ProtoWireReader(bytes)
        while (r.hasRemaining()) {
            val tag = r.readVarint()
            val field = (tag ushr 3).toInt()
            val wire = (tag and 0x7).toInt()
            when {
                field == 1 && wire == 2 -> url = r.readString()
                field == 2 && wire == 0 -> lastRead = r.readVarint()
                else -> r.skip(wire)
            }
        }
        return if (url.isNotBlank() && lastRead > 0L) url to lastRead else null
    }

    private fun parseBackupChapter(
        workId: String,
        bytes: ByteArray,
        historyByChapterUrl: Map<String, Long>,
    ): Entry {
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

        val historyTs = historyByChapterUrl[url]
        val lastReadTs = historyTs ?: if (read || lastPageRead > 0) System.currentTimeMillis() else null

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
            lastReadAtEpochMs = lastReadTs,
        )
    }

    /**
     * Maps Tachiyomi/Mihon `ReadingModeType` bitmask (lower bits of `viewer_flags`) into Komnibus [ReadingMode].
     */
    private fun mapViewerFlags(viewerFlags: Int): ReadingMode? = when (viewerFlags and 0x07) {
        1 -> ReadingMode.SINGLE_PAGE_LTR
        2 -> ReadingMode.SINGLE_PAGE_RTL
        4, 5 -> ReadingMode.WEBTOON_VERTICAL
        else -> null
    }

    private fun readBounded(input: InputStream, maxBytes: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read < 0) break
            total += read
            if (total > maxBytes) {
                throw java.io.IOException("Backup file exceeds 50 MB safety limit")
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private class ProtoWireReader(private val data: ByteArray) {
        private var pos = 0

        fun hasRemaining(): Boolean = pos < data.size

        fun readVarint(): Long {
            var result = 0L
            var shift = 0
            while (pos < data.size && shift < 64) {
                val b = data[pos++].toInt() and 0xFF
                result = result or ((b and 0x7F).toLong() shl shift)
                if ((b and 0x80) == 0) return result
                shift += 7
            }
            if (shift >= 64) {
                throw IllegalArgumentException("Malformed protobuf varint exceeding 64 bits")
            }
            return result
        }

        fun readBytes(): ByteArray {
            val rawLen = readVarint()
            val remaining = (data.size - pos).toLong()
            if (rawLen < 0L || rawLen > remaining) {
                throw IllegalArgumentException("Malformed protobuf length $rawLen (remaining $remaining)")
            }
            val len = rawLen.toInt()
            val slice = data.copyOfRange(pos, pos + len)
            pos += len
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
                2 -> {
                    val rawLen = readVarint()
                    val remaining = (data.size - pos).toLong()
                    if (rawLen < 0L || rawLen > remaining) {
                        pos = data.size
                    } else {
                        pos += rawLen.toInt()
                    }
                }
                5 -> pos = (pos + 4).coerceAtMost(data.size)
                else -> pos = data.size
            }
        }
    }

    internal fun String.stableId(): String =
        MessageDigest.getInstance("SHA-1").digest(toByteArray()).joinToString("") { "%02x".format(it) }.take(20)
}
