package app.komnibus.feature.library

import app.komnibus.core.model.ComicFormat
import app.komnibus.core.model.ReadingStatus
import app.komnibus.core.model.Work
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryFilterEngineTest {

    private val w1 = Work(
        id = "w1",
        sourceId = "s1",
        sourceKey = "k1",
        title = "Cosmic Run",
        format = ComicFormat.WESTERN_COMIC,
        publisher = "Indie Press",
        authors = listOf("Writer A"),
        artists = listOf("Artist X"),
        characters = listOf("Nova"),
        genres = listOf("Sci-Fi", "Action"),
    )
    private val w2 = Work(
        id = "w2",
        sourceId = "s1",
        sourceKey = "k2",
        title = "Secret Vault",
        format = ComicFormat.MANGA,
        publisher = "Manga House",
        authors = listOf("Writer B"),
        characters = listOf("Shadow"),
        genres = listOf("Mystery"),
    )

    @Test
    fun `hides works in locked shelves until unlocked and combines facets`() {
        val shelves = mapOf("w2" to setOf("Private"))
        val hidden = LibraryFilterEngine.filterWorks(
            works = listOf(w1, w2),
            filter = LibraryMultiFilter(),
            workShelves = shelves,
            lockedShelves = setOf("Private"),
            hiddenShelvesUnlocked = false,
            workReadingStatuses = emptyMap(),
            unreadByWorkId = mapOf("w1" to 2, "w2" to 1),
            offlineAvailableWorkIds = setOf("w1", "w2"),
            forceDownloadedOnly = false,
        )
        assertEquals(listOf("w1"), hidden.map { it.id })

        val filtered = LibraryFilterEngine.filterWorks(
            works = listOf(w1, w2),
            filter = LibraryMultiFilter(
                readingStatus = ReadingStatus.READING,
                unreadOnly = true,
                publisher = "Indie Press",
                creator = "Artist X",
            ),
            workShelves = shelves,
            lockedShelves = setOf("Private"),
            hiddenShelvesUnlocked = true,
            workReadingStatuses = mapOf("w1" to ReadingStatus.READING, "w2" to ReadingStatus.COMPLETED),
            unreadByWorkId = mapOf("w1" to 3, "w2" to 0),
            offlineAvailableWorkIds = setOf("w1"),
            forceDownloadedOnly = true,
        )
        assertEquals(listOf("w1"), filtered.map { it.id })
    }

    @Test
    fun `extractMetadataFacets groups counts sorted descending`() {
        val facets = LibraryFilterEngine.extractMetadataFacets(listOf(w1, w2))
        assertEquals(listOf("Indie Press" to 1, "Manga House" to 1), facets.publishers)
        assertEquals(listOf("Writer A" to 1, "Writer B" to 1), facets.writers)
        assertEquals(listOf("Artist X" to 1), facets.artists)
        assertEquals(listOf("Nova" to 1, "Shadow" to 1), facets.characters)
        assertEquals(3, facets.genres.size)
    }
}
