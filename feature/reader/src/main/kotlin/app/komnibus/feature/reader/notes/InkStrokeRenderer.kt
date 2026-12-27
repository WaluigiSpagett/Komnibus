package app.komnibus.feature.reader.notes

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.PointerType
import app.komnibus.core.model.InkPoint
import app.komnibus.core.model.InkStroke
import app.komnibus.engine.notes.InkStrokeGeometry

internal fun DrawScope.drawInkStroke(
    stroke: InkStroke,
    strokeWidthPx: Float,
) {
    drawInkPoints(
        points = stroke.points,
        color = Color(stroke.colorHex),
        strokeWidthPx = strokeWidthPx,
    )
}

internal fun DrawScope.drawInkPoints(
    points: List<InkPoint>,
    color: Color,
    strokeWidthPx: Float,
) {
    if (points.isEmpty()) return
    val w = size.width
    val h = size.height
    if (InkStrokeGeometry.isDotStroke(points, w, h)) {
        val origin = points.first()
        drawCircle(
            color = color,
            radius = strokeWidthPx * 0.55f,
            center = Offset(origin.x * w, origin.y * h),
        )
        return
    }
    val path = Path().apply {
        moveTo(points.first().x * w, points.first().y * h)
        if (points.size == 2) {
            lineTo(points[1].x * w, points[1].y * h)
        } else {
            for (i in 1 until points.lastIndex) {
                val curr = points[i]
                val next = points[i + 1]
                val cx = curr.x * w
                val cy = curr.y * h
                val midX = (cx + next.x * w) * 0.5f
                val midY = (cy + next.y * h) * 0.5f
                quadraticTo(cx, cy, midX, midY)
            }
            val last = points.last()
            lineTo(last.x * w, last.y * h)
        }
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}

/**
 * Zero-touchSlop ink drawing gesture handler supporting:
 * - Immediate dot/tap & short-stroke capture without Compose touchSlop filtering
 * - Batched `historical` sample capture for high-rate (120-240Hz) styluses
 * - Concurrent palm rejection (stylus can start drawing even while a palm rests first)
 * - Eraser tip support
 */
@OptIn(ExperimentalComposeUiApi::class)
internal suspend fun PointerInputScope.detectInkDrawing(
    stylusOnly: Boolean,
    onActivePointsChanged: (List<InkPoint>) -> Unit,
    onStrokeCommitted: (List<InkPoint>) -> Unit,
    onEraseLastStroke: () -> Unit,
) {
    fun appendSamples(
        buffer: MutableList<InkPoint>,
        change: PointerInputChange,
        widthPx: Float,
        heightPx: Float,
    ) {
        val hist = change.historical
        for (i in hist.indices) {
            val pos = hist[i].position
            InkStrokeGeometry.appendPointIfDistinct(
                buffer,
                InkPoint(x = pos.x / widthPx, y = pos.y / heightPx),
            )
        }
        InkStrokeGeometry.appendPointIfDistinct(
            buffer,
            InkPoint(x = change.position.x / widthPx, y = change.position.y / heightPx),
        )
    }

    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        down.consume()

        val w = size.width.toFloat().coerceAtLeast(1f)
        val h = size.height.toFloat().coerceAtLeast(1f)

        var activePointerId: PointerId? = null
        var activeIsStylus = false
        var activeEraserId: PointerId? = null
        val buffer = mutableListOf<InkPoint>()

        when {
            down.type == PointerType.Eraser -> {
                onEraseLastStroke()
                activeEraserId = down.id
            }
            down.type == PointerType.Stylus -> {
                activePointerId = down.id
                activeIsStylus = true
                appendSamples(buffer, down, w, h)
                onActivePointsChanged(buffer.toList())
            }
            !stylusOnly -> {
                activePointerId = down.id
                activeIsStylus = false
                appendSamples(buffer, down, w, h)
                onActivePointsChanged(buffer.toList())
            }
            else -> {
                // Palm resting first in stylus-only mode: keep looping so a stylus touchdown still draws.
            }
        }

        try {
            while (true) {
                val event = awaitPointerEvent()
                event.changes.forEach { it.consume() }

                if (activeEraserId != null) {
                    val eraserChange = event.changes.firstOrNull { it.id == activeEraserId }
                    if (eraserChange == null || !eraserChange.pressed) {
                        activeEraserId = null
                    }
                }

                if (activePointerId != null) {
                    val upgradedStylus = if (!activeIsStylus) {
                        event.changes.firstOrNull {
                            it.type == PointerType.Stylus && it.pressed && !it.previousPressed
                        }
                    } else {
                        null
                    }
                    if (upgradedStylus != null) {
                        // Discard accidental palm stroke and switch cleanly to the stylus.
                        buffer.clear()
                        onActivePointsChanged(emptyList())
                        activePointerId = upgradedStylus.id
                        activeIsStylus = true
                        appendSamples(buffer, upgradedStylus, w, h)
                        onActivePointsChanged(buffer.toList())
                    } else {
                        val change = event.changes.firstOrNull { it.id == activePointerId }
                        if (change != null) {
                            appendSamples(buffer, change, w, h)
                            if (!change.pressed) {
                                val finalized = InkStrokeGeometry.finalizeStrokePoints(buffer)
                                if (finalized.isNotEmpty()) {
                                    onStrokeCommitted(finalized)
                                }
                                buffer.clear()
                                onActivePointsChanged(emptyList())
                                activePointerId = null
                            } else {
                                onActivePointsChanged(buffer.toList())
                            }
                        } else {
                            if (buffer.isNotEmpty()) {
                                val finalized = InkStrokeGeometry.finalizeStrokePoints(buffer)
                                if (finalized.isNotEmpty()) {
                                    onStrokeCommitted(finalized)
                                }
                                buffer.clear()
                                onActivePointsChanged(emptyList())
                            }
                            activePointerId = null
                        }
                    }
                }

                if (activePointerId == null && activeEraserId == null) {
                    val eraser = event.changes.firstOrNull {
                        it.type == PointerType.Eraser && it.pressed && !it.previousPressed
                    } ?: event.changes.firstOrNull {
                        it.type == PointerType.Eraser && it.pressed
                    }
                    if (eraser != null) {
                        onEraseLastStroke()
                        activeEraserId = eraser.id
                    } else {
                        val stylus = event.changes.firstOrNull {
                            it.type == PointerType.Stylus && it.pressed && !it.previousPressed
                        } ?: event.changes.firstOrNull {
                            it.type == PointerType.Stylus && it.pressed
                        }
                        if (stylus != null) {
                            activePointerId = stylus.id
                            activeIsStylus = true
                            appendSamples(buffer, stylus, w, h)
                            onActivePointsChanged(buffer.toList())
                        }
                    }
                }

                if (event.changes.none { it.pressed }) {
                    break
                }
            }
        } finally {
            if (buffer.isNotEmpty()) {
                val finalized = InkStrokeGeometry.finalizeStrokePoints(buffer)
                if (finalized.isNotEmpty()) {
                    onStrokeCommitted(finalized)
                }
                buffer.clear()
                onActivePointsChanged(emptyList())
            }
        }
    }
}
