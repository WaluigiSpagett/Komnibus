package app.komnibus.engine.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ComicIdentityResolverTest {

    private val resolver = ComicIdentityResolver()

    @Test
    fun canonicalKey_normalizesWesternMangaAndWebtoon() {
        assertEquals(
            "daredevil#1",
            resolver.computeCanonicalIssueKey("The Daredevil (1998)", "Issue #001", null),
        )
        assertEquals(
            "one-piece#5",
            resolver.computeCanonicalIssueKey("One Piece Vol. 1", "Ch. 005", 5f),
        )
        assertEquals(
            "skyline-runners#12",
            resolver.computeCanonicalIssueKey("Skyline Runners", "Ep. 12", 12f),
        )
        assertEquals(
            "pepper-carrot#1.5",
            resolver.computeCanonicalIssueKey("Pepper & Carrot", "Episode 1.5", 1.5f),
        )
    }

    @Test
    fun comicSlug_isGitHubSafeAndDeterministic() {
        val slug1 = resolver.computeComicSlug("daredevil#1", "abcdef123456")
        val slug2 = resolver.computeComicSlug("daredevil#1", "abcdef123456")
        assertEquals(slug1, slug2)
        assertTrue(slug1.matches(Regex("[a-z0-9-_]+")))
    }

    @Test
    fun fastFileFingerprint_handlesMissingSmallAndLargeFiles() {
        assertNull(resolver.computeFastFileFingerprint(File("/nonexistent/file.cbz")))

        val small = File.createTempFile("komnibus_small_", ".cbz")
        val largeA = File.createTempFile("komnibus_large_a_", ".cbz")
        val largeB = File.createTempFile("komnibus_large_b_", ".cbz")
        try {
            small.writeBytes(ByteArray(100) { it.toByte() })
            val fpSmall = resolver.computeFastFileFingerprint(small)
            assertNotNull(fpSmall)
            assertEquals(32, fpSmall!!.length)

            val bytesA = ByteArray(200 * 1024) { (it % 251).toByte() }
            val bytesB = bytesA.copyOf().also { it[it.lastIndex] = 99 }
            largeA.writeBytes(bytesA)
            largeB.writeBytes(bytesB)

            val fpA = resolver.computeFastFileFingerprint(largeA)
            val fpB = resolver.computeFastFileFingerprint(largeB)
            assertNotNull(fpA)
            assertNotNull(fpB)
            assertNotEquals(fpA, fpB)
        } finally {
            small.delete()
            largeA.delete()
            largeB.delete()
        }
    }
}
