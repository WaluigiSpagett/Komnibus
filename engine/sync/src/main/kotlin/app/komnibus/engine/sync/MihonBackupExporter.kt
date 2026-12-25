package app.komnibus.engine.sync

import app.komnibus.core.model.Entry
import app.komnibus.core.model.PublicationStatus
import app.komnibus.core.model.ReadingMode
import app.komnibus.core.model.RepoKind
import app.komnibus.core.model.SubscribedRepo
import app.komnibus.core.model.Work
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPOutputStream

/**
 * Zero-dependency Protobuf wire-format encoder for standard Tachiyomi / Mihon `.tachibk` backups.
 * Produces GZIP-compressed `Backup` Protobuf files that can be imported back into Komnibus,
 * Mihon, Tachiyomi, SY, or J2K without losing reading progress, library entries, or extension repos.
 */
object MihonBackupExporter {

    fun encodeTachibk(snapshot: KomnibusSyncSnapshot): ByteArray {
        val entriesByWork = snapshot.entries.groupBy { it.workId }
        val protoBytes = buildProto {
            for (work in snapshot.works) {
                val workEntries = entriesByWork[work.id].orEmpty()
                writeBytes(1, encodeBackupManga(work, workEntries))
            }
            for (repo in snapshot.repos.filter { it.kind == RepoKind.MIHON_EXTENSIONS }) {
                writeBytes(106, encodeBackupExtensionRepo(repo))
            }
        }

        val gzOut = ByteArrayOutputStream()
        GZIPOutputStream(gzOut).use { it.write(protoBytes) }
        return gzOut.toByteArray()
    }

    private fun encodeBackupManga(work: Work, entries: List<Entry>): ByteArray = buildProto {
        val sourceNum = extractNumericSourceId(work.sourceId)
        writeVarint(1, sourceNum)
        writeString(2, work.sourceKey)
        writeString(3, work.title)
        if (work.artists.isNotEmpty()) writeString(4, work.artists.joinToString(", "))
        if (work.authors.isNotEmpty()) writeString(5, work.authors.joinToString(", "))
        work.summary?.takeIf { it.isNotBlank() }?.let { writeString(6, it) }
        for (genre in work.genres) {
            if (genre.isNotBlank()) writeString(7, genre)
        }
        writeVarint(8, work.status.toMihonStatus().toLong())
        work.coverUrl?.takeIf { it.isNotBlank() }?.let { writeString(9, it) }
        writeVarint(10, work.addedAtEpochMs)

        entries.forEachIndexed { idx, entry ->
            writeBytes(16, encodeBackupChapter(entry, idx))
        }

        // Tachiyomi `favorite` defaults true; write explicitly when false or true for clarity
        writeVarint(100, if (work.inLibrary) 1L else 0L)

        work.readingModeOverride?.toMihonViewerFlags()?.let { flags ->
            writeVarint(103, flags.toLong())
        }

        for (entry in entries) {
            val ts = entry.lastReadAtEpochMs
            if (ts != null && ts > 0L) {
                writeBytes(
                    104,
                    buildProto {
                        writeString(1, entry.sourceKey)
                        writeVarint(2, ts)
                    },
                )
            }
        }
    }

    private fun encodeBackupChapter(entry: Entry, index: Int): ByteArray = buildProto {
        writeString(1, entry.sourceKey)
        writeString(2, entry.title)
        entry.scanlatorOrImprint?.takeIf { it.isNotBlank() }?.let { writeString(3, it) }
        if (entry.isRead) writeVarint(4, 1L)
        if (entry.lastPageRead > 0) writeVarint(6, entry.lastPageRead.toLong())
        entry.publishedAtEpochMs?.takeIf { it > 0L }?.let { writeVarint(8, it) }
        entry.number?.let { writeFloat32(9, it) }
        writeVarint(10, index.toLong())
    }

    private fun encodeBackupExtensionRepo(repo: SubscribedRepo): ByteArray = buildProto {
        val baseUrl = repo.indexUrl.removeSuffix("/index.min.json").removeSuffix("/index.json")
        writeString(1, baseUrl)
        writeString(2, repo.name)
        writeString(3, repo.name)
    }

    private fun extractNumericSourceId(sourceId: String): Long {
        val suffix = sourceId.substringAfter("mihon-apk:", "")
        suffix.toLongOrNull()?.let { return it }
        // Deterministic positive non-zero fallback ID for local/self-hosted/QuickJS works
        return (sourceId.hashCode().toLong() and 0x7FFFFFFFL).coerceAtLeast(1L)
    }

    private fun PublicationStatus.toMihonStatus(): Int = when (this) {
        PublicationStatus.ONGOING -> 1
        PublicationStatus.COMPLETED -> 2
        PublicationStatus.CANCELLED -> 5
        PublicationStatus.HIATUS -> 6
        PublicationStatus.UNKNOWN -> 0
    }

    private fun ReadingMode.toMihonViewerFlags(): Int? = when (this) {
        ReadingMode.SINGLE_PAGE_LTR, ReadingMode.TWO_PAGE_SPREAD_LTR, ReadingMode.SMART_PANEL_LTR -> 1
        ReadingMode.SINGLE_PAGE_RTL, ReadingMode.TWO_PAGE_SPREAD_RTL, ReadingMode.SMART_PANEL_RTL -> 2
        ReadingMode.WEBTOON_VERTICAL -> 5
    }

    private class ProtoWireWriter {
        private val out = ByteArrayOutputStream()

        fun writeVarint(field: Int, value: Long) {
            writeRawVarint((field.toLong() shl 3) or 0L)
            writeRawVarint(value)
        }

        fun writeString(field: Int, value: String) = writeBytes(field, value.toByteArray(Charsets.UTF_8))

        fun writeBytes(field: Int, value: ByteArray) {
            writeRawVarint((field.toLong() shl 3) or 2L)
            writeRawVarint(value.size.toLong())
            out.write(value)
        }

        fun writeFloat32(field: Int, value: Float) {
            writeRawVarint((field.toLong() shl 3) or 5L)
            val buf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putFloat(value)
            out.write(buf.array())
        }

        private fun writeRawVarint(v0: Long) {
            var v = v0
            while (true) {
                if ((v and 0x7FL.inv()) == 0L) {
                    out.write(v.toInt())
                    return
                }
                out.write(((v and 0x7FL) or 0x80L).toInt())
                v = v ushr 7
            }
        }

        fun toByteArray(): ByteArray = out.toByteArray()
    }

    private fun buildProto(block: ProtoWireWriter.() -> Unit): ByteArray =
        ProtoWireWriter().apply(block).toByteArray()
}
