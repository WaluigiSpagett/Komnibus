package app.komnibus.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import app.komnibus.core.database.entity.NotePageOffsetEntity
import app.komnibus.core.database.entity.NoteReactionEntity
import app.komnibus.core.database.entity.NoteRemoteFileShaEntity
import app.komnibus.core.database.entity.NoteReplyEntity
import app.komnibus.core.database.entity.NotesPartyEntity
import app.komnibus.core.database.entity.PageNoteEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface NotesDao {
    // ── Party Membership ──
    @Query("SELECT * FROM notes_parties WHERE isActive = 1 ORDER BY createdAtEpochMs DESC LIMIT 1")
    fun observeActiveParty(): Flow<NotesPartyEntity?>

    @Query("SELECT * FROM notes_parties WHERE isActive = 1 ORDER BY createdAtEpochMs DESC LIMIT 1")
    suspend fun getActiveParty(): NotesPartyEntity?

    @Query("SELECT * FROM notes_parties ORDER BY createdAtEpochMs DESC")
    suspend fun getAllParties(): List<NotesPartyEntity>

    @Upsert
    suspend fun upsertParty(party: NotesPartyEntity)

    @Upsert
    suspend fun upsertParties(parties: List<NotesPartyEntity>)

    @Query("UPDATE notes_parties SET isActive = 0")
    suspend fun deactivateAllParties()

    @Query("UPDATE notes_parties SET lastSyncedAtEpochMs = :syncedAtMs, lastTreeEtag = :etag WHERE partyId = :partyId")
    suspend fun updatePartySyncMeta(partyId: String, syncedAtMs: Long, etag: String?)

    @Query("UPDATE notes_parties SET githubToken = :token, lastTreeEtag = NULL WHERE partyId = :partyId")
    suspend fun updatePartyToken(partyId: String, token: String)

    @Query("DELETE FROM notes_parties WHERE partyId = :partyId")
    suspend fun deleteParty(partyId: String)

    // ── Page Notes ──
    @Query(
        """
        SELECT * FROM page_notes
        WHERE deletedAtEpochMs IS NULL
          AND (canonicalIssueKey = :canonicalIssueKey
               OR (:fileFingerprint IS NOT NULL AND fileFingerprint = :fileFingerprint))
        ORDER BY pageIndex ASC, createdAtEpochMs ASC
        """,
    )
    fun observeNotesForIssue(canonicalIssueKey: String, fileFingerprint: String?): Flow<List<PageNoteEntity>>

    @Query(
        """
        SELECT * FROM page_notes
        WHERE deletedAtEpochMs IS NULL
          AND (canonicalIssueKey LIKE :seriesPrefix OR LOWER(seriesTitle) = LOWER(:seriesTitle))
        ORDER BY canonicalIssueKey ASC, pageIndex ASC, createdAtEpochMs ASC
        """,
    )
    fun observeNotesForSeries(seriesPrefix: String, seriesTitle: String): Flow<List<PageNoteEntity>>

    @Query(
        """
        SELECT * FROM page_notes
        WHERE deletedAtEpochMs IS NULL
        ORDER BY updatedAtEpochMs DESC
        LIMIT :limit
        """,
    )
    fun observeRecentNotes(limit: Int = 12): Flow<List<PageNoteEntity>>

    @Query(
        """
        SELECT * FROM page_notes
        WHERE deletedAtEpochMs IS NULL AND authorId != :myAuthorId
        ORDER BY updatedAtEpochMs DESC
        LIMIT :limit
        """,
    )
    fun observeRecentPartnerNotes(myAuthorId: String, limit: Int = 12): Flow<List<PageNoteEntity>>

    @Query("SELECT * FROM page_notes WHERE partyId = :partyId")
    suspend fun getNotesForParty(partyId: String): List<PageNoteEntity>

    @Query("SELECT * FROM page_notes WHERE id = :noteId")
    suspend fun getNoteById(noteId: String): PageNoteEntity?

    @Query("SELECT * FROM page_notes")
    suspend fun getAllNotes(): List<PageNoteEntity>

    @Query("SELECT * FROM page_notes WHERE partyId = :partyId AND authorId = :authorId AND comicSlug = :comicSlug")
    suspend fun getNotesByAuthorAndComic(partyId: String, authorId: String, comicSlug: String): List<PageNoteEntity>

    @Query("SELECT DISTINCT comicSlug FROM page_notes WHERE partyId = :partyId AND authorId = :authorId")
    suspend fun getNoteComicSlugsForAuthor(partyId: String, authorId: String): List<String>

    @Query("SELECT COUNT(DISTINCT comicSlug) FROM page_notes WHERE partyId = :partyId AND deletedAtEpochMs IS NULL")
    fun observeSyncedComicCount(partyId: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM page_notes WHERE partyId = :partyId AND deletedAtEpochMs IS NULL")
    fun observeTotalNoteCount(partyId: String): Flow<Int>

    @Upsert
    suspend fun upsertNote(note: PageNoteEntity)

    @Upsert
    suspend fun upsertNotes(notes: List<PageNoteEntity>)

    // ── Replies ──
    @Query(
        """
        SELECT * FROM note_replies
        WHERE deletedAtEpochMs IS NULL AND noteId IN (:noteIds)
        ORDER BY createdAtEpochMs ASC
        """,
    )
    fun observeRepliesForNotes(noteIds: List<String>): Flow<List<NoteReplyEntity>>

    @Query("SELECT * FROM note_replies WHERE deletedAtEpochMs IS NULL AND comicSlug IN (:comicSlugs) ORDER BY createdAtEpochMs ASC")
    fun observeRepliesForComics(comicSlugs: List<String>): Flow<List<NoteReplyEntity>>

    @Query("SELECT * FROM note_replies WHERE deletedAtEpochMs IS NULL")
    fun observeAllActiveReplies(): Flow<List<NoteReplyEntity>>

    @Query("SELECT * FROM note_replies WHERE id = :replyId")
    suspend fun getReplyById(replyId: String): NoteReplyEntity?

    @Query("SELECT * FROM note_replies")
    suspend fun getAllReplies(): List<NoteReplyEntity>

    @Query("SELECT * FROM note_replies WHERE partyId = :partyId AND authorId = :authorId AND comicSlug = :comicSlug")
    suspend fun getRepliesByAuthorAndComic(partyId: String, authorId: String, comicSlug: String): List<NoteReplyEntity>

    @Query("SELECT DISTINCT comicSlug FROM note_replies WHERE partyId = :partyId AND authorId = :authorId")
    suspend fun getReplyComicSlugsForAuthor(partyId: String, authorId: String): List<String>

    @Upsert
    suspend fun upsertReply(reply: NoteReplyEntity)

    @Upsert
    suspend fun upsertReplies(replies: List<NoteReplyEntity>)

    // ── Reactions ──
    @Query("SELECT * FROM note_reactions WHERE removed = 0")
    fun observeAllActiveReactions(): Flow<List<NoteReactionEntity>>

    @Query("SELECT * FROM note_reactions WHERE removed = 0 AND noteId IN (:noteIds)")
    fun observeReactionsForNotes(noteIds: List<String>): Flow<List<NoteReactionEntity>>

    @Query("SELECT * FROM note_reactions WHERE noteId = :noteId AND authorId = :authorId AND emoji = :emoji")
    suspend fun getReaction(noteId: String, authorId: String, emoji: String): NoteReactionEntity?

    @Query("SELECT * FROM note_reactions")
    suspend fun getAllReactions(): List<NoteReactionEntity>

    @Query("SELECT * FROM note_reactions WHERE partyId = :partyId AND authorId = :authorId AND comicSlug = :comicSlug")
    suspend fun getReactionsByAuthorAndComic(partyId: String, authorId: String, comicSlug: String): List<NoteReactionEntity>

    @Query("SELECT DISTINCT comicSlug FROM note_reactions WHERE partyId = :partyId AND authorId = :authorId")
    suspend fun getReactionComicSlugsForAuthor(partyId: String, authorId: String): List<String>

    @Upsert
    suspend fun upsertReaction(reaction: NoteReactionEntity)

    @Upsert
    suspend fun upsertReactions(reactions: List<NoteReactionEntity>)

    // ── Local Per-Entry Page Offset ──
    @Query("SELECT * FROM note_page_offsets WHERE entryId = :entryId")
    fun observePageOffset(entryId: String): Flow<NotePageOffsetEntity?>

    @Query("SELECT * FROM note_page_offsets WHERE entryId = :entryId")
    suspend fun getPageOffset(entryId: String): NotePageOffsetEntity?

    @Upsert
    suspend fun upsertPageOffset(offset: NotePageOffsetEntity)

    // ── Remote GitHub Blob SHA Cache ──
    @Query("SELECT * FROM note_remote_file_shas WHERE partyId = :partyId")
    suspend fun getFileShas(partyId: String): List<NoteRemoteFileShaEntity>

    @Query("SELECT * FROM note_remote_file_shas WHERE `key` = :key")
    suspend fun getFileSha(key: String): NoteRemoteFileShaEntity?

    @Upsert
    suspend fun upsertFileSha(entity: NoteRemoteFileShaEntity)

    @Upsert
    suspend fun upsertFileShas(entities: List<NoteRemoteFileShaEntity>)

    @Query("DELETE FROM note_remote_file_shas WHERE partyId = :partyId")
    suspend fun clearFileShasForParty(partyId: String)
}
