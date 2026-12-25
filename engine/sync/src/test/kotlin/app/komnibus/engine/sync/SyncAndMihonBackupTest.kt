package app.komnibus.engine.sync

import app.komnibus.core.model.ComicFormat
import app.komnibus.core.model.Entry
import app.komnibus.core.model.PublicationStatus
import app.komnibus.core.model.ReadingMode
import app.komnibus.core.model.RepoKind
import app.komnibus.core.model.SubscribedRepo
import app.komnibus.core.model.Work
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

        val phoneSnap = KomnibusSyncSnapshot(exportedAtEpochMs = 500, works = listOf(work), entries = listOf(phoneEntry))
        val tabletSnap = KomnibusSyncSnapshot(exportedAtEpochMs = 400, works = listOf(work), entries = listOf(tabletEntry))

        val merged = SyncMergeEngine.merge(phoneSnap, tabletSnap)
        assertEquals(1, merged.entries.size)
        assertEquals(31, merged.entries.first().lastPageRead)
        assertEquals(3, merged.entries.first().lastPanelIndex)
        assertEquals(500L, merged.entries.first().lastReadAtEpochMs)
    }

    @Test
    fun `decodes gzipped protobuf tachibk backup including categories, history, viewer flags, and extension repos`() {
        val chapterBytes = buildProto {
            writeString(1, "/manga/berserk/ch1")
            writeString(2, "Chapter 1: The Black Swordsman")
            writeVarint(4, 1L) // read = true
            writeVarint(6, 42L) // lastPageRead = 42
            writeFloat32(9, 1.0f)
        }
        val historyBytes = buildProto {
            writeString(1, "/manga/berserk/ch1")
            writeVarint(2, 1734500000000L)
        }
        val mangaBytes = buildProto {
            writeVarint(1, 123456L) // source id
            writeString(2, "/manga/berserk")
            writeString(3, "Berserk")
            writeString(5, "Kentaro Miura")
            writeString(7, "Dark Fantasy")
            writeVarint(8, 1L) // ONGOING
            writeBytes(16, chapterBytes)
            writeVarint(17, 2L) // category order 2
            writeVarint(100, 1L) // favorite = true
            writeVarint(103, 2L) // RTL viewer
            writeBytes(104, historyBytes)
        }
        val categoryBytes = buildProto {
            writeString(1, "Favorites")
            writeVarint(2, 2L)
        }
        val repoBytes = buildProto {
            writeString(1, "https://example.org/mihon-repo")
            writeString(2, "Community Repo")
        }
        val backupProto = buildProto {
            writeBytes(1, mangaBytes)
            writeBytes(2, categoryBytes)
            writeBytes(106, repoBytes)
        }

        val gzipOut = ByteArrayOutputStream()
        GZIPOutputStream(gzipOut).use { it.write(backupProto) }

        val imported = MihonBackupImporter.parseTachibk(ByteArrayInputStream(gzipOut.toByteArray()))
        assertEquals(1, imported.works.size)
        val work = imported.works.first()
        assertEquals("Berserk", work.title)
        assertEquals("mihon-apk:123456", work.sourceId)
        assertEquals(listOf("Kentaro Miura"), work.authors)
        assertEquals(ReadingMode.SINGLE_PAGE_RTL, work.readingModeOverride)
        assertTrue(work.genres.contains("Favorites"))

        assertEquals(1, imported.entries.size)
        val entry = imported.entries.first()
        assertEquals("Chapter 1: The Black Swordsman", entry.title)
        assertTrue(entry.isRead)
        assertEquals(42, entry.lastPageRead)
        assertEquals(1.0f, entry.number)
        assertEquals(1734500000000L, entry.lastReadAtEpochMs)

        assertEquals(1, imported.repos.size)
        assertEquals("https://example.org/mihon-repo/index.min.json", imported.repos.first().indexUrl)
        assertEquals(RepoKind.MIHON_EXTENSIONS, imported.repos.first().kind)
    }

    @Test
    fun `round-trips Komnibus snapshot through MihonBackupExporter and MihonBackupImporter`() {
        val work = Work(
            id = "w-spider",
            sourceId = "mihon-apk:987654321",
            sourceKey = "/comics/ultimate-spider-man",
            title = "Ultimate Spider-Man",
            format = ComicFormat.WESTERN_COMIC,
            authors = listOf("Jonathan Hickman"),
            artists = listOf("Marco Checchetto"),
            genres = listOf("Comic", "Superhero"),
            status = PublicationStatus.ONGOING,
            inLibrary = true,
            readingModeOverride = ReadingMode.SINGLE_PAGE_LTR,
            addedAtEpochMs = 1700000000000L,
        )
        val entry = Entry(
            id = "e-usm-1",
            workId = "w-spider",
            sourceKey = "/comics/ultimate-spider-man/1",
            title = "Issue #1",
            number = 1.0f,
            isRead = false,
            lastPageRead = 19,
            lastReadAtEpochMs = 1734600000000L,
        )
        val repo = SubscribedRepo(
            id = "r1",
            kind = RepoKind.MIHON_EXTENSIONS,
            name = "My Extension Repo",
            indexUrl = "https://extensions.example.com/index.min.json",
        )
        val snapshot = KomnibusSyncSnapshot(
            exportedAtEpochMs = 1734600000000L,
            works = listOf(work),
            entries = listOf(entry),
            repos = listOf(repo),
        )

        val tachibkBytes = MihonBackupExporter.encodeTachibk(snapshot)
        assertTrue("Expected gzip header 0x1f 0x8b", tachibkBytes.size > 20 && tachibkBytes[0] == 0x1f.toByte() && tachibkBytes[1] == 0x8b.toByte())

        val decoded = MihonBackupImporter.parseTachibk(ByteArrayInputStream(tachibkBytes))
        assertEquals(1, decoded.works.size)
        assertEquals("Ultimate Spider-Man", decoded.works.first().title)
        assertEquals("mihon-apk:987654321", decoded.works.first().sourceId)
        assertEquals(ReadingMode.SINGLE_PAGE_LTR, decoded.works.first().readingModeOverride)
        assertEquals(1, decoded.entries.size)
        assertFalse(decoded.entries.first().isRead)
        assertEquals(19, decoded.entries.first().lastPageRead)
        assertEquals(1734600000000L, decoded.entries.first().lastReadAtEpochMs)
        assertEquals(1, decoded.repos.size)
        assertEquals("https://extensions.example.com/index.min.json", decoded.repos.first().indexUrl)
    }

    @Test
    fun `GoogleDriveOAuth builds valid PKCE URL, multipart body, and retention prune set`() {
        val authReq = GoogleDriveOAuth.buildAuthorizeRequest("12345-test.apps.googleusercontent.com")
        assertTrue(authReq.authorizeUrl.contains("code_challenge_method=S256"))
        assertTrue(authReq.authorizeUrl.contains("access_type=offline"))
        assertTrue(authReq.authorizeUrl.contains("drive.file"))
        assertEquals(
            GoogleDriveOAuth.generateCodeChallenge(authReq.codeVerifier),
            GoogleDriveOAuth.generateCodeChallenge(authReq.codeVerifier),
        )

        val multipart = GoogleDriveOAuth.buildMultipartRelatedBody(
            boundary = "test_bound",
            metadataJson = """{"name":"komnibus-2026-12-19.tachibk"}""",
            contentMimeType = "application/octet-stream",
            fileBytes = byteArrayOf(1, 2, 3),
        )
        val text = multipart.toString(Charsets.UTF_8)
        assertTrue(text.contains("--test_bound\r\n"))
        assertTrue(text.contains("komnibus-2026-12-19.tachibk"))
        assertTrue(text.contains("--test_bound--\r\n"))

        val files = listOf(
            GoogleDriveBackupFile("t1", "komnibus-2026-12-19.tachibk"),
            GoogleDriveBackupFile("t2", "komnibus-2026-12-18.tachibk"),
            GoogleDriveBackupFile("t3", "komnibus-2026-12-17.tachibk"),
            GoogleDriveBackupFile("j1", "komnibus-2026-12-19.komnibus.json"),
            GoogleDriveBackupFile("j2", "komnibus-2026-12-18.komnibus.json"),
            GoogleDriveBackupFile("j3", "komnibus-2026-12-17.komnibus.json"),
        )
        val pruned = GoogleDriveOAuth.selectFilesToPrune(files, keepCount = 2)
        assertEquals(listOf("t3", "j3"), pruned.map { it.id })
    }

    @Test
    fun `tachibk importer safely rejects malformed protobuf length overflow without OOM`() {
        // Field 1 (wire type 2 = length-delimited) with huge declared length 0x7FFFFFFF
        val malicious = byteArrayOf(
            0x0A,
            0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x07,
            0x01, 0x02, 0x03,
        )
        val result = runCatching { MihonBackupImporter.parseTachibk(ByteArrayInputStream(malicious)) }
        // Must either fail cleanly with IllegalArgumentException/IOException or return empty without OOM/NegativeArraySizeException
        if (result.isFailure) {
            val err = result.exceptionOrNull()!!
            assertFalse("Unexpected OOM/NegativeArraySize: $err", err is OutOfMemoryError || err is NegativeArraySizeException)
        } else {
            assertTrue(result.getOrThrow().works.isEmpty())
        }
    }

    @Test
    fun `tachibk importer safely rejects overlong varint exceeding 10 bytes`() {
        val badVarint = ByteArray(15) { 0x80.toByte() }
        val result = runCatching { MihonBackupImporter.parseTachibk(ByteArrayInputStream(badVarint)) }
        assertTrue("Expected malformed >10-byte varint to fail cleanly", result.isFailure)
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
