package app.komnibus.engine.notes

import app.komnibus.core.model.AuthorPartyProgressFile
import app.komnibus.core.model.ComicReadProgress
import app.komnibus.core.model.PartyMemberProfile

data class PartyRosterMemberUi(
    val authorId: String,
    val displayName: String,
    val pinColorHex: Long,
    val isMe: Boolean,
    val sharedStartedComics: List<ComicReadProgress>,
)

/**
 * Pure-Kotlin spoiler-safe Party Roster filter:
 * shows every member's name & pin color, plus progress **ONLY** on comics whose
 * `canonicalIssueKey` you have personally started — never spoiling series you haven't touched.
 */
object PartyRosterFilter {

    fun buildSpoilerSafeRoster(
        myAuthorId: String,
        myDisplayName: String,
        myPinColorHex: Long,
        myStartedCanonicalKeys: Set<String>,
        manifestMembers: List<PartyMemberProfile>,
        partnerProgress: List<AuthorPartyProgressFile>,
    ): List<PartyRosterMemberUi> {
        val progressByAuthor = partnerProgress.associateBy { it.authorId }
        val result = mutableListOf<PartyRosterMemberUi>()

        // Always include self first
        result += PartyRosterMemberUi(
            authorId = myAuthorId,
            displayName = myDisplayName,
            pinColorHex = myPinColorHex,
            isMe = true,
            sharedStartedComics = emptyList(),
        )

        val seenIds = mutableSetOf(myAuthorId)
        for (member in manifestMembers) {
            if (!seenIds.add(member.authorId)) continue
            val shared = progressByAuthor[member.authorId]?.comics.orEmpty()
                .filter { it.canonicalIssueKey in myStartedCanonicalKeys }
                .sortedByDescending { it.updatedAtEpochMs }
            result += PartyRosterMemberUi(
                authorId = member.authorId,
                displayName = member.displayName,
                pinColorHex = member.pinColorHex,
                isMe = false,
                sharedStartedComics = shared,
            )
        }
        // Include any partner progress files whose profile hasn't synced into manifest yet
        for (prog in partnerProgress) {
            if (!seenIds.add(prog.authorId)) continue
            val shared = prog.comics
                .filter { it.canonicalIssueKey in myStartedCanonicalKeys }
                .sortedByDescending { it.updatedAtEpochMs }
            result += PartyRosterMemberUi(
                authorId = prog.authorId,
                displayName = prog.authorName.ifBlank { "Partner" },
                pinColorHex = 0xFF1D4ED8,
                isMe = false,
                sharedStartedComics = shared,
            )
        }
        return result
    }
}
