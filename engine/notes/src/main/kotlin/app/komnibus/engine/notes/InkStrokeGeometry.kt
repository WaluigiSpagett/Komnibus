package app.komnibus.engine.notes

import app.komnibus.core.model.InkPoint
import kotlin.math.hypot

/**
 * Pure-Kotlin geometry utilities for normalizing, classifying, and finalizing
 * stylus/finger ink strokes so dots, punctuation, and short ticks are captured
 * and rendered consistently across all canvas sizes and older sync clients.
 */
object InkStrokeGeometry {
    const val DOT_MAX_NORMALIZED_LENGTH = 0.0045f
    const val DOT_MAX_PIXEL_LENGTH = 2.5f
    const val DOT_COMPAT_EPSILON = 0.002f
    const val DEFAULT_MIN_NORMALIZED_DELTA = 0.0005f

    fun clampPoint(point: InkPoint): InkPoint = InkPoint(
        x = point.x.coerceIn(0f, 1f),
        y = point.y.coerceIn(0f, 1f),
    )

    fun totalNormalizedLength(points: List<InkPoint>): Float {
        if (points.size < 2) return 0f
        var length = 0f
        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val curr = points[i]
            length += hypot(curr.x - prev.x, curr.y - prev.y)
        }
        return length
    }

    fun totalPixelLength(
        points: List<InkPoint>,
        canvasWidthPx: Float,
        canvasHeightPx: Float,
    ): Float {
        if (points.size < 2) return 0f
        var length = 0f
        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val curr = points[i]
            length += hypot(
                (curr.x - prev.x) * canvasWidthPx,
                (curr.y - prev.y) * canvasHeightPx,
            )
        }
        return length
    }

    fun isDotStroke(
        points: List<InkPoint>,
        canvasWidthPx: Float,
        canvasHeightPx: Float,
    ): Boolean {
        if (points.isEmpty()) return false
        if (points.size == 1) return true
        return totalPixelLength(points, canvasWidthPx, canvasHeightPx) < DOT_MAX_PIXEL_LENGTH
    }

    /**
     * Clamps all coordinates to 0f..1f, removes exact consecutive duplicates, and
     * encodes single-point or sub-threshold tap dots as a 2-point backward-compatible
     * stroke so older v1.3.x partner devices still render them while v1.3.5+ renders
     * a crisp filled circle via [isDotStroke].
     */
    fun finalizeStrokePoints(rawPoints: List<InkPoint>): List<InkPoint> {
        if (rawPoints.isEmpty()) return emptyList()
        val deduped = ArrayList<InkPoint>(rawPoints.size)
        for (raw in rawPoints) {
            val clamped = clampPoint(raw)
            val prev = deduped.lastOrNull()
            if (prev == null || prev.x != clamped.x || prev.y != clamped.y) {
                deduped.add(clamped)
            }
        }
        if (deduped.size == 1 || totalNormalizedLength(deduped) < DOT_MAX_NORMALIZED_LENGTH) {
            val origin = deduped.first()
            val compatX = if (origin.x <= 1f - DOT_COMPAT_EPSILON) {
                origin.x + DOT_COMPAT_EPSILON
            } else {
                origin.x - DOT_COMPAT_EPSILON
            }
            return listOf(origin, InkPoint(x = compatX, y = origin.y))
        }
        return deduped
    }

    fun appendPointIfDistinct(
        points: MutableList<InkPoint>,
        candidate: InkPoint,
        minNormalizedDelta: Float = DEFAULT_MIN_NORMALIZED_DELTA,
    ) {
        val clamped = clampPoint(candidate)
        val prev = points.lastOrNull()
        if (prev == null || hypot(clamped.x - prev.x, clamped.y - prev.y) >= minNormalizedDelta) {
            points.add(clamped)
        }
    }
}
