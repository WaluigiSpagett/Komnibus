package app.komnibus.engine.smartpanel

import app.komnibus.core.model.PanelBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverAndSplashClassifierTest {

    @Test
    fun frontCover_withArtistNameBarcodeAndLogo_isNoZoom() {
        val panels = listOf(
            PanelBox(0.0f, 0.0f, 1.0f, 1.0f, 0, 0.97f),     // Main cover art
            PanelBox(0.04f, 0.84f, 0.45f, 0.96f, 1, 0.62f), // Artist name credit box
            PanelBox(0.76f, 0.82f, 0.96f, 0.96f, 2, 0.58f), // Barcode
            PanelBox(0.03f, 0.02f, 0.20f, 0.14f, 3, 0.55f), // Publisher corner logo
        )
        assertTrue(
            CoverAndSplashClassifier.isCoverOrNoZoomSplash(
                panels = panels,
                pageIndex = 0,
                isDoubleSpread = false,
                bubbleCount = 0,
            ),
        )
    }

    @Test
    fun frontCover_splitIntoMastheadArtAndCredits_isNoZoom() {
        val panels = listOf(
            PanelBox(0.02f, 0.02f, 0.98f, 0.20f, 0, 0.88f), // Title masthead
            PanelBox(0.02f, 0.22f, 0.98f, 0.86f, 1, 0.94f), // Main cover artwork
            PanelBox(0.10f, 0.87f, 0.90f, 0.97f, 2, 0.72f), // Artist/writer credits strip
        )
        assertTrue(
            CoverAndSplashClassifier.isCoverOrNoZoomSplash(
                panels = panels,
                pageIndex = 0,
                isDoubleSpread = false,
                bubbleCount = 0,
            ),
        )
    }

    @Test
    fun coverlessStoryPageOnPageZero_withFivePanels_keepsPanels() {
        val panels = listOf(
            PanelBox(0.03f, 0.02f, 0.48f, 0.32f, 0, 0.93f),
            PanelBox(0.51f, 0.02f, 0.97f, 0.32f, 1, 0.92f),
            PanelBox(0.03f, 0.34f, 0.97f, 0.65f, 2, 0.95f),
            PanelBox(0.03f, 0.67f, 0.48f, 0.97f, 3, 0.91f),
            PanelBox(0.51f, 0.67f, 0.97f, 0.97f, 4, 0.90f),
        )
        assertFalse(
            CoverAndSplashClassifier.isCoverOrNoZoomSplash(
                panels = panels,
                pageIndex = 0,
                isDoubleSpread = false,
                bubbleCount = 0,
            ),
        )
    }

    @Test
    fun interiorVariantCover_withArtistCreditAndBarcode_isNoZoom() {
        val panels = listOf(
            PanelBox(0.02f, 0.02f, 0.96f, 0.96f, 0, 0.95f), // ~0.88 area
            PanelBox(0.05f, 0.82f, 0.45f, 0.94f, 1, 0.65f), // overlapping artist name
            PanelBox(0.75f, 0.80f, 0.95f, 0.95f, 2, 0.60f), // overlapping barcode
        )
        assertTrue(
            CoverAndSplashClassifier.isCoverOrNoZoomSplash(
                panels = panels,
                pageIndex = 22,
                isDoubleSpread = false,
                bubbleCount = 0,
            ),
        )
    }

    @Test
    fun interiorSplitCover_mastheadArtAndCredits_isNoZoom() {
        val panels = listOf(
            PanelBox(0.04f, 0.02f, 0.96f, 0.18f, 0, 0.82f), // Title logo
            PanelBox(0.04f, 0.19f, 0.96f, 0.88f, 1, 0.94f), // Cover art (area ~0.63)
            PanelBox(0.12f, 0.89f, 0.88f, 0.98f, 2, 0.68f), // Artist credits
        )
        assertTrue(
            CoverAndSplashClassifier.isCoverOrNoZoomSplash(
                panels = panels,
                pageIndex = 12,
                isDoubleSpread = false,
                bubbleCount = 0,
            ),
        )
    }

    @Test
    fun minimalistCreditsAndIndiciaPage_isNoZoom() {
        val panels = listOf(
            PanelBox(0.18f, 0.22f, 0.82f, 0.38f, 0, 0.70f), // Title graphic (~0.10 area)
            PanelBox(0.25f, 0.60f, 0.75f, 0.76f, 1, 0.65f), // Creator credit block (~0.08 area)
        )
        assertTrue(
            CoverAndSplashClassifier.isCoverOrNoZoomSplash(
                panels = panels,
                pageIndex = 1,
                isDoubleSpread = false,
                bubbleCount = 0,
            ),
        )
    }

    @Test
    fun silentMultiPanelStoryPages_fromRealCorpus_keepPanels() {
        // Pepper&Carrot E30P01 areas: [0.418, 0.196, 0.126, 0.074, 0.071]
        val e30p01 = listOf(
            PanelBox(0.0f, 0.0f, 1.0f, 0.42f, 0, 0.96f),
            PanelBox(0.25f, 0.43f, 0.77f, 0.81f, 1, 0.96f),
            PanelBox(0.04f, 0.43f, 0.24f, 0.81f, 2, 0.92f),
            PanelBox(0.78f, 0.43f, 0.96f, 0.81f, 3, 0.90f),
            PanelBox(0.04f, 0.83f, 0.96f, 0.97f, 4, 0.91f),
        )
        assertFalse(
            CoverAndSplashClassifier.isCoverOrNoZoomSplash(
                panels = e30p01,
                pageIndex = 1,
                isDoubleSpread = false,
                bubbleCount = 0,
            ),
        )

        // Pepper&Carrot E33P01 areas: [0.372, 0.27, 0.224]
        val e33p01 = listOf(
            PanelBox(0.04f, 0.02f, 0.96f, 0.42f, 0, 0.95f),
            PanelBox(0.04f, 0.44f, 0.96f, 0.67f, 1, 0.95f),
            PanelBox(0.04f, 0.68f, 0.96f, 0.97f, 2, 0.96f),
        )
        assertFalse(
            CoverAndSplashClassifier.isCoverOrNoZoomSplash(
                panels = e33p01,
                pageIndex = 1,
                isDoubleSpread = false,
                bubbleCount = 0,
            ),
        )
    }

    @Test
    fun splashPageWithSpeechBubbles_keepsPanels() {
        val panels = listOf(
            PanelBox(0.02f, 0.02f, 0.98f, 0.98f, 0, 0.95f),
            PanelBox(0.06f, 0.06f, 0.34f, 0.28f, 1, 0.92f),
        )
        assertFalse(
            CoverAndSplashClassifier.isCoverOrNoZoomSplash(
                panels = panels,
                pageIndex = 3,
                isDoubleSpread = false,
                bubbleCount = 2,
            ),
        )
    }

    @Test
    fun wraparoundFrontCover_doublePageSpread_isNoZoom_whileInteriorSpreadKeepsPanels() {
        val coverPanels = listOf(PanelBox(0.0f, 0.0f, 1.0f, 1.0f, 0, 0.95f))
        assertTrue(
            CoverAndSplashClassifier.isCoverOrNoZoomSplash(
                panels = coverPanels,
                pageIndex = 0,
                isDoubleSpread = true,
                bubbleCount = 0,
            ),
        )
        assertFalse(
            CoverAndSplashClassifier.isCoverOrNoZoomSplash(
                panels = coverPanels,
                pageIndex = 4,
                isDoubleSpread = true,
                bubbleCount = 0,
            ),
        )
    }

    @Test
    fun silentStoryPage_withReactionPanelsOverNinePercent_keepsPanels() {
        val panels = listOf(
            PanelBox(0.03f, 0.03f, 0.97f, 0.62f, 0, 0.94f), // 0.55 area establishing shot
            PanelBox(0.03f, 0.64f, 0.33f, 0.97f, 1, 0.92f), // ~0.10 area reaction panel
            PanelBox(0.35f, 0.64f, 0.65f, 0.97f, 2, 0.92f), // ~0.10 area reaction panel
            PanelBox(0.67f, 0.64f, 0.97f, 0.97f, 3, 0.91f), // ~0.10 area reaction panel
        )
        assertFalse(
            CoverAndSplashClassifier.isCoverOrNoZoomSplash(
                panels = panels,
                pageIndex = 2,
                isDoubleSpread = false,
                bubbleCount = 0,
            ),
        )
        assertFalse(
            CoverAndSplashClassifier.isCoverOrNoZoomSplash(
                panels = panels,
                pageIndex = 2,
                isDoubleSpread = false,
                bubbleCount = 0,
                fromCvFallback = true,
            ),
        )
    }

    @Test
    fun singleFullPageBox_plansSingleOverviewStop_forOneTapAdvance() {
        val stops = SmartPanelNavigationPlanner.planStops(
            panels = listOf(PanelBox(0f, 0f, 1f, 1f, orderIndex = 0, confidence = 0.95f)),
            imageWidth = 1024f,
            imageHeight = 1423f,
            viewportWidth = 1080f,
            viewportHeight = 2400f,
        )
        assertEquals(1, stops.size)
        assertEquals(SmartPanelStop.FullPageOverview, stops.single())
    }
}
