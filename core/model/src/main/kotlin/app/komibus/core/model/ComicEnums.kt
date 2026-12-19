package app.komibus.core.model

import kotlinx.serialization.Serializable

/**
 * First-class content formats supported by Komibus.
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
    MARVEL_NEWSSTAND,
    METROPOLIS_DAYLIGHT,
    THEMYSCIRA_GOLD,
    CENTRAL_CITY_FLASH,
    XMEN_97,
    FANTASTIC_FOUR,
}

@Serializable
enum class DarkThemePalette {
    GOTHAM_NOIR,
    SPIDER_SYMBIOTE,
    EMERALD_LANTERN,
    WAKANDA_VIBRANIUM,
    HELLS_KITCHEN,
    MOONLIT_KNIGHT,
    GAMMA_SMASH,
    STARK_ARC_REACTOR,
}

@Serializable
enum class ReaderColorFilter {
    NONE,
    WARM_SEPIA,
    HIGH_CONTRAST,
    GRAYSCALE,
    INVERTED,
}
