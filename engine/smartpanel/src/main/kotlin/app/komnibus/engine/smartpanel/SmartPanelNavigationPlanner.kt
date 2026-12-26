package app.komnibus.engine.smartpanel

import app.komnibus.core.model.PanelBox
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Target camera transform in screen pixels for Smart Panel guided reading.
 */
data class SmartPanelCameraPose(
    val scale: Float,
    val tx: Float,
    val ty: Float,
) {
    companion object {
        val FULL_PAGE = SmartPanelCameraPose(scale = 1f, tx = 0f, ty = 0f)
    }
}

/**
 * A single meaningful tap stop produced by [SmartPanelNavigationPlanner].
 * Consecutive unzoomed or visually identical camera poses are collapsed so users never
 * have to tap multiple times with no camera movement.
 */
sealed interface SmartPanelStop {
    val panelIndex: Int
    val pose: SmartPanelCameraPose

    data object FullPageOverview : SmartPanelStop {
        override val panelIndex: Int = -1
        override val pose: SmartPanelCameraPose = SmartPanelCameraPose.FULL_PAGE
    }

    data class Panel(
        override val panelIndex: Int,
        val box: PanelBox,
        override val pose: SmartPanelCameraPose,
    ) : SmartPanelStop
}

/**
 * Pure navigation result for a single or double tap step in Smart Panel guided mode.
 */
sealed interface SmartPanelStepResult {
    data class MoveStop(val stopIndex: Int) : SmartPanelStepResult
    data class ChangePage(val pageIndex: Int, val startAtLastStop: Boolean) : SmartPanelStepResult
    data object NoOp : SmartPanelStepResult
}

/**
 * Pure-Kotlin Smart Panel navigation planner.
 * Computes the exact Fit-Whole-Panel camera pose for each detected panel and drops
 * consecutive redundant stops (multiple unzoomed panels in a row, unzoomed opening
 * panels already visible in the establishing full-page shot, or stacked panels that
 * clamp to the exact same zoomed camera position).
 */
object SmartPanelNavigationPlanner {

    fun resolveStepNavigation(
        currentPage: Int,
        pageCount: Int,
        stopIndex: Int,
        stopCount: Int,
        delta: Int,
    ): SmartPanelStepResult {
        if (pageCount <= 0 || stopCount <= 0 || delta == 0) return SmartPanelStepResult.NoOp
        val safePage = currentPage.coerceIn(0, pageCount - 1)
        val safeStop = stopIndex.coerceIn(0, stopCount - 1)
        val lastStop = stopCount - 1
        return if (delta < 0) {
            val steps = -delta
            when {
                safeStop - steps >= 0 -> SmartPanelStepResult.MoveStop(safeStop - steps)
                safeStop == 0 -> if (safePage > 0) {
                    SmartPanelStepResult.ChangePage(safePage - 1, startAtLastStop = true)
                } else {
                    SmartPanelStepResult.NoOp
                }
                steps >= 2 && safeStop == 1 && safePage > 0 -> {
                    SmartPanelStepResult.ChangePage(safePage - 1, startAtLastStop = true)
                }
                else -> SmartPanelStepResult.MoveStop(0)
            }
        } else {
            when {
                safeStop + delta <= lastStop -> SmartPanelStepResult.MoveStop(safeStop + delta)
                safeStop == lastStop -> if (safePage + 1 < pageCount) {
                    SmartPanelStepResult.ChangePage(safePage + 1, startAtLastStop = false)
                } else {
                    SmartPanelStepResult.NoOp
                }
                delta >= 2 && safeStop == lastStop - 1 && safePage + 1 < pageCount -> {
                    SmartPanelStepResult.ChangePage(safePage + 1, startAtLastStop = false)
                }
                else -> SmartPanelStepResult.MoveStop(lastStop)
            }
        }
    }

    private const val MIN_ZOOM_THRESHOLD = 1.15f
    private const val UNZOOMED_PAN_TOLERANCE_FRAC = 0.06f
    private const val SAME_POSE_SCALE_RATIO = 1.12f
    private const val SAME_POSE_PAN_TOLERANCE_FRAC = 0.07f

