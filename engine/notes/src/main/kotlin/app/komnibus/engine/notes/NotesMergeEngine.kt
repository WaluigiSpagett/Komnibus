package app.komnibus.engine.notes

import app.komnibus.core.model.NoteReaction
import app.komnibus.core.model.NoteReply
import app.komnibus.core.model.NotesPartyMembership
import app.komnibus.core.model.PageNote

/**
 * Deterministic, commutative, idempotent CRDT-style Last-Write-Wins merge engine
 * for Comic Notes Party records. Tombstones prevent deleted notes/replies or
 * untoggled reactions from resurrecting during multi-device syncs.
 */
object NotesMergeEngine {

    fun mergeNotes(local: List<PageNote>, remote: List<PageNote>): List<PageNote> {
        val map = LinkedHashMap<String, PageNote>(local.size + remote.size)
        for (n in local) map[n.id] = n
        for (r in remote) {
            val existing = map[r.id]
            map[r.id] = if (existing == null) r else pickWinnerNote(existing, r)
        }
        return map.values.sortedWith(compareBy<PageNote>({ it.comicSlug }, { it.pageIndex }, { it.createdAtEpochMs }, { it.id }))
    }

    fun mergeReplies(local: List<NoteReply>, remote: List<NoteReply>): List<NoteReply> {
        val map = LinkedHashMap<String, NoteReply>(local.size + remote.size)
        for (rep in local) map[rep.id] = rep
        for (r in remote) {
            val existing = map[r.id]
            map[r.id] = if (existing == null) r else pickWinnerReply(existing, r)
        }
        return map.values.sortedWith(compareBy<NoteReply>({ it.noteId }, { it.createdAtEpochMs }, { it.id }))
    }

    fun mergeReactions(local: List<NoteReaction>, remote: List<NoteReaction>): List<NoteReaction> {
        val map = LinkedHashMap<String, NoteReaction>(local.size + remote.size)
        for (rx in local) map[reactionKey(rx)] = rx
        for (r in remote) {
            val key = reactionKey(r)
            val existing = map[key]
            map[key] = if (existing == null) r else pickWinnerReaction(existing, r)
        }
        return map.values.sortedWith(compareBy<NoteReaction>({ it.noteId }, { it.emoji }, { it.authorId }))
    }

    fun mergeParties(
        local: List<NotesPartyMembership>,
        remote: List<NotesPartyMembership>,
    ): List<NotesPartyMembership> {
        val map = LinkedHashMap<String, NotesPartyMembership>(local.size + remote.size)
        for (p in local) map[p.partyId] = p
        for (r in remote) {
            val existing = map[r.partyId]
            map[r.partyId] = if (existing == null) {
                r
            } else {
                val keepToken = existing.githubToken.ifBlank { r.githubToken }
                val newer = if ((r.lastSyncedAtEpochMs ?: 0L) > (existing.lastSyncedAtEpochMs ?: 0L)) r else existing
                newer.copy(
                    githubToken = keepToken.ifBlank { newer.githubToken },
                    isActive = existing.isActive || r.isActive,
                    sharedSources = if (newer.sharedSources.isNotEmpty()) newer.sharedSources else existing.sharedSources,
                )
            }
        }
        return map.values.sortedByDescending { it.createdAtEpochMs }
    }

    private fun pickWinnerNote(a: PageNote, b: PageNote): PageNote = when {
        b.updatedAtEpochMs > a.updatedAtEpochMs -> b
        a.updatedAtEpochMs > b.updatedAtEpochMs -> a
        b.deletedAtEpochMs != null && a.deletedAtEpochMs == null -> b
        a.deletedAtEpochMs != null && b.deletedAtEpochMs == null -> a
        b.body > a.body -> b
        else -> a
    }

    private fun pickWinnerReply(a: NoteReply, b: NoteReply): NoteReply = when {
        b.updatedAtEpochMs > a.updatedAtEpochMs -> b
        a.updatedAtEpochMs > b.updatedAtEpochMs -> a
        b.deletedAtEpochMs != null && a.deletedAtEpochMs == null -> b
        a.deletedAtEpochMs != null && b.deletedAtEpochMs == null -> a
        b.body > a.body -> b
        else -> a
    }

    private fun pickWinnerReaction(a: NoteReaction, b: NoteReaction): NoteReaction = when {
        b.updatedAtEpochMs > a.updatedAtEpochMs -> b
        a.updatedAtEpochMs > b.updatedAtEpochMs -> a
        b.removed && !a.removed -> b
        else -> a
    }

    fun reactionKey(r: NoteReaction): String = "${r.noteId}|${r.authorId}|${r.emoji}"
}
