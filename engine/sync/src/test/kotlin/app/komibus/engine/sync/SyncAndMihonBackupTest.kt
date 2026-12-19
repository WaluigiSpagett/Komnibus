package app.komibus.engine.sync

import app.komibus.core.model.Entry
import app.komibus.core.model.Work
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPOutputStream

class SyncAndMihonBackupTest {

    @Test
    fun `merge engine preserves max reading progress across phone and tablet snapshots`() {
        val work = Work(id = "w1", sourceId = "local:fs", sourceKey = "k", title = "Saga", inLibrary = true, updatedAtEpochMs = 100)
        val phoneEntry = Entry(id = "e1", workId = "w1", sourceKey = "c1", title = "#1", isRead = false, lastPageRead = 14, totalPages = 44, lastPanelIndex = 2, lastReadAtEpochMs = 500)
        val tabletEntry = Entry(id = "e1", workId = "w1", sourceKey = "c1", title = "#1", isRead = false, lastPageRead = 31, totalPages = 44, lastPanelIndex = 3, lastReadAtEpochMs = 400)

        val phoneSnap = KomibusSyncSnapshot(exportedAtEpochMs = 500, works = listOf(work), entries = listOf(phoneEntry))
        val tabletSnap = KomibusSyncSnapshot(exportedAtEpochMs = 400, works = listOf(work), entries = listOf(tabletEntry))

        val merged = SyncMergeEngine.merge(phoneSnap, tabletSnap)
        assertEquals(1, merged.entries.size)
        assertEquals(31, merged.entries.first().lastPageRead)
        assertEquals(3, merged.entries.first().lastPanelIndex)
        assertEquals(500L, merged.entries.first().lastReadAtEpochMs)
    }

    @Test
    fun `decodes gzipped protobuf tachibk backup into Komibus works and entries`() {
        val chapterBytes = buildProto {
            writeString(1, "/manga/berserk/ch1")
            writeString(2, "Chapter 1: The Black Swordsman")
            writeVarint(4, 1L) // read = true
            writeVarint(6, 42L) // lastPageRead = 42
            writeFloat32(9, 1.0f)
        }
        val mangaBytes = buildProto {
            writeVarint(1, 123456L) // source id
            writeString(2, "/manga/berserk")
            writeString(3, "Berserk")
            writeString(5, "Kentaro Miura")
            writeString(7, "Dark Fantasy")
            writeVarint(8, 1L) // ONGOING
            writeBytes(16, chapterBytes)
        }
        val backupProto = buildProto {
            writeBytes(1, mangaBytes)
        }

        val gzipOut = ByteArrayOutputStream()
        GZIPOutputStream(gzipOut).use { it.write(backupProto) }

        val imported = MihonBackupImporter.parseTachibk(ByteArrayInputStream(gzipOut.toByteArray()))
        assertEquals(1, imported.works.size)
        assertEquals("Berserk", imported.works.first().title)
        assertEquals("mihon-apk:123456", imported.works.first().sourceId)
        assertEquals(listOf("Kentaro Miura"), imported.works.first().authors)

        assertEquals(1, imported.entries.size)
        assertEquals("Chapter 1: The Black Swordsman", imported.entries.first().title)
        assertTrue(imported.entries.first().isRead)
        assertEquals(42, imported.entries.first().lastPageRead)
        assertEquals(1.0f, imported.entries.first().number)
    }

    private class ProtoBuilder {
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

    private fun buildProto(block: ProtoBuilder.() -> Unit): ByteArray = ProtoBuilder().apply(block).toByteArray()
}
