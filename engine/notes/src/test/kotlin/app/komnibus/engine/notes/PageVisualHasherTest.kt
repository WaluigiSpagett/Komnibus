package app.komnibus.engine.notes

import app.komnibus.core.model.PageNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageVisualHasherTest {

    private fun makeGradientLuma(direction: Int): IntArray {
        val arr = IntArray(9 * 8)
        for (y in 0 until 8) {
            for (x in 0 until 9) {
                arr[y * 9 + x] = when (direction) {
                    0 -> (x * 28).coerceIn(0, 255) // left->right bright
                    1 -> ((8 - x) * 28).coerceIn(0, 255) // right->left bright
                    2 -> if ((x + y) % 2 == 0) 230 else 20 // checkerboard
                    else -> ((y * 30 + x * 5) % 256)
                }
            }
        }
        return arr
    }

    private fun noteWithHash(page: Int, hash: Long?) = PageNote(
        id = "n", partyId = "p", comicSlug = "c", canonicalIssueKey = "k",
        seriesTitle = "S", issueLabel = "#1", pageIndex = page,
        xNorm = 0.2f, yNorm = 0.2f, pageVisualHash = hash,
        authorId = "a", authorName = "A", authorColorHex = 0xFFD92626,
        body = "test", createdAtEpochMs = 1L, updatedAtEpochMs = 1L,
    )

    @Test
    fun dHash_isIdenticalAcrossUniformBrightnessShift() {
        val base = makeGradientLuma(0)
        val brighter = base.map { (it + 25).coerceIn(0, 255) }.toIntArray()
        assertEquals(
            PageVisualHasher.computeDHashFromLuma(9, 8, base),
            PageVisualHasher.computeDHashFromLuma(9, 8, brighter),
        )
    }

    @Test
    fun dHash_distinguishesOppositeImages() {
        val h1 = PageVisualHasher.computeDHashFromLuma(9, 8, makeGradientLuma(0))
        val h2 = PageVisualHasher.computeDHashFromLuma(9, 8, makeGradientLuma(1))
        assertTrue(PageVisualHasher.hammingDistance(h1, h2) >= 50)
    }

    @Test
    fun alignment_detectsExactMatch() {
        val h = PageVisualHasher.computeDHashFromLuma(9, 8, makeGradientLuma(2))
        val result = PageVisualHasher.resolveNotePageAlignment(
            note = noteWithHash(page = 3, hash = h),
            currentPageIndex = 3,
            pageHashes = mapOf(3 to h),
        )
        assertTrue(result is VisualAlignmentResult.MatchedExact)
    }

    @Test
    fun alignment_autoDetectsShiftedEditionPlusOne() {
        val target = PageVisualHasher.computeDHashFromLuma(9, 8, makeGradientLuma(2))
        val other = PageVisualHasher.computeDHashFromLuma(9, 8, makeGradientLuma(1))
        val result = PageVisualHasher.resolveNotePageAlignment(
            note = noteWithHash(page = 4, hash = target),
            currentPageIndex = 4,
            pageHashes = mapOf(4 to other, 5 to target),
        )
        assertTrue(result is VisualAlignmentResult.MatchedShifted)
        assertEquals(1, (result as VisualAlignmentResult.MatchedShifted).offset)
    }

    @Test
    fun alignment_returnsUnmatchedForCompletelyDifferentPage() {
        val expected = PageVisualHasher.computeDHashFromLuma(9, 8, makeGradientLuma(0))
        val actual = PageVisualHasher.computeDHashFromLuma(9, 8, makeGradientLuma(1))
        val result = PageVisualHasher.resolveNotePageAlignment(
            note = noteWithHash(page = 2, hash = expected),
            currentPageIndex = 2,
            pageHashes = mapOf(1 to actual, 2 to actual, 3 to actual),
        )
        assertTrue(result is VisualAlignmentResult.Unmatched)
    }

    @Test
    fun isFlatLuma_identifiesBlankPagesAndRejectsHighContrastPages() {
        assertTrue(PageVisualHasher.isFlatLuma(IntArray(72) { 255 }))
        assertTrue(PageVisualHasher.isFlatLuma(IntArray(72) { 12 }))
        val varied = makeGradientLuma(0)
        assertTrue(!PageVisualHasher.isFlatLuma(varied))
    }

    @Test
    fun isNoteTrustedForPage_trustsSameFileFingerprintEvenOnHashMismatch() {
        val expected = PageVisualHasher.computeDHashFromLuma(9, 8, makeGradientLuma(0))
        val actual = PageVisualHasher.computeDHashFromLuma(9, 8, makeGradientLuma(1))
        val legacyNote = noteWithHash(page = 2, hash = expected).copy(
            authorId = "other-user",
            fileFingerprint = "fp-exact-123",
        )
        assertTrue(
            PageVisualHasher.isNoteTrustedForPage(
                note = legacyNote,
                currentPageIndex = 2,
                pageHashes = mapOf(2 to actual),
                myAuthorId = "me",
                activeFileFingerprint = "fp-exact-123",
            ),
        )
    }

    @Test
    fun isNoteTrustedForPage_trustsOwnNoteWhenFingerprintBlank() {
        val expected = PageVisualHasher.computeDHashFromLuma(9, 8, makeGradientLuma(0))
        val actual = PageVisualHasher.computeDHashFromLuma(9, 8, makeGradientLuma(1))
        val ownNote = noteWithHash(page = 2, hash = expected).copy(
            authorId = "me",
            fileFingerprint = null,
        )
        assertTrue(
            PageVisualHasher.isNoteTrustedForPage(
                note = ownNote,
                currentPageIndex = 2,
                pageHashes = mapOf(2 to actual),
                myAuthorId = "me",
                activeFileFingerprint = null,
            ),
        )
    }

    @Test
    fun isNoteTrustedForPage_rejectsDifferentEditionPartnerNoteOnUnmatchedHash() {
        val expected = PageVisualHasher.computeDHashFromLuma(9, 8, makeGradientLuma(0))
        val actual = PageVisualHasher.computeDHashFromLuma(9, 8, makeGradientLuma(1))
        val partnerNote = noteWithHash(page = 2, hash = expected).copy(
            authorId = "partner",
            fileFingerprint = "fp-other-edition",
        )
        assertTrue(
            !PageVisualHasher.isNoteTrustedForPage(
                note = partnerNote,
                currentPageIndex = 2,
                pageHashes = mapOf(1 to actual, 2 to actual, 3 to actual),
                myAuthorId = "me",
                activeFileFingerprint = "fp-my-edition",
            ),
        )
    }
}
