package app.komnibus.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import app.komnibus.core.model.InkStroke
import app.komnibus.core.model.NoteReaction
import app.komnibus.core.model.NoteReply
import app.komnibus.core.model.NotesPartyMembership
import app.komnibus.core.model.PageNote
import app.komnibus.core.model.SharedSourceInvite

@Entity(
    tableName = "notes_parties",
)
data class NotesPartyEntity(
    @PrimaryKey val partyId: String,
    val partyName: String,
    val repoOwner: String,
    val repoName: String,
    val branch: String,
    val githubToken: String,
    val authorId: String,
    val rejoinCode: String,
    val displayName: String,
    val pinColorHex: Long,
    val isActive: Boolean,
    val lastSyncedAtEpochMs: Long?,
    val lastTreeEtag: String?,
    val sharedSources: List<SharedSourceInvite>,
    val createdAtEpochMs: Long,
)

fun NotesPartyEntity.toDomain(): NotesPartyMembership = NotesPartyMembership(
    partyId = partyId,
    partyName = partyName,
    repoOwner = repoOwner,
    repoName = repoName,
    branch = branch,
    githubToken = githubToken,
    authorId = authorId,
    rejoinCode = rejoinCode,
    displayName = displayName,
    pinColorHex = pinColorHex,
    isActive = isActive,
    lastSyncedAtEpochMs = lastSyncedAtEpochMs,
    lastTreeEtag = lastTreeEtag,
    sharedSources = sharedSources,
    createdAtEpochMs = createdAtEpochMs,
)

fun NotesPartyMembership.toEntity(): NotesPartyEntity = NotesPartyEntity(
    partyId = partyId,
    partyName = partyName,
    repoOwner = repoOwner,
    repoName = repoName,
    branch = branch,
    githubToken = githubToken,
    authorId = authorId,
    rejoinCode = rejoinCode,
    displayName = displayName,
    pinColorHex = pinColorHex,
    isActive = isActive,
    lastSyncedAtEpochMs = lastSyncedAtEpochMs,
    lastTreeEtag = lastTreeEtag,
    sharedSources = sharedSources,
    createdAtEpochMs = createdAtEpochMs,
)

@Entity(
    tableName = "page_notes",
    indices = [
        Index(value = ["partyId"]),
        Index(value = ["canonicalIssueKey"]),
        Index(value = ["fileFingerprint"]),
        Index(value = ["comicSlug"]),
        Index(value = ["comicSlug", "pageIndex"]),
    ],
)
data class PageNoteEntity(
    @PrimaryKey val id: String,
    val partyId: String,
    val comicSlug: String,
    val canonicalIssueKey: String,
    val fileFingerprint: String?,
    val seriesTitle: String,
    val issueLabel: String,
    val pageIndex: Int,
    val xNorm: Float,
    val yNorm: Float,
    val widthNorm: Float,
    val pageVisualHash: Long?,
    val patchVisualHash: Long?,
    val authorId: String,
    val authorName: String,
    val authorColorHex: Long,
    val body: String,
    val inkStrokes: List<InkStroke>,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val deletedAtEpochMs: Long?,
)

fun PageNoteEntity.toDomain(): PageNote = PageNote(
    id = id,
    partyId = partyId,
    comicSlug = comicSlug,
    canonicalIssueKey = canonicalIssueKey,
    fileFingerprint = fileFingerprint,
    seriesTitle = seriesTitle,
    issueLabel = issueLabel,
    pageIndex = pageIndex,
    xNorm = xNorm,
    yNorm = yNorm,
    widthNorm = widthNorm,
    pageVisualHash = pageVisualHash,
    patchVisualHash = patchVisualHash,
    authorId = authorId,
    authorName = authorName,
    authorColorHex = authorColorHex,
    body = body,
    inkStrokes = inkStrokes,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs,
    deletedAtEpochMs = deletedAtEpochMs,
)

fun PageNote.toEntity(): PageNoteEntity = PageNoteEntity(
    id = id,
    partyId = partyId,
    comicSlug = comicSlug,
    canonicalIssueKey = canonicalIssueKey,
    fileFingerprint = fileFingerprint,
    seriesTitle = seriesTitle,
    issueLabel = issueLabel,
    pageIndex = pageIndex,
    xNorm = xNorm,
    yNorm = yNorm,
    widthNorm = widthNorm,
    pageVisualHash = pageVisualHash,
    patchVisualHash = patchVisualHash,
    authorId = authorId,
    authorName = authorName,
    authorColorHex = authorColorHex,
    body = body,
    inkStrokes = inkStrokes,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs,
    deletedAtEpochMs = deletedAtEpochMs,
)

@Entity(
    tableName = "note_replies",
    indices = [
        Index(value = ["noteId"]),
        Index(value = ["comicSlug"]),
    ],
)
data class NoteReplyEntity(
    @PrimaryKey val id: String,
    val noteId: String,
    val partyId: String,
    val comicSlug: String,
    val authorId: String,
    val authorName: String,
    val authorColorHex: Long,
    val body: String,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val deletedAtEpochMs: Long?,
)

fun NoteReplyEntity.toDomain(): NoteReply = NoteReply(
    id = id,
    noteId = noteId,
    partyId = partyId,
    comicSlug = comicSlug,
    authorId = authorId,
    authorName = authorName,
    authorColorHex = authorColorHex,
    body = body,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs,
    deletedAtEpochMs = deletedAtEpochMs,
)

fun NoteReply.toEntity(): NoteReplyEntity = NoteReplyEntity(
    id = id,
    noteId = noteId,
    partyId = partyId,
    comicSlug = comicSlug,
    authorId = authorId,
    authorName = authorName,
    authorColorHex = authorColorHex,
    body = body,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs,
    deletedAtEpochMs = deletedAtEpochMs,
)

@Entity(
    tableName = "note_reactions",
    primaryKeys = ["noteId", "authorId", "emoji"],
    indices = [
        Index(value = ["noteId"]),
        Index(value = ["comicSlug"]),
    ],
)
data class NoteReactionEntity(
    val noteId: String,
    val partyId: String,
    val comicSlug: String,
    val authorId: String,
    val authorName: String,
    val emoji: String,
    val updatedAtEpochMs: Long,
    val removed: Boolean,
)

fun NoteReactionEntity.toDomain(): NoteReaction = NoteReaction(
    noteId = noteId,
    partyId = partyId,
    comicSlug = comicSlug,
    authorId = authorId,
    authorName = authorName,
    emoji = emoji,
    updatedAtEpochMs = updatedAtEpochMs,
    removed = removed,
)

fun NoteReaction.toEntity(): NoteReactionEntity = NoteReactionEntity(
    noteId = noteId,
    partyId = partyId,
    comicSlug = comicSlug,
    authorId = authorId,
    authorName = authorName,
    emoji = emoji,
    updatedAtEpochMs = updatedAtEpochMs,
    removed = removed,
)

@Entity(
    tableName = "note_page_offsets",
)
data class NotePageOffsetEntity(
    @PrimaryKey val entryId: String,
    val pageOffset: Int,
    val updatedAtEpochMs: Long,
)

@Entity(
    tableName = "note_remote_file_shas",
    indices = [
        Index(value = ["partyId"]),
    ],
)
data class NoteRemoteFileShaEntity(
    @PrimaryKey val key: String,
    val partyId: String,
    val path: String,
    val sha: String,
    val updatedAtEpochMs: Long,
)
