package app.komnibus.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.komnibus.core.model.AppLockTimeout
import app.komnibus.core.model.AppVisualStyle
import app.komnibus.core.model.AutoDeleteReadPolicy
import app.komnibus.core.model.DarkThemePalette
import app.komnibus.core.model.LibrarySortOrder
import app.komnibus.core.model.LightThemePalette
import app.komnibus.core.model.ReaderColorFilter
import app.komnibus.core.model.ReaderTapZoneMode
import app.komnibus.core.model.ReadingMode
import app.komnibus.core.model.ReadingStatus
import app.komnibus.core.model.StickyNoteVisibilityMode
import app.komnibus.core.model.ThemeColorMode
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.komnibusPreferences: DataStore<Preferences> by preferencesDataStore(name = "komnibus_prefs")

data class UserPreferences(
    val visualStyle: AppVisualStyle = AppVisualStyle.COMIC_HERO,
    val themeColorMode: ThemeColorMode = ThemeColorMode.LIGHT,
    val lightThemePalette: LightThemePalette = LightThemePalette.FOUR_COLOR_CLASSIC,
    val darkThemePalette: DarkThemePalette = DarkThemePalette.CAPED_NOIR,
    val useDynamicColor: Boolean = false,
    val pageCurlEnabled: Boolean = true,
    val autoDetectSpreads: Boolean = true,
    val keepScreenOn: Boolean = true,
    val volumeKeyNavigation: Boolean = false,
    val cropBorders: Boolean = false,
    val readerColorFilter: ReaderColorFilter = ReaderColorFilter.NONE,
    val readerBrightnessDim: Float = 0f,
    val smartPanelMlEnabled: Boolean = true,
    val crispInkShaderEnabled: Boolean = false,
    val panelAiUpscaleEnabled: Boolean = false,
    val defaultWesternReadingMode: ReadingMode = ReadingMode.SINGLE_PAGE_LTR,
    val defaultMangaReadingMode: ReadingMode = ReadingMode.SINGLE_PAGE_RTL,
    val releaseAlertsEnabled: Boolean = false,
    val alertedReleaseIds: Set<String> = emptySet(),
    val notifiedReleaseIds: Set<String> = emptySet(),
    val hasCompletedOnboarding: Boolean = false,
    val dismissedUpdateTag: String? = null,
    val librarySortOrder: LibrarySortOrder = LibrarySortOrder.TITLE_ASC,
    val customShelves: List<String> = emptyList(),
    val workShelves: Map<String, Set<String>> = emptyMap(),
    val readerTapZoneMode: ReaderTapZoneMode = ReaderTapZoneMode.STANDARD,
    val autoLandscapeSpread: Boolean = true,
    val webtoonAutoScrollSpeed: Float = 1.0f,
    val pageBookmarks: Map<String, Set<Int>> = emptyMap(),
    val stickyNoteVisibilityMode: StickyNoteVisibilityMode = StickyNoteVisibilityMode.FULL_STICKIES,
    val partyAlertsEnabled: Boolean = true,
    val notifiedPartyNoteIds: Set<String> = emptySet(),
    val notifiedPartyProgressKeys: Set<String> = emptySet(),
    val notifiedPartyEventIds: Set<String> = emptySet(),
    val libraryAutoUpdateEnabled: Boolean = false,
    val libraryUpdateAlertsEnabled: Boolean = true,
    val incognitoMode: Boolean = false,
    val spreadSoloCoverPage: Boolean = true,
    val readerHardwareBrightness: Float = -1f,
    val workReadingStatuses: Map<String, ReadingStatus> = emptyMap(),
    val lockedShelves: Set<String> = emptySet(),
    val appLockEnabled: Boolean = false,
    val appLockTimeout: AppLockTimeout = AppLockTimeout.ONE_MINUTE,
    val appLockPinHash: String? = null,
    val autoDeleteReadPolicy: AutoDeleteReadPolicy = AutoDeleteReadPolicy.OFF,
    val eInkModeEnabled: Boolean = false,
    val hardwareKeyNavEnabled: Boolean = true,
    val hardwareKeyInvertDirection: Boolean = false,
    val githubSyncRepo: String = "",
    val githubSyncToken: String = "",
    val githubSyncSubfolder: String = "komnibus-sync",
    val githubSyncAutoEnabled: Boolean = false,
    val githubSyncLastAtEpochMs: Long = 0L,
)

