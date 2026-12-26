package app.komnibus.engine.sync

import app.komnibus.core.model.Entry
import app.komnibus.core.model.NoteReaction
import app.komnibus.core.model.NoteReply
import app.komnibus.core.model.NotesPartyMembership
import app.komnibus.core.model.PageNote
import app.komnibus.core.model.PullRule
import app.komnibus.core.model.ReadingGuide
import app.komnibus.core.model.ReadingGuideItem
import app.komnibus.core.model.SubscribedRepo
import app.komnibus.core.model.Work
import kotlinx.serialization.Serializable

/**
 * Compact, device-independent Komnibus sync & backup snapshot (excludes heavy downloaded page binaries).
 */
@Serializable
data class KomnibusSyncSnapshot(
    val schemaVersion: Int = 2,
    val exportedAtEpochMs: Long,
    val works: List<Work> = emptyList(),
    val entries: List<Entry> = emptyList(),
    val guides: List<ReadingGuide> = emptyList(),
    val guideItems: List<ReadingGuideItem> = emptyList(),
    val pullRules: List<PullRule> = emptyList(),
    val repos: List<SubscribedRepo> = emptyList(),
    val notesParties: List<NotesPartyMembership> = emptyList(),
    val pageNotes: List<PageNote> = emptyList(),
    val noteReplies: List<NoteReply> = emptyList(),
    val noteReactions: List<NoteReaction> = emptyList(),
)

/**
 * Conflict-free merge engine for Phone <-> Tablet BYO sync:
 * - Reading progress uses "max progress wins" (`isRead = local || remote`, `max(lastPageRead)`)
 *   so switching devices never rewinds your page.
 * - Library & metadata fields use Last-Write-Wins by `updatedAtEpochMs`.
 */
object SyncMergeEngine {

    fun merge(local: KomnibusSyncSnapshot, remote: KomnibusSyncSnapshot): KomnibusSyncSnapshot {
        val mergedWorks = mergeById(local.works, remote.works, { it.id }) { a, b ->
            if (b.updatedAtEpochMs > a.updatedAtEpochMs) b else a
        }

        val mergedEntries = mergeById(local.entries, remote.entries, { it.id }) { a, b ->
            val newerTimestamp = maxOf(a.lastReadAtEpochMs ?: 0L, b.lastReadAtEpochMs ?: 0L).takeIf { it > 0L }
            val maxPage = maxOf(a.lastPageRead, b.lastPageRead)
            val panelAtMax = when {
                b.lastPageRead > a.lastPageRead -> b.lastPanelIndex
                a.lastPageRead > b.lastPageRead -> a.lastPanelIndex
                else -> maxOf(a.lastPanelIndex, b.lastPanelIndex)
            }
            a.copy(
                isRead = a.isRead || b.isRead,
                lastPageRead = maxPage,
                totalPages = maxOf(a.totalPages, b.totalPages),
                lastPanelIndex = panelAtMax,
                lastReadAtEpochMs = newerTimestamp,
            )
        }

        val mergedGuides = mergeById(local.guides, remote.guides, { it.id }) { a, b ->
            a.copy(
                isPinned = a.isPinned || b.isPinned,
                completedItems = maxOf(a.completedItems, b.completedItems),
                totalItems = maxOf(a.totalItems, b.totalItems),
            )
        }

        val mergedGuideItems = mergeById(local.guideItems, remote.guideItems, { it.id }) { a, b ->
            a.copy(
                isCompleted = a.isCompleted || b.isCompleted,
                boundEntryId = a.boundEntryId ?: b.boundEntryId,
            )
        }

        val mergedPullRules = mergeById(local.pullRules, remote.pullRules, { it.id }) { a, b ->
            if (b.createdAtEpochMs > a.createdAtEpochMs) b else a
        }

        val mergedRepos = mergeById(local.repos, remote.repos, { "${it.kind}:${it.indexUrl}" }) { a, b ->
            val latestSync = maxOf(a.lastSyncedEpochMs ?: 0L, b.lastSyncedEpochMs ?: 0L).takeIf { it > 0L }
            a.copy(enabled = a.enabled || b.enabled, lastSyncedEpochMs = latestSync)
        }

        val mergedParties = mergeById(local.notesParties, remote.notesParties, { it.partyId }) { a, b ->
            val newer = if ((b.lastSyncedAtEpochMs ?: 0L) > (a.lastSyncedAtEpochMs ?: 0L)) b else a
            newer.copy(
                githubToken = a.githubToken.ifBlank { b.githubToken }.ifBlank { newer.githubToken },
                isActive = a.isActive || b.isActive,
                sharedSources = if (newer.sharedSources.isNotEmpty()) newer.sharedSources else a.sharedSources,
            )
        }

        val mergedNotes = mergeById(local.pageNotes, remote.pageNotes, { it.id }) { a, b ->
            when {
                b.updatedAtEpochMs > a.updatedAtEpochMs -> b
                a.updatedAtEpochMs > b.updatedAtEpochMs -> a
                b.deletedAtEpochMs != null && a.deletedAtEpochMs == null -> b
                else -> a
            }
        }

        val mergedReplies = mergeById(local.noteReplies, remote.noteReplies, { it.id }) { a, b ->
            when {
                b.updatedAtEpochMs > a.updatedAtEpochMs -> b
                a.updatedAtEpochMs > b.updatedAtEpochMs -> a
                b.deletedAtEpochMs != null && a.deletedAtEpochMs == null -> b
                else -> a
            }
        }

        val mergedReactions = mergeById(local.noteReactions, remote.noteReactions, { "${it.noteId}|${it.authorId}|${it.emoji}" }) { a, b ->
            when {
                b.updatedAtEpochMs > a.updatedAtEpochMs -> b
                a.updatedAtEpochMs > b.updatedAtEpochMs -> a
                b.removed && !a.removed -> b
                else -> a
            }
        }

        return KomnibusSyncSnapshot(
            schemaVersion = maxOf(local.schemaVersion, remote.schemaVersion),
            exportedAtEpochMs = maxOf(local.exportedAtEpochMs, remote.exportedAtEpochMs),
            works = mergedWorks,
            entries = mergedEntries,
            guides = mergedGuides,
            guideItems = mergedGuideItems,
            pullRules = mergedPullRules,
            repos = mergedRepos,
            notesParties = mergedParties,
            pageNotes = mergedNotes,
            noteReplies = mergedReplies,
            noteReactions = mergedReactions,
        )
    }

    private fun <T> mergeById(
        left: List<T>,
        right: List<T>,
        keySelector: (T) -> String,
        combiner: (T, T) -> T,
    ): List<T> {
        val map = LinkedHashMap<String, T>(left.size + right.size)
        for (item in left) map[keySelector(item)] = item
        for (item in right) {
            val k = keySelector(item)
            val existing = map[k]
            map[k] = if (existing == null) item else combiner(existing, item)
        }
        return map.values.toList()
    }
}