    fun computeCameraPose(
        panel: PanelBox,
        imageWidth: Float,
        imageHeight: Float,
        viewportWidth: Float,
        viewportHeight: Float,
    ): SmartPanelCameraPose {
        val viewW = viewportWidth.coerceAtLeast(1f)
        val viewH = viewportHeight.coerceAtLeast(1f)
        val imgAspect = imageWidth.coerceAtLeast(1f) / imageHeight.coerceAtLeast(1f)
        val viewAspect = viewW / viewH

        val fittedW = if (imgAspect > viewAspect) viewW else viewH * imgAspect
        val fittedH = if (imgAspect > viewAspect) viewW / imgAspect else viewH

        val padW = min(0.016f, panel.width * 0.04f)
        val padH = min(0.014f, panel.height * 0.04f)
        val framedW = ((panel.width + padW * 2f) * fittedW).coerceAtLeast(1f)
        val framedH = ((panel.height + padH * 2f) * fittedH).coerceAtLeast(1f)
        val scale = min((viewW * 0.95f) / framedW, (viewH * 0.90f) / framedH).coerceIn(1f, 3.6f)

        val maxPanX = ((fittedW * scale - viewW) * 0.5f).coerceAtLeast(0f)
        val maxPanY = ((fittedH * scale - viewH) * 0.5f).coerceAtLeast(0f)
        val tx = ((0.5f - panel.centerX) * fittedW * scale).coerceIn(-maxPanX, maxPanX)
        val ty = ((0.5f - panel.centerY) * fittedH * scale).coerceIn(-maxPanY, maxPanY)
        return SmartPanelCameraPose(scale = scale, tx = tx, ty = ty)
    }

    fun isEffectivelyUnzoomed(
        pose: SmartPanelCameraPose,
        viewportWidth: Float,
        viewportHeight: Float,
    ): Boolean {
        val viewW = viewportWidth.coerceAtLeast(1f)
        val viewH = viewportHeight.coerceAtLeast(1f)
        return pose.scale < MIN_ZOOM_THRESHOLD &&
            abs(pose.tx) <= viewW * UNZOOMED_PAN_TOLERANCE_FRAC &&
            abs(pose.ty) <= viewH * UNZOOMED_PAN_TOLERANCE_FRAC
    }

    fun isEffectivelySamePose(
        a: SmartPanelCameraPose,
        b: SmartPanelCameraPose,
        viewportWidth: Float,
        viewportHeight: Float,
    ): Boolean {
        if (isEffectivelyUnzoomed(a, viewportWidth, viewportHeight) &&
            isEffectivelyUnzoomed(b, viewportWidth, viewportHeight)
        ) {
            return true
        }
        val viewW = viewportWidth.coerceAtLeast(1f)
        val viewH = viewportHeight.coerceAtLeast(1f)
        val minScale = min(a.scale, b.scale).coerceAtLeast(1e-4f)
        val maxScale = max(a.scale, b.scale)
        return (maxScale / minScale) < SAME_POSE_SCALE_RATIO &&
            abs(a.tx - b.tx) <= viewW * SAME_POSE_PAN_TOLERANCE_FRAC &&
            abs(a.ty - b.ty) <= viewH * SAME_POSE_PAN_TOLERANCE_FRAC
    }

    fun planStops(
        panels: List<PanelBox>,
        imageWidth: Float,
        imageHeight: Float,
        viewportWidth: Float,
        viewportHeight: Float,
    ): List<SmartPanelStop> {
        if (panels.isEmpty()) return listOf(SmartPanelStop.FullPageOverview)

        val stops = mutableListOf<SmartPanelStop>(SmartPanelStop.FullPageOverview)
        panels.forEachIndexed { idx, box ->
            val rawPose = computeCameraPose(
                panel = box,
                imageWidth = imageWidth,
                imageHeight = imageHeight,
                viewportWidth = viewportWidth,
                viewportHeight = viewportHeight,
            )
            val normalizedPose = if (isEffectivelyUnzoomed(rawPose, viewportWidth, viewportHeight)) {
                SmartPanelCameraPose.FULL_PAGE
            } else {
                rawPose
            }
            if (!isEffectivelySamePose(stops.last().pose, normalizedPose, viewportWidth, viewportHeight)) {
                stops += SmartPanelStop.Panel(
                    panelIndex = idx,
                    box = box,
                    pose = normalizedPose,
                )
            }
        }
        return stops
    }
}
