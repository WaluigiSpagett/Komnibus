package app.komibus.source.local

import app.komibus.core.model.ComicFormat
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
}
