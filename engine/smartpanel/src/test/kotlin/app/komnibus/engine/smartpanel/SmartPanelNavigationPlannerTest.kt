package app.komnibus.engine.smartpanel

import app.komnibus.core.model.PanelBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartPanelNavigationPlannerTest {

    @Test
    fun `collapses multiple consecutive unzoomed full-width panels on portrait phone to single overview stop`() {
        val panels = listOf(
            PanelBox(0.03f, 0.03f, 0.97f, 0.32f, orderIndex = 0),
            PanelBox(0.03f, 0.35f, 0.97f, 0.64f, orderIndex = 1),
            PanelBox(0.03f, 0.67f, 0.97f, 0.96f, orderIndex = 2),
        )
        val stops = SmartPanelNavigationPlanner.planStops(
            panels = panels,
            imageWidth = 1000f,
            imageHeight = 1400f,
            viewportWidth = 1080f,
            viewportHeight = 2400f,
        )
        assertEquals("Should not require 3 dead taps when none of the wide panels zoom", 1, stops.size)
        assertTrue(stops[0] is SmartPanelStop.FullPageOverview)
    }

    @Test
    fun `skips unzoomed opener and merges consecutive unzoomed footer panels while keeping zoomed middle panels`() {
        val panels = listOf(
            PanelBox(0.03f, 0.03f, 0.97f, 0.24f, orderIndex = 0), // Wide top (unzoomed)
            PanelBox(0.03f, 0.26f, 0.48f, 0.56f, orderIndex = 1), // Mid left (zoomed)
            PanelBox(0.52f, 0.26f, 0.97f, 0.56f, orderIndex = 2), // Mid right (zoomed)
            PanelBox(0.03f, 0.59f, 0.97f, 0.77f, orderIndex = 3), // Wide bottom 1 (zoom-out to full)
            PanelBox(0.03f, 0.79f, 0.97f, 0.97f, orderIndex = 4), // Wide bottom 2 (same full view -> skip!)
        )
        val stops = SmartPanelNavigationPlanner.planStops(
            panels = panels,
            imageWidth = 1000f,
            imageHeight = 1400f,
            viewportWidth = 1080f,
            viewportHeight = 2400f,
        )
        // Expected: Overview, Panel(1), Panel(2), Panel(3 as FULL_PAGE)
        assertEquals(4, stops.size)
        assertTrue(stops[0] is SmartPanelStop.FullPageOverview)
        assertEquals(1, stops[1].panelIndex)
        assertEquals(2, stops[2].panelIndex)
        assertEquals(3, stops[3].panelIndex)
        assertEquals(SmartPanelCameraPose.FULL_PAGE, stops[3].pose)
    }

    @Test
    fun `collapses identical-camera stacked wide panels on page 2 of double-page spread in portrait`() {
        val panels = listOf(
            // Page 1 (left half): 2x2 grid -> 4 distinct zoomed stops
            PanelBox(0.02f, 0.04f, 0.24f, 0.48f, orderIndex = 0),
            PanelBox(0.26f, 0.04f, 0.48f, 0.48f, orderIndex = 1),
            PanelBox(0.02f, 0.52f, 0.24f, 0.96f, orderIndex = 2),
            PanelBox(0.26f, 0.52f, 0.48f, 0.96f, orderIndex = 3),
            // Page 2 (right half): 3 stacked full-page-width panels (same ~1.9x zoom, clamped tx/ty=0!)
            PanelBox(0.52f, 0.04f, 0.98f, 0.32f, orderIndex = 4),
            PanelBox(0.52f, 0.36f, 0.98f, 0.64f, orderIndex = 5),
            PanelBox(0.52f, 0.68f, 0.98f, 0.96f, orderIndex = 6),
        )
        val stops = SmartPanelNavigationPlanner.planStops(
            panels = panels,
            imageWidth = 2000f,
            imageHeight = 1400f,
            viewportWidth = 1080f,
            viewportHeight = 2400f,
        )
        val page2Stops = stops.filter { it.panelIndex >= 4 }
        assertEquals(
            "3 stacked wide panels on Page 2 produce the exact same camera pose and must collapse to 1 stop",
            1,
            page2Stops.size,
        )
        // Page 1's 4 quadrants should all remain distinct stops
        assertEquals(4, stops.count { it.panelIndex in 0..3 })
    }

    @Test
    fun `keeps all 4 distinct zoomed stops on page 2 of double-page spread with 2x2 grid`() {
        val panels = listOf(
            PanelBox(0.02f, 0.04f, 0.48f, 0.96f, orderIndex = 0),
            PanelBox(0.52f, 0.04f, 0.74f, 0.48f, orderIndex = 1),
            PanelBox(0.76f, 0.04f, 0.98f, 0.48f, orderIndex = 2),
            PanelBox(0.52f, 0.52f, 0.74f, 0.96f, orderIndex = 3),
            PanelBox(0.76f, 0.52f, 0.98f, 0.96f, orderIndex = 4),
        )
        val stops = SmartPanelNavigationPlanner.planStops(
            panels = panels,
            imageWidth = 2000f,
            imageHeight = 1400f,
            viewportWidth = 1080f,
            viewportHeight = 2400f,
        )
        assertEquals(4, stops.count { it.panelIndex in 1..4 })
    }

    @Test
    fun `keeps distinct vertical stops on tall narrow webtoon strip where camera actually pans`() {
        val panels = listOf(
            PanelBox(0.05f, 0.02f, 0.95f, 0.30f, orderIndex = 0),
            PanelBox(0.05f, 0.35f, 0.95f, 0.65f, orderIndex = 1),
            PanelBox(0.05f, 0.70f, 0.95f, 0.98f, orderIndex = 2),
        )
        val stops = SmartPanelNavigationPlanner.planStops(
            panels = panels,
            imageWidth = 800f,
            imageHeight = 2800f,
            viewportWidth = 1080f,
            viewportHeight = 2400f,
        )
        assertEquals(4, stops.size) // Overview + 3 genuinely zoomed/panned stops
    }

    @Test
    fun `skips redundant unzoomed stop on landscape tablet with tall side-by-side panels`() {
        val panels = listOf(
            PanelBox(0.04f, 0.04f, 0.48f, 0.96f, orderIndex = 0),
            PanelBox(0.52f, 0.04f, 0.96f, 0.96f, orderIndex = 1),
        )
        val stops = SmartPanelNavigationPlanner.planStops(
            panels = panels,
            imageWidth = 2000f,
            imageHeight = 1400f,
            viewportWidth = 2400f,
            viewportHeight = 1600f,
        )
        // Left panel zooms slightly (~1.9x? wait: 2400/(0.44*2000) ~ 2.16x so keep both if zoomed!)
        // Verify consecutive stops NEVER share an effectively identical camera pose
        for (i in 1 until stops.size) {
            assertTrue(
                "Consecutive stops $i-1 and $i must differ in camera pose",
                !SmartPanelNavigationPlanner.isEffectivelySamePose(
                    stops[i - 1].pose,
                    stops[i].pose,
                    2400f,
                    1600f,
                ),
            )
        }
    }

    @Test
    fun `resolveStepNavigation handles single and double backward and forward taps across page boundaries`() {
        // Single backward tap: panel 2 -> panel 1 -> overview 0 -> prev page (startAtLastStop = true)
        assertEquals(
            SmartPanelStepResult.MoveStop(1),
            SmartPanelNavigationPlanner.resolveStepNavigation(currentPage = 1, pageCount = 3, stopIndex = 2, stopCount = 3, delta = -1),
        )
        assertEquals(
            SmartPanelStepResult.MoveStop(0),
            SmartPanelNavigationPlanner.resolveStepNavigation(currentPage = 1, pageCount = 3, stopIndex = 1, stopCount = 3, delta = -1),
        )
        assertEquals(
            SmartPanelStepResult.ChangePage(0, startAtLastStop = true),
            SmartPanelNavigationPlanner.resolveStepNavigation(currentPage = 1, pageCount = 3, stopIndex = 0, stopCount = 3, delta = -1),
        )
        assertEquals(
            SmartPanelStepResult.NoOp,
            SmartPanelNavigationPlanner.resolveStepNavigation(currentPage = 0, pageCount = 3, stopIndex = 0, stopCount = 3, delta = -1),
        )

        // Rapid double backward tap: panel 2 -> overview 0; panel 1 -> prev page; page 0 stop 0 -> NoOp
        assertEquals(
            SmartPanelStepResult.MoveStop(0),
            SmartPanelNavigationPlanner.resolveStepNavigation(currentPage = 1, pageCount = 3, stopIndex = 2, stopCount = 3, delta = -2),
        )
        assertEquals(
            SmartPanelStepResult.ChangePage(0, startAtLastStop = true),
            SmartPanelNavigationPlanner.resolveStepNavigation(currentPage = 1, pageCount = 3, stopIndex = 1, stopCount = 3, delta = -2),
        )
        assertEquals(
            SmartPanelStepResult.NoOp,
            SmartPanelNavigationPlanner.resolveStepNavigation(currentPage = 0, pageCount = 3, stopIndex = 0, stopCount = 3, delta = -2),
        )

        // Forward single and double taps across stop and page boundaries
        assertEquals(
            SmartPanelStepResult.MoveStop(1),
            SmartPanelNavigationPlanner.resolveStepNavigation(currentPage = 0, pageCount = 3, stopIndex = 0, stopCount = 3, delta = 1),
        )
        assertEquals(
            SmartPanelStepResult.ChangePage(1, startAtLastStop = false),
            SmartPanelNavigationPlanner.resolveStepNavigation(currentPage = 0, pageCount = 3, stopIndex = 2, stopCount = 3, delta = 1),
        )
        assertEquals(
            SmartPanelStepResult.ChangePage(1, startAtLastStop = false),
            SmartPanelNavigationPlanner.resolveStepNavigation(currentPage = 0, pageCount = 3, stopIndex = 1, stopCount = 3, delta = 2),
        )
        assertEquals(
            SmartPanelStepResult.NoOp,
            SmartPanelNavigationPlanner.resolveStepNavigation(currentPage = 2, pageCount = 3, stopIndex = 2, stopCount = 3, delta = 2),
        )
    }
}
