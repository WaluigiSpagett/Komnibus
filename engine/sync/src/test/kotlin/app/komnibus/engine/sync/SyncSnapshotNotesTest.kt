package app.komnibus.engine.sync

import app.komnibus.core.model.NoteReaction
import app.komnibus.core.model.NoteReply
import app.komnibus.core.model.NotesPartyMembership
import app.komnibus.core.model.PageNote
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncSnapshotNotesTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun backupRoundTrip_preservesPartyRejoinCodeNotesRepliesAndReactions() {
        val party = NotesPartyMembership(
            partyId = "party-9", partyName = "Duo", repoOwner = "will", repoName = "notes",
            githubToken = "tok_backup_1234567890", authorId = "w1", rejoinCode = "WILL-4829",
            displayName = "Will", pinColorHex = 0xFFD92626, createdAtEpochMs = 100L,
        )
        val note = PageNote(
            id = "n1", partyId = "party-9", comicSlug = "slug", canonicalIssueKey = "test#1",
            seriesTitle = "Test", issueLabel = "#1", pageIndex = 1, xNorm = 0.2f, yNorm = 0.3f,
            authorId = "w1", authorName = "Will", authorColorHex = 0xFFD92626, body = "Awesome panel",
            createdAtEpochMs = 200L, updatedAtEpochMs = 200L,
        )
        val reply = NoteReply("r1", "n1", "party-9", "slug", "p2", "Partner", 0xFF1D4ED8, "Yes!", 210L, 210L)
        val reaction = NoteReaction("n1", "party-9", "slug", "p2", "Partner", "🔥", 220L, removed = false)

        val snap = KomnibusSyncSnapshot(
            exportedAtEpochMs = 300L,
            notesParties = listOf(party),
            pageNotes = listOf(note),
            noteReplies = listOf(reply),
            noteReactions = listOf(reaction),
        )
        val encoded = json.encodeToString(snap)
        val decoded = json.decodeFromString<KomnibusSyncSnapshot>(encoded)

        assertEquals(listOf(party), decoded.notesParties)
        assertEquals(listOf(note), decoded.pageNotes)
        assertEquals(listOf(reply), decoded.noteReplies)
        assertEquals(listOf(reaction), decoded.noteReactions)
    }

    @Test
    fun legacyV110Snapshot_decodesCleanlyWithEmptyNotes() {
        val legacyJson = """{"schemaVersion":1,"exportedAtEpochMs":1000,"works":[],"entries":[]}"""
        val decoded = json.decodeFromString<KomnibusSyncSnapshot>(legacyJson)
        assertTrue(decoded.notesParties.isEmpty())
        assertTrue(decoded.pageNotes.isEmpty())
        assertTrue(decoded.noteReplies.isEmpty())
        assertTrue(decoded.noteReactions.isEmpty())
    }
}
