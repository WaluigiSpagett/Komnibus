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

data class PartnerIssueMarker(
    val authorId: String,
    val displayName: String,
    val pinColorHex: Long,
    val maxPageRead: Int,
    val totalPages: Int,
    val isRead: Boolean,
    val updatedAtEpochMs: Long,
)

data class PartnerSeriesProgressUi(
    val authorId: String,
    val displayName: String,
    val pinColorHex: Long,
    val seriesKey: String,
    val seriesTitle: String,
    val latestIssue: ComicReadProgress,
    val completedIssueCount: Int,
    val totalTrackedIssues: Int,
    val allIssues: List<ComicReadProgress>,
    val lastUpdatedEpochMs: Long,
    val isInMyLibraryOrStarted: Boolean,
)

/**
 * Pure-Kotlin spoiler-safe Party Roster filter:
 * shows every member's name & pin color, plus progress **ONLY** on comics whose
 * `canonicalIssueKey` you have personally started — never spoiling series you haven't touched.
 * Also provides per-series and per-issue partner reading progress summaries for Home,
 * Work Detail, and the Notes Party sheet.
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

    fun buildPartnerSeriesProgress(
        myAuthorId: String,
        myKnownSeriesKeys: Set<String>,
        manifestMembers: List<PartyMemberProfile>,
        partnerProgress: List<AuthorPartyProgressFile>,
        includeAllSeries: Boolean = false,
    ): List<PartnerSeriesProgressUi> {
        val membersById = manifestMembers.associateBy { it.authorId }
        val result = mutableListOf<PartnerSeriesProgressUi>()

        for (prog in partnerProgress) {
            if (prog.authorId == myAuthorId) continue
            val member = membersById[prog.authorId]
            val displayName = member?.displayName?.takeIf { it.isNotBlank() }
                ?: prog.authorName.ifBlank { "Partner" }
            val pinColorHex = member?.pinColorHex ?: 0xFF1D4ED8

            val groupedBySeries = prog.comics.groupBy { it.canonicalIssueKey.substringBefore("#") }
            for ((seriesKey, issues) in groupedBySeries) {
                if (seriesKey.isBlank() || issues.isEmpty()) continue
                val inMyLibraryOrStarted = seriesKey in myKnownSeriesKeys
                if (!includeAllSeries && !inMyLibraryOrStarted) continue

                val latest = issues.maxWithOrNull(
                    compareBy<ComicReadProgress>(
                        { it.updatedAtEpochMs },
                        { if (it.isRead) 1 else 0 },
                        { it.maxPageRead },
                    ),
                ) ?: continue
                val completedCount = issues.count { it.isRead }
                result += PartnerSeriesProgressUi(
                    authorId = prog.authorId,
                    displayName = displayName,
                    pinColorHex = pinColorHex,
                    seriesKey = seriesKey,
                    seriesTitle = latest.seriesTitle.ifBlank { issues.first().seriesTitle },
                    latestIssue = latest,
                    completedIssueCount = completedCount,
                    totalTrackedIssues = issues.size,
                    allIssues = issues.sortedByDescending { it.updatedAtEpochMs },
                    lastUpdatedEpochMs = issues.maxOfOrNull { it.updatedAtEpochMs } ?: prog.updatedAtEpochMs,
                    isInMyLibraryOrStarted = inMyLibraryOrStarted,
                )
            }
        }

        return result.sortedByDescending { it.lastUpdatedEpochMs }
    }

    fun buildIssueProgressMap(
        myAuthorId: String,
        manifestMembers: List<PartyMemberProfile>,
        partnerProgress: List<AuthorPartyProgressFile>,
    ): Map<String, List<PartnerIssueMarker>> {
        val membersById = manifestMembers.associateBy { it.authorId }
        val byIssue = mutableMapOf<String, MutableList<PartnerIssueMarker>>()

        for (prog in partnerProgress) {
            if (prog.authorId == myAuthorId) continue
            val member = membersById[prog.authorId]
            val displayName = member?.displayName?.takeIf { it.isNotBlank() }
                ?: prog.authorName.ifBlank { "Partner" }
            val pinColorHex = member?.pinColorHex ?: 0xFF1D4ED8

            for (comic in prog.comics) {
                val marker = PartnerIssueMarker(
                    authorId = prog.authorId,
                    displayName = displayName,
                    pinColorHex = pinColorHex,
                    maxPageRead = comic.maxPageRead,
                    totalPages = comic.totalPages,
                    isRead = comic.isRead,
                    updatedAtEpochMs = comic.updatedAtEpochMs,
                )
                byIssue.getOrPut(comic.canonicalIssueKey) { mutableListOf() }.add(marker)
            }
        }

        return byIssue.mapValues { (_, list) ->
            list.sortedWith(
                compareByDescending<PartnerIssueMarker> { it.isRead }
                    .thenByDescending { it.maxPageRead }
                    .thenByDescending { it.updatedAtEpochMs },
            ).distinctBy { it.authorId }
        }
    }
}
