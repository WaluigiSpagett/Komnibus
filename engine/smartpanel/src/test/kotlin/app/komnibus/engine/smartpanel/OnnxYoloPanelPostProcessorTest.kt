package app.komnibus.engine.smartpanel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnnxYoloPanelPostProcessorTest {

    @Test
    fun `decodes YOLOv8 transposed tensor, applies NMS, and sorts LTR and RTL`() {
        val transform = LetterboxTransform.compute(sourceWidth = 1000, sourceHeight = 1000, inputSize = 640)
        // [5, 6] transposed matrix: 2 distinct panels + 1 overlapping duplicate + 3 low-conf entries
        val matrix = arrayOf(
            // cx
            floatArrayOf(160f, 166f, 480f, 320f, 100f, 500f),
            // cy
            floatArrayOf(160f, 164f, 160f, 480f, 100f, 500f),
            // w
            floatArrayOf(240f, 236f, 240f, 560f, 80f, 80f),
            // h
            floatArrayOf(240f, 236f, 240f, 240f, 80f, 80f),
            // confidence
            floatArrayOf(0.92f, 0.78f, 0.88f, 0.91f, 0.12f, 0.05f),
        )

        val ltr = OnnxYoloPanelPostProcessor.decode(matrix, transform, isRtl = false)
        assertNotNull(ltr)
        assertEquals(3, ltr!!.panels.size)
        // Top-left panel comes before top-right in LTR
        assertTrue(ltr.panels[0].centerX < ltr.panels[1].centerX)
        // Bottom full-width panel comes last
        assertTrue(ltr.panels[2].centerY > ltr.panels[0].centerY)

        val rtl = OnnxYoloPanelPostProcessor.decode(matrix, transform, isRtl = true)
        assertNotNull(rtl)
        assertEquals(3, rtl!!.panels.size)
        // Top-right panel comes before top-left in RTL (manga)
        assertTrue(rtl.panels[0].centerX > rtl.panels[1].centerX)
    }

    @Test
    fun `decodes row-major tensor with normalized coordinates and unletterboxes portrait pages`() {
        val transform = LetterboxTransform.compute(sourceWidth = 800, sourceHeight = 1600, inputSize = 640)
        // Portrait 1:2 ratio => scaled to 320x640, padX = 160px, padY = 0
        val matrix = arrayOf(
            // Centered horizontally inside [160..480], top half [0..320]
            floatArrayOf(0.5f, 0.25f, 0.45f, 0.45f, 0.90f),
            // Bottom half
            floatArrayOf(0.5f, 0.75f, 0.45f, 0.45f, 0.85f),
        )

        val result = OnnxYoloPanelPostProcessor.decode(matrix, transform, isRtl = false)
        assertNotNull(result)
        assertEquals(2, result!!.panels.size)
        // Unletterboxed width should span almost the full 800px page width (~0.90)
        assertTrue("Expected unletterboxed width > 0.8, got ${result.panels[0].width}", result.panels[0].width > 0.8f)
        assertTrue(result.panels[0].top < result.panels[1].top)
    }

    @Test
    fun `separates panel and speech bubble classes and sorts tall-left plus stacked-right layouts accurately`() {
        val transform = LetterboxTransform.compute(sourceWidth = 1000, sourceHeight = 1000, inputSize = 640)
        // [6, 5] transposed YOLO13n layout:
        // 0: tall left panel [20..200, 40..600]
        // 1: top-right wide panel [220..620, 40..280]
        // 2: bottom-mid panel [220..410, 300..600]
        // 3: bottom-right panel [430..620, 300..600]
        // 4: speech bubble (class 1 ONLY!) poking slightly right of tall-left panel [130..215, 60..140]
        val matrix = arrayOf(
            floatArrayOf(110f, 420f, 315f, 525f, 172f, 50f, 50f), // cx
            floatArrayOf(320f, 160f, 450f, 450f, 100f, 50f, 50f), // cy
            floatArrayOf(180f, 400f, 190f, 190f, 85f, 40f, 40f),  // w
            floatArrayOf(560f, 240f, 300f, 300f, 80f, 40f, 40f),  // h
            floatArrayOf(0.95f, 0.94f, 0.92f, 0.91f, 0.02f, 0.01f, 0.01f), // class 0: panel
            floatArrayOf(0.01f, 0.01f, 0.01f, 0.01f, 0.93f, 0.01f, 0.01f), // class 1: speech_bubble
        )

        val res = OnnxYoloPanelPostProcessor.decode(matrix, transform, isRtl = false)
        assertNotNull(res)
        assertEquals("Speech bubble must not become a 5th panel", 4, res!!.panels.size)
        // Reading order: 0 = tall-left, 1 = top-right (NOT bottom-mid!), 2 = bottom-mid, 3 = bottom-right
        assertTrue("Panel 0 must be tall-left", res.panels[0].centerX < 0.30f)
        assertTrue("Panel 1 must be top-right (above bottom-mid)", res.panels[1].centerY < 0.40f)
        assertTrue("Panel 2 must be bottom-mid", res.panels[2].centerY > 0.50f && res.panels[2].centerX < res.panels[3].centerX)
        assertTrue("Panel 3 must be bottom-right", res.panels[3].centerY > 0.50f)
    }

    @Test
    fun `suppresses giant page-wrapper boxes and containment duplicates while preserving genuine corner insets`() {
        val giantWrapper = ScoredBox(0.02f, 0.02f, 0.98f, 0.98f, 0.72f)
        val p1 = ScoredBox(0.04f, 0.04f, 0.96f, 0.48f, 0.94f)
        val p2 = ScoredBox(0.04f, 0.52f, 0.96f, 0.96f, 0.92f)
        val dupOfP2 = ScoredBox(0.06f, 0.56f, 0.94f, 0.94f, 0.65f) // ~80% size, 100% contained -> drop!
        val cornerInset = ScoredBox(0.06f, 0.06f, 0.28f, 0.28f, 0.88f) // ~11% of p1 -> genuine inset, keep!

        val nms = OnnxYoloPanelPostProcessor.nonMaxSuppression(
            listOf(giantWrapper, p1, p2, dupOfP2, cornerInset),
            iouThreshold = 0.45f,
        )
        assertTrue("Duplicate contained box should be suppressed", dupOfP2 !in nms)
        assertTrue("Genuine corner inset should be preserved", cornerInset in nms)

        val unwrapped = OnnxYoloPanelPostProcessor.suppressGiantWrappers(nms)
        assertTrue("Giant wrapper swallowing p1 & p2 must be dropped", giantWrapper !in unwrapped)
        assertEquals(3, unwrapped.size)
    }

    @Test
    fun `decoded panels are non-overlapping and double-page spreads sort each page completely before crossing spine`() {
        val transform = LetterboxTransform.compute(sourceWidth = 2000, sourceHeight = 1400, inputSize = 640)
        // Double-page spread (2000x1400 -> scaled 640x448, padY = 96)
        // Left page (x: 10..305): top-left, bottom-left
        // Right page (x: 335..630): top-right, bottom-right
        val matrix = arrayOf(
            floatArrayOf(155f, 155f, 485f, 485f, 100f, 500f), // cx
            floatArrayOf(205f, 435f, 205f, 435f, 100f, 500f), // cy
            floatArrayOf(270f, 270f, 270f, 270f, 80f, 80f),   // w
            floatArrayOf(200f, 200f, 200f, 200f, 80f, 80f),   // h
            floatArrayOf(0.95f, 0.94f, 0.93f, 0.92f, 0.05f, 0.02f), // score
        )

        val ltr = OnnxYoloPanelPostProcessor.decode(matrix, transform, isRtl = false)
        assertNotNull(ltr)
        assertEquals("onnx-yolo13n-v4", ltr!!.detectorId)
        assertEquals(4, ltr.panels.size)
        // LTR spread: BOTH left-page panels (0, 1) must come before BOTH right-page panels (2, 3)!
        assertTrue("Panel 0 must be top-left", ltr.panels[0].centerX < 0.5f && ltr.panels[0].centerY < 0.5f)
        assertTrue("Panel 1 must be bottom-left", ltr.panels[1].centerX < 0.5f && ltr.panels[1].centerY > 0.5f)
        assertTrue("Panel 2 must be top-right", ltr.panels[2].centerX > 0.5f && ltr.panels[2].centerY < 0.5f)
        assertTrue("Panel 3 must be bottom-right", ltr.panels[3].centerX > 0.5f && ltr.panels[3].centerY > 0.5f)
        // Non-overlapping verification (no pre-sort padding regression!)
        assertTrue("Left and right pages must not overlap", ltr.panels[0].right <= ltr.panels[2].left + 0.002f)
        assertTrue("Top and bottom panels must not overlap", ltr.panels[0].bottom <= ltr.panels[1].top + 0.002f)

        val rtl = OnnxYoloPanelPostProcessor.decode(matrix, transform, isRtl = true)
        assertNotNull(rtl)
        // RTL spread: BOTH right-page panels (0, 1) must come before BOTH left-page panels (2, 3)!
        assertTrue("RTL panel 0 must be top-right", rtl!!.panels[0].centerX > 0.5f && rtl.panels[0].centerY < 0.5f)
        assertTrue("RTL panel 1 must be bottom-right", rtl.panels[1].centerX > 0.5f && rtl.panels[1].centerY > 0.5f)
        assertTrue("RTL panel 2 must be top-left", rtl.panels[2].centerX < 0.5f && rtl.panels[2].centerY < 0.5f)
        assertTrue("RTL panel 3 must be bottom-left", rtl.panels[3].centerX < 0.5f && rtl.panels[3].centerY > 0.5f)
    }

    @Test
    fun `staggered 6-panel T-junction grid orders accurately without pre-sort overlap`() {
        val transform = LetterboxTransform.compute(sourceWidth = 1000, sourceHeight = 1500, inputSize = 640)
        // Portrait 2:3 -> scaled 426.6x640, padX = 106.7
        // Top row: 2 panels (0, 1)
        // Middle/Bottom: tall-left (2) spanning height of 2 stacked-right panels (3, 4), plus full-width footer (5)
        val matrix = arrayOf(
            floatArrayOf(210f, 430f, 180f, 390f, 390f, 320f), // cx
            floatArrayOf(85f, 85f, 315f, 240f, 390f, 555f),   // cy
            floatArrayOf(190f, 190f, 130f, 260f, 260f, 400f), // w
            floatArrayOf(130f, 130f, 285f, 135f, 135f, 130f), // h
            floatArrayOf(0.95f, 0.94f, 0.93f, 0.92f, 0.91f, 0.90f),
        )

        val res = OnnxYoloPanelPostProcessor.decode(matrix, transform, isRtl = false)
        assertNotNull(res)
        assertEquals(6, res!!.panels.size)
        // 0: top-left, 1: top-right, 2: tall-left, 3: mid-right, 4: low-right, 5: footer
        assertTrue("Panel 0 must be top-left", res.panels[0].centerY < 0.25f && res.panels[0].centerX < res.panels[1].centerX)
        assertTrue("Panel 1 must be top-right", res.panels[1].centerY < 0.25f)
        assertTrue("Panel 2 must be tall-left", res.panels[2].centerX < 0.35f && res.panels[2].height > 0.35f)
        assertTrue("Panel 3 must be upper stacked right", res.panels[3].centerX > 0.4f && res.panels[3].centerY < res.panels[4].centerY)
        assertTrue("Panel 4 must be lower stacked right", res.panels[4].centerX > 0.4f && res.panels[4].centerY < 0.78f)
        assertTrue("Panel 5 must be footer", res.panels[5].centerY > 0.78f)
    }

    @Test
    fun `nested corner inset always sorts before surrounding splash even across bucket boundary`() {
        val splash = app.komnibus.core.model.PanelBox(0.03f, 0.479f, 0.97f, 0.96f, orderIndex = 0, confidence = 0.95f)
        val insetLtr = app.komnibus.core.model.PanelBox(0.035f, 0.481f, 0.27f, 0.74f, orderIndex = 1, confidence = 0.92f)
        val orderedLtr = PanelOrderSorter.sort(listOf(splash, insetLtr), isRtl = false)
        assertEquals(2, orderedLtr.size)
        assertTrue("LTR corner inset must read BEFORE surrounding splash", orderedLtr[0].width < orderedLtr[1].width)

        val insetRtl = app.komnibus.core.model.PanelBox(0.73f, 0.481f, 0.965f, 0.74f, orderIndex = 1, confidence = 0.92f)
        val orderedRtl = PanelOrderSorter.sort(listOf(splash, insetRtl), isRtl = true)
        assertEquals(2, orderedRtl.size)
        assertTrue("RTL top-right corner inset must read BEFORE surrounding splash", orderedRtl[0].width < orderedRtl[1].width)
    }

    @Test
    fun `double-page spread suppresses half-page and tier wrappers under 0_38 area while keeping page 2 children`() {
        // Real-world failure mode from Plastic Man #10 spread (pm10_06_07_spread.jpg):
        // Right-page top tier wrapper area=0.20 swallows 2 real child panels on Page 2
        val halfPageWrapper = ScoredBox(0.50f, 0.02f, 0.99f, 0.98f, 0.78f) // area ~0.47
        val tierWrapper = ScoredBox(0.506f, 0.013f, 0.995f, 0.422f, 0.853f) // area ~0.20
        val p2TopLeft = ScoredBox(0.51f, 0.02f, 0.74f, 0.41f, 0.93f)
        val p2TopRight = ScoredBox(0.76f, 0.02f, 0.99f, 0.41f, 0.92f)
        val p2BotLeft = ScoredBox(0.51f, 0.45f, 0.74f, 0.95f, 0.91f)
        val p2BotRight = ScoredBox(0.76f, 0.45f, 0.99f, 0.95f, 0.90f)

        val unwrapped = OnnxYoloPanelPostProcessor.suppressGiantWrappers(
            listOf(halfPageWrapper, tierWrapper, p2TopLeft, p2TopRight, p2BotLeft, p2BotRight),
            isDoubleSpread = true,
        )
        assertEquals("Both half-page and tier wrappers must be removed", 4, unwrapped.size)
        assertTrue(halfPageWrapper !in unwrapped)
        assertTrue(tierWrapper !in unwrapped)
    }

    @Test
    fun `double-page spread with cross-spine banner reads banner then all of page 1 then all of page 2`() {
        val banner = app.komnibus.core.model.PanelBox(0.02f, 0.02f, 0.98f, 0.22f, 0, 0.95f)
        val l1 = app.komnibus.core.model.PanelBox(0.02f, 0.25f, 0.24f, 0.60f, 1, 0.94f)
        val l2 = app.komnibus.core.model.PanelBox(0.26f, 0.25f, 0.48f, 0.60f, 2, 0.93f)
        val l3 = app.komnibus.core.model.PanelBox(0.02f, 0.63f, 0.48f, 0.96f, 3, 0.92f)
        val r1 = app.komnibus.core.model.PanelBox(0.52f, 0.25f, 0.74f, 0.60f, 4, 0.91f)
        val r2 = app.komnibus.core.model.PanelBox(0.76f, 0.25f, 0.98f, 0.60f, 5, 0.90f)
        val r3 = app.komnibus.core.model.PanelBox(0.52f, 0.63f, 0.98f, 0.96f, 6, 0.89f)

        val ltr = PanelOrderSorter.sort(listOf(r3, l3, r1, l2, banner, r2, l1), isRtl = false, isDoubleSpread = true)
        assertEquals(7, ltr.size)
        assertTrue("Banner must come first", ltr[0].width > 0.9f)
        assertTrue("Indices 1..3 must ALL be on left page", (1..3).all { ltr[it].centerX < 0.5f })
        assertTrue("Indices 4..6 must ALL be on right page", (4..6).all { ltr[it].centerX > 0.5f })

        val rtl = PanelOrderSorter.sort(listOf(r3, l3, r1, l2, banner, r2, l1), isRtl = true, isDoubleSpread = true)
        assertTrue("Banner must come first in RTL", rtl[0].width > 0.9f)
        assertTrue("Indices 1..3 must ALL be on right page in RTL", (1..3).all { rtl[it].centerX > 0.5f })
        assertTrue("Indices 4..6 must ALL be on left page in RTL", (4..6).all { rtl[it].centerX < 0.5f })
    }

    @Test
    fun `single-page horizontal tier wrapper under 0_32 area is suppressed when swallowing child panels`() {
        // Mirrors pm10_p07 #3 horizontal tier wrapper (~0.257 area) overlapping top-row children
        val tierWrapper = ScoredBox(0.03f, 0.15f, 0.98f, 0.42f, 0.85f)
        val childLeft = ScoredBox(0.04f, 0.16f, 0.48f, 0.40f, 0.94f)
        val childRight = ScoredBox(0.51f, 0.16f, 0.96f, 0.40f, 0.93f)
        val bottomPanel = ScoredBox(0.04f, 0.46f, 0.96f, 0.96f, 0.92f)

        val unwrapped = OnnxYoloPanelPostProcessor.suppressGiantWrappers(
            listOf(tierWrapper, childLeft, childRight, bottomPanel),
            isDoubleSpread = false,
        )
        assertEquals(3, unwrapped.size)
        assertTrue(tierWrapper !in unwrapped)
    }

    @Test
    fun `border-adjacent orphan speech bubble expands panel top edge instead of clipping`() {
        val transform = LetterboxTransform.compute(sourceWidth = 1000, sourceHeight = 1000, inputSize = 640)
        // Panel at [0.05..0.95, 0.81..0.97], bubble sitting immediately above at [0.20..0.70, 0.72..0.79]
        val panelCx = 320f
        val panelCy = 569.6f // 0.89 * 640
        val panelW = 576f    // 0.90 * 640
        val panelH = 102.4f  // 0.16 * 640
        val bubCx = 288f     // 0.45 * 640
        val bubCy = 483.2f   // 0.755 * 640
        val bubW = 320f      // 0.50 * 640
        val bubH = 44.8f     // 0.07 * 640
        val matrix = arrayOf(
            floatArrayOf(panelCx, bubCx, 50f, 50f, 50f, 50f, 50f),
            floatArrayOf(panelCy, bubCy, 50f, 50f, 50f, 50f, 50f),
            floatArrayOf(panelW, bubW, 20f, 20f, 20f, 20f, 20f),
            floatArrayOf(panelH, bubH, 20f, 20f, 20f, 20f, 20f),
            floatArrayOf(0.92f, 0.01f, 0.01f, 0.01f, 0.01f, 0.01f, 0.01f), // class 0: panel
            floatArrayOf(0.01f, 0.91f, 0.01f, 0.01f, 0.01f, 0.01f, 0.01f), // class 1: speech_bubble
        )
        val raw = OnnxYoloPanelPostProcessor.decodeRawDetections(matrix, transform)
        assertNotNull(raw)
        assertEquals(1, raw!!.panels.size)
        assertTrue("Expected panel top to expand <= 0.725 to enclose orphan bubble, got ${raw.panels[0].top}", raw.panels[0].top <= 0.725f)
    }
}
