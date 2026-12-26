package app.komnibus.engine.notes

import app.komnibus.core.model.InkPoint
import app.komnibus.core.model.InkStroke
import app.komnibus.core.model.NoteReaction
import app.komnibus.core.model.NoteReply
import app.komnibus.core.model.NotesPartyMembership
import app.komnibus.core.model.PageNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesMergeEngineTest {

    private fun note(
        id: String,
        body: String = "hello",
        authorId: String = "will",
        updated: Long = 100L,
        deleted: Long? = null,
        page: Int = 0,
    ) = PageNote(
        id = id,
        partyId = "party-1",
        comicSlug = "daredevil-issue-1__abc123",
        canonicalIssueKey = "daredevil#1",
        seriesTitle = "Daredevil",
        issueLabel = "#1",
        pageIndex = page,
        xNorm = 0.25f,
        yNorm = 0.4f,
        authorId = authorId,
        authorName = authorId,
        authorColorHex = 0xFFD92626,
        body = body,
        inkStrokes = listOf(InkStroke(listOf(InkPoint(0.1f, 0.1f)), 0xFFD92626)),
        createdAtEpochMs = 50L,
        updatedAtEpochMs = updated,
        deletedAtEpochMs = deleted,
    )

    @Test
    fun mergeNotes_keepsBothAuthorsConcurrentNotes() {
        val local = listOf(note("n1", body = "from Will", authorId = "will"))
        val remote = listOf(note("n2", body = "from Partner", authorId = "partner"))
        val merged = NotesMergeEngine.mergeNotes(local, remote)
        assertEquals(2, merged.size)
        assertEquals(setOf("n1", "n2"), merged.map { it.id }.toSet())
    }

    @Test
    fun mergeNotes_isCommutativeAndIdempotent() {
        val a = listOf(note("n1", body = "old", updated = 100L), note("n2", body = "two", updated = 120L))
        val b = listOf(note("n1", body = "new", updated = 200L), note("n3", body = "three", updated = 150L))
        val ab = NotesMergeEngine.mergeNotes(a, b)
        val ba = NotesMergeEngine.mergeNotes(b, a)
        val abab = NotesMergeEngine.mergeNotes(ab, ab)
        assertEquals(ab, ba)
        assertEquals(ab, abab)
        assertEquals("new", ab.first { it.id == "n1" }.body)
    }

    @Test
    fun mergeNotes_tombstoneWinsOnTieAndPreventsResurrection() {
        val alive = note("n1", body = "alive", updated = 200L, deleted = null)
        val deleted = note("n1", body = "alive", updated = 200L, deleted = 200L)
        assertNotNull(NotesMergeEngine.mergeNotes(listOf(alive), listOf(deleted)).single().deletedAtEpochMs)
        assertNotNull(NotesMergeEngine.mergeNotes(listOf(deleted), listOf(alive)).single().deletedAtEpochMs)
        // Newer edit after delete wins
        val recreated = note("n1", body = "restored", updated = 300L, deleted = null)
        assertNull(NotesMergeEngine.mergeNotes(listOf(deleted), listOf(recreated)).single().deletedAtEpochMs)
    }

    @Test
    fun mergeReplies_preservesIndependentRepliesAndDeletes() {
        val r1 = NoteReply("r1", "n1", "p", "c", "will", "Will", 0xFFD92626, "agree!", 10L, 10L)
        val r2 = NoteReply("r2", "n1", "p", "c", "partner", "Partner", 0xFF1D4ED8, "right?!", 20L, 20L)
        val r1Deleted = r1.copy(updatedAtEpochMs = 30L, deletedAtEpochMs = 30L)
        val merged = NotesMergeEngine.mergeReplies(listOf(r1, r2), listOf(r1Deleted))
        assertEquals(2, merged.size)
        assertNotNull(merged.first { it.id == "r1" }.deletedAtEpochMs)
        assertNull(merged.first { it.id == "r2" }.deletedAtEpochMs)
    }

    @Test
    fun mergeReactions_handlesToggleUntoggleRetoggleCleanly() {
        val add = NoteReaction("n1", "p", "c", "will", "Will", "❤️", updatedAtEpochMs = 100L, removed = false)
        val remove = add.copy(updatedAtEpochMs = 200L, removed = true)
        val reAdd = add.copy(updatedAtEpochMs = 300L, removed = false)

        assertTrue(NotesMergeEngine.mergeReactions(listOf(add), listOf(remove)).single().removed)
        assertEquals(false, NotesMergeEngine.mergeReactions(listOf(remove), listOf(reAdd)).single().removed)
    }

    @Test
    fun mergeParties_preservesNonBlankToken() {
        val local = NotesPartyMembership(
            partyId = "p1", partyName = "Club", repoOwner = "o", repoName = "r",
            githubToken = "secret_token_123456", authorId = "a1", rejoinCode = "WILL-1111",
            displayName = "Will", pinColorHex = 0xFFD92626, lastSyncedAtEpochMs = 100L, createdAtEpochMs = 1L,
        )
        val remote = local.copy(githubToken = "", lastSyncedAtEpochMs = 500L)
        val merged = NotesMergeEngine.mergeParties(listOf(local), listOf(remote)).single()
        assertEquals("secret_token_123456", merged.githubToken)
        assertEquals(500L, merged.lastSyncedAtEpochMs)
    }
}
