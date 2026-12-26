package app.komnibus.engine.notes

data class NormalizedPoint(val x: Float, val y: Float)

data class MappedRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height

    fun contains(px: Float, py: Float): Boolean =
        px in left..right && py in top..bottom
}

/**
 * Pure-Kotlin coordinate mapper translating normalized page-image coordinates (0f..1f)
 * to viewport coordinates (and back) across Single Page Fit, 2-Page Spreads, Webtoon FillWidth,
 * pinch-zoom/pan, and Smart Panel camera transforms.
 */
object PageImageRectMapper {

    /**
     * Computes the exact rendered rect of a bitmap inside a container using `ContentScale.Fit`.
     */
    fun computeFitRect(
        containerWidth: Float,
        containerHeight: Float,
        imageWidth: Float,
        imageHeight: Float,
    ): MappedRect {
        if (containerWidth <= 0f || containerHeight <= 0f || imageWidth <= 0f || imageHeight <= 0f) {
            return MappedRect(0f, 0f, containerWidth.coerceAtLeast(0f), containerHeight.coerceAtLeast(0f))
        }
        val imageAspect = imageWidth / imageHeight
        val containerAspect = containerWidth / containerHeight
        return if (imageAspect > containerAspect) {
            val w = containerWidth
            val h = w / imageAspect
            MappedRect(left = 0f, top = (containerHeight - h) * 0.5f, width = w, height = h)
        } else {
            val h = containerHeight
            val w = h * imageAspect
            MappedRect(left = (containerWidth - w) * 0.5f, top = 0f, width = w, height = h)
        }
    }

    /**
     * Computes the rendered rect for a Webtoon vertical strip using `ContentScale.FillWidth`.
     */
    fun computeFillWidthRect(
        containerWidth: Float,
        imageWidth: Float,
        imageHeight: Float,
    ): MappedRect {
        if (containerWidth <= 0f || imageWidth <= 0f || imageHeight <= 0f) {
            return MappedRect(0f, 0f, containerWidth.coerceAtLeast(0f), 0f)
        }
        val scale = containerWidth / imageWidth
        return MappedRect(left = 0f, top = 0f, width = containerWidth, height = imageHeight * scale)
    }

    /**
     * Converts a normalized point (0..1) on the page image to screen coordinates inside [imageRect],
     * optionally applying a center-pivoted camera transform (`scale`, `translationX`, `translationY`).
     */
    fun normalizedToViewport(
        normX: Float,
        normY: Float,
        imageRect: MappedRect,
        viewportWidth: Float = imageRect.width,
        viewportHeight: Float = imageRect.height,
        scale: Float = 1f,
        translationX: Float = 0f,
        translationY: Float = 0f,
    ): NormalizedPoint {
        val baseX = imageRect.left + normX.coerceIn(0f, 1f) * imageRect.width
        val baseY = imageRect.top + normY.coerceIn(0f, 1f) * imageRect.height
        val cx = viewportWidth * 0.5f
        val cy = viewportHeight * 0.5f
        return NormalizedPoint(
            x = cx + (baseX - cx) * scale + translationX,
            y = cy + (baseY - cy) * scale + translationY,
        )
    }

    /**
     * Converts a tap/long-press coordinate in viewport space back to normalized page-image space (0..1),
     * inverting a center-pivoted camera transform (`scale`, `translationX`, `translationY`).
     */
    fun viewportToNormalized(
        viewportX: Float,
        viewportY: Float,
        imageRect: MappedRect,
        viewportWidth: Float = imageRect.width,
        viewportHeight: Float = imageRect.height,
        scale: Float = 1f,
        translationX: Float = 0f,
        translationY: Float = 0f,
    ): NormalizedPoint? {
        if (imageRect.width <= 0f || imageRect.height <= 0f || scale <= 0f) return null
        val cx = viewportWidth * 0.5f
        val cy = viewportHeight * 0.5f
        val baseX = cx + (viewportX - translationX - cx) / scale
        val baseY = cy + (viewportY - translationY - cy) / scale
        val nx = (baseX - imageRect.left) / imageRect.width
        val ny = (baseY - imageRect.top) / imageRect.height
        return NormalizedPoint(
            x = nx.coerceIn(0f, 1f),
            y = ny.coerceIn(0f, 1f),
        )
    }

    /**
     * Keeps a sticky note card horizontally and vertically within the page bounds.
     */
    fun clampStickyPosition(
        xNorm: Float,
        yNorm: Float,
        widthNorm: Float = 0.44f,
        heightNormEstimate: Float = 0.14f,
    ): NormalizedPoint {
        val maxX = (1f - widthNorm.coerceIn(0.18f, 0.85f)).coerceAtLeast(0f)
        val maxY = (1f - heightNormEstimate.coerceIn(0.06f, 0.45f)).coerceAtLeast(0f)
        return NormalizedPoint(
            x = xNorm.coerceIn(0.02f, maxX),
            y = yNorm.coerceIn(0.02f, maxY),
        )
    }
}
