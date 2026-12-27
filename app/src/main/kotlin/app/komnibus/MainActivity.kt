package app.komnibus

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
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
import app.komnibus.engine.notes.NotesSyncCoordinator
import app.komnibus.engine.sync.KomnibusSyncManager
import app.komnibus.security.AppLockSessionState
import app.komnibus.security.launchPlatformBiometricPrompt
import app.komnibus.ui.KomnibusRoot
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var preferencesRepository: UserPreferencesRepository

    @Inject
    lateinit var syncManager: KomnibusSyncManager

    @Inject
    lateinit var notesSyncCoordinator: NotesSyncCoordinator

    @Inject
    lateinit var connectivityObserver: NetworkConnectivityObserver

    @Inject
    lateinit var appLockSessionState: AppLockSessionState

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
            val isAppUnlocked by appLockSessionState.isAppUnlocked.collectAsStateWithLifecycle()
            val hiddenShelvesUnlocked by appLockSessionState.hiddenShelvesUnlocked.collectAsStateWithLifecycle()
            val isAppLocked = prefs.appLockEnabled && !isAppUnlocked

            LaunchedEffect(prefs.incognitoMode, isAppLocked, hiddenShelvesUnlocked) {
                if (prefs.incognitoMode || isAppLocked || hiddenShelvesUnlocked) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            KomnibusTheme(
                visualStyle = prefs.visualStyle,
                themeColorMode = prefs.themeColorMode,
                lightThemePalette = prefs.lightThemePalette,
                darkThemePalette = prefs.darkThemePalette,
                dynamicColor = prefs.useDynamicColor,
                eInkMode = prefs.eInkModeEnabled,
            ) {
                KomnibusRoot(
                    pendingPartyInviteUri = inviteUri,
                    onConsumePartyInvite = { pendingPartyInviteUri.value = null },
                    eInkModeEnabled = prefs.eInkModeEnabled,
                    isAppLocked = isAppLocked,
                    appLockPinHash = prefs.appLockPinHash,
                    hiddenShelvesUnlocked = hiddenShelvesUnlocked,
                    onRequestAppUnlockBiometric = { onError ->
                        launchPlatformBiometricPrompt(
                            activity = this@MainActivity,
                            title = "Unlock Komnibus",
                            subtitle = "Authenticate to view your comic library",
                            onSuccess = { appLockSessionState.unlockApp() },
                            onFallbackOrError = onError,
                        )
                    },
                    onUnlockAppWithPin = { appLockSessionState.unlockApp() },
                    onRequestUnlockHiddenShelves = { onFallbackPin ->
                        launchPlatformBiometricPrompt(
                            activity = this@MainActivity,
                            title = "Unlock Hidden Shelves",
                            subtitle = "Authenticate to reveal locked private shelves",
                            onSuccess = { appLockSessionState.unlockHiddenShelves() },
                            onFallbackOrError = onFallbackPin,
                        )
                    },
                    onUnlockHiddenShelvesWithPin = { appLockSessionState.unlockHiddenShelves() },
                    onRelockHiddenShelves = { appLockSessionState.relockHiddenShelves() },
                    onReaderClosed = {
                        lifecycleScope.launch {
                            syncManager.syncWithGitHubRepo(isAutomatic = true)
                        }
                        if (::notesSyncCoordinator.isInitialized) {
                            lifecycleScope.launch {
                                notesSyncCoordinator.syncOnSessionEnd()
                            }
                        }
                    },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (::preferencesRepository.isInitialized && ::appLockSessionState.isInitialized) {
            lifecycleScope.launch {
                val prefs = preferencesRepository.preferences.first()
                appLockSessionState.onAppForegrounded(prefs.appLockEnabled, prefs.appLockTimeout)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && ::appLockSessionState.isInitialized) {
            appLockSessionState.onAppBackgrounded()
        }
    }

    override fun onResume() {
        super.onResume()
        if (::connectivityObserver.isInitialized) {
            connectivityObserver.refreshNow()
        }
        lifecycleScope.launch {
            val locked = runCatching {
                val prefs = preferencesRepository.preferences.first()
                prefs.appLockEnabled && !appLockSessionState.isAppUnlocked.value
            }.getOrDefault(false)
            if (locked) return@launch
            if (::syncManager.isInitialized) {
                syncManager.syncWithGitHubRepo(isAutomatic = true)
            }
            if (::notesSyncCoordinator.isInitialized) {
                notesSyncCoordinator.syncOnAppOpen()
            }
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
