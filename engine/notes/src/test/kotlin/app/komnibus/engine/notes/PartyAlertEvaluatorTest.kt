package app.komnibus.engine.notes

import app.komnibus.core.model.AuthorPartyProgressFile
import app.komnibus.core.model.ComicReadProgress
import app.komnibus.core.model.NoteReaction
import app.komnibus.core.model.NoteReply
import app.komnibus.core.model.PageNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PartyAlertEvaluatorTest {

    private fun partnerNote(id: String, body: String, page: Int = 5) = PageNote(
        id = id, partyId = "p1", comicSlug = "slug", canonicalIssueKey = "daredevil#1",
        seriesTitle = "Daredevil", issueLabel = "#1", pageIndex = page,
        xNorm = 0.2f, yNorm = 0.3f, authorId = "partner", authorName = "Maya",
        authorColorHex = 0xFF1D4ED8, body = body, createdAtEpochMs = 100L, updatedAtEpochMs = 100L,
    )

    @Test
    fun evaluate_combinesReadAheadAndNewNotes_andNeverLeaksSpoilerBody() {
        val secretSpoiler = "SUPER_SECRET_PLOT_TWIST_HE_DIED"
        val mine = ComicReadProgress("daredevil#1", "Daredevil", "#1", maxPageRead = 2, totalPages = 20, isRead = false, updatedAtEpochMs = 50L)
        val partner = AuthorPartyProgressFile(
            partyId = "p1", authorId = "partner", authorName = "Maya", updatedAtEpochMs = 200L,
            comics = listOf(
                ComicReadProgress("daredevil#1", "Daredevil", "#1", maxPageRead = 8, totalPages = 20, isRead = false, updatedAtEpochMs = 200L),
            ),
        )
        val alerts = PartyAlertEvaluator.evaluate(
            myAuthorId = "will",
            localProgressByKey = mapOf("daredevil#1" to mine),
            partnerProgressFiles = listOf(partner),
            newPartnerNotes = listOf(partnerNote("n1", secretSpoiler, page = 5)),
            alreadyNotifiedNoteIds = emptySet(),
            alreadyNotifiedProgressKeys = emptySet(),
        )
        assertEquals(1, alerts.size)
        val alert = alerts.single()
        assertTrue(alert.title.contains("Maya"))
        assertTrue(alert.body.contains("p.9"))
        assertTrue(alert.body.contains("1 new sticky note"))
        // HARD SPOILER-FREE ASSERTION
        assertFalse(alert.title.contains(secretSpoiler))
        assertFalse(alert.body.contains(secretSpoiler))
    }

    @Test
    fun evaluate_deduplicatesAlreadyNotifiedEvents() {
        val mine = ComicReadProgress("daredevil#1", "Daredevil", "#1", maxPageRead = 2, totalPages = 20, isRead = false, updatedAtEpochMs = 50L)
        val partner = AuthorPartyProgressFile(
            partyId = "p1", authorId = "partner", authorName = "Maya", updatedAtEpochMs = 200L,
            comics = listOf(
                ComicReadProgress("daredevil#1", "Daredevil", "#1", maxPageRead = 8, totalPages = 20, isRead = false, updatedAtEpochMs = 200L),
            ),
        )
        val first = PartyAlertEvaluator.evaluate("will", mapOf("daredevil#1" to mine), listOf(partner), emptyList(), emptySet(), emptySet())
        assertEquals(1, first.size)
        val second = PartyAlertEvaluator.evaluate(
            "will",
            mapOf("daredevil#1" to mine),
            listOf(partner),
            emptyList(),
            emptySet(),
            first.single().notifiedProgressKeys,
        )
        assertTrue(second.isEmpty())
    }

    @Test
    fun evaluate_alertsForNewNotesEvenWithoutProgressFile_withoutSpoilers() {
        val secretText = "THE_VILLAIN_IS_HIS_BROTHER"
        val alerts = PartyAlertEvaluator.evaluate(
            myAuthorId = "will",
            localProgressByKey = emptyMap(),
            partnerProgressFiles = emptyList(),
            newPartnerNotes = listOf(partnerNote("n2", secretText, page = 4), partnerNote("n3", secretText, page = 7)),
            alreadyNotifiedNoteIds = emptySet(),
            alreadyNotifiedProgressKeys = emptySet(),
        )
        assertEquals(1, alerts.size)
        assertTrue(alerts.single().body.contains("2 new sticky notes"))
        assertTrue(alerts.single().body.contains("pages 5, 8"))
        assertFalse(alerts.single().body.contains(secretText))
    }

    @Test
    fun evaluate_alertsCrossIssueReadAhead_inSameSeries() {
        val mine = ComicReadProgress("daredevil#1", "Daredevil", "#1", maxPageRead = 19, totalPages = 20, isRead = true, updatedAtEpochMs = 50L)
        val partner = AuthorPartyProgressFile(
            partyId = "p1", authorId = "partner", authorName = "Maya", updatedAtEpochMs = 200L,
            comics = listOf(
                ComicReadProgress("daredevil#2", "Daredevil", "#2", maxPageRead = 6, totalPages = 20, isRead = false, updatedAtEpochMs = 200L),
            ),
        )
        val alerts = PartyAlertEvaluator.evaluate(
            myAuthorId = "reader-a",
            localProgressByKey = mapOf("daredevil#1" to mine),
            partnerProgressFiles = listOf(partner),
            newPartnerNotes = emptyList(),
            alreadyNotifiedNoteIds = emptySet(),
            alreadyNotifiedProgressKeys = emptySet(),
        )
        assertEquals(1, alerts.size)
        assertTrue(alerts.single().title.contains("Daredevil"))
        assertTrue(alerts.single().body.contains("started #2"))
        assertEquals(PartyActivityType.READ_AHEAD, alerts.single().activityItem?.type)
    }

    @Test
    fun evaluate_alertsForRepliesAndReactions_withoutLeakingSpoilers_andDeduplicates() {
        val secretNoteBody = "SECRET_ORIGINAL_NOTE_SPOILER"
        val secretReplyBody = "SECRET_REPLY_SPOILER_TEXT"
        val parent = partnerNote("n10", secretNoteBody, page = 6)
        val reply = NoteReply(
            id = "r1",
            noteId = "n10",
            partyId = "p1",
            comicSlug = "slug",
            authorId = "partner",
            authorName = "Maya",
            authorColorHex = 0xFF1D4ED8,
            body = secretReplyBody,
            createdAtEpochMs = 300L,
            updatedAtEpochMs = 300L,
        )
        val reaction = NoteReaction(
            noteId = "n10",
            partyId = "p1",
            comicSlug = "slug",
            authorId = "partner",
            authorName = "Maya",
            emoji = "🔥",
            updatedAtEpochMs = 350L,
        )
        val first = PartyAlertEvaluator.evaluate(
            myAuthorId = "reader-a",
            localProgressByKey = emptyMap(),
            partnerProgressFiles = emptyList(),
            newPartnerNotes = emptyList(),
            alreadyNotifiedNoteIds = emptySet(),
            alreadyNotifiedProgressKeys = emptySet(),
            newPartnerReplies = listOf(reply),
            newPartnerReactions = listOf(reaction),
            notesById = mapOf("n10" to parent),
            alreadyNotifiedEventIds = emptySet(),
        )
        assertEquals(2, first.size)
        val replyAlert = first.first { it.activityItem?.type == PartyActivityType.NEW_REPLY }
        val rxAlert = first.first { it.activityItem?.type == PartyActivityType.NEW_REACTION }
        assertTrue(replyAlert.title.contains("Maya replied"))
        assertTrue(rxAlert.title.contains("🔥"))
        // Hard spoiler-free assertions
        first.forEach { alert ->
            assertFalse(alert.title.contains(secretNoteBody))
            assertFalse(alert.body.contains(secretNoteBody))
            assertFalse(alert.title.contains(secretReplyBody))
            assertFalse(alert.body.contains(secretReplyBody))
        }

        val notifiedEvents = first.flatMap { it.notifiedEventIds }.toSet()
        val second = PartyAlertEvaluator.evaluate(
            myAuthorId = "reader-a",
            localProgressByKey = emptyMap(),
            partnerProgressFiles = emptyList(),
            newPartnerNotes = emptyList(),
            alreadyNotifiedNoteIds = emptySet(),
            alreadyNotifiedProgressKeys = emptySet(),
            newPartnerReplies = listOf(reply),
            newPartnerReactions = listOf(reaction),
            notesById = mapOf("n10" to parent),
            alreadyNotifiedEventIds = notifiedEvents,
        )
        assertTrue(second.isEmpty())
    }

    @Test
    fun evaluate_doesNotTriggerReadAhead_whenUserAlreadyMarkedIssueRead() {
        val mine = ComicReadProgress("daredevil#1", "Daredevil", "#1", maxPageRead = 4, totalPages = 20, isRead = true, updatedAtEpochMs = 100L)
        val partner = AuthorPartyProgressFile(
            partyId = "p1", authorId = "partner", authorName = "Maya", updatedAtEpochMs = 200L,
            comics = listOf(
                ComicReadProgress("daredevil#1", "Daredevil", "#1", maxPageRead = 19, totalPages = 20, isRead = true, updatedAtEpochMs = 200L),
            ),
        )
        val alerts = PartyAlertEvaluator.evaluate(
            myAuthorId = "reader-a",
            localProgressByKey = mapOf("daredevil#1" to mine),
            partnerProgressFiles = listOf(partner),
            newPartnerNotes = emptyList(),
            alreadyNotifiedNoteIds = emptySet(),
            alreadyNotifiedProgressKeys = emptySet(),
        )
        assertTrue(alerts.isEmpty())
    }
}
