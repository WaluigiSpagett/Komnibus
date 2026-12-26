package app.komnibus.security

import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import androidx.activity.ComponentActivity
import app.komnibus.core.model.AppLockTimeout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

object AppLockPolicy {

    fun shouldRequireLock(
        enabled: Boolean,
        timeout: AppLockTimeout,
        backgroundedAtMs: Long?,
        nowMs: Long,
    ): Boolean {
        if (!enabled) return false
        if (backgroundedAtMs == null) return true
        return (nowMs - backgroundedAtMs) >= timeout.timeoutMs
    }

    fun hashPin(pin: String): String {
        val clean = pin.trim()
        val salted = "komnibus_pin_v1:$clean"
        return MessageDigest.getInstance("SHA-256")
            .digest(salted.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    fun verifyPin(pin: String, storedHash: String?): Boolean {
        if (storedHash.isNullOrBlank()) return false
        return MessageDigest.isEqual(
            hashPin(pin).toByteArray(Charsets.UTF_8),
            storedHash.toByteArray(Charsets.UTF_8),
        )
    }
}

@Singleton
class AppLockSessionState @Inject constructor() {
    private val _isAppUnlocked = MutableStateFlow(false)
    val isAppUnlocked: StateFlow<Boolean> = _isAppUnlocked.asStateFlow()

    private val _hiddenShelvesUnlocked = MutableStateFlow(false)
    val hiddenShelvesUnlocked: StateFlow<Boolean> = _hiddenShelvesUnlocked.asStateFlow()

    @Volatile
    var lastBackgroundedAtMs: Long? = null
        private set

    fun onAppBackgrounded(nowMs: Long = System.currentTimeMillis()) {
        lastBackgroundedAtMs = nowMs
    }

    fun onAppForegrounded(
        appLockEnabled: Boolean,
        timeout: AppLockTimeout,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        if (!appLockEnabled) {
            _isAppUnlocked.value = true
            return
        }
        if (AppLockPolicy.shouldRequireLock(appLockEnabled, timeout, lastBackgroundedAtMs, nowMs)) {
            _isAppUnlocked.value = false
            _hiddenShelvesUnlocked.value = false
        }
    }

    fun unlockApp() {
        _isAppUnlocked.value = true
    }

    fun lockNow() {
        _isAppUnlocked.value = false
        _hiddenShelvesUnlocked.value = false
    }

    fun unlockHiddenShelves() {
        _hiddenShelvesUnlocked.value = true
    }

    fun relockHiddenShelves() {
        _hiddenShelvesUnlocked.value = false
    }
}

/**
 * Uses the native Android 13+ framework [BiometricPrompt] so no FragmentActivity / androidx.biometric
 * dependency is required. Supports fingerprint, face, and device PIN/pattern/password.
 */
fun launchPlatformBiometricPrompt(
    activity: ComponentActivity,
    title: String,
    subtitle: String,
    onSuccess: () -> Unit,
    onFallbackOrError: (String) -> Unit,
) {
    runCatching {
        val prompt = BiometricPrompt.Builder(activity)
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL,
            )
            .build()

        prompt.authenticate(
            CancellationSignal(),
            activity.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                    onFallbackOrError(errString?.toString() ?: "Authentication cancelled.")
                }
            },
        )
    }.onFailure { err ->
        onFallbackOrError(err.message ?: "Biometrics unavailable on this device.")
    }
}
