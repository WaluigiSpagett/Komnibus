package app.komnibus.engine.sync

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncSecretCryptoTest {

    @Test
    fun `encryptString and decryptString round-trip with HKDF key and hide plaintext`() {
        val syncToken = "github_pat_sync_device_key_123456"
        val partyToken = "github_pat_party_secret_987654"
        val partyId = "party-abc-123"
        val key = SyncSecretCrypto.derivePartyTokenKey(syncToken, partyId)

        val envelope = SyncSecretCrypto.encryptString(partyToken, key, aad = partyId)
        assertTrue(envelope.startsWith("v1:"))
        assertFalse(envelope.contains(partyToken))
        assertFalse(envelope.contains("github_pat_"))

        val decrypted = SyncSecretCrypto.decryptString(envelope, key, aad = partyId)
        assertEquals(partyToken, decrypted)
    }

    @Test
    fun `decryptString rejects wrong sync token, wrong partyId AAD, and tampered ciphertext`() {
        val key = SyncSecretCrypto.derivePartyTokenKey("github_pat_sync_A", "party-1")
        val wrongKey = SyncSecretCrypto.derivePartyTokenKey("github_pat_sync_B", "party-1")
        val envelope = SyncSecretCrypto.encryptString("github_pat_party_secret", key, aad = "party-1")

        assertNull(SyncSecretCrypto.decryptString(envelope, wrongKey, aad = "party-1"))
        assertNull(SyncSecretCrypto.decryptString(envelope, key, aad = "party-2"))

        val parts = envelope.split(':')
        val tamperedChar = if (parts[2].last() == 'A') 'B' else 'A'
        val tampered = "${parts[0]}:${parts[1]}:${parts[2].dropLast(1)}$tamperedChar"
        assertNull(SyncSecretCrypto.decryptString(tampered, key, aad = "party-1"))
    }

    @Test
    fun `encryptBytes and decryptBytes round-trip and reject wrong key`() {
        val key = SyncSecretCrypto.generateSessionKey()
        val encodedKey = SyncSecretCrypto.encodeKeyUrlSafe(key)
        val decodedKey = SyncSecretCrypto.decodeKeyUrlSafe(encodedKey)
        assertNotNull(decodedKey)
        assertArrayEquals(key, decodedKey)

        val plaintext = """{"token":"github_pat_secret_lan_payload"}""".toByteArray(Charsets.UTF_8)
        val blob = SyncSecretCrypto.encryptBytes(plaintext, key)
        assertTrue(SyncSecretCrypto.isEncryptedPayload(blob))
        assertFalse(String(blob, Charsets.ISO_8859_1).contains("github_pat_"))

        val decrypted = SyncSecretCrypto.decryptBytes(blob, decodedKey!!)
        assertNotNull(decrypted)
        assertArrayEquals(plaintext, decrypted)

        val wrongKey = SyncSecretCrypto.generateSessionKey()
        assertNull(SyncSecretCrypto.decryptBytes(blob, wrongKey))
    }
}
