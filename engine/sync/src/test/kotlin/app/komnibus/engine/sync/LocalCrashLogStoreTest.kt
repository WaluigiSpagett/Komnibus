package app.komnibus.engine.sync

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalCrashLogStoreTest {

    @Test
    fun `sanitizeReportText scrubs credentials while keeping stack trace`() {
        val raw = """
            java.lang.IllegalStateException: Request failed
                at app.komnibus.source.Komga.fetch(Komga.kt:42)
            Authorization: Bearer super_secret_jwt_123
            api_key=my_private_key_456&password=hunter2&access_token=tok_abc
        """.trimIndent()

        val clean = LocalCrashLogStore.sanitizeReportText(raw)
        assertFalse(clean.contains("super_secret_jwt_123"))
        assertFalse(clean.contains("my_private_key_456"))
        assertFalse(clean.contains("hunter2"))
        assertFalse(clean.contains("tok_abc"))
        assertTrue(clean.contains("[REDACTED]"))
        assertTrue(clean.contains("at app.komnibus.source.Komga.fetch(Komga.kt:42)"))
    }
}
