package app.komnibus.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ComicFormatClassifierTest {

    @Test
    fun `classifies Western comic sources accurately even without genres`() {
        assertEquals(
            ComicFormat.WESTERN_COMIC,
            ComicFormatClassifier.classify(sourceName = "BatCave", title = "Absolute Batman (2024-)"),
        )
        assertEquals(
            ComicFormat.WESTERN_COMIC,
            ComicFormatClassifier.classify(sourceName = "ReadComicOnline", title = "Invincible (2003)"),
        )
        assertEquals(
            ComicFormat.WESTERN_COMIC,
            ComicFormatClassifier.classify(sourceName = "GetComics", title = "Ultimate Spider-Man"),
        )
    }

    @Test
    fun `classifies Webtoon and Manhwa sources accurately`() {
        assertEquals(
            ComicFormat.WEBTOON,
            ComicFormatClassifier.classify(sourceName = "Webtoons.com", title = "Tower of God"),
        )
        assertEquals(
            ComicFormat.WEBTOON,
            ComicFormatClassifier.classify(sourceName = "Asura Scans", title = "Solo Leveling"),
        )
        assertEquals(
            ComicFormat.WEBTOON,
            ComicFormatClassifier.classify(
                sourceName = "MangaDex",
                title = "Omniscient Reader",
                genres = listOf("Long Strip", "Action"),
            ),
        )
    }

    @Test
    fun `classifies Manga sources accurately`() {
        assertEquals(
            ComicFormat.MANGA,
            ComicFormatClassifier.classify(sourceName = "MANGA Plus by SHUEISHA", title = "One Piece"),
        )
        assertEquals(
            ComicFormat.MANGA,
            ComicFormatClassifier.classify(sourceName = "MangaDex", title = "Chainsaw Man", genres = listOf("Shonen", "Action")),
        )
    }

    @Test
    fun `honors superhero and western publisher tags on generic sources`() {
        assertEquals(
            ComicFormat.WESTERN_COMIC,
            ComicFormatClassifier.classify(
                sourceName = "My Local Folder",
                title = "Daredevil",
                publisher = "Marvel Comics",
                genres = listOf("Superhero", "Crime"),
            ),
        )
    }
}
