package app.komnibus.core.network

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkConnectivityPolicyTest {

    @Test
    fun wifiWithNotSuspended_staysOnlineEvenBeforeValidatedFlagReturns() {
        assertTrue(
            NetworkConnectivityPolicy.isNetworkCapable(
                hasActiveNetwork = true,
                hasInternet = true,
                hasActiveTransport = true,
                hasValidated = false,
                hasNotSuspended = true,
            ),
        )
    }

    @Test
    fun validatedNetwork_isOnline() {
        assertTrue(
            NetworkConnectivityPolicy.isNetworkCapable(
                hasActiveNetwork = true,
                hasInternet = true,
                hasActiveTransport = true,
                hasValidated = true,
                hasNotSuspended = false,
            ),
        )
    }

    @Test
    fun noNetworkOrNoInternetOrNoTransport_isOffline() {
        assertFalse(NetworkConnectivityPolicy.isNetworkCapable(false, true, true, true, true))
        assertFalse(NetworkConnectivityPolicy.isNetworkCapable(true, false, true, true, true))
        assertFalse(NetworkConnectivityPolicy.isNetworkCapable(true, true, false, true, true))
        assertFalse(NetworkConnectivityPolicy.isNetworkCapable(true, true, true, false, false))
    }
}
