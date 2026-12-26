package app.komnibus.core.model

import kotlinx.serialization.Serializable

/**
 * Normalized point (0f..1f) inside a sticky note card for future handwriting / ink strokes.
 */
@Serializable
data class InkPoint(
    val x: Float,
    val y: Float,
)

/**
 * Reserved handwriting stroke representation stored alongside typed notes so future
 * stylus/finger drawing requires zero Room migration and zero sync breaking changes.
 */
@Serializable
data class InkStroke(
    val points: List<InkPoint>,
    val colorHex: Long,
    val widthNorm: Float = 0.012f,
)

@Serializable
enum class StickyNoteVisibilityMode {
    FULL_STICKIES,
    COLLAPSED_PINS,
    HIDDEN,
}

object NoteColorPalette {
    const val HERO_RED: Long = 0xFFD92626
    const val MIDNIGHT_BLUE: Long = 0xFF1D4ED8
    const val EMERALD: Long = 0xFF047857
    const val GOLDEN_AGE: Long = 0xFFD97706
    const val COSMIC_VIOLET: Long = 0xFF7C3AED
    const val SUNSET_CORAL: Long = 0xFFDB2777

    val all: List<Pair<String, Long>> = listOf(
        "Hero Red" to HERO_RED,
        "Midnight Blue" to MIDNIGHT_BLUE,
        "Emerald" to EMERALD,
        "Golden Age" to GOLDEN_AGE,
        "Cosmic Violet" to COSMIC_VIOLET,
        "Sunset Coral" to SUNSET_CORAL,
    )
}

object NoteReactions {
    val defaultEmojis: List<String> = listOf("❤️", "😂", "🔥", "🤯", "👀", "😭")
}

@Serializable
data class SharedSourceInvite(
    val kind: String,
    val name: String,
    val url: String,
    val repoKind: RepoKind? = null,
)

@Serializable
data class NotesPartyMembership(
    val partyId: String,
    val partyName: String,
    val repoOwner: String,
    val repoName: String,
    val branch: String = "main",
    val githubToken: String,
    val authorId: String,
    val rejoinCode: String,
    val displayName: String,
    val pinColorHex: Long,
    val isActive: Boolean = true,
    val lastSyncedAtEpochMs: Long? = null,
    val lastTreeEtag: String? = null,
    val sharedSources: List<SharedSourceInvite> = emptyList(),
    val createdAtEpochMs: Long,
)

@Serializable
data class PageNote(
    val id: String,
    val partyId: String,
    val comicSlug: String,
    val canonicalIssueKey: String,
    val fileFingerprint: String? = null,
    val seriesTitle: String,
    val issueLabel: String,
    val pageIndex: Int,
    val xNorm: Float,
    val yNorm: Float,
    val widthNorm: Float = 0.44f,
    val pageVisualHash: Long? = null,
    val patchVisualHash: Long? = null,
    val authorId: String,
    val authorName: String,
    val authorColorHex: Long,
    val body: String,
    val inkStrokes: List<InkStroke> = emptyList(),
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val deletedAtEpochMs: Long? = null,
)

@Serializable
data class NoteReply(
    val id: String,
    val noteId: String,
    val partyId: String,
    val comicSlug: String,
    val authorId: String,
    val authorName: String,
    val authorColorHex: Long,
    val body: String,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val deletedAtEpochMs: Long? = null,
)

@Serializable
data class NoteReaction(
    val noteId: String,
    val partyId: String,
    val comicSlug: String,
    val authorId: String,
    val authorName: String,
    val emoji: String,
    val updatedAtEpochMs: Long,
    val removed: Boolean = false,
)

@Serializable
data class NoteThread(
    val note: PageNote,
    val replies: List<NoteReply> = emptyList(),
    val reactions: List<NoteReaction> = emptyList(),
)

/**
 * Public member profile stored at `party/members/<REJOIN_CODE>.json` inside the party repo.
 * NEVER contains a GitHub PAT or secret token.
 */
@Serializable
data class PartyMemberProfile(
    val rejoinCode: String,
    val authorId: String,
    val displayName: String,
    val pinColorHex: Long,
    val joinedAtEpochMs: Long,
)

/**
 * Public party manifest stored at `party/manifest.json` inside the party repo.
 * NEVER contains a GitHub PAT or secret token.
 */
@Serializable
data class PartyManifest(
    val schemaVersion: Int = 1,
    val partyId: String,
    val partyName: String,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val sharedSources: List<SharedSourceInvite> = emptyList(),
    val members: List<PartyMemberProfile> = emptyList(),
)

/**
 * Per-comic metadata stored at `comics/<comicSlug>/meta.json`.
 */
@Serializable
data class ComicNotesMeta(
    val comicSlug: String,
    val canonicalIssueKey: String,
    val fileFingerprint: String? = null,
    val seriesTitle: String,
    val issueLabel: String,
    val pageCount: Int = 0,
    val updatedAtEpochMs: Long,
)

/**
 * Conflict-free per-author delta file stored at `comics/<comicSlug>/author_<authorId>.json`.
 * Only the owning author writes to this file, making Git merge conflicts impossible.
 */
@Serializable
data class AuthorComicNotesFile(
    val schemaVersion: Int = 1,
    val partyId: String,
    val comicSlug: String,
    val authorId: String,
    val authorName: String,
    val updatedAtEpochMs: Long,
    val notes: List<PageNote> = emptyList(),
    val replies: List<NoteReply> = emptyList(),
    val reactions: List<NoteReaction> = emptyList(),
)

/**
 * Per-comic reading progress shared inside `party/progress/author_<authorId>.json`
 * so party members can receive spoiler-free alerts when a partner reads ahead.
 */
@Serializable
data class ComicReadProgress(
    val canonicalIssueKey: String,
    val seriesTitle: String,
    val issueLabel: String,
    val maxPageRead: Int,
    val totalPages: Int,
    val isRead: Boolean,
    val updatedAtEpochMs: Long,
)

@Serializable
data class AuthorPartyProgressFile(
    val schemaVersion: Int = 1,
    val partyId: String,
    val authorId: String,
    val authorName: String,
    val updatedAtEpochMs: Long,
    val comics: List<ComicReadProgress> = emptyList(),
)
