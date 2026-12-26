package app.komnibus.security

import app.komnibus.core.model.AppLockTimeout
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockPolicyTest {

    @Test
    fun `shouldRequireLock respects enabled flag and grace timeout`() {
        assertFalse(AppLockPolicy.shouldRequireLock(false, AppLockTimeout.IMMEDIATELY, 0L, 999999L))
        assertTrue(AppLockPolicy.shouldRequireLock(true, AppLockTimeout.ONE_MINUTE, null, 5000L))
        assertFalse(AppLockPolicy.shouldRequireLock(true, AppLockTimeout.ONE_MINUTE, 1000L, 50_000L))
        assertTrue(AppLockPolicy.shouldRequireLock(true, AppLockTimeout.ONE_MINUTE, 1000L, 62_000L))
        assertTrue(AppLockPolicy.shouldRequireLock(true, AppLockTimeout.IMMEDIATELY, 1000L, 1000L))
    }

    @Test
    fun `hashes and verifies PIN securely`() {
        val hash = AppLockPolicy.hashPin("4829")
        assertTrue(AppLockPolicy.verifyPin("4829", hash))
        assertFalse(AppLockPolicy.verifyPin("1234", hash))
        assertFalse(AppLockPolicy.verifyPin("4829", null))
    }
}
