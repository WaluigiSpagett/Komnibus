package app.komnibus.core.model

import kotlinx.serialization.Serializable

/**
 * Source-agnostic canonical reference used by Reading Guides and Pull Lists
 * so the Smart Source Resolver can map an issue across local files or any installed source.
 */
@Serializable
data class CanonicalIssueRef(
    val seriesTitle: String,
    val startYear: Int? = null,
    val publisher: String? = null,
    val issueNumber: String,
    val aliases: List<String> = emptyList(),
    val canonicalId: String? = null,
)

@Serializable
enum class GuideItemTier {
    CORE,
    TIE_IN,
    OPTIONAL,
}

@Serializable
data class ReadingGuide(
    val id: String,
    val repoId: String,
    val title: String,
    val subtitle: String? = null,
    val coverUrl: String? = null,
    val tags: List<String> = emptyList(),
    val isPinned: Boolean = false,
    val currentOrderIndex: Int = 0,
    val totalItems: Int = 0,
    val completedItems: Int = 0,
) {
    val progressFraction: Float
        get() = if (totalItems <= 0) 0f else (completedItems.toFloat() / totalItems.toFloat()).coerceIn(0f, 1f)
}

@Serializable
data class ReadingGuideItem(
    val id: String,
    val guideId: String,
    val orderIndex: Int,
    val tier: GuideItemTier = GuideItemTier.CORE,
    val canonical: CanonicalIssueRef,
    val note: String? = null,
    val boundEntryId: String? = null,
    val isCompleted: Boolean = false,
)

@Serializable
enum class PullRuleKind {
    SERIES,
    CHARACTER,
    CREATOR,
    PUBLISHER,
}

@Serializable
data class PullRule(
    val id: String,
    val kind: PullRuleKind,
    val targetKey: String,
    val displayName: String,
    val autoDownload: Boolean = false,
    val createdAtEpochMs: Long = 0L,
)

@Serializable
data class PullReleaseItem(
    val id: String,
    val canonical: CanonicalIssueRef,
    val title: String,
    val coverUrl: String? = null,
    val releaseDateIso: String, // YYYY-MM-DD
    val matchedRuleId: String? = null,
    val resolvedEntryId: String? = null,
    val isRead: Boolean = false,
)

@Serializable
enum class RepoKind {
    MIHON_EXTENSIONS,
    QUICKJS_EXTENSIONS,
    COMMUNITY_METADATA,
    READING_GUIDES,
}

@Serializable
data class SubscribedRepo(
    val id: String,
    val kind: RepoKind,
    val name: String,
    val indexUrl: String,
    val enabled: Boolean = true,
    val lastSyncedEpochMs: Long? = null,
)
