package app.komibus.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.komibus.core.model.AppVisualStyle
import app.komibus.core.model.DarkThemePalette
import app.komibus.core.model.LightThemePalette
import app.komibus.core.model.ReaderColorFilter
import app.komibus.core.model.ReadingMode
import app.komibus.core.model.ThemeColorMode
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.komibusPreferences: DataStore<Preferences> by preferencesDataStore(name = "komibus_prefs")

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
    val defaultWesternReadingMode: ReadingMode = ReadingMode.SINGLE_PAGE_LTR,
    val defaultMangaReadingMode: ReadingMode = ReadingMode.SINGLE_PAGE_RTL,
    val releaseAlertsEnabled: Boolean = false,
    val alertedReleaseIds: Set<String> = emptySet(),
    val notifiedReleaseIds: Set<String> = emptySet(),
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
        val DEFAULT_WESTERN_MODE = stringPreferencesKey("default_western_mode")
        val DEFAULT_MANGA_MODE = stringPreferencesKey("default_manga_mode")
        val RELEASE_ALERTS_ENABLED = booleanPreferencesKey("release_alerts_enabled")
        val ALERTED_RELEASE_IDS = stringSetPreferencesKey("alerted_release_ids")
        val NOTIFIED_RELEASE_IDS = stringSetPreferencesKey("notified_release_ids")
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
            defaultWesternReadingMode = prefs[Keys.DEFAULT_WESTERN_MODE]
                ?.let { runCatching { ReadingMode.valueOf(it) }.getOrNull() }
                ?: ReadingMode.SINGLE_PAGE_LTR,
            defaultMangaReadingMode = prefs[Keys.DEFAULT_MANGA_MODE]
                ?.let { runCatching { ReadingMode.valueOf(it) }.getOrNull() }
                ?: ReadingMode.SINGLE_PAGE_RTL,
            releaseAlertsEnabled = prefs[Keys.RELEASE_ALERTS_ENABLED] ?: false,
            alertedReleaseIds = prefs[Keys.ALERTED_RELEASE_IDS] ?: emptySet(),
            notifiedReleaseIds = prefs[Keys.NOTIFIED_RELEASE_IDS] ?: emptySet(),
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
}

@Module
@InstallIn(SingletonComponent::class)
object DataStoreModule {
    @Provides
    @Singleton
    fun providePreferencesDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        context.komibusPreferences
}
