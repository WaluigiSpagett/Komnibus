package app.komnibus

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import app.komnibus.core.datastore.UserPreferences
import app.komnibus.core.datastore.UserPreferencesRepository
import app.komnibus.core.model.ThemeColorMode
import app.komnibus.core.network.NetworkConnectivityObserver
import app.komnibus.core.ui.theme.KomnibusTheme
import app.komnibus.engine.sync.KomnibusSyncManager
import app.komnibus.ui.KomnibusRoot
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var preferencesRepository: UserPreferencesRepository

    @Inject
    lateinit var syncManager: KomnibusSyncManager

    @Inject
    lateinit var connectivityObserver: NetworkConnectivityObserver

    private val pendingPartyInviteUri = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            handleDeepLinkIntent(intent)
        }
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
            val inviteUri by pendingPartyInviteUri.collectAsStateWithLifecycle()
            KomnibusTheme(
                visualStyle = prefs.visualStyle,
                themeColorMode = prefs.themeColorMode,
                lightThemePalette = prefs.lightThemePalette,
                darkThemePalette = prefs.darkThemePalette,
                dynamicColor = prefs.useDynamicColor,
            ) {
                KomnibusRoot(
                    pendingPartyInviteUri = inviteUri,
                    onConsumePartyInvite = { pendingPartyInviteUri.value = null },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::connectivityObserver.isInitialized) {
            connectivityObserver.refreshNow()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLinkIntent(intent)
    }

    private fun handleDeepLinkIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme == "app.komnibus" && data.host == "notes" && data.path == "/join") {
            pendingPartyInviteUri.value = data.toString()
            intent.data = null
            return
        }
        if (data.scheme == "app.komnibus" && data.path == "/oauth2redirect") {
            intent.data = null
            lifecycleScope.launch {
                syncManager.completeGoogleDriveAuth(data)
                    .onSuccess { cfg ->
                        val account = cfg.accountEmail.ifBlank { "Google Drive" }
                        Toast.makeText(
                            this@MainActivity,
                            "Connected $account — Daily backups enabled!",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                    .onFailure { err ->
                        Toast.makeText(
                            this@MainActivity,
                            "Google Drive sign-in failed: ${err.message}",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
            }
        }
    }
}
