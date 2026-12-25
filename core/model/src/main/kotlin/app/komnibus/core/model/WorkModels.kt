package app.komnibus.core.model

import kotlinx.serialization.Serializable

/**
 * A unified series/title from any driver (Local, Komga/Kavita, Mihon APK, QuickJS).
 */
@Serializable
data class Work(
    val id: String,
    val sourceId: String,
    val sourceKey: String,
    val title: String,
    val format: ComicFormat = ComicFormat.WESTERN_COMIC,
    val coverUrl: String? = null,
    val summary: String? = null,
    val publisher: String? = null,
    val startYear: Int? = null,
    val authors: List<String> = emptyList(),
    val artists: List<String> = emptyList(),
    val characters: List<String> = emptyList(),
    val genres: List<String> = emptyList(),
    val status: PublicationStatus = PublicationStatus.UNKNOWN,
    val readingModeOverride: ReadingMode? = null,
    val inLibrary: Boolean = false,
    val addedAtEpochMs: Long = 0L,
    val updatedAtEpochMs: Long = 0L,
) {
    val effectiveReadingMode: ReadingMode
        get() = readingModeOverride ?: format.defaultReadingMode()
}

/**
 * A readable issue, chapter, annual, or webtoon episode belonging to a [Work].
 */
@Serializable
data class Entry(
    val id: String,
    val workId: String,
    val sourceKey: String,
    val title: String,
    val number: Float? = null,
    val type: EntryType = EntryType.ISSUE,
    val scanlatorOrImprint: String? = null,
    val isRead: Boolean = false,
    val lastPageRead: Int = 0,
    val totalPages: Int = 0,
    val lastPanelIndex: Int = 0,
    val downloadState: DownloadState = DownloadState.NOT_DOWNLOADED,
    val publishedAtEpochMs: Long? = null,
    val lastReadAtEpochMs: Long? = null,
) {
    val progressFraction: Float
        get() = when {
            isRead -> 1f
            totalPages <= 0 -> 0f
            else -> ((lastPageRead + 1).toFloat() / totalPages.toFloat()).coerceIn(0f, 1f)
        }
}

/**
 * Normalized bounding box in [0f, 1f] page coordinates for Smart Panel guided view.
 */
@Serializable
data class PanelBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val orderIndex: Int,
    val confidence: Float = 1f,
) {
    init {
        require(left in 0f..1f && top in 0f..1f && right in 0f..1f && bottom in 0f..1f) {
            "PanelBox coordinates must be normalized in [0f, 1f]."
        }
        require(right > left && bottom > top) {
            "PanelBox must have positive width and height."
        }
    }

    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f
}
