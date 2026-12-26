package app.komnibus.engine.smartpanel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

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

        // 4-panel Western comic page (wide top, 2 middle panels, wide bottom)
        fillRect(22, 22, 428, 210, 0xFF2A70B0.toInt())   // Top wide panel
        fillRect(22, 228, 218, 450, 0xFFD64541.toInt())  // Middle-left panel
        fillRect(232, 228, 428, 450, 0xFFEBA834.toInt()) // Middle-right panel
        fillRect(22, 468, 428, 652, 0xFF2E946C.toInt())  // Bottom wide panel

        val ltr = ClassicCvPanelDetector.detectFromPixels(pixels, w, h, isRtl = false)
        assertEquals(4, ltr.panels.size)
        assertTrue(ltr.confidence >= 0.85f)
        assertTrue(ltr.panels[0].centerY < 0.35f)
        assertTrue(ltr.panels[1].centerX < ltr.panels[2].centerX)
        assertTrue(ltr.panels[3].centerY > 0.65f)
        // Verify squared non-overlapping alignment between panel 1 and panel 2
        assertTrue(abs(ltr.panels[1].top - ltr.panels[2].top) < 0.005f)
        assertTrue(abs(ltr.panels[1].bottom - ltr.panels[2].bottom) < 0.005f)
        assertTrue(ltr.panels[1].right <= ltr.panels[2].left)

        val rtl = ClassicCvPanelDetector.detectFromPixels(pixels, w, h, isRtl = true)
        assertEquals(4, rtl.panels.size)
        assertTrue(rtl.panels[1].centerX > rtl.panels[2].centerX)
    }

    @Test
    fun `detects panels separated by interior black gutters on full-bleed comic pages`() {
        val w = 450
        val h = 675
        val pixels = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            val r = (x * 7 + y * 3) and 0xFF
            val g = (x * 3 + y * 11) and 0xFF
            val b = (x * 5 + y * 7) and 0xFF
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

        fun fillBand(x1: Int, y1: Int, x2: Int, y2: Int, color: Int) {
            for (y in y1 until y2) {
                for (x in x1 until x2) {
                    pixels[y * w + x] = color
                }
            }
        }
        val blackGutter = 0xFF0A0A0D.toInt()
        fillBand(0, 215, w, 232, blackGutter)
        fillBand(0, 445, w, 462, blackGutter)
        fillBand(218, 232, 234, 445, blackGutter)

        val result = ClassicCvPanelDetector.detectFromPixels(pixels, w, h, isRtl = false)
        assertEquals("cv-v3", ClassicCvPanelDetector.DETECTOR_ID)
        assertTrue("Expected at least 3 panels on interior-gutter page, got ${result.panels.size}", result.panels.size >= 3)
        assertTrue(result.confidence >= 0.7f)
    }

    @Test
    fun `squares slightly uneven neighbor panels and accounts for speech bubble bridging a gutter`() {
        val w = 450
        val h = 675
        val white = 0xFFFFFFFF.toInt()
        val pixels = IntArray(w * h) { white }

        fun fillRect(x1: Int, y1: Int, x2: Int, y2: Int, color: Int) {
            for (y in y1 until y2) {
                for (x in x1 until x2) {
                    pixels[y * w + x] = color
                }
            }
        }

        // Narrow top banner + 3 slightly staggered middle panels + 2 bottom panels (6 total)
        fillRect(20, 18, 430, 88, 0xFF1F4E78.toInt())    // Narrow wide top panel (height ~10%)
        fillRect(22, 108, 148, 360, 0xFF8B1E3F.toInt())  // Middle-left
        fillRect(162, 114, 290, 355, 0xFF3C6E71.toInt()) // Middle-center (6px off top, 5px off bottom)
        fillRect(304, 106, 428, 362, 0xFFD97706.toInt()) // Middle-right (slightly taller)
        // Speech bubble bridging between bottom-left and bottom-right panels across the vertical gutter!
        fillRect(20, 382, 216, 650, 0xFF284B63.toInt())
        fillRect(234, 382, 430, 650, 0xFF5A189A.toInt())
        fillRect(205, 420, 245, 452, 0xFF111111.toInt()) // 32px speech bubble crossing the 18px gutter

        val result = ClassicCvPanelDetector.detectFromPixels(pixels, w, h, isRtl = false)
        assertEquals("Every panel (including narrow banner & bridged bottom pair) must be accounted for", 6, result.panels.size)

        // Middle 3 panels (indices 1, 2, 3) must be squared cleanly to the same top & bottom baseline!
        val p1 = result.panels[1]
        val p2 = result.panels[2]
        val p3 = result.panels[3]
        assertTrue("Middle panels should square top edges", abs(p1.top - p2.top) < 0.005f && abs(p2.top - p3.top) < 0.005f)
        assertTrue("Middle panels should square bottom edges", abs(p1.bottom - p2.bottom) < 0.005f && abs(p2.bottom - p3.bottom) < 0.005f)
        assertTrue("Adjacent panels must not overlap horizontally", p1.right <= p2.left + 0.002f && p2.right <= p3.left + 0.002f)
    }

    @Test
    fun `refineMlPanelsWithPixels splits merged panel, recovers missed panel, and snaps edges to gutters`() {
        val w = 400
        val h = 600
        val white = 0xFFFFFFFF.toInt()
        val pixels = IntArray(w * h) { white }

        fun fillRect(x1: Int, y1: Int, x2: Int, y2: Int, color: Int) {
            for (y in y1 until y2) {
                for (x in x1 until x2) {
                    pixels[y * w + x] = color
                }
            }
        }

        // 4 real panels on a crisp white-gutter page:
        // Top-left & Top-right separated by a 16px vertical gutter (x: 192..208)
        fillRect(20, 20, 192, 290, 0xFF2A70B0.toInt())
        fillRect(208, 20, 380, 290, 0xFFD64541.toInt())
        // Bottom-left (present in ML with slightly sloppy left edge) & Bottom-right (MISSED by ML!)
        fillRect(20, 310, 192, 580, 0xFF2E946C.toInt())
        fillRect(208, 310, 380, 580, 0xFFEBA834.toInt())

        val mlBoxes = listOf(
            // Merged top-left + top-right box (>24% area)
            app.komnibus.core.model.PanelBox(0.05f, 0.033f, 0.95f, 0.483f, orderIndex = 0, confidence = 0.9f),
            // Bottom-left with slightly sloppy edge (0.035 instead of 0.05, sits inside white gutter)
            app.komnibus.core.model.PanelBox(0.035f, 0.516f, 0.48f, 0.966f, orderIndex = 1, confidence = 0.88f),
        )

        val refined = ClassicCvPanelDetector.refineMlPanelsWithPixels(pixels, w, h, mlBoxes)
        assertEquals("Should split merged top box AND recover missed bottom-right panel", 4, refined.size)

        val squared = ClassicCvPanelDetector.squareAndAlignBoxes(refined)
        val ordered = PanelOrderSorter.sort(squared, isRtl = false)
        assertEquals(4, ordered.size)
        // Check bottom-left left edge snapped cleanly inward from 0.035 to ~0.05
        assertTrue(
            "Expected bottom-left left edge snapped near 0.05, got ${ordered[2].left}",
            ordered[2].left in 0.042f..0.06f,
        )
        assertTrue("Recovered bottom-right panel must be index 3", ordered[3].centerX > 0.5f && ordered[3].centerY > 0.5f)
    }

    @Test
    fun `refineMlPanelsWithPixels never splits a wrapper box that already contains child panels on a spread`() {
        val w = 800
        val h = 600
        val white = 0xFFFFFFFF.toInt()
        val pixels = IntArray(w * h) { white }

        fun fillRect(x1: Int, y1: Int, x2: Int, y2: Int, color: Int) {
            for (y in y1 until y2) {
                for (x in x1 until x2) {
                    pixels[y * w + x] = color
                }
            }
        }

        // Left page: 2 stacked panels
        fillRect(20, 20, 380, 290, 0xFF2A70B0.toInt())
        fillRect(20, 310, 380, 580, 0xFF2E946C.toInt())
        // Right page: 2 stacked rows, top row split into 2 panels
        fillRect(420, 20, 590, 290, 0xFFD64541.toInt())
        fillRect(610, 20, 780, 290, 0xFFEBA834.toInt())
        fillRect(420, 310, 780, 580, 0xFF6A4C93.toInt())

        val mlBoxes = listOf(
            app.komnibus.core.model.PanelBox(0.025f, 0.033f, 0.475f, 0.483f, 0, 0.94f),
            app.komnibus.core.model.PanelBox(0.025f, 0.517f, 0.475f, 0.967f, 1, 0.94f),
            // Wrapper box over top row of Page 2 (area ~0.20, contains both right-top children!)
            app.komnibus.core.model.PanelBox(0.525f, 0.033f, 0.975f, 0.483f, 2, 0.85f),
            app.komnibus.core.model.PanelBox(0.525f, 0.033f, 0.737f, 0.483f, 3, 0.92f),
            app.komnibus.core.model.PanelBox(0.762f, 0.033f, 0.975f, 0.483f, 4, 0.92f),
            app.komnibus.core.model.PanelBox(0.525f, 0.517f, 0.975f, 0.967f, 5, 0.93f),
        )

        val refined = ClassicCvPanelDetector.refineMlPanelsWithPixels(
            pixels = pixels,
            width = w,
            height = h,
            mlPanels = mlBoxes,
            isDoubleSpread = true,
        )
        assertEquals("Should return exactly 5 real panels with zero wrapper duplicates", 5, refined.size)
        val p2Panels = refined.filter { it.centerX >= 0.5f }
        assertEquals("Page 2 must have exactly 3 panels, not duplicated", 3, p2Panels.size)
    }
}
