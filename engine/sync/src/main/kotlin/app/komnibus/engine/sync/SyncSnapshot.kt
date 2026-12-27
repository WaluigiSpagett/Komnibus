package app.komnibus.engine.sync

import app.komnibus.core.datastore.WorkMetadataOverride
import app.komnibus.core.model.Entry
import app.komnibus.core.model.NoteReaction
import app.komnibus.core.model.NoteReply
import app.komnibus.core.model.NotesPartyMembership
import app.komnibus.core.model.PageNote
import app.komnibus.core.model.PullRule
import app.komnibus.core.model.ReadingGuide
import app.komnibus.core.model.ReadingGuideItem
import app.komnibus.core.model.ReadingStatus
import app.komnibus.core.model.SubscribedRepo
import app.komnibus.core.model.Work
import kotlinx.serialization.Serializable

/**
 * Cross-device GitHub sync credentials transferred ONLY over encrypted local Wi-Fi QR sessions.
 * Always stripped by [KomnibusSyncSnapshot.sanitizedForRemoteSync] before cloud uploads.
 */
@Serializable
data class SyncedGitHubSyncConfig(
    val repo: String = "",
    val token: String = "",
    val subfolder: String = "komnibus-sync",
    val autoEnabled: Boolean = false,
)

/**
 * Compact, device-independent Komnibus sync & backup snapshot (excludes heavy downloaded page binaries).
 */
@Serializable
data class KomnibusSyncSnapshot(
    val schemaVersion: Int = 3,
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
    val workReadingStatuses: Map<String, ReadingStatus> = emptyMap(),
    val customShelves: List<String> = emptyList(),
    val workShelves: Map<String, Set<String>> = emptyMap(),
    val pageBookmarks: Map<String, Set<Int>> = emptyMap(),
    val metadataOverrides: Map<String, WorkMetadataOverride> = emptyMap(),
    val encryptedPartyTokens: Map<String, String> = emptyMap(),
    val localWifiGitHubSyncConfig: SyncedGitHubSyncConfig? = null,
) {
    /**
     * Strips locked hidden shelves and any work/entry/bookmark belonging to a locked shelf
     * so private shelves never leak into cloud or Wi-Fi cross-device sync payloads.
     */
    fun withoutHiddenLockedShelves(lockedShelves: Set<String>): KomnibusSyncSnapshot {
        if (lockedShelves.isEmpty()) return this
        val hiddenWorkIds = workShelves
            .filterValues { shelves -> shelves.any { it in lockedShelves } }
            .keys
        val visibleWorks = works.filterNot { it.id in hiddenWorkIds }
        val visibleEntries = entries.filterNot { it.workId in hiddenWorkIds }
        val hiddenEntryIds = entries.filter { it.workId in hiddenWorkIds }.map { it.id }.toSet()
        val hiddenWorkTitles = works
            .filter { it.id in hiddenWorkIds }
            .map { it.title.lowercase().trim() }
            .filter { it.isNotBlank() }
            .toSet()
        val hiddenNoteIds = pageNotes
            .filter { it.seriesTitle.lowercase().trim() in hiddenWorkTitles }
            .map { it.id }
            .toSet()
        return copy(
            works = visibleWorks,
            entries = visibleEntries,
            guideItems = guideItems.map { item ->
                if (item.boundEntryId in hiddenEntryIds) item.copy(boundEntryId = null) else item
            },
            pageNotes = pageNotes.filterNot { it.id in hiddenNoteIds },
            noteReplies = noteReplies.filterNot { it.noteId in hiddenNoteIds },
            noteReactions = noteReactions.filterNot { it.noteId in hiddenNoteIds },
            workReadingStatuses = workReadingStatuses.filterKeys { it !in hiddenWorkIds },
            customShelves = customShelves.filterNot { it in lockedShelves },
            workShelves = workShelves
                .filterKeys { it !in hiddenWorkIds }
                .mapValues { (_, s) -> s - lockedShelves }
                .filterValues { it.isNotEmpty() },
            pageBookmarks = pageBookmarks.filterKeys { it !in hiddenEntryIds },
            metadataOverrides = metadataOverrides.filterKeys { it !in hiddenWorkIds },
        )
    }

    /** Strips raw GitHub tokens and Wi-Fi-only sync creds before cross-device upload. */
    fun sanitizedForRemoteSync(): KomnibusSyncSnapshot = copy(
        notesParties = notesParties.map { it.copy(githubToken = "") },
        localWifiGitHubSyncConfig = null,
    )
}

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

        val mergedStatuses = LinkedHashMap<String, ReadingStatus>(local.workReadingStatuses)
        remote.workReadingStatuses.forEach { (workId, remoteStatus) ->
            val localStatus = mergedStatuses[workId]
            if (localStatus == null || localStatus == ReadingStatus.NONE ||
                (remote.exportedAtEpochMs >= local.exportedAtEpochMs && remoteStatus != ReadingStatus.NONE)
            ) {
                if (remoteStatus != ReadingStatus.NONE) mergedStatuses[workId] = remoteStatus
            }
        }

        val mergedCustomShelves = (local.customShelves + remote.customShelves).filter { it.isNotBlank() }.distinct().sorted()

        val mergedWorkShelves = LinkedHashMap<String, Set<String>>()
        (local.workShelves.keys + remote.workShelves.keys).forEach { wid ->
            val union = (local.workShelves[wid] ?: emptySet()) + (remote.workShelves[wid] ?: emptySet())
            if (union.isNotEmpty()) mergedWorkShelves[wid] = union
        }

        val mergedBookmarks = LinkedHashMap<String, Set<Int>>()
        (local.pageBookmarks.keys + remote.pageBookmarks.keys).forEach { eid ->
            val union = (local.pageBookmarks[eid] ?: emptySet()) + (remote.pageBookmarks[eid] ?: emptySet())
            if (union.isNotEmpty()) mergedBookmarks[eid] = union
        }

        val mergedOverrides = LinkedHashMap<String, WorkMetadataOverride>(local.metadataOverrides)
        remote.metadataOverrides.forEach { (wid, remoteOv) ->
            val localOv = mergedOverrides[wid]
            if (localOv == null || remoteOv.updatedAtEpochMs >= localOv.updatedAtEpochMs) {
                mergedOverrides[wid] = remoteOv
            }
        }

        val mergedEncryptedPartyTokens = LinkedHashMap<String, String>()
        remote.encryptedPartyTokens.forEach { (pid, env) ->
            if (env.isNotBlank()) mergedEncryptedPartyTokens[pid] = env
        }
        local.encryptedPartyTokens.forEach { (pid, env) ->
            if (env.isNotBlank()) mergedEncryptedPartyTokens[pid] = env
        }

        val mergedWifiGitHubConfig = local.localWifiGitHubSyncConfig
            ?.takeIf { it.repo.isNotBlank() && it.token.isNotBlank() }
            ?: remote.localWifiGitHubSyncConfig?.takeIf { it.repo.isNotBlank() && it.token.isNotBlank() }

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
            workReadingStatuses = mergedStatuses,
            customShelves = mergedCustomShelves,
            workShelves = mergedWorkShelves,
            pageBookmarks = mergedBookmarks,
            metadataOverrides = mergedOverrides,
            encryptedPartyTokens = mergedEncryptedPartyTokens,
            localWifiGitHubSyncConfig = mergedWifiGitHubConfig,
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
