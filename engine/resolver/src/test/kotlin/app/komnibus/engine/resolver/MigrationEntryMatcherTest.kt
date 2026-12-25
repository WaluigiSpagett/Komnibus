package app.komnibus.engine.resolver

import app.komnibus.core.model.Entry
import app.komnibus.core.model.EntryType
import app.komnibus.source.api.EntryStub
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MigrationEntryMatcherTest {

    @Test
    fun `matches entries by issue number preferring read entries when duplicates exist`() {
        val oldEntries = listOf(
            Entry(
                id = "old-1-unread",
                workId = "old-work",
                sourceKey = "/ch1-alt",
                title = "Chapter 1",
                number = 1f,
                type = EntryType.CHAPTER,
                isRead = false,
                lastPageRead = 0,
            ),
            Entry(
                id = "old-1-read",
                workId = "old-work",
                sourceKey = "/ch1",
                title = "Chapter 1: Romance Dawn",
                number = 1f,
                type = EntryType.CHAPTER,
                isRead = true,
                lastPageRead = 42,
                totalPages = 42,
            ),
            Entry(
                id = "old-2",
                workId = "old-work",
                sourceKey = "/ch2",
                title = "Issue #2.5",
                number = null,
                type = EntryType.ISSUE,
                isRead = false,
                lastPageRead = 11,
                totalPages = 22,
            ),
            Entry(
                id = "old-special",
                workId = "old-work",
                sourceKey = "/epilogue",
                title = "The Epilogue",
                number = null,
                type = EntryType.SPECIAL,
                isRead = true,
                lastPageRead = 10,
                totalPages = 10,
            ),
        )

        val targetStubs = listOf(
            EntryStub(sourceKey = "/new/1", title = "Ep. 1", number = 1f),
            EntryStub(sourceKey = "/new/2-5", title = "Ch. 2.5 Special", number = 2.5f),
            EntryStub(sourceKey = "/new/epilogue", title = "Epilogue", number = null),
            EntryStub(sourceKey = "/new/99", title = "Chapter 99", number = 99f),
        )

        val matched = MigrationEntryMatcher.matchEntries(oldEntries, targetStubs)

        assertEquals(3, matched.size)
        assertEquals("old-1-read", matched["/new/1"]?.id)
        assertTrue(matched["/new/1"]?.isRead == true)
        assertEquals("old-2", matched["/new/2-5"]?.id)
        assertEquals(11, matched["/new/2-5"]?.lastPageRead)
        assertEquals("old-special", matched["/new/epilogue"]?.id)
        assertNull(matched["/new/99"])
    }
}
