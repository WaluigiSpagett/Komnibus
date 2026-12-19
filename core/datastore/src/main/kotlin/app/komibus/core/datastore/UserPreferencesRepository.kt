package app.komibus.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.komibus.core.model.ReadingMode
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
    val useDynamicColor: Boolean = false,
    val pageCurlEnabled: Boolean = true,
    val autoDetectSpreads: Boolean = true,
    val smartPanelMlEnabled: Boolean = false,
    val defaultWesternReadingMode: ReadingMode = ReadingMode.SINGLE_PAGE_LTR,
    val defaultMangaReadingMode: ReadingMode = ReadingMode.SINGLE_PAGE_RTL,
)

@Singleton
class UserPreferencesRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    private object Keys {
        val USE_DYNAMIC_COLOR = booleanPreferencesKey("use_dynamic_color")
        val PAGE_CURL_ENABLED = booleanPreferencesKey("page_curl_enabled")
        val AUTO_DETECT_SPREADS = booleanPreferencesKey("auto_detect_spreads")
        val SMART_PANEL_ML_ENABLED = booleanPreferencesKey("smart_panel_ml_enabled")
        val DEFAULT_WESTERN_MODE = stringPreferencesKey("default_western_mode")
        val DEFAULT_MANGA_MODE = stringPreferencesKey("default_manga_mode")
    }

    val preferences: Flow<UserPreferences> = dataStore.data.map { prefs ->
        UserPreferences(
            useDynamicColor = prefs[Keys.USE_DYNAMIC_COLOR] ?: false,
            pageCurlEnabled = prefs[Keys.PAGE_CURL_ENABLED] ?: true,
            autoDetectSpreads = prefs[Keys.AUTO_DETECT_SPREADS] ?: true,
            smartPanelMlEnabled = prefs[Keys.SMART_PANEL_ML_ENABLED] ?: false,
            defaultWesternReadingMode = prefs[Keys.DEFAULT_WESTERN_MODE]
                ?.let { runCatching { ReadingMode.valueOf(it) }.getOrNull() }
                ?: ReadingMode.SINGLE_PAGE_LTR,
            defaultMangaReadingMode = prefs[Keys.DEFAULT_MANGA_MODE]
                ?.let { runCatching { ReadingMode.valueOf(it) }.getOrNull() }
                ?: ReadingMode.SINGLE_PAGE_RTL,
        )
    }

    suspend fun setUseDynamicColor(enabled: Boolean) {
        dataStore.edit { it[Keys.USE_DYNAMIC_COLOR] = enabled }
    }

    suspend fun setPageCurlEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.PAGE_CURL_ENABLED] = enabled }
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
