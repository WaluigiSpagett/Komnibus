package app.komnibus.engine.metadata

import app.komnibus.core.model.CanonicalIssueRef
import app.komnibus.core.model.GuideItemTier
import kotlinx.serialization.Serializable

/**
 * Schema for open community-hosted Metadata & Weekly Release Calendar repos (zero API keys).
 */
@Serializable
data class CommunityMetadataRepoDto(
    val schemaVersion: Int = 1,
    val repoId: String = "",
    val updatedAt: String = "",
    val weeklyReleasesUrl: String? = null,
    val spotlightsUrl: String? = null,
)

@Serializable
data class WeeklyReleaseFeedDto(
    val week: String = "",
    val releases: List<WeeklyReleaseDto> = emptyList(),
)

@Serializable
data class WeeklyReleaseDto(
    val id: String,
    val title: String,
    val seriesTitle: String,
    val startYear: Int? = null,
    val publisher: String? = null,
    val issueNumber: String = "1",
    val releaseDateIso: String, // YYYY-MM-DD
    val coverUrl: String? = null,
    val creators: List<String> = emptyList(),
    val characters: List<String> = emptyList(),
    val aliases: List<String> = emptyList(),
)

/**
 * Schema for portable Cross-Series Reading Guide repos (either an index of guides or a single guide pack).
 */
@Serializable
data class ReadingGuideRepoIndexDto(
    val schemaVersion: Int = 1,
    val repoName: String = "",
    val guides: List<ReadingGuidePackDto> = emptyList(),
)

@Serializable
data class ReadingGuidePackDto(
    val schemaVersion: Int = 1,
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val coverUrl: String? = null,
    val tags: List<String> = emptyList(),
    val items: List<ReadingGuideItemDto> = emptyList(),
)

@Serializable
data class ReadingGuideItemDto(
    val order: Int,
    val tier: GuideItemTier = GuideItemTier.CORE,
    val canonical: CanonicalIssueRef,
    val note: String? = null,
)
