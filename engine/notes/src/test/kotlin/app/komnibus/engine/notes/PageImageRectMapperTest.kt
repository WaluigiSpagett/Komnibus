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

    @Test
    fun spreadViewportToPageNormalized_mapsSameComicPointIdenticallyAcrossFourDevices() {
        val comicW = 1200
        val comicH = 1800
        val targetNorm = NormalizedPoint(0.35f, 0.25f)

        data class DeviceSpec(
            val label: String,
            val vw: Float,
            val vh: Float,
            val pages: List<Int>,
            val targetSlot: Int,
            val gapPx: Float,
            val scale: Float = 1f,
            val tx: Float = 0f,
            val ty: Float = 0f,
        )

        val devices = listOf(
            DeviceSpec("20:9 phone", 1080f, 2400f, listOf(0), 0, 0f),
            DeviceSpec("16:9 phone", 720f, 1280f, listOf(0), 0, 0f),
            DeviceSpec("portrait tablet", 1600f, 2560f, listOf(0), 0, 0f),
            DeviceSpec("landscape 2-page spread w/ hinge", 2560f, 1600f, listOf(0, 1), 1, 24f),
            DeviceSpec("zoomed 20:9 phone", 1080f, 2400f, listOf(0), 0, 0f, scale = 2.2f, tx = -120f, ty = 180f),
        )

        for (d in devices) {
            val slot = PageImageRectMapper.spreadSlotRect(d.vw, d.vh, d.pages.size, d.targetSlot, d.gapPx)
            val fit = PageImageRectMapper.computeFitRect(slot.width, slot.height, comicW.toFloat(), comicH.toFloat())
            val baseX = slot.left + fit.left + targetNorm.x * fit.width
            val baseY = slot.top + fit.top + targetNorm.y * fit.height
            val cx = d.vw * 0.5f
            val cy = d.vh * 0.5f
            val vpX = cx + (baseX - cx) * d.scale + d.tx
            val vpY = cy + (baseY - cy) * d.scale + d.ty

            val mapped = PageImageRectMapper.spreadViewportToPageNormalized(
                viewportX = vpX,
                viewportY = vpY,
                containerWidth = d.vw,
                containerHeight = d.vh,
                visualPageIndices = d.pages,
                dimensionsByPage = d.pages.associateWith { comicW to comicH },
                gapPx = d.gapPx,
                scale = d.scale,
                translationX = d.tx,
                translationY = d.ty,
            )
            assertNotNull("Expected mapped point for ${d.label}", mapped)
            assertEquals("Wrong page index for ${d.label}", d.pages[d.targetSlot], mapped!!.first)
            assertEquals("X mismatch for ${d.label}", targetNorm.x, mapped.second.x, 0.002f)
            assertEquals("Y mismatch for ${d.label}", targetNorm.y, mapped.second.y, 0.002f)
        }
    }

    @Test
    fun computeStickyCardRect_staysProportionalAndInsideImageRectAcrossDevices() {
        val viewports = listOf(1080f to 2400f, 720f to 1280f, 1600f to 2560f, 1268f to 1600f)
        val rects = viewports.map { (vw, vh) ->
            val fit = PageImageRectMapper.computeFitRect(vw, vh, 1200f, 1800f)
            fit to PageImageRectMapper.computeStickyCardRect(
                xNorm = 0.25f,
                yNorm = 0.40f,
                widthNorm = 0.44f,
                imageRect = fit,
                measuredHeightPx = fit.height * 0.12f,
                minWidthPx = 120f,
                insetPx = 2f,
            )
        }
        val firstNormLeft = (rects[0].second.left - rects[0].first.left) / rects[0].first.width
        val firstNormTop = (rects[0].second.top - rects[0].first.top) / rects[0].first.height
        val firstNormW = rects[0].second.width / rects[0].first.width
        for ((fit, card) in rects) {
            assertEquals(firstNormLeft, (card.left - fit.left) / fit.width, 0.002f)
            assertEquals(firstNormTop, (card.top - fit.top) / fit.height, 0.002f)
            assertEquals(firstNormW, card.width / fit.width, 0.002f)
            assertTrue(card.left >= fit.left && card.right <= fit.right)
            assertTrue(card.top >= fit.top && card.bottom <= fit.bottom)
        }

        // Verify bottom-right edge clamping stays strictly inside imageRect even at (0.99, 0.99)
        val tallFit = PageImageRectMapper.computeFitRect(1080f, 2400f, 1200f, 1800f)
        val edgeCard = PageImageRectMapper.computeStickyCardRect(
            xNorm = 0.99f,
            yNorm = 0.99f,
            widthNorm = 0.44f,
            imageRect = tallFit,
            measuredHeightPx = 220f,
            minWidthPx = 180f,
            insetPx = 4f,
        )
        assertTrue(edgeCard.right <= tallFit.right - 3.5f)
        assertTrue(edgeCard.bottom <= tallFit.bottom - 3.5f)
    }

    @Test
    fun webtoonViewportToPageNormalized_invertsHorizontalZoomAndScrollOffset() {
        val containerW = 1080f
        val itemOffsetY = -400f
        val itemH = 2000f
        val scale = 2.0f
        val tx = -200f
        val targetX = 0.70f
        val baseX = targetX * containerW
        val vpX = containerW * 0.5f + (baseX - containerW * 0.5f) * scale + tx
        val vpY = itemOffsetY + 0.30f * itemH

        val mapped = PageImageRectMapper.webtoonViewportToPageNormalized(
            viewportX = vpX,
            viewportY = vpY,
            containerWidth = containerW,
            itemOffsetY = itemOffsetY,
            itemHeightPx = itemH,
            scale = scale,
            translationX = tx,
        )
        assertEquals(0.70f, mapped.x, 0.002f)
        assertEquals(0.30f, mapped.y, 0.002f)
    }
}
