package app.komnibus.engine.sync

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Lightweight, zero-dependency AES-256-GCM + HKDF-SHA256 helper for Komnibus sync:
 * - Encrypts Notes Party GitHub tokens inside `komnibus_sync_state.json` using a key derived from
 *   the user's cross-device GitHub sync token so raw PATs never touch GitHub repos or git history.
 * - Encrypts one-shot local Wi-Fi QR sync HTTP payloads end-to-end with a random 256-bit key
 *   embedded in the QR code so tokens move directly device-to-device with zero LAN plaintext.
 */
object SyncSecretCrypto {
    private const val KEY_BYTES = 32
    private const val IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val GCM_TAG_BYTES = GCM_TAG_BITS / 8
    private const val STRING_VERSION = "v1"
    private val BYTES_HEADER = byteArrayOf('K'.code.toByte(), 'E'.code.toByte(), 'N'.code.toByte(), 'C'.code.toByte(), 1)
    private val HKDF_INFO = "komnibus-party-token-v1".toByteArray(Charsets.UTF_8)

    private val secureRandom = SecureRandom()

    fun generateSessionKey(): ByteArray = ByteArray(KEY_BYTES).also { secureRandom.nextBytes(it) }

    fun encodeKeyUrlSafe(key: ByteArray): String {
        require(key.size == KEY_BYTES) { "Session key must be $KEY_BYTES bytes." }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(key)
    }

    fun decodeKeyUrlSafe(raw: String): ByteArray? = runCatching {
        val decoded = Base64.getUrlDecoder().decode(raw.trim())
        decoded.takeIf { it.size == KEY_BYTES }
    }.getOrNull()

    /**
     * Derives a 256-bit key via RFC 5869 HKDF-SHA256 from [syncSecret] and [partyId] salt.
     */
    fun derivePartyTokenKey(syncSecret: String, partyId: String): ByteArray {
        val ikm = syncSecret.trim().toByteArray(Charsets.UTF_8)
        val salt = partyId.toByteArray(Charsets.UTF_8)
        val prk = hmacSha256(key = if (salt.isNotEmpty()) salt else ByteArray(32), data = ikm)
        return hmacSha256(key = prk, data = HKDF_INFO + byteArrayOf(1))
    }

    fun encryptString(plaintext: String, key: ByteArray, aad: String = ""): String {
        require(key.size == KEY_BYTES) { "Encryption key must be $KEY_BYTES bytes." }
        val iv = ByteArray(IV_BYTES).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        if (aad.isNotEmpty()) {
            cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        }
        val ct = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val enc = Base64.getUrlEncoder().withoutPadding()
        return "$STRING_VERSION:${enc.encodeToString(iv)}:${enc.encodeToString(ct)}"
    }

    fun decryptString(envelope: String, key: ByteArray, aad: String = ""): String? = runCatching {
        if (key.size != KEY_BYTES) return null
        val parts = envelope.trim().split(':')
        if (parts.size != 3 || parts[0] != STRING_VERSION) return null
        val dec = Base64.getUrlDecoder()
        val iv = dec.decode(parts[1])
        val ct = dec.decode(parts[2])
        if (iv.size != IV_BYTES || ct.size < GCM_TAG_BYTES) return null
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        if (aad.isNotEmpty()) {
            cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        }
        String(cipher.doFinal(ct), Charsets.UTF_8)
    }.getOrNull()

    fun isEncryptedPayload(bytes: ByteArray): Boolean {
        if (bytes.size < BYTES_HEADER.size) return false
        for (i in BYTES_HEADER.indices) {
            if (bytes[i] != BYTES_HEADER[i]) return false
        }
        return true
    }

    fun encryptBytes(plaintext: ByteArray, key: ByteArray, aad: ByteArray = ByteArray(0)): ByteArray {
        require(key.size == KEY_BYTES) { "Encryption key must be $KEY_BYTES bytes." }
        val iv = ByteArray(IV_BYTES).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        if (aad.isNotEmpty()) {
            cipher.updateAAD(aad)
        }
        val ct = cipher.doFinal(plaintext)
        val out = ByteArray(BYTES_HEADER.size + iv.size + ct.size)
        System.arraycopy(BYTES_HEADER, 0, out, 0, BYTES_HEADER.size)
        System.arraycopy(iv, 0, out, BYTES_HEADER.size, iv.size)
        System.arraycopy(ct, 0, out, BYTES_HEADER.size + iv.size, ct.size)
        return out
    }

    fun decryptBytes(blob: ByteArray, key: ByteArray, aad: ByteArray = ByteArray(0)): ByteArray? = runCatching {
        if (key.size != KEY_BYTES || !isEncryptedPayload(blob)) return null
        if (blob.size < BYTES_HEADER.size + IV_BYTES + GCM_TAG_BYTES) return null
        val iv = blob.copyOfRange(BYTES_HEADER.size, BYTES_HEADER.size + IV_BYTES)
        val ct = blob.copyOfRange(BYTES_HEADER.size + IV_BYTES, blob.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        if (aad.isNotEmpty()) {
            cipher.updateAAD(aad)
        }
        cipher.doFinal(ct)
    }.getOrNull()

    private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }
}
