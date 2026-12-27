package app.komnibus.engine.smartpanel

import app.komnibus.core.model.PanelBox
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelUpscalePlannerTest {

    @Test
    fun `planCrop skips panels that are already native HD`() {
        val box = PanelBox(left = 0.05f, top = 0.05f, right = 0.95f, bottom = 0.55f, orderIndex = 0, confidence = 0.95f)
        // On a 2000x3000 page, width = 1800px >= 1200 -> skip AI upscale!
        val skipped = PanelUpscalePlanner.planCrop(srcWidth = 2000, srcHeight = 3000, box = box)
        assertNull(skipped)
    }

    @Test
    fun `planCrop caps input max edge while preserving aspect ratio`() {
        val box = PanelBox(left = 0.0f, top = 0.0f, right = 0.8f, bottom = 0.4f, orderIndex = 0, confidence = 0.9f)
        // 1000x1000 page -> crop is 800x400 -> scaled down to 448x224
        val plan = PanelUpscalePlanner.planCrop(srcWidth = 1000, srcHeight = 1000, box = box)
        assertNotNull(plan)
        assertEquals(800, plan!!.widthPx)
        assertEquals(400, plan.heightPx)
        assertEquals(448, plan.inputWidth)
        assertEquals(224, plan.inputHeight)
    }

    @Test
    fun `planCrop passes small low-res panels through unchanged`() {
        val box = PanelBox(left = 0.1f, top = 0.1f, right = 0.5f, bottom = 0.4f, orderIndex = 0, confidence = 0.9f)
        // 800x1000 -> crop is 320x300 (< 448)
        val plan = PanelUpscalePlanner.planCrop(srcWidth = 800, srcHeight = 1000, box = box)
        assertNotNull(plan)
        assertEquals(320, plan!!.inputWidth)
        assertEquals(300, plan.inputHeight)
    }

    @Test
    fun `nchw float conversion round-trips cleanly and clamps out-of-range outputs`() {
        val pixels = intArrayOf(
            0xFFFF0000.toInt(), // red
            0xFF00FF00.toInt(), // green
            0xFF0000FF.toInt(), // blue
            0xFF804020.toInt(), // brown
        )
        val nchw = PanelUpscalePlanner.bitmapPixelsToNchwFloat(pixels, width = 2, height = 2)
        assertEquals(12, nchw.size)
        val back = PanelUpscalePlanner.nchwFloatToArgbPixels(nchw, width = 2, height = 2)
        assertArrayEquals(pixels, back)

        // Verify clamping when RealESRGAN outputs slightly negative / >1.0 values
        val extreme = FloatArray(12) { idx -> if (idx % 2 == 0) -0.25f else 1.35f }
        val clamped = PanelUpscalePlanner.nchwFloatToArgbPixels(extreme, width = 2, height = 2)
        assertTrue(clamped.all { px ->
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            r in 0..255 && g in 0..255 && b in 0..255
        })
        assertEquals(0xFF000000.toInt(), clamped[0])
        assertEquals(0xFFFFFFFF.toInt(), clamped[1])
    }
}
