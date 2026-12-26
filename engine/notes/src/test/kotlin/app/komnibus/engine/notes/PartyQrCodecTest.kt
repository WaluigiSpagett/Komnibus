package app.komnibus.engine.notes

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PartyQrCodecTest {

    @Test
    fun encodeDecodeInviteUri_roundTripsFullPayload() {
        val original = PartyInvitePayload(
            partyId = "party-42",
            partyName = "Sunday Comics Club",
            repoOwner = "WaluigiSpagett",
            repoName = "komnibus-notes",
            branch = "main",
            token = "github_pat_FAKE_TEST_TOKEN_1234567890",
            rejoinCode = "WILL-4829",
        )
        val uri = PartyQrCodec.encodeInviteUri(original)
        assertTrue(uri.startsWith("app.komnibus://notes/join?p="))

        val decoded = PartyQrCodec.decodeInviteUri(uri).getOrThrow()
        assertEquals(original, decoded)
    }

    @Test
    fun zxingQrMatrixAndPixelDecode_roundTripsInviteUri() {
        val uri = PartyQrCodec.encodeInviteUri(
            PartyInvitePayload(
                partyId = "p1",
                partyName = "Duo",
                repoOwner = "alice",
                repoName = "notes",
                token = "tok_test_abc123",
            ),
        )
        val size = 320
        val matrix = QRCodeWriter().encode(uri, BarcodeFormat.QR_CODE, size, size)
        val pixels = IntArray(size * size)
        for (y in 0 until size) {
            for (x in 0 until size) {
                pixels[y * size + x] = if (matrix.get(x, y)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            }
        }
        val decodedText = PartyQrCodec.decodeQrFromPixels(size, size, pixels).getOrThrow()
        assertEquals(uri, decodedText)
    }

    @Test
    fun decodeInviteUri_rejectsGarbageAndMissingRepo() {
        assertTrue(PartyQrCodec.decodeInviteUri("").isFailure)
        assertTrue(PartyQrCodec.decodeInviteUri("not-a-valid-invite").isFailure)
        assertTrue(PartyQrCodec.decodeInviteUri("""{"partyId":"p","partyName":"n","repoOwner":"","repoName":""}""").isFailure)
    }
}
