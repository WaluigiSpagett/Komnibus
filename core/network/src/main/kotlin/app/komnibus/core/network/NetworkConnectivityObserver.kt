package app.komnibus.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pure-Kotlin connectivity evaluation policy so JVM tests can verify edge cases
 * (e.g., app-switch resume before VALIDATED completes, VPN handoffs, airplane mode).
 */
object NetworkConnectivityPolicy {
    const val OFFLINE_DEBOUNCE_MS = 5_000L

    fun isNetworkCapable(
        hasActiveNetwork: Boolean,
        hasInternet: Boolean,
        hasActiveTransport: Boolean,
        hasValidated: Boolean,
        hasNotSuspended: Boolean,
    ): Boolean {
        if (!hasActiveNetwork || !hasInternet || !hasActiveTransport) return false
        return hasValidated || hasNotSuspended
    }
}

/**
 * Resilient reactive internet connectivity observer backed by Android [ConnectivityManager].
 * Uses asymmetric debouncing so Komnibus never falsely locks into download-only mode when
 * swiping out of the app, switching Wi-Fi ↔ 5G, or waking from Doze:
 * - Going **online** emits immediately and cancels any pending offline countdown.
 * - Going **offline** waits [NetworkConnectivityPolicy.OFFLINE_DEBOUNCE_MS] and re-checks.
 */
@Singleton
class NetworkConnectivityObserver @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var pendingOfflineJob: Job? = null

    private val _isOnline = MutableStateFlow(checkCurrentlyOnline())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            onConnectivityChanged()
        }

        override fun onLost(network: Network) {
            onConnectivityChanged()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            onConnectivityChanged()
        }

        override fun onUnavailable() {
            scheduleOfflineTransition()
        }
    }

    init {
        runCatching {
            connectivityManager?.registerDefaultNetworkCallback(callback)
        }
    }

    /**
     * Immediately re-checks connectivity (e.g. from `Activity.onResume()`).
     * Snaps online immediately; respects the offline debounce when disconnected.
     */
    fun refreshNow() {
        onConnectivityChanged()
    }

    private fun onConnectivityChanged() {
        if (checkCurrentlyOnline()) {
            pendingOfflineJob?.cancel()
            pendingOfflineJob = null
            _isOnline.value = true
        } else {
            scheduleOfflineTransition()
        }
    }

    private fun scheduleOfflineTransition() {
        if (!_isOnline.value) return
        if (pendingOfflineJob?.isActive == true) return
        pendingOfflineJob = scope.launch {
            delay(NetworkConnectivityPolicy.OFFLINE_DEBOUNCE_MS)
            if (!checkCurrentlyOnline()) {
                _isOnline.value = false
            }
        }
    }

    private fun checkCurrentlyOnline(): Boolean {
        val cm = connectivityManager ?: return true
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        val hasTransport = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        return NetworkConnectivityPolicy.isNetworkCapable(
            hasActiveNetwork = true,
            hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
            hasActiveTransport = hasTransport,
            hasValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
            hasNotSuspended = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED),
        )
    }
}
