package app.komnibus.source.local

import app.komnibus.core.model.ComicFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class LocalSourceParsingTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `natural comparator sorts page numbers numerically`() {
        val pages = listOf("page_10.jpg", "page_2.jpg", "page_1.jpg", "page_20.jpg")
        val sorted = pages.sortedWith(NaturalOrderComparator)
        assertEquals(listOf("page_1.jpg", "page_2.jpg", "page_10.jpg", "page_20.jpg"), sorted)
    }

    @Test
    fun `comic info xml parser extracts western and manga metadata`() {
        val xml = """
            <ComicInfo>
              <Title>The House That Xavier Built</Title>
              <Series>House of X</Series>
              <Number>1</Number>
              <Year>2019</Year>
              <Publisher>Marvel</Publisher>
              <Writer>Jonathan Hickman</Writer>
              <Penciller>Pepe Larraz</Penciller>
              <Colorist>Marte Gracia</Colorist>
              <Characters>Professor X, Magneto, Cyclops</Characters>
              <Genre>Superhero, Sci-Fi</Genre>
              <Manga>No</Manga>
            </ComicInfo>
        """.trimIndent()

        val meta = ComicInfoParser.parse(ByteArrayInputStream(xml.toByteArray()))
        assertNotNull(meta)
        assertEquals("House of X", meta!!.series)
        assertEquals(1f, meta.number)
        assertEquals(2019, meta.year)
        assertEquals("Marvel", meta.publisher)
        assertEquals(listOf("Jonathan Hickman"), meta.writers)
        assertEquals(listOf("Pepe Larraz", "Marte Gracia"), meta.artists)
        assertEquals(listOf("Professor X", "Magneto", "Cyclops"), meta.characters)
        assertEquals(ComicFormat.WESTERN_COMIC, meta.formatHint)
    }

    @Test
    fun `cbz archive reader lists pages in natural order and streams bytes`() {
        val cbz = tempFolder.newFile("issue_01.cbz")
        ZipOutputStream(FileOutputStream(cbz)).use { zos ->
            zos.putNextEntry(ZipEntry("page_10.jpg"))
            zos.write(byteArrayOf(10, 10))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("page_2.jpg"))
            zos.write(byteArrayOf(2, 2, 2))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("__MACOSX/._page_2.jpg"))
            zos.write(byteArrayOf(0))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("ComicInfo.xml"))
            zos.write("<ComicInfo><Series>Invincible</Series><Number>1</Number></ComicInfo>".toByteArray())
            zos.closeEntry()
        }

        val pages = CbzArchiveReader.listPages(cbz)
        assertEquals(2, pages.size)
        assertEquals("${cbz.absolutePath}::page_2.jpg", pages[0].archiveEntryPath)
        assertEquals("${cbz.absolutePath}::page_10.jpg", pages[1].archiveEntryPath)

        val meta = CbzArchiveReader.readComicInfo(cbz)
        assertEquals("Invincible", meta?.series)

        CbzArchiveReader.openPageStream(cbz, "page_2.jpg").use { stream ->
            assertEquals("image/jpeg", stream.mimeType)
            assertEquals(3, stream.stream.readBytes().size)
        }
    }

    @Test
    fun `cb7 archive reader lists pages in natural order and parses ComicInfo xml`() {
        val cb7 = tempFolder.newFile("manga_01.cb7")
        org.apache.commons.compress.archivers.sevenz.SevenZOutputFile(cb7).use { out ->
            fun addEntry(name: String, bytes: ByteArray) {
                val entry = org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry().apply {
                    this.name = name
                    this.size = bytes.size.toLong()
                }
                out.putArchiveEntry(entry)
                out.write(bytes)
                out.closeArchiveEntry()
            }
            addEntry("010.png", byteArrayOf(10, 20))
            addEntry("002.png", byteArrayOf(1, 2, 3, 4))
            addEntry("ComicInfo.xml", "<ComicInfo><Series>Vagabond</Series><Manga>Yes</Manga></ComicInfo>".toByteArray())
        }

        val pages = Cb7ArchiveReader.listPages(cb7)
        assertEquals(2, pages.size)
        assertEquals("${cb7.absolutePath}::cb7:002.png", pages[0].archiveEntryPath)
        assertEquals("${cb7.absolutePath}::cb7:010.png", pages[1].archiveEntryPath)

        val meta = Cb7ArchiveReader.readComicInfo(cb7)
        assertEquals("Vagabond", meta?.series)
        assertEquals(ComicFormat.MANGA, meta?.formatHint)

        Cb7ArchiveReader.openPageStream(cb7, "002.png").use { img ->
            assertEquals("image/png", img.mimeType)
            assertEquals(4, img.stream.readBytes().size)
        }
    }

    @Test
    fun `comic info xml parser ignores XXE DOCTYPE declarations safely`() {
        val xxeXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE foo [
              <!ENTITY secret SYSTEM "file:///etc/passwd">
            ]>
            <ComicInfo>
              <Series>&secret;</Series>
            </ComicInfo>
        """.trimIndent()
        val parsed = ComicInfoParser.parse(ByteArrayInputStream(xxeXml.toByteArray()))
        // Either rejected (null) or entity unexpanded — must never leak file contents
        val series = parsed?.series.orEmpty()
        assertEquals(false, series.contains("root:"))
    }

    @Test
    fun `cbz archive reader handles corrupt zip file cleanly without uncaught crash`() {
        val corrupt = tempFolder.newFile("corrupt.cbz")
        corrupt.writeBytes("not a valid zip archive".toByteArray())
        val failed = runCatching { CbzArchiveReader.listPages(corrupt) }.isFailure
        assertEquals(true, failed)
        assertEquals(null, CbzArchiveReader.readComicInfo(corrupt))
    }
}
