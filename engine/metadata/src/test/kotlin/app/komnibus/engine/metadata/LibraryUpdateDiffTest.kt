package app.komnibus.engine.metadata

import app.komnibus.core.model.PullRule
import app.komnibus.core.model.PullRuleKind
import app.komnibus.source.api.EntryStub
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryUpdateDiffTest {

    @Test
    fun findNewEntries_returnsOnlyUnseenSourceKeys() {
        val fetched = listOf(
            EntryStub(sourceKey = "ch1", title = "#1", number = 1f),
            EntryStub(sourceKey = "ch2", title = "#2", number = 2f),
            EntryStub(sourceKey = "ch3", title = "#3", number = 3f),
        )
        val fresh = LibraryUpdateDiff.findNewEntries(existingSourceKeys = setOf("ch1"), fetchedEntries = fetched)
        assertEquals(listOf("ch2", "ch3"), fresh.map { it.sourceKey })
    }

    @Test
    fun shouldAutoDownload_matchesOnlyArmedAutoDownloadRules() {
        val armedRule = PullRule("r1", PullRuleKind.SERIES, "Daredevil", "Daredevil", autoDownload = true, createdAtEpochMs = 1L)
        val unarmedRule = PullRule("r2", PullRuleKind.SERIES, "Batman", "Batman", autoDownload = false, createdAtEpochMs = 1L)

        assertTrue(LibraryUpdateDiff.shouldAutoDownload("Daredevil", "Marvel", "#5", 5f, listOf(armedRule, unarmedRule)))
        assertFalse(LibraryUpdateDiff.shouldAutoDownload("Batman", "DC", "#10", 10f, listOf(armedRule, unarmedRule)))
    }
}
