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
     * Computes the exact rendered slot rect for a single page or one side of a two-page spread.
     */
    fun spreadSlotRect(
        containerWidth: Float,
        containerHeight: Float,
        slotCount: Int,
        slotIndex: Int,
        gapPx: Float,
    ): MappedRect {
        val safeW = containerWidth.coerceAtLeast(1f)
        val safeH = containerHeight.coerceAtLeast(1f)
        if (slotCount <= 1) return MappedRect(0f, 0f, safeW, safeH)
        val safeGap = gapPx.coerceAtLeast(0f)
        val slotW = ((safeW - safeGap * (slotCount - 1)).coerceAtLeast(1f)) / slotCount
        val idx = slotIndex.coerceIn(0, slotCount - 1)
        return MappedRect(
            left = idx * (slotW + safeGap),
            top = 0f,
            width = slotW,
            height = safeH,
        )
    }

    /**
     * Translates a viewport tap/long-press inside Paged / 2-Page Spread mode (accounting for
     * live center-pivoted zoom/pan, center hinge gutter, and `ContentScale.Fit` letterboxing)
     * into the exact normalized page-image coordinate `(0f..1f)` on the targeted comic page.
     */
    fun spreadViewportToPageNormalized(
        viewportX: Float,
        viewportY: Float,
        containerWidth: Float,
        containerHeight: Float,
        visualPageIndices: List<Int>,
        dimensionsByPage: Map<Int, Pair<Int, Int>>,
        gapPx: Float,
        scale: Float = 1f,
        translationX: Float = 0f,
        translationY: Float = 0f,
    ): Pair<Int, NormalizedPoint>? {
        if (visualPageIndices.isEmpty() || containerWidth <= 0f || containerHeight <= 0f) return null
        val safeScale = scale.coerceAtLeast(0.01f)
        val cx = containerWidth * 0.5f
        val cy = containerHeight * 0.5f
        val unzoomedX = cx + (viewportX - translationX - cx) / safeScale
        val unzoomedY = cy + (viewportY - translationY - cy) / safeScale

        val slotCount = visualPageIndices.size
        val slotIdx = if (slotCount == 1) {
            0
        } else {
            val slot0 = spreadSlotRect(containerWidth, containerHeight, slotCount, 0, gapPx)
            if (unzoomedX <= slot0.right + gapPx * 0.5f) 0 else (slotCount - 1)
        }
        val slot = spreadSlotRect(containerWidth, containerHeight, slotCount, slotIdx, gapPx)
        val pageIdx = visualPageIndices[slotIdx]
        val dims = dimensionsByPage[pageIdx]
        val imageRect = if (dims != null && dims.first > 0 && dims.second > 0) {
            computeFitRect(slot.width, slot.height, dims.first.toFloat(), dims.second.toFloat())
        } else {
            MappedRect(0f, 0f, slot.width, slot.height)
        }
        val localX = unzoomedX - slot.left
        val localY = unzoomedY - slot.top
        val norm = NormalizedPoint(
            x = ((localX - imageRect.left) / imageRect.width.coerceAtLeast(1f)).coerceIn(0f, 1f),
            y = ((localY - imageRect.top) / imageRect.height.coerceAtLeast(1f)).coerceIn(0f, 1f),
        )
        return pageIdx to norm
    }

    /**
     * Translates a viewport tap/long-press inside Webtoon vertical mode (accounting for
     * horizontal pinch/double-tap zoom, panX, and LazyColumn item offset) into normalized
     * page-image coordinates `(0f..1f)`.
     */
    fun webtoonViewportToPageNormalized(
        viewportX: Float,
        viewportY: Float,
        containerWidth: Float,
        itemOffsetY: Float,
        itemHeightPx: Float,
        scale: Float = 1f,
        translationX: Float = 0f,
    ): NormalizedPoint {
        val safeW = containerWidth.coerceAtLeast(1f)
        val safeScale = scale.coerceAtLeast(0.01f)
        val cx = safeW * 0.5f
        val unzoomedX = cx + (viewportX - translationX - cx) / safeScale
        return NormalizedPoint(
            x = (unzoomedX / safeW).coerceIn(0f, 1f),
            y = ((viewportY - itemOffsetY) / itemHeightPx.coerceAtLeast(1f)).coerceIn(0f, 1f),
        )
    }

    /**
     * Computes a sticky note card's exact rendered rect strictly inside [imageRect]
     * so both position and width stay proportional to the comic page across every device.
     */
    fun computeStickyCardRect(
        xNorm: Float,
        yNorm: Float,
        widthNorm: Float,
        imageRect: MappedRect,
        measuredHeightPx: Float?,
        minWidthPx: Float,
        insetPx: Float = 0f,
        dragOffsetX: Float = 0f,
        dragOffsetY: Float = 0f,
    ): MappedRect {
        val safeInset = insetPx.coerceAtLeast(0f)
        val maxCardW = (imageRect.width - safeInset * 2f).coerceAtLeast(1f)
        val targetW = (imageRect.width * widthNorm.coerceIn(0.28f, 0.56f))
            .coerceIn(minOf(minWidthPx, imageRect.width * 0.85f), maxCardW)
        val maxCardH = (imageRect.height - safeInset * 2f).coerceAtLeast(1f)
        val cardH = (measuredHeightPx?.takeIf { it > 0f } ?: (imageRect.height * 0.14f))
            .coerceAtMost(maxCardH)

        val rawLeft = imageRect.left + xNorm.coerceIn(0f, 1f) * imageRect.width + dragOffsetX
        val rawTop = imageRect.top + yNorm.coerceIn(0f, 1f) * imageRect.height + dragOffsetY
        val minLeft = imageRect.left + safeInset
        val maxLeft = (imageRect.right - targetW - safeInset).coerceAtLeast(minLeft)
        val minTop = imageRect.top + safeInset
        val maxTop = (imageRect.bottom - cardH - safeInset).coerceAtLeast(minTop)

        return MappedRect(
            left = rawLeft.coerceIn(minLeft, maxLeft),
            top = rawTop.coerceIn(minTop, maxTop),
            width = targetW,
            height = cardH,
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
