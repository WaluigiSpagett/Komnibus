package app.komnibus.engine.downloader

import app.komnibus.core.model.AutoDeleteReadPolicy
import app.komnibus.core.model.DownloadState
import app.komnibus.core.model.Entry
import app.komnibus.core.model.EntryType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoDeleteReadPlannerTest {

    private fun entry(
        id: String,
        num: Float,
        isRead: Boolean = true,
        state: DownloadState = DownloadState.DOWNLOADED,
        readAt: Long = 1000L,
    ) = Entry(
        id = id,
        workId = "w1",
        sourceKey = id,
        title = "Issue #$num",
        number = num,
        type = EntryType.ISSUE,
        isRead = isRead,
        downloadState = state,
        lastReadAtEpochMs = readAt,
    )

    @Test
    fun `never deletes when policy is OFF or source is local offline folder`() {
        val entries = listOf(entry("e1", 1f, readAt = 100L), entry("e2", 2f, readAt = 200L))
        assertTrue(
            AutoDeleteReadPlanner.selectEntryIdsToDelete(
                AutoDeleteReadPolicy.OFF,
                isLocalOfflineSource = false,
                entries = entries,
                bookmarkedEntryIds = emptySet(),
                entryIdsWithNotes = emptySet(),
            ).isEmpty(),
        )
        assertTrue(
            AutoDeleteReadPlanner.selectEntryIdsToDelete(
                AutoDeleteReadPolicy.DELETE_AFTER_READING,
                isLocalOfflineSource = true,
                entries = entries,
                bookmarkedEntryIds = emptySet(),
                entryIdsWithNotes = emptySet(),
            ).isEmpty(),
        )
    }

    @Test
    fun `protects bookmarked and noted issues and respects keep counts`() {
        val entries = listOf(
            entry("e1", 1f, readAt = 100L),
            entry("e2", 2f, readAt = 200L), // bookmarked -> protected
            entry("e3", 3f, readAt = 300L), // noted -> protected
            entry("e4", 4f, readAt = 400L),
            entry("e5", 5f, readAt = 500L),
            entry("e6", 6f, isRead = false, readAt = 600L), // unread -> untouched
        )

        val deleteAll = AutoDeleteReadPlanner.selectEntryIdsToDelete(
            AutoDeleteReadPolicy.DELETE_AFTER_READING,
            isLocalOfflineSource = false,
            entries = entries,
            bookmarkedEntryIds = setOf("e2"),
            entryIdsWithNotes = setOf("e3"),
        )
        assertEquals(listOf("e5", "e4", "e1"), deleteAll)

        val keepOne = AutoDeleteReadPlanner.selectEntryIdsToDelete(
            AutoDeleteReadPolicy.KEEP_LAST_1,
            isLocalOfflineSource = false,
            entries = entries,
            bookmarkedEntryIds = setOf("e2"),
            entryIdsWithNotes = setOf("e3"),
        )
        assertEquals(listOf("e4", "e1"), keepOne)

        val keepThree = AutoDeleteReadPlanner.selectEntryIdsToDelete(
            AutoDeleteReadPolicy.KEEP_LAST_3,
            isLocalOfflineSource = false,
            entries = entries,
            bookmarkedEntryIds = setOf("e2"),
            entryIdsWithNotes = setOf("e3"),
        )
        assertTrue(keepThree.isEmpty())
    }
}
