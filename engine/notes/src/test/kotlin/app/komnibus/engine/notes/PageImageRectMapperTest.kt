package app.komnibus.engine.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageImageRectMapperTest {

    @Test
    fun fitRect_letterboxesTallComicInLandscapeContainer() {
        val rect = PageImageRectMapper.computeFitRect(
            containerWidth = 2000f,
            containerHeight = 1000f,
            imageWidth = 600f,
            imageHeight = 1000f,
        )
        assertEquals(600f, rect.width, 0.5f)
        assertEquals(1000f, rect.height, 0.5f)
        assertEquals(700f, rect.left, 0.5f)
        assertEquals(0f, rect.top, 0.5f)
    }

    @Test
    fun fitRect_letterboxesWidePageInPortraitContainer() {
        val rect = PageImageRectMapper.computeFitRect(
            containerWidth = 1000f,
            containerHeight = 2000f,
            imageWidth = 1000f,
            imageHeight = 500f,
        )
        assertEquals(1000f, rect.width, 0.5f)
        assertEquals(500f, rect.height, 0.5f)
        assertEquals(750f, rect.top, 0.5f)
    }

    @Test
    fun fillWidthRect_scalesWebtoonStripCorrectly() {
        val rect = PageImageRectMapper.computeFillWidthRect(
            containerWidth = 1080f,
            imageWidth = 720f,
            imageHeight = 2400f,
        )
        assertEquals(1080f, rect.width, 0.5f)
        assertEquals(3600f, rect.height, 0.5f)
    }

    @Test
    fun roundTrip_survivesZoomAndPanCameraTransform() {
        val rect = MappedRect(left = 40f, top = 120f, width = 1000f, height = 1500f)
        val viewport = PageImageRectMapper.normalizedToViewport(
            normX = 0.73f,
            normY = 0.41f,
            imageRect = rect,
            viewportWidth = 1080f,
            viewportHeight = 1920f,
            scale = 2.4f,
            translationX = -140f,
            translationY = 220f,
        )
        val back = PageImageRectMapper.viewportToNormalized(
            viewportX = viewport.x,
            viewportY = viewport.y,
            imageRect = rect,
            viewportWidth = 1080f,
            viewportHeight = 1920f,
            scale = 2.4f,
            translationX = -140f,
            translationY = 220f,
        )
        assertNotNull(back)
        assertEquals(0.73f, back!!.x, 0.001f)
        assertEquals(0.41f, back.y, 0.001f)
    }

    @Test
    fun clampStickyPosition_keepsCardInsidePageBounds() {
        val clamped = PageImageRectMapper.clampStickyPosition(xNorm = 0.99f, yNorm = 0.99f, widthNorm = 0.44f)
        assertTrue(clamped.x <= 0.56f)
        assertTrue(clamped.y <= 0.86f)
        assertTrue(clamped.x >= 0.02f)
        assertTrue(clamped.y >= 0.02f)
    }
}
