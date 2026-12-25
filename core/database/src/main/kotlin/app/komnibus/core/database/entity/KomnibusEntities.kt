package app.komnibus.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import app.komnibus.core.model.CanonicalIssueRef
import app.komnibus.core.model.ComicFormat
import app.komnibus.core.model.DownloadState
import app.komnibus.core.model.Entry
import app.komnibus.core.model.EntryType
import app.komnibus.core.model.GuideItemTier
import app.komnibus.core.model.PanelBox
import app.komnibus.core.model.PublicationStatus
import app.komnibus.core.model.PullReleaseItem
import app.komnibus.core.model.PullRule
import app.komnibus.core.model.PullRuleKind
import app.komnibus.core.model.ReadingGuide
import app.komnibus.core.model.ReadingGuideItem
import app.komnibus.core.model.ReadingMode
import app.komnibus.core.model.RepoKind
import app.komnibus.core.model.SubscribedRepo
import app.komnibus.core.model.Work

@Entity(
    tableName = "works",
    indices = [
        Index(value = ["sourceId", "sourceKey"], unique = true),
        Index(value = ["inLibrary", "format"]),
        Index(value = ["title"]),
    ],
)
data class WorkEntity(
    @PrimaryKey val id: String,
    val sourceId: String,
    val sourceKey: String,
    val title: String,
    val format: ComicFormat,
    val coverUrl: String?,
    val summary: String?,
    val publisher: String?,
    val startYear: Int?,
    val authors: List<String>,
    val artists: List<String>,
    val characters: List<String>,
    val genres: List<String>,
    val status: PublicationStatus,
    val readingModeOverride: ReadingMode?,
    val inLibrary: Boolean,
    val addedAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

fun WorkEntity.toDomain(): Work = Work(
    id = id,
    sourceId = sourceId,
    sourceKey = sourceKey,
    title = title,
    format = format,
    coverUrl = coverUrl,
    summary = summary,
    publisher = publisher,
    startYear = startYear,
    authors = authors,
    artists = artists,
    characters = characters,
    genres = genres,
    status = status,
    readingModeOverride = readingModeOverride,
    inLibrary = inLibrary,
    addedAtEpochMs = addedAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs,
)

fun Work.toEntity(): WorkEntity = WorkEntity(
    id = id,
    sourceId = sourceId,
    sourceKey = sourceKey,
    title = title,
    format = format,
    coverUrl = coverUrl,
    summary = summary,
    publisher = publisher,
    startYear = startYear,
    authors = authors,
    artists = artists,
    characters = characters,
    genres = genres,
    status = status,
    readingModeOverride = readingModeOverride,
    inLibrary = inLibrary,
    addedAtEpochMs = addedAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs,
)

@Entity(
    tableName = "entries",
    foreignKeys = [
        ForeignKey(
            entity = WorkEntity::class,
            parentColumns = ["id"],
            childColumns = ["workId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["workId"]),
        Index(value = ["lastReadAtEpochMs"]),
    ],
)
data class EntryEntity(
    @PrimaryKey val id: String,
    val workId: String,
    val sourceKey: String,
    val title: String,
    val number: Float?,
    val type: EntryType,
    val scanlatorOrImprint: String?,
    val isRead: Boolean,
    val lastPageRead: Int,
    val totalPages: Int,
    val lastPanelIndex: Int,
    val downloadState: DownloadState,
    val publishedAtEpochMs: Long?,
    val lastReadAtEpochMs: Long?,
)

fun EntryEntity.toDomain(): Entry = Entry(
    id = id,
    workId = workId,
    sourceKey = sourceKey,
    title = title,
    number = number,
    type = type,
    scanlatorOrImprint = scanlatorOrImprint,
    isRead = isRead,
    lastPageRead = lastPageRead,
    totalPages = totalPages,
    lastPanelIndex = lastPanelIndex,
    downloadState = downloadState,
    publishedAtEpochMs = publishedAtEpochMs,
    lastReadAtEpochMs = lastReadAtEpochMs,
)

fun Entry.toEntity(): EntryEntity = EntryEntity(
    id = id,
    workId = workId,
    sourceKey = sourceKey,
    title = title,
    number = number,
    type = type,
    scanlatorOrImprint = scanlatorOrImprint,
    isRead = isRead,
    lastPageRead = lastPageRead,
    totalPages = totalPages,
    lastPanelIndex = lastPanelIndex,
    downloadState = downloadState,
    publishedAtEpochMs = publishedAtEpochMs,
    lastReadAtEpochMs = lastReadAtEpochMs,
)

@Entity(
    tableName = "reading_guides",
    indices = [Index(value = ["isPinned"])],
)
data class ReadingGuideEntity(
    @PrimaryKey val id: String,
    val repoId: String,
    val title: String,
    val subtitle: String?,
    val coverUrl: String?,
    val tags: List<String>,
    val isPinned: Boolean,
    val currentOrderIndex: Int,
    val totalItems: Int,
    val completedItems: Int,
)

fun ReadingGuideEntity.toDomain(): ReadingGuide = ReadingGuide(
    id = id,
    repoId = repoId,
    title = title,
    subtitle = subtitle,
    coverUrl = coverUrl,
    tags = tags,
    isPinned = isPinned,
    currentOrderIndex = currentOrderIndex,
    totalItems = totalItems,
    completedItems = completedItems,
)

fun ReadingGuide.toEntity(): ReadingGuideEntity = ReadingGuideEntity(
    id = id,
    repoId = repoId,
    title = title,
    subtitle = subtitle,
    coverUrl = coverUrl,
    tags = tags,
    isPinned = isPinned,
    currentOrderIndex = currentOrderIndex,
    totalItems = totalItems,
    completedItems = completedItems,
)

@Entity(
    tableName = "reading_guide_items",
    foreignKeys = [
        ForeignKey(
            entity = ReadingGuideEntity::class,
            parentColumns = ["id"],
            childColumns = ["guideId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["guideId", "orderIndex"]),
        Index(value = ["boundEntryId"]),
    ],
)
data class ReadingGuideItemEntity(
    @PrimaryKey val id: String,
    val guideId: String,
    val orderIndex: Int,
    val tier: GuideItemTier,
    val canonical: CanonicalIssueRef,
    val note: String?,
    val boundEntryId: String?,
    val isCompleted: Boolean,
)

fun ReadingGuideItemEntity.toDomain(): ReadingGuideItem = ReadingGuideItem(
    id = id,
    guideId = guideId,
    orderIndex = orderIndex,
    tier = tier,
    canonical = canonical,
    note = note,
    boundEntryId = boundEntryId,
    isCompleted = isCompleted,
)

@Entity(tableName = "pull_rules")
data class PullRuleEntity(
    @PrimaryKey val id: String,
    val kind: PullRuleKind,
    val targetKey: String,
    val displayName: String,
    val autoDownload: Boolean,
    val createdAtEpochMs: Long,
)

fun PullRuleEntity.toDomain(): PullRule = PullRule(
    id = id,
    kind = kind,
    targetKey = targetKey,
    displayName = displayName,
    autoDownload = autoDownload,
    createdAtEpochMs = createdAtEpochMs,
)

fun PullRule.toEntity(): PullRuleEntity = PullRuleEntity(
    id = id,
    kind = kind,
    targetKey = targetKey,
    displayName = displayName,
    autoDownload = autoDownload,
    createdAtEpochMs = createdAtEpochMs,
)

@Entity(
    tableName = "pull_release_items",
    indices = [Index(value = ["releaseDateIso"])],
)
data class PullReleaseItemEntity(
    @PrimaryKey val id: String,
    val canonical: CanonicalIssueRef,
    val title: String,
    val coverUrl: String?,
    val releaseDateIso: String,
    val matchedRuleId: String?,
    val resolvedEntryId: String?,
    val isRead: Boolean,
)

fun PullReleaseItemEntity.toDomain(): PullReleaseItem = PullReleaseItem(
    id = id,
    canonical = canonical,
    title = title,
    coverUrl = coverUrl,
    releaseDateIso = releaseDateIso,
    matchedRuleId = matchedRuleId,
    resolvedEntryId = resolvedEntryId,
    isRead = isRead,
)

@Entity(
    tableName = "subscribed_repos",
    indices = [Index(value = ["kind", "indexUrl"], unique = true)],
)
data class SubscribedRepoEntity(
    @PrimaryKey val id: String,
    val kind: RepoKind,
    val name: String,
    val indexUrl: String,
    val enabled: Boolean,
    val lastSyncedEpochMs: Long?,
)

fun SubscribedRepoEntity.toDomain(): SubscribedRepo = SubscribedRepo(
    id = id,
    kind = kind,
    name = name,
    indexUrl = indexUrl,
    enabled = enabled,
    lastSyncedEpochMs = lastSyncedEpochMs,
)

fun SubscribedRepo.toEntity(): SubscribedRepoEntity = SubscribedRepoEntity(
    id = id,
    kind = kind,
    name = name,
    indexUrl = indexUrl,
    enabled = enabled,
    lastSyncedEpochMs = lastSyncedEpochMs,
)

/**
 * Cached Smart Panel bounding boxes keyed by (entryId, pageIndex).
 */
@Entity(
    tableName = "panel_cache",
    primaryKeys = ["entryId", "pageIndex"],
)
data class PanelCacheEntity(
    val entryId: String,
    val pageIndex: Int,
    val panels: List<PanelBox>,
    val detectorVersion: String,
    val updatedAtEpochMs: Long,
)
