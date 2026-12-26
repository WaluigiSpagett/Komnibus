package app.komnibus.engine.downloader

import app.komnibus.core.model.AutoDeleteReadPolicy
import app.komnibus.core.model.DownloadState
import app.komnibus.core.model.Entry

/**
 * Pure-Kotlin planner for safe auto-deletion of read offline downloads.
 * Guaranteed never to select:
 * - local user folder sources ([isLocalOfflineSource] == true)
 * - entries with bookmarked pages
 * - entries referenced by Notes Party notes
 */
object AutoDeleteReadPlanner {

    fun selectEntryIdsToDelete(
        policy: AutoDeleteReadPolicy,
        isLocalOfflineSource: Boolean,
        entries: List<Entry>,
        bookmarkedEntryIds: Set<String>,
        entryIdsWithNotes: Set<String>,
    ): List<String> {
        if (policy == AutoDeleteReadPolicy.OFF || isLocalOfflineSource) return emptyList()

        val eligible = entries
            .filter { entry ->
                entry.isRead &&
                    entry.downloadState == DownloadState.DOWNLOADED &&
                    entry.id !in bookmarkedEntryIds &&
                    entry.id !in entryIdsWithNotes
            }
            .sortedWith(
                compareByDescending<Entry> { it.lastReadAtEpochMs ?: 0L }
                    .thenByDescending { it.number ?: 0f }
                    .thenByDescending { it.title },
            )

        val keepCount = when (policy) {
            AutoDeleteReadPolicy.OFF -> return emptyList()
            AutoDeleteReadPolicy.DELETE_AFTER_READING -> 0
            AutoDeleteReadPolicy.KEEP_LAST_1 -> 1
            AutoDeleteReadPolicy.KEEP_LAST_3 -> 3
        }

        return eligible.drop(keepCount).map { it.id }
    }
}
