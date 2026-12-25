package app.komnibus.engine.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageMarginCropperTest {

    @Test
    fun `detects and trims uniform white borders around comic page art`() {
        val w = 200
        val h = 300
        val white = 0xFFFFFFFF.toInt()
        val ink = 0xFF1A2233.toInt()
        val pixels = IntArray(w * h) { white }

        // Draw artwork inside [24..176, 36..264]
        for (y in 36 until 264) {
            for (x in 24 until 176) {
                pixels[y * w + x] = ink
            }
        }

        val rect = PageMarginCropper.detectContentRect(pixels, w, h)
        assertTrue("Expected left trim near 24, got ${rect.left}", rect.left in 18..24)
        assertTrue("Expected top trim near 36, got ${rect.top}", rect.top in 30..36)
        assertTrue("Expected right trim near 176, got ${rect.right}", rect.right in 176..182)
        assertTrue("Expected bottom trim near 264, got ${rect.bottom}", rect.bottom in 264..270)
    }

    @Test
    fun `preserves full bleed splash page with differing corner colors`() {
        val w = 200
        val h = 200
        val pixels = IntArray(w * h) { 0xFF202020.toInt() }
        pixels[0] = 0xFFFF0000.toInt()
        pixels[w - 1] = 0xFF0000FF.toInt()

        val rect = PageMarginCropper.detectContentRect(pixels, w, h)
        assertEquals(CropRect(0, 0, w, h), rect)
    }

    @Test
    fun `caps maximum edge trim so minimal pages are not over-cropped`() {
        val w = 200
        val h = 200
        val pixels = IntArray(w * h) { 0xFFFFFFFF.toInt() }
        // Tiny drawing right in the dead center
        for (y in 90 until 110) {
            for (x in 90 until 110) {
                pixels[y * w + x] = 0xFF000000.toInt()
            }
        }
        val rect = PageMarginCropper.detectContentRect(pixels, w, h)
        assertTrue("Left should not exceed 22% trim", rect.left <= 44)
        assertTrue("Top should not exceed 22% trim", rect.top <= 44)
    }
}
