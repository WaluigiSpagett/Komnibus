package app.komnibus.engine.notes

import app.komnibus.core.model.InkPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InkStrokeGeometryTest {

    @Test
    fun singlePointTap_finalizesAsCompatDotAndDetectsAsDot() {
        val finalized = InkStrokeGeometry.finalizeStrokePoints(listOf(InkPoint(0.5f, 0.5f)))
        assertEquals(2, finalized.size)
        assertEquals(InkPoint(0.5f, 0.5f), finalized[0])
        assertEquals(0.5f + InkStrokeGeometry.DOT_COMPAT_EPSILON, finalized[1].x, 1e-6f)
        assertEquals(0.5f, finalized[1].y, 1e-6f)

        assertTrue(InkStrokeGeometry.isDotStroke(finalized, 220f, 128f))
        assertTrue(InkStrokeGeometry.isDotStroke(finalized, 360f, 170f))
        assertTrue(InkStrokeGeometry.isDotStroke(finalized, 160f, 84f))
    }

    @Test
    fun duplicatePointTap_collapsesToCompatDot() {
        val pt = InkPoint(0.25f, 0.75f)
        val finalized = InkStrokeGeometry.finalizeStrokePoints(listOf(pt, pt, pt))
        assertEquals(2, finalized.size)
        assertEquals(pt, finalized[0])
        assertEquals(pt.x + InkStrokeGeometry.DOT_COMPAT_EPSILON, finalized[1].x, 1e-6f)
        assertTrue(InkStrokeGeometry.isDotStroke(finalized, 220f, 128f))
    }

    @Test
    fun tinyNibJitterTap_finalizesAsDotAndDetectsAsDot() {
        // ~0.5px jitter on a 240px canvas -> normalized delta ~0.00208
        val raw = listOf(
            InkPoint(0.4f, 0.4f),
            InkPoint(0.401f, 0.401f),
            InkPoint(0.4005f, 0.4015f),
        )
        val finalized = InkStrokeGeometry.finalizeStrokePoints(raw)
        assertEquals(2, finalized.size)
        assertEquals(InkPoint(0.4f, 0.4f), finalized[0])
        assertTrue(InkStrokeGeometry.isDotStroke(finalized, 240f, 128f))
    }

    @Test
    fun rightEdgeDot_staysClampedWithinBounds() {
        val finalized = InkStrokeGeometry.finalizeStrokePoints(listOf(InkPoint(1.2f, -0.1f)))
        assertEquals(2, finalized.size)
        assertEquals(InkPoint(1.0f, 0.0f), finalized[0])
        assertEquals(1.0f - InkStrokeGeometry.DOT_COMPAT_EPSILON, finalized[1].x, 1e-6f)
        assertEquals(0.0f, finalized[1].y, 1e-6f)
        assertTrue(finalized.all { it.x in 0f..1f && it.y in 0f..1f })
    }

    @Test
    fun realShortStroke_preservedAndNotClassifiedAsDot() {
        // ~10px stroke on a 240px canvas -> normalized delta ~0.0417
        val raw = listOf(
            InkPoint(0.50f, 0.50f),
            InkPoint(0.52f, 0.52f),
            InkPoint(0.53f, 0.54f),
        )
        val finalized = InkStrokeGeometry.finalizeStrokePoints(raw)
        assertEquals(raw, finalized)
        assertFalse(InkStrokeGeometry.isDotStroke(finalized, 240f, 128f))
    }

    @Test
    fun longerStroke_deduplicatesExactConsecutiveDuplicates() {
        val raw = listOf(
            InkPoint(0.1f, 0.1f),
            InkPoint(0.1f, 0.1f),
            InkPoint(0.2f, 0.2f),
            InkPoint(0.2f, 0.2f),
            InkPoint(0.3f, 0.25f),
            InkPoint(0.3f, 0.25f),
        )
        val finalized = InkStrokeGeometry.finalizeStrokePoints(raw)
        assertEquals(
            listOf(
                InkPoint(0.1f, 0.1f),
                InkPoint(0.2f, 0.2f),
                InkPoint(0.3f, 0.25f),
            ),
            finalized,
        )
        assertFalse(InkStrokeGeometry.isDotStroke(finalized, 240f, 128f))
    }

    @Test
    fun emptyPoints_handledSafely() {
        assertTrue(InkStrokeGeometry.finalizeStrokePoints(emptyList()).isEmpty())
        assertFalse(InkStrokeGeometry.isDotStroke(emptyList(), 220f, 128f))
        assertEquals(0f, InkStrokeGeometry.totalNormalizedLength(emptyList()), 1e-6f)
        assertEquals(0f, InkStrokeGeometry.totalPixelLength(listOf(InkPoint(0.5f, 0.5f)), 220f, 128f), 1e-6f)
    }

    @Test
    fun appendPointIfDistinct_clampsAndFiltersSubThresholdDuplicates() {
        val buffer = mutableListOf<InkPoint>()
        InkStrokeGeometry.appendPointIfDistinct(buffer, InkPoint(-0.2f, 0.5f))
        assertEquals(listOf(InkPoint(0f, 0.5f)), buffer)

        // Exact duplicate ignored
        InkStrokeGeometry.appendPointIfDistinct(buffer, InkPoint(0f, 0.5f))
        assertEquals(1, buffer.size)

        // Tiny delta < default 0.0005f ignored
        InkStrokeGeometry.appendPointIfDistinct(buffer, InkPoint(0.0002f, 0.5f))
        assertEquals(1, buffer.size)

        // Genuine tiny movement >= 0.0005f kept
        InkStrokeGeometry.appendPointIfDistinct(buffer, InkPoint(0.001f, 0.5f))
        assertEquals(2, buffer.size)
        assertEquals(InkPoint(0.001f, 0.5f), buffer[1])
    }
}
