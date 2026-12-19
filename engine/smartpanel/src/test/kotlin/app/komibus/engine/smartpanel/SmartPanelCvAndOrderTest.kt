package app.komibus.engine.smartpanel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartPanelCvAndOrderTest {

    @Test
    fun `detects 4 panels on a classic western comic grid and orders LTR and RTL accurately`() {
        val w = 450
        val h = 675
        val creamGutter = 0xFFF6F4EE.toInt()
        val pixels = IntArray(w * h) { creamGutter }

        fun fillRect(x1: Int, y1: Int, x2: Int, y2: Int, color: Int) {
            for (y in y1 until y2) {
                for (x in x1 until x2) {
                    pixels[y * w + x] = color
                }
            }
        }

        // Exact layout of a 4-panel Western comic page (wide top, 2 middle panels, wide bottom)
        fillRect(22, 22, 428, 210, 0xFF2A70B0.toInt())   // Top wide panel
        fillRect(22, 228, 218, 450, 0xFFD64541.toInt())  // Middle-left panel
        fillRect(232, 228, 428, 450, 0xFFEBA834.toInt()) // Middle-right panel
        fillRect(22, 468, 428, 652, 0xFF2E946C.toInt())  // Bottom wide panel

        val ltr = ClassicCvPanelDetector.detectFromPixels(pixels, w, h, isRtl = false)
        assertEquals(4, ltr.panels.size)
        assertTrue(ltr.confidence >= 0.85f)
        // Panel 0 = top, Panel 1 = middle-left, Panel 2 = middle-right, Panel 3 = bottom
        assertTrue(ltr.panels[0].centerY < 0.35f)
        assertTrue(ltr.panels[1].centerX < ltr.panels[2].centerX)
        assertTrue(ltr.panels[3].centerY > 0.65f)

        val rtl = ClassicCvPanelDetector.detectFromPixels(pixels, w, h, isRtl = true)
        assertEquals(4, rtl.panels.size)
        // In RTL manga order, middle-right comes BEFORE middle-left!
        assertTrue(rtl.panels[1].centerX > rtl.panels[2].centerX)
    }

    @Test
    fun `detects panels separated by interior black gutters on full-bleed comic pages`() {
        val w = 450
        val h = 675
        // Colorful noisy art background with dark black interior gutters separating 3 tiers
        val pixels = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            // Vary pixel color across panels so variance is high inside artwork
            val r = (x * 7 + y * 3) and 0xFF
            val g = (x * 3 + y * 11) and 0xFF
            val b = (x * 5 + y * 7) and 0xFF
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

        // Draw solid dark-black gutters (top/bottom margins are art, gutters are interior)
        fun fillBand(x1: Int, y1: Int, x2: Int, y2: Int, color: Int) {
            for (y in y1 until y2) {
                for (x in x1 until x2) {
                    pixels[y * w + x] = color
                }
            }
        }
        val blackGutter = 0xFF0A0A0D.toInt()
        fillBand(0, 215, w, 232, blackGutter) // Horizontal gutter 1
        fillBand(0, 445, w, 462, blackGutter) // Horizontal gutter 2
        fillBand(218, 232, 234, 445, blackGutter) // Vertical gutter splitting middle row into 2 panels

        val result = ClassicCvPanelDetector.detectFromPixels(pixels, w, h, isRtl = false)
        assertEquals(ClassicCvPanelDetector.DETECTOR_ID, "cv-v2")
        assertTrue("Expected at least 3 panels on interior-gutter page, got ${result.panels.size}", result.panels.size >= 3)
        assertTrue(result.confidence >= 0.7f)
    }
}
