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
}
