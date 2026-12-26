package app.komnibus.engine.notes

import android.graphics.Bitmap
import android.graphics.Color
import app.komnibus.core.model.SharedSourceInvite
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Base64

@Serializable
data class PartyInvitePayload(
    val v: Int = 1,
    val partyId: String,
    val partyName: String,
    val repoOwner: String,
    val repoName: String,
    val branch: String = "main",
    val token: String = "",
    val rejoinCode: String? = null,
    val sharedSources: List<SharedSourceInvite> = emptyList(),
)

/**
 * Encodes/decodes Comic Notes Party invite links & QR codes (`app.komnibus://notes/join?p=...`).
 * Uses pure ZXing core (zero camera dependency) so users can scan/save/share QR images reliably.
 */
object PartyQrCodec {
    const val SCHEME = "app.komnibus"
    const val HOST = "notes"
    const val PATH = "/join"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encodeInviteUri(payload: PartyInvitePayload): String {
        val rawJson = json.encodeToString(payload).toByteArray(Charsets.UTF_8)
        val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(rawJson)
        return "$SCHEME://$HOST$PATH?p=$encoded"
    }

    fun decodeInviteUri(rawInput: String): Result<PartyInvitePayload> = runCatching {
        val trimmed = rawInput.trim()
        require(trimmed.isNotBlank()) { "Invite link is empty." }

        val encoded = when {
            trimmed.startsWith("$SCHEME://$HOST$PATH?p=") -> trimmed.substringAfter("?p=").substringBefore("&")
            trimmed.startsWith("komnibus://notes/join?p=") -> trimmed.substringAfter("?p=").substringBefore("&")
            trimmed.startsWith("{") -> return@runCatching validate(json.decodeFromString<PartyInvitePayload>(trimmed))
            else -> trimmed
        }
        val bytes = Base64.getUrlDecoder().decode(encoded)
        val decoded = json.decodeFromString<PartyInvitePayload>(String(bytes, Charsets.UTF_8))
        validate(decoded)
    }

    private fun validate(payload: PartyInvitePayload): PartyInvitePayload {
        require(payload.repoOwner.isNotBlank() && payload.repoName.isNotBlank()) {
            "Invite is missing repository owner/name."
        }
        return payload
    }

    fun renderQrMatrix(content: String, sizePx: Int = 512): BooleanArray {
        val safeSize = sizePx.coerceIn(128, 1024)
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, safeSize, safeSize)
        val bits = BooleanArray(safeSize * safeSize)
        for (y in 0 until safeSize) {
            for (x in 0 until safeSize) {
                bits[y * safeSize + x] = matrix.get(x, y)
            }
        }
        return bits
    }

    fun renderQrBitmap(content: String, sizePx: Int = 512): Bitmap {
        val safeSize = sizePx.coerceIn(128, 1024)
        val bits = renderQrMatrix(content, safeSize)
        val pixels = IntArray(bits.size) { idx -> if (bits[idx]) Color.BLACK else Color.WHITE }
        return Bitmap.createBitmap(pixels, safeSize, safeSize, Bitmap.Config.ARGB_8888)
    }

    fun decodeQrFromPixels(width: Int, height: Int, argbPixels: IntArray): Result<String> = runCatching {
        val source = RGBLuminanceSource(width, height, argbPixels)
        val bitmap = BinaryBitmap(HybridBinarizer(source))
        QRCodeReader().decode(bitmap).text
    }

    fun decodeQrFromBitmap(bitmap: Bitmap): Result<String> = runCatching {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        decodeQrFromPixels(w, h, pixels).getOrThrow()
    }
}
