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

    @Test
    fun buildPartnerSeriesProgress_filtersByLibraryAndAggregatesLatestAndCompleted() {
        val members = listOf(
            PartyMemberProfile("READER-2000", "partner", "Sam", 0xFF047857, 2L),
        )
        val partnerProg = listOf(
            AuthorPartyProgressFile(
                partyId = "p1", authorId = "partner", authorName = "Sam", updatedAtEpochMs = 900L,
                comics = listOf(
                    ComicReadProgress("shared#1", "Shared Comic", "#1", maxPageRead = 19, totalPages = 20, isRead = true, updatedAtEpochMs = 500L),
                    ComicReadProgress("shared#2", "Shared Comic", "#2", maxPageRead = 11, totalPages = 20, isRead = false, updatedAtEpochMs = 800L),
                    ComicReadProgress("other#1", "Other Series", "#1", maxPageRead = 5, totalPages = 24, isRead = false, updatedAtEpochMs = 900L),
                ),
            ),
        )

        val sharedOnly = PartyRosterFilter.buildPartnerSeriesProgress(
            myAuthorId = "me",
            myKnownSeriesKeys = setOf("shared"),
            manifestMembers = members,
            partnerProgress = partnerProg,
            includeAllSeries = false,
        )
        assertEquals(1, sharedOnly.size)
        assertEquals("shared", sharedOnly.single().seriesKey)
        assertEquals("#2", sharedOnly.single().latestIssue.issueLabel)
        assertEquals(1, sharedOnly.single().completedIssueCount)
        assertEquals(2, sharedOnly.single().totalTrackedIssues)
        assertEquals(0xFF047857, sharedOnly.single().pinColorHex)

        val allReading = PartyRosterFilter.buildPartnerSeriesProgress(
            myAuthorId = "me",
            myKnownSeriesKeys = setOf("shared"),
            manifestMembers = members,
            partnerProgress = partnerProg,
            includeAllSeries = true,
        )
        assertEquals(2, allReading.size)
        assertEquals("other", allReading.first().seriesKey)

        val issueMap = PartyRosterFilter.buildIssueProgressMap("me", members, partnerProg)
        assertEquals(1, issueMap["shared#2"]?.size)
        assertEquals("Sam", issueMap["shared#2"]?.single()?.displayName)
        assertEquals(11, issueMap["shared#2"]?.single()?.maxPageRead)
    }

    @Test
    fun buildIssueProgressMap_picksBestProgressAcrossDuplicateSources() {
        val partnerProg = listOf(
            AuthorPartyProgressFile(
                partyId = "p1", authorId = "partner", authorName = "Sam", updatedAtEpochMs = 900L,
                comics = listOf(
                    ComicReadProgress("shared#1", "Shared Comic", "#1", maxPageRead = 2, totalPages = 20, isRead = false, updatedAtEpochMs = 100L),
                    ComicReadProgress("shared#1", "Shared Comic", "#1", maxPageRead = 19, totalPages = 20, isRead = true, updatedAtEpochMs = 50L),
                ),
            ),
        )
        val issueMap = PartyRosterFilter.buildIssueProgressMap("me", emptyList(), partnerProg)
        val marker = issueMap["shared#1"]?.single()
        assertTrue(marker?.isRead == true)
        assertEquals(19, marker?.maxPageRead)
    }
}
