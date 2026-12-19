package app.komibus.engine.smartpanel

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
}