@Singleton
class UserPreferencesRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    private object Keys {
        val VISUAL_STYLE = stringPreferencesKey("visual_style")
        val THEME_COLOR_MODE = stringPreferencesKey("theme_color_mode")
        val LIGHT_THEME_PALETTE = stringPreferencesKey("light_theme_palette")
        val DARK_THEME_PALETTE = stringPreferencesKey("dark_theme_palette")
        val USE_DYNAMIC_COLOR = booleanPreferencesKey("use_dynamic_color")
        val PAGE_CURL_ENABLED = booleanPreferencesKey("page_curl_enabled")
        val AUTO_DETECT_SPREADS = booleanPreferencesKey("auto_detect_spreads")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val VOLUME_KEY_NAV = booleanPreferencesKey("volume_key_nav")
        val CROP_BORDERS = booleanPreferencesKey("crop_borders")
        val READER_COLOR_FILTER = stringPreferencesKey("reader_color_filter")
        val READER_BRIGHTNESS_DIM = floatPreferencesKey("reader_brightness_dim")
        val SMART_PANEL_ML_ENABLED = booleanPreferencesKey("smart_panel_ml_enabled")
        val CRISP_INK_SHADER_ENABLED = booleanPreferencesKey("crisp_ink_shader_enabled")
        val PANEL_AI_UPSCALE_ENABLED = booleanPreferencesKey("panel_ai_upscale_enabled")
        val DEFAULT_WESTERN_MODE = stringPreferencesKey("default_western_mode")
        val DEFAULT_MANGA_MODE = stringPreferencesKey("default_manga_mode")
        val RELEASE_ALERTS_ENABLED = booleanPreferencesKey("release_alerts_enabled")
        val ALERTED_RELEASE_IDS = stringSetPreferencesKey("alerted_release_ids")
        val NOTIFIED_RELEASE_IDS = stringSetPreferencesKey("notified_release_ids")
        val HAS_COMPLETED_ONBOARDING = booleanPreferencesKey("has_completed_onboarding")
        val DISMISSED_UPDATE_TAG = stringPreferencesKey("dismissed_update_tag")
        val LIBRARY_SORT_ORDER = stringPreferencesKey("library_sort_order")
        val CUSTOM_SHELVES = stringSetPreferencesKey("custom_shelves")
        val WORK_SHELVES_ENCODED = stringPreferencesKey("work_shelves_encoded")
        val READER_TAP_ZONE_MODE = stringPreferencesKey("reader_tap_zone_mode")
        val AUTO_LANDSCAPE_SPREAD = booleanPreferencesKey("auto_landscape_spread")
        val WEBTOON_AUTO_SCROLL_SPEED = floatPreferencesKey("webtoon_auto_scroll_speed")
        val PAGE_BOOKMARKS_ENCODED = stringPreferencesKey("page_bookmarks_encoded")
        val STICKY_NOTE_VISIBILITY_MODE = stringPreferencesKey("sticky_note_visibility_mode")
        val PARTY_ALERTS_ENABLED = booleanPreferencesKey("party_alerts_enabled")
        val NOTIFIED_PARTY_NOTE_IDS = stringSetPreferencesKey("notified_party_note_ids")
        val NOTIFIED_PARTY_PROGRESS_KEYS = stringSetPreferencesKey("notified_party_progress_keys")
        val NOTIFIED_PARTY_EVENT_IDS = stringSetPreferencesKey("notified_party_event_ids")
        val LIBRARY_AUTO_UPDATE_ENABLED = booleanPreferencesKey("library_auto_update_enabled")
        val LIBRARY_UPDATE_ALERTS_ENABLED = booleanPreferencesKey("library_update_alerts_enabled")
        val INCOGNITO_MODE = booleanPreferencesKey("incognito_mode")
        val SPREAD_SOLO_COVER_PAGE = booleanPreferencesKey("spread_solo_cover_page")
        val READER_HARDWARE_BRIGHTNESS = floatPreferencesKey("reader_hardware_brightness")
        val WORK_READING_STATUSES_ENCODED = stringPreferencesKey("work_reading_statuses_encoded")
        val LOCKED_SHELVES = stringSetPreferencesKey("locked_shelves")
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val APP_LOCK_TIMEOUT = stringPreferencesKey("app_lock_timeout")
        val APP_LOCK_PIN_HASH = stringPreferencesKey("app_lock_pin_hash")
        val AUTO_DELETE_READ_POLICY = stringPreferencesKey("auto_delete_read_policy")
        val EINK_MODE_ENABLED = booleanPreferencesKey("eink_mode_enabled")
        val HARDWARE_KEY_NAV_ENABLED = booleanPreferencesKey("hardware_key_nav_enabled")
        val HARDWARE_KEY_INVERT_DIRECTION = booleanPreferencesKey("hardware_key_invert_direction")
        val GITHUB_SYNC_REPO = stringPreferencesKey("github_sync_repo")
        val GITHUB_SYNC_TOKEN = stringPreferencesKey("github_sync_token")
        val GITHUB_SYNC_SUBFOLDER = stringPreferencesKey("github_sync_subfolder")
        val GITHUB_SYNC_AUTO_ENABLED = booleanPreferencesKey("github_sync_auto_enabled")
        val GITHUB_SYNC_LAST_AT_MS = longPreferencesKey("github_sync_last_at_ms")
    }

    val preferences: Flow<UserPreferences> = dataStore.data.map { prefs ->
        UserPreferences(
            visualStyle = prefs[Keys.VISUAL_STYLE]
                ?.let { runCatching { AppVisualStyle.valueOf(it) }.getOrNull() }
                ?: AppVisualStyle.COMIC_HERO,
            themeColorMode = prefs[Keys.THEME_COLOR_MODE]
                ?.let { runCatching { ThemeColorMode.valueOf(it) }.getOrNull() }
                ?: ThemeColorMode.LIGHT,
            lightThemePalette = parseLightPalette(prefs[Keys.LIGHT_THEME_PALETTE]),
            darkThemePalette = parseDarkPalette(prefs[Keys.DARK_THEME_PALETTE]),
            useDynamicColor = prefs[Keys.USE_DYNAMIC_COLOR] ?: false,
            pageCurlEnabled = prefs[Keys.PAGE_CURL_ENABLED] ?: true,
            autoDetectSpreads = prefs[Keys.AUTO_DETECT_SPREADS] ?: true,
            keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: true,
            volumeKeyNavigation = prefs[Keys.VOLUME_KEY_NAV] ?: false,
            cropBorders = prefs[Keys.CROP_BORDERS] ?: false,
            readerColorFilter = prefs[Keys.READER_COLOR_FILTER]
                ?.let { runCatching { ReaderColorFilter.valueOf(it) }.getOrNull() }
                ?: ReaderColorFilter.NONE,
            readerBrightnessDim = (prefs[Keys.READER_BRIGHTNESS_DIM] ?: 0f).coerceIn(0f, 0.75f),
            smartPanelMlEnabled = prefs[Keys.SMART_PANEL_ML_ENABLED] ?: true,
            crispInkShaderEnabled = prefs[Keys.CRISP_INK_SHADER_ENABLED] ?: false,
            panelAiUpscaleEnabled = prefs[Keys.PANEL_AI_UPSCALE_ENABLED] ?: false,
            defaultWesternReadingMode = prefs[Keys.DEFAULT_WESTERN_MODE]
                ?.let { runCatching { ReadingMode.valueOf(it) }.getOrNull() }
                ?: ReadingMode.SINGLE_PAGE_LTR,
            defaultMangaReadingMode = prefs[Keys.DEFAULT_MANGA_MODE]
                ?.let { runCatching { ReadingMode.valueOf(it) }.getOrNull() }
                ?: ReadingMode.SINGLE_PAGE_RTL,
            releaseAlertsEnabled = prefs[Keys.RELEASE_ALERTS_ENABLED] ?: false,
            alertedReleaseIds = prefs[Keys.ALERTED_RELEASE_IDS] ?: emptySet(),
            notifiedReleaseIds = prefs[Keys.NOTIFIED_RELEASE_IDS] ?: emptySet(),
            hasCompletedOnboarding = prefs[Keys.HAS_COMPLETED_ONBOARDING] ?: false,
            dismissedUpdateTag = prefs[Keys.DISMISSED_UPDATE_TAG],
            librarySortOrder = prefs[Keys.LIBRARY_SORT_ORDER]
                ?.let { runCatching { LibrarySortOrder.valueOf(it) }.getOrNull() }
                ?: LibrarySortOrder.TITLE_ASC,
            customShelves = (prefs[Keys.CUSTOM_SHELVES] ?: emptySet()).sorted(),
            workShelves = decodeWorkShelves(prefs[Keys.WORK_SHELVES_ENCODED]),
            readerTapZoneMode = prefs[Keys.READER_TAP_ZONE_MODE]
                ?.let { runCatching { ReaderTapZoneMode.valueOf(it) }.getOrNull() }
                ?: ReaderTapZoneMode.STANDARD,
            autoLandscapeSpread = prefs[Keys.AUTO_LANDSCAPE_SPREAD] ?: true,
            webtoonAutoScrollSpeed = (prefs[Keys.WEBTOON_AUTO_SCROLL_SPEED] ?: 1.0f).coerceIn(0.4f, 2.5f),
            pageBookmarks = decodePageBookmarks(prefs[Keys.PAGE_BOOKMARKS_ENCODED]),
            stickyNoteVisibilityMode = prefs[Keys.STICKY_NOTE_VISIBILITY_MODE]
                ?.let { runCatching { StickyNoteVisibilityMode.valueOf(it) }.getOrNull() }
                ?: StickyNoteVisibilityMode.FULL_STICKIES,
            partyAlertsEnabled = prefs[Keys.PARTY_ALERTS_ENABLED] ?: true,
            notifiedPartyNoteIds = prefs[Keys.NOTIFIED_PARTY_NOTE_IDS] ?: emptySet(),
            notifiedPartyProgressKeys = prefs[Keys.NOTIFIED_PARTY_PROGRESS_KEYS] ?: emptySet(),
            notifiedPartyEventIds = prefs[Keys.NOTIFIED_PARTY_EVENT_IDS] ?: emptySet(),
            libraryAutoUpdateEnabled = prefs[Keys.LIBRARY_AUTO_UPDATE_ENABLED] ?: false,
            libraryUpdateAlertsEnabled = prefs[Keys.LIBRARY_UPDATE_ALERTS_ENABLED] ?: true,
            incognitoMode = prefs[Keys.INCOGNITO_MODE] ?: false,
            spreadSoloCoverPage = prefs[Keys.SPREAD_SOLO_COVER_PAGE] ?: true,
            readerHardwareBrightness = prefs[Keys.READER_HARDWARE_BRIGHTNESS] ?: -1f,
            workReadingStatuses = decodeReadingStatuses(prefs[Keys.WORK_READING_STATUSES_ENCODED]),
            lockedShelves = prefs[Keys.LOCKED_SHELVES] ?: emptySet(),
            appLockEnabled = prefs[Keys.APP_LOCK_ENABLED] ?: false,
            appLockTimeout = prefs[Keys.APP_LOCK_TIMEOUT]
                ?.let { runCatching { AppLockTimeout.valueOf(it) }.getOrNull() }
                ?: AppLockTimeout.ONE_MINUTE,
            appLockPinHash = prefs[Keys.APP_LOCK_PIN_HASH]?.takeIf { it.isNotBlank() },
            autoDeleteReadPolicy = prefs[Keys.AUTO_DELETE_READ_POLICY]
                ?.let { runCatching { AutoDeleteReadPolicy.valueOf(it) }.getOrNull() }
                ?: AutoDeleteReadPolicy.OFF,
            eInkModeEnabled = prefs[Keys.EINK_MODE_ENABLED] ?: false,
            hardwareKeyNavEnabled = prefs[Keys.HARDWARE_KEY_NAV_ENABLED] ?: true,
            hardwareKeyInvertDirection = prefs[Keys.HARDWARE_KEY_INVERT_DIRECTION] ?: false,
            githubSyncRepo = prefs[Keys.GITHUB_SYNC_REPO].orEmpty(),
            githubSyncToken = prefs[Keys.GITHUB_SYNC_TOKEN].orEmpty(),
            githubSyncSubfolder = prefs[Keys.GITHUB_SYNC_SUBFOLDER]?.ifBlank { "komnibus-sync" } ?: "komnibus-sync",
            githubSyncAutoEnabled = prefs[Keys.GITHUB_SYNC_AUTO_ENABLED] ?: false,
            githubSyncLastAtEpochMs = prefs[Keys.GITHUB_SYNC_LAST_AT_MS] ?: 0L,
        )
    }

    private fun parseLightPalette(raw: String?): LightThemePalette {
        if (raw == null) return LightThemePalette.FOUR_COLOR_CLASSIC
        runCatching { LightThemePalette.valueOf(raw) }.getOrNull()?.let { return it }
        return when (raw) {
            "METROPOLIS_DAYLIGHT", "XMEN_97" -> LightThemePalette.UP_UP_AND_AWAY
            "FANTASTIC_FOUR" -> LightThemePalette.FLAME_ON_SQUAD
            else -> LightThemePalette.FOUR_COLOR_CLASSIC
        }
    }

    private fun parseDarkPalette(raw: String?): DarkThemePalette {
        if (raw == null) return DarkThemePalette.CAPED_NOIR
        runCatching { DarkThemePalette.valueOf(raw) }.getOrNull()?.let { return it }
        return when (raw) {
            "HELLS_KITCHEN" -> DarkThemePalette.HELLS_ALLEY
            "SPIDER_SYMBIOTE" -> DarkThemePalette.SYMBIOTE_MIDNIGHT
            "EMERALD_LANTERN", "GAMMA_SMASH" -> DarkThemePalette.DONT_MAKE_ME_ANGRY
            "WAKANDA_VIBRANIUM" -> DarkThemePalette.ROYAL_CLAW
            "STARK_ARC_REACTOR" -> DarkThemePalette.BILLIONAIRE_TIN_CAN
            "MOONLIT_KNIGHT" -> DarkThemePalette.SILVER_SPECTER
            else -> DarkThemePalette.CAPED_NOIR
        }
    }

    suspend fun setVisualStyle(style: AppVisualStyle) {
        dataStore.edit { it[Keys.VISUAL_STYLE] = style.name }
    }

    suspend fun setThemeColorMode(mode: ThemeColorMode) {
        dataStore.edit { it[Keys.THEME_COLOR_MODE] = mode.name }
    }

    suspend fun setLightThemePalette(palette: LightThemePalette) {
        dataStore.edit { it[Keys.LIGHT_THEME_PALETTE] = palette.name }
    }

    suspend fun setDarkThemePalette(palette: DarkThemePalette) {
        dataStore.edit { it[Keys.DARK_THEME_PALETTE] = palette.name }
    }

    suspend fun setUseDynamicColor(enabled: Boolean) {
        dataStore.edit { it[Keys.USE_DYNAMIC_COLOR] = enabled }
    }

    suspend fun setPageCurlEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.PAGE_CURL_ENABLED] = enabled }
    }

    suspend fun setAutoDetectSpreads(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_DETECT_SPREADS] = enabled }
    }

    suspend fun setKeepScreenOn(enabled: Boolean) {
        dataStore.edit { it[Keys.KEEP_SCREEN_ON] = enabled }
    }

    suspend fun setVolumeKeyNavigation(enabled: Boolean) {
        dataStore.edit { it[Keys.VOLUME_KEY_NAV] = enabled }
    }

    suspend fun setCropBorders(enabled: Boolean) {
        dataStore.edit { it[Keys.CROP_BORDERS] = enabled }
    }

    suspend fun setReaderColorFilter(filter: ReaderColorFilter) {
        dataStore.edit { it[Keys.READER_COLOR_FILTER] = filter.name }
    }

    suspend fun setReaderBrightnessDim(dim: Float) {
        dataStore.edit { it[Keys.READER_BRIGHTNESS_DIM] = dim.coerceIn(0f, 0.75f) }
    }

    suspend fun setSmartPanelMlEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.SMART_PANEL_ML_ENABLED] = enabled }
    }

    suspend fun setCrispInkShaderEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.CRISP_INK_SHADER_ENABLED] = enabled }
    }

    suspend fun setPanelAiUpscaleEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.PANEL_AI_UPSCALE_ENABLED] = enabled }
    }

    suspend fun setReleaseAlertsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.RELEASE_ALERTS_ENABLED] = enabled }
    }

    suspend fun toggleAlertedRelease(releaseId: String): Boolean {
        var added = false
        dataStore.edit { prefs ->
            val current = prefs[Keys.ALERTED_RELEASE_IDS] ?: emptySet()
            if (releaseId in current) {
                prefs[Keys.ALERTED_RELEASE_IDS] = current - releaseId
                added = false
            } else {
                prefs[Keys.ALERTED_RELEASE_IDS] = current + releaseId
                added = true
            }
        }
        return added
    }

    suspend fun markReleasesNotified(ids: Set<String>) {
        if (ids.isEmpty()) return
        dataStore.edit { prefs ->
            val current = prefs[Keys.NOTIFIED_RELEASE_IDS] ?: emptySet()
            prefs[Keys.NOTIFIED_RELEASE_IDS] = (current + ids).toList().takeLast(500).toSet()
        }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        dataStore.edit { it[Keys.HAS_COMPLETED_ONBOARDING] = completed }
    }

    suspend fun setDismissedUpdateTag(tag: String?) {
        dataStore.edit { prefs ->
            if (tag.isNullOrBlank()) prefs.remove(Keys.DISMISSED_UPDATE_TAG)
            else prefs[Keys.DISMISSED_UPDATE_TAG] = tag
        }
    }

    suspend fun setLibrarySortOrder(order: LibrarySortOrder) {
        dataStore.edit { it[Keys.LIBRARY_SORT_ORDER] = order.name }
    }

    suspend fun createShelf(rawName: String) {
        val name = rawName.trim().replace("\t", " ").replace("\n", " ")
        if (name.isEmpty()) return
        dataStore.edit { prefs ->
            val current = prefs[Keys.CUSTOM_SHELVES] ?: emptySet()
            prefs[Keys.CUSTOM_SHELVES] = current + name
        }
    }

    suspend fun deleteShelf(name: String) {
        dataStore.edit { prefs ->
            val current = prefs[Keys.CUSTOM_SHELVES] ?: emptySet()
            prefs[Keys.CUSTOM_SHELVES] = current - name
            val locked = prefs[Keys.LOCKED_SHELVES] ?: emptySet()
            prefs[Keys.LOCKED_SHELVES] = locked - name
            val map = decodeWorkShelves(prefs[Keys.WORK_SHELVES_ENCODED]).toMutableMap()
            val updated = map.mapValues { (_, shelves) -> shelves - name }
                .filterValues { it.isNotEmpty() }
            prefs[Keys.WORK_SHELVES_ENCODED] = encodeWorkShelves(updated)
        }
    }

    suspend fun assignWorksToShelf(workIds: Set<String>, shelfName: String, assign: Boolean) {
        if (workIds.isEmpty() || shelfName.isBlank()) return
        dataStore.edit { prefs ->
            val map = decodeWorkShelves(prefs[Keys.WORK_SHELVES_ENCODED]).toMutableMap()
            workIds.forEach { wid ->
                val cur = map[wid] ?: emptySet()
                val next = if (assign) cur + shelfName else cur - shelfName
                if (next.isEmpty()) map.remove(wid) else map[wid] = next
            }
            prefs[Keys.WORK_SHELVES_ENCODED] = encodeWorkShelves(map)
        }
    }

    private fun encodeWorkShelves(map: Map<String, Set<String>>): String =
        map.entries.joinToString("\n") { (workId, shelves) ->
            (listOf(workId) + shelves.sorted()).joinToString("\t")
        }

    private fun decodeWorkShelves(raw: String?): Map<String, Set<String>> {
        if (raw.isNullOrBlank()) return emptyMap()
        val out = linkedMapOf<String, Set<String>>()
        raw.lineSequence().forEach { line ->
            val parts = line.split("\t").filter { it.isNotBlank() }
            if (parts.size >= 2) {
                out[parts[0]] = parts.drop(1).toSet()
            }
        }
        return out
    }

    suspend fun setReaderTapZoneMode(mode: ReaderTapZoneMode) {
        dataStore.edit { it[Keys.READER_TAP_ZONE_MODE] = mode.name }
    }

    suspend fun setAutoLandscapeSpread(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_LANDSCAPE_SPREAD] = enabled }
    }

    suspend fun setWebtoonAutoScrollSpeed(speed: Float) {
        dataStore.edit { it[Keys.WEBTOON_AUTO_SCROLL_SPEED] = speed.coerceIn(0.4f, 2.5f) }
    }

    suspend fun setStickyNoteVisibilityMode(mode: StickyNoteVisibilityMode) {
        dataStore.edit { it[Keys.STICKY_NOTE_VISIBILITY_MODE] = mode.name }
    }

    suspend fun setPartyAlertsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.PARTY_ALERTS_ENABLED] = enabled }
    }

    suspend fun markPartyNotesNotified(ids: Set<String>) {
        if (ids.isEmpty()) return
        dataStore.edit { prefs ->
            val merged = (prefs[Keys.NOTIFIED_PARTY_NOTE_IDS] ?: emptySet()) + ids
            prefs[Keys.NOTIFIED_PARTY_NOTE_IDS] = if (merged.size > 500) merged.toList().takeLast(500).toSet() else merged
        }
    }

    suspend fun markPartyProgressNotified(keys: Set<String>) {
        if (keys.isEmpty()) return
        dataStore.edit { prefs ->
            val merged = (prefs[Keys.NOTIFIED_PARTY_PROGRESS_KEYS] ?: emptySet()) + keys
            prefs[Keys.NOTIFIED_PARTY_PROGRESS_KEYS] = if (merged.size > 500) merged.toList().takeLast(500).toSet() else merged
        }
    }

    suspend fun markPartyEventsNotified(ids: Set<String>) {
        if (ids.isEmpty()) return
        dataStore.edit { prefs ->
            val merged = (prefs[Keys.NOTIFIED_PARTY_EVENT_IDS] ?: emptySet()) + ids
            prefs[Keys.NOTIFIED_PARTY_EVENT_IDS] = if (merged.size > 500) merged.toList().takeLast(500).toSet() else merged
        }
    }

    suspend fun setLibraryAutoUpdateEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.LIBRARY_AUTO_UPDATE_ENABLED] = enabled }
    }

    suspend fun setLibraryUpdateAlertsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.LIBRARY_UPDATE_ALERTS_ENABLED] = enabled }
    }

    suspend fun setIncognitoMode(enabled: Boolean) {
        dataStore.edit { it[Keys.INCOGNITO_MODE] = enabled }
    }

    suspend fun setSpreadSoloCoverPage(solo: Boolean) {
        dataStore.edit { it[Keys.SPREAD_SOLO_COVER_PAGE] = solo }
    }

    suspend fun setReaderHardwareBrightness(brightness: Float) {
        dataStore.edit {
            it[Keys.READER_HARDWARE_BRIGHTNESS] = if (brightness < 0f) -1f else brightness.coerceIn(0.05f, 1.0f)
        }
    }

    suspend fun setWorkReadingStatus(workId: String, status: ReadingStatus) {
        setWorksReadingStatus(setOf(workId), status)
    }

    suspend fun setWorksReadingStatus(workIds: Set<String>, status: ReadingStatus) {
        if (workIds.isEmpty()) return
        dataStore.edit { prefs ->
            val map = decodeReadingStatuses(prefs[Keys.WORK_READING_STATUSES_ENCODED]).toMutableMap()
            workIds.forEach { wid ->
                if (status == ReadingStatus.NONE) map.remove(wid) else map[wid] = status
            }
            prefs[Keys.WORK_READING_STATUSES_ENCODED] = encodeReadingStatuses(map)
        }
    }

    suspend fun replaceWorkReadingStatuses(statuses: Map<String, ReadingStatus>) {
        dataStore.edit { prefs ->
            val filtered = statuses.filterValues { it != ReadingStatus.NONE }
            prefs[Keys.WORK_READING_STATUSES_ENCODED] = encodeReadingStatuses(filtered)
        }
    }

    suspend fun replaceCustomAndWorkShelves(
        customShelves: List<String>,
        workShelves: Map<String, Set<String>>,
    ) {
        dataStore.edit { prefs ->
            prefs[Keys.CUSTOM_SHELVES] = customShelves.filter { it.isNotBlank() }.toSet()
            prefs[Keys.WORK_SHELVES_ENCODED] = encodeWorkShelves(
                workShelves.filterValues { it.isNotEmpty() },
            )
        }
    }

    suspend fun replacePageBookmarks(bookmarks: Map<String, Set<Int>>) {
        dataStore.edit { prefs ->
            prefs[Keys.PAGE_BOOKMARKS_ENCODED] = encodePageBookmarks(
                bookmarks.filterValues { it.isNotEmpty() },
            )
        }
    }

    private fun encodeReadingStatuses(map: Map<String, ReadingStatus>): String =
        map.entries.joinToString("\n") { (workId, status) -> "${workId}\t${status.name}" }

    private fun decodeReadingStatuses(raw: String?): Map<String, ReadingStatus> {
        if (raw.isNullOrBlank()) return emptyMap()
        val out = linkedMapOf<String, ReadingStatus>()
        raw.lineSequence().forEach { line ->
            val parts = line.split("\t")
            if (parts.size == 2 && parts[0].isNotBlank()) {
                runCatching { ReadingStatus.valueOf(parts[1]) }.getOrNull()?.let { st ->
                    if (st != ReadingStatus.NONE) out[parts[0]] = st
                }
            }
        }
        return out
    }

    suspend fun setShelfLocked(shelfName: String, locked: Boolean) {
        if (shelfName.isBlank()) return
        dataStore.edit { prefs ->
            val cur = prefs[Keys.LOCKED_SHELVES] ?: emptySet()
            prefs[Keys.LOCKED_SHELVES] = if (locked) cur + shelfName else cur - shelfName
        }
    }

    suspend fun setAppLockEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.APP_LOCK_ENABLED] = enabled }
    }

    suspend fun setAppLockTimeout(timeout: AppLockTimeout) {
        dataStore.edit { it[Keys.APP_LOCK_TIMEOUT] = timeout.name }
    }

    suspend fun setAppLockPinHash(pinHash: String?) {
        dataStore.edit { prefs ->
            if (pinHash.isNullOrBlank()) prefs.remove(Keys.APP_LOCK_PIN_HASH)
            else prefs[Keys.APP_LOCK_PIN_HASH] = pinHash
        }
    }

    suspend fun setAutoDeleteReadPolicy(policy: AutoDeleteReadPolicy) {
        dataStore.edit { it[Keys.AUTO_DELETE_READ_POLICY] = policy.name }
    }

    suspend fun setEInkModeEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.EINK_MODE_ENABLED] = enabled }
    }

    suspend fun setHardwareKeyNavEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.HARDWARE_KEY_NAV_ENABLED] = enabled }
    }

    suspend fun setHardwareKeyInvertDirection(invert: Boolean) {
        dataStore.edit { it[Keys.HARDWARE_KEY_INVERT_DIRECTION] = invert }
    }

    suspend fun saveGitHubSyncConfig(
        repo: String,
        token: String,
        subfolder: String,
        autoEnabled: Boolean,
    ) {
        dataStore.edit { prefs ->
            prefs[Keys.GITHUB_SYNC_REPO] = repo.trim()
            prefs[Keys.GITHUB_SYNC_TOKEN] = token.trim()
            prefs[Keys.GITHUB_SYNC_SUBFOLDER] = subfolder.trim().trim('/').ifBlank { "komnibus-sync" }
            prefs[Keys.GITHUB_SYNC_AUTO_ENABLED] = autoEnabled
        }
    }

    suspend fun markGitHubSynced(epochMs: Long) {
        dataStore.edit { it[Keys.GITHUB_SYNC_LAST_AT_MS] = epochMs }
    }

    suspend fun togglePageBookmark(entryId: String, pageIndex: Int): Boolean {
        var added = false
        dataStore.edit { prefs ->
            val map = decodePageBookmarks(prefs[Keys.PAGE_BOOKMARKS_ENCODED]).toMutableMap()
            val cur = map[entryId] ?: emptySet()
            if (pageIndex in cur) {
                val next = cur - pageIndex
                if (next.isEmpty()) map.remove(entryId) else map[entryId] = next
                added = false
            } else {
                map[entryId] = cur + pageIndex
                added = true
            }
            prefs[Keys.PAGE_BOOKMARKS_ENCODED] = encodePageBookmarks(map)
        }
        return added
    }

    private fun encodePageBookmarks(map: Map<String, Set<Int>>): String =
        map.entries.joinToString("\n") { (entryId, pages) ->
            (listOf(entryId) + pages.sorted().map { it.toString() }).joinToString("\t")
        }

    private fun decodePageBookmarks(raw: String?): Map<String, Set<Int>> {
        if (raw.isNullOrBlank()) return emptyMap()
        val out = linkedMapOf<String, Set<Int>>()
        raw.lineSequence().forEach { line ->
            val parts = line.split("\t").filter { it.isNotBlank() }
            if (parts.size >= 2) {
                val pages = parts.drop(1).mapNotNull { it.toIntOrNull() }.toSet()
                if (pages.isNotEmpty()) out[parts[0]] = pages
            }
        }
        return out
    }
}

@Module
@InstallIn(SingletonComponent::class)
object DataStoreModule {
    @Provides
    @Singleton
    fun providePreferencesDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        context.komnibusPreferences
}
