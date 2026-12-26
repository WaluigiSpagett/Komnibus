package app.komnibus.engine.notes

import app.komnibus.core.model.AuthorPartyProgressFile
import app.komnibus.core.model.ComicReadProgress
import app.komnibus.core.model.PartyMemberProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PartyRosterFilterTest {

    @Test
    fun roster_hidesUnstartedSeriesToPreventSpoilers() {
        val members = listOf(
            PartyMemberProfile("READER-1000", "me", "Alex", 0xFFD92626, 1L),
            PartyMemberProfile("READER-2000", "partner", "Sam", 0xFF1D4ED8, 2L),
        )
        val partnerProg = listOf(
            AuthorPartyProgressFile(
                partyId = "p1", authorId = "partner", authorName = "Sam", updatedAtEpochMs = 500L,
                comics = listOf(
                    ComicReadProgress("shared#1", "Shared Comic", "#1", maxPageRead = 8, totalPages = 20, isRead = false, updatedAtEpochMs = 500L),
                    ComicReadProgress("secret#99", "Secret Unstarted Series", "#99", maxPageRead = 19, totalPages = 20, isRead = true, updatedAtEpochMs = 600L),
                ),
            ),
        )

        val roster = PartyRosterFilter.buildSpoilerSafeRoster(
            myAuthorId = "me",
            myDisplayName = "Alex",
            myPinColorHex = 0xFFD92626,
            myStartedCanonicalKeys = setOf("shared#1"),
            manifestMembers = members,
            partnerProgress = partnerProg,
        )

        assertEquals(2, roster.size)
        val sam = roster.first { it.authorId == "partner" }
        assertEquals(1, sam.sharedStartedComics.size)
        assertEquals("shared#1", sam.sharedStartedComics.single().canonicalIssueKey)
        assertTrue(sam.sharedStartedComics.none { it.canonicalIssueKey == "secret#99" })
    }
}
