package app.komnibus.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderTapZoneTest {

    @Test
    fun `standard tap zones map left right and center in LTR and RTL`() {
        assertEquals(ReaderTapAction.PREV, resolveReaderTapAction(0.15f, 0.5f, isRtl = false, mode = ReaderTapZoneMode.STANDARD))
        assertEquals(ReaderTapAction.NEXT, resolveReaderTapAction(0.85f, 0.5f, isRtl = false, mode = ReaderTapZoneMode.STANDARD))
        assertEquals(ReaderTapAction.TOGGLE_HUD, resolveReaderTapAction(0.50f, 0.5f, isRtl = false, mode = ReaderTapZoneMode.STANDARD))

        assertEquals(ReaderTapAction.NEXT, resolveReaderTapAction(0.15f, 0.5f, isRtl = true, mode = ReaderTapZoneMode.STANDARD))
        assertEquals(ReaderTapAction.PREV, resolveReaderTapAction(0.85f, 0.5f, isRtl = true, mode = ReaderTapZoneMode.STANDARD))
    }

    @Test
    fun `edge only tap zones widen center HUD toggle area`() {
        assertEquals(ReaderTapAction.TOGGLE_HUD, resolveReaderTapAction(0.24f, 0.5f, isRtl = false, mode = ReaderTapZoneMode.EDGE_ONLY))
        assertEquals(ReaderTapAction.PREV, resolveReaderTapAction(0.10f, 0.5f, isRtl = false, mode = ReaderTapZoneMode.EDGE_ONLY))
        assertEquals(ReaderTapAction.NEXT, resolveReaderTapAction(0.90f, 0.5f, isRtl = false, mode = ReaderTapZoneMode.EDGE_ONLY))
    }

    @Test
    fun `L shaped and disabled tap zones behave accurately`() {
        assertEquals(ReaderTapAction.PREV, resolveReaderTapAction(0.50f, 0.15f, isRtl = false, mode = ReaderTapZoneMode.L_SHAPED))
        assertEquals(ReaderTapAction.NEXT, resolveReaderTapAction(0.60f, 0.85f, isRtl = false, mode = ReaderTapZoneMode.L_SHAPED))
        assertEquals(ReaderTapAction.TOGGLE_HUD, resolveReaderTapAction(0.50f, 0.50f, isRtl = false, mode = ReaderTapZoneMode.L_SHAPED))

        assertEquals(ReaderTapAction.TOGGLE_HUD, resolveReaderTapAction(0.05f, 0.5f, isRtl = false, mode = ReaderTapZoneMode.DISABLED))
        assertEquals(ReaderTapAction.TOGGLE_HUD, resolveReaderTapAction(0.95f, 0.5f, isRtl = true, mode = ReaderTapZoneMode.DISABLED))
    }
}
