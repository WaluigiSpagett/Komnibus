package app.komibus

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.komibus.core.datastore.UserPreferences
import app.komibus.core.datastore.UserPreferencesRepository
import app.komibus.core.model.ThemeColorMode
import app.komibus.core.ui.theme.KomibusTheme
import app.komibus.ui.KomibusRoot
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var preferencesRepository: UserPreferencesRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val prefs by preferencesRepository.preferences.collectAsStateWithLifecycle(
                initialValue = UserPreferences(),
            )
            val isDark = when (prefs.themeColorMode) {
                ThemeColorMode.DARK -> true
                ThemeColorMode.LIGHT -> false
                ThemeColorMode.SYSTEM -> isSystemInDarkTheme()
            }
            LaunchedEffect(isDark) {
                val barStyle = if (isDark) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
            }
            KomibusTheme(
                visualStyle = prefs.visualStyle,
                themeColorMode = prefs.themeColorMode,
                dynamicColor = prefs.useDynamicColor,
            ) {
                KomibusRoot()
            }
        }
    }
}
