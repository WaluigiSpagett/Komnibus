package app.komnibus.core.model

import kotlinx.serialization.Serializable

/**
 * First-class content formats supported by Komnibus.
 */
@Serializable
enum class ComicFormat {
    WESTERN_COMIC,
    MANGA,
    WEBTOON,
}

/**
 * Reader layout modes mirroring modern Marvel/WEBTOON + manga ergonomics.
 */
@Serializable
enum class ReadingMode {
    SINGLE_PAGE_LTR,
    SINGLE_PAGE_RTL,
    TWO_PAGE_SPREAD_LTR,
    TWO_PAGE_SPREAD_RTL,
    WEBTOON_VERTICAL,
    SMART_PANEL_LTR,
    SMART_PANEL_RTL,
    ;

    val isRtl: Boolean
        get() = this == SINGLE_PAGE_RTL || this == TWO_PAGE_SPREAD_RTL || this == SMART_PANEL_RTL

    val isVertical: Boolean
        get() = this == WEBTOON_VERTICAL

    val isSmartPanel: Boolean
        get() = this == SMART_PANEL_LTR || this == SMART_PANEL_RTL
}

fun ComicFormat.defaultReadingMode(): ReadingMode = when (this) {
    ComicFormat.WESTERN_COMIC -> ReadingMode.SINGLE_PAGE_LTR
    ComicFormat.MANGA -> ReadingMode.SINGLE_PAGE_RTL
    ComicFormat.WEBTOON -> ReadingMode.WEBTOON_VERTICAL
}

@Serializable
enum class EntryType {
    ISSUE,
    ANNUAL,
    SPECIAL,
    ONE_SHOT,
    CHAPTER,
    VOLUME,
    EPISODE,
}

@Serializable
enum class PublicationStatus {
    ONGOING,
    COMPLETED,
    HIATUS,
    CANCELLED,
    UNKNOWN,
}

@Serializable
enum class DownloadState {
    NOT_DOWNLOADED,
    QUEUED,
    DOWNLOADING,
    DOWNLOADED,
    ERROR,
}

/**
 * User-selectable UI presentation style:
 * - [COMIC_HERO]: Stylized, editorial Marvel/WEBTOON-inspired comic aesthetics (halftone accents, ink borders, hero backdrops, poster grids).
 * - [CLEAN_MATERIAL]: Minimalist, understated Material 3 layout.
 */
@Serializable
enum class AppVisualStyle {
    COMIC_HERO,
    CLEAN_MATERIAL,
}

@Serializable
enum class ThemeColorMode {
    DARK,
    LIGHT,
    SYSTEM,
}

@Serializable
enum class LightThemePalette {
    FOUR_COLOR_CLASSIC,
    UP_UP_AND_AWAY,
    POWER_RING_DAYLIGHT,
    SORCERER_SUPREME_ISH,
    FLAME_ON_SQUAD,
    BUBBLEGUM_BRAWLER,
}

@Serializable
enum class DarkThemePalette {
    CAPED_NOIR,
    HELLS_ALLEY,
    SYMBIOTE_MIDNIGHT,
    DONT_MAKE_ME_ANGRY,
    ROYAL_CLAW,
    BILLIONAIRE_TIN_CAN,
    SILVER_SPECTER,
}

@Serializable
enum class ReaderColorFilter {
    NONE,
    WARM_SEPIA,
    HIGH_CONTRAST,
    GRAYSCALE,
    INVERTED,
}

@Serializable
enum class LibrarySortOrder {
    TITLE_ASC,
    RECENTLY_READ,
    UNREAD_DESC,
    DATE_ADDED_DESC,
}

@Serializable
enum class ReaderTapZoneMode {
    STANDARD,
    EDGE_ONLY,
    L_SHAPED,
    DISABLED,
}

@Serializable
enum class ReadingStatus(val label: String) {
    NONE("No Status"),
    READING("Reading"),
    PLAN_TO_READ("Plan to Read"),
    COMPLETED("Completed"),
    ON_HOLD("On Hold"),
    DROPPED("Dropped"),
}

@Serializable
enum class AutoDeleteReadPolicy(val label: String) {
    OFF("Off"),
    DELETE_AFTER_READING("Delete after reading"),
    KEEP_LAST_1("Keep last 1 read"),
    KEEP_LAST_3("Keep last 3 read"),
}

@Serializable
enum class AppLockTimeout(val label: String, val timeoutMs: Long) {
    IMMEDIATELY("Immediately", 0L),
    ONE_MINUTE("After 1 minute", 60_000L),
    FIVE_MINUTES("After 5 minutes", 300_000L),
    FIFTEEN_MINUTES("After 15 minutes", 900_000L),
}

enum class ReaderTapAction {
    PREV,
    NEXT,
    TOGGLE_HUD,
}

/**
 * Pure tap-zone resolver for both Paged and Smart Panel readers.
 */
fun resolveReaderTapAction(
    xFrac: Float,
    yFrac: Float,
    isRtl: Boolean,
    mode: ReaderTapZoneMode,
): ReaderTapAction = when (mode) {
    ReaderTapZoneMode.DISABLED -> ReaderTapAction.TOGGLE_HUD
    ReaderTapZoneMode.STANDARD -> when {
        xFrac < 0.28f -> if (isRtl) ReaderTapAction.NEXT else ReaderTapAction.PREV
        xFrac > 0.72f -> if (isRtl) ReaderTapAction.PREV else ReaderTapAction.NEXT
        else -> ReaderTapAction.TOGGLE_HUD
    }
    ReaderTapZoneMode.EDGE_ONLY -> when {
        xFrac < 0.18f -> if (isRtl) ReaderTapAction.NEXT else ReaderTapAction.PREV
        xFrac > 0.82f -> if (isRtl) ReaderTapAction.PREV else ReaderTapAction.NEXT
        else -> ReaderTapAction.TOGGLE_HUD
    }
    ReaderTapZoneMode.L_SHAPED -> when {
        xFrac in 0.30f..0.70f && yFrac in 0.30f..0.70f -> ReaderTapAction.TOGGLE_HUD
        yFrac < 0.28f || xFrac < 0.28f -> if (isRtl) ReaderTapAction.NEXT else ReaderTapAction.PREV
        else -> if (isRtl) ReaderTapAction.PREV else ReaderTapAction.NEXT
    }
}
