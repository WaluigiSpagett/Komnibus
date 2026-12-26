package app.komnibus.core.datastore

import app.komnibus.core.model.ComicFormat
import app.komnibus.core.model.Work
import org.junit.Assert.assertEquals
import org.junit.Test

class WorkMetadataOverrideStoreTest {

    private fun sampleWork() = Work(
        id = "w1",
        sourceId = "src",
        sourceKey = "key",
        title = "Raw Title",
        format = ComicFormat.WESTERN_COMIC,
        coverUrl = "https://example.org/raw.jpg",
        summary = "Original summary",
        publisher = "Original Pub",
        authors = listOf("Old Writer"),
        artists = listOf("Old Artist"),
        characters = listOf("Hero"),
        genres = listOf("Action"),
    )

    @Test
    fun `applyMetadataOverride returns original work when override is null`() {
        val work = sampleWork()
        assertEquals(work, applyMetadataOverride(work, null))
    }

    @Test
    fun `applyMetadataOverride replaces only non-blank overridden fields`() {
        val work = sampleWork()
        val patched = applyMetadataOverride(
            work,
            WorkMetadataOverride(
                workId = "w1",
                title = "Fixed Title",
                coverUrl = "file:///custom/cover.img",
                publisher = "",
                authors = listOf("New Writer A", "New Writer B"),
            ),
        )
        assertEquals("Fixed Title", patched.title)
        assertEquals("file:///custom/cover.img", patched.coverUrl)
        assertEquals("Original Pub", patched.publisher)
        assertEquals(listOf("New Writer A", "New Writer B"), patched.authors)
        assertEquals(listOf("Old Artist"), patched.artists)
        assertEquals("Original summary", patched.summary)
    }
}
