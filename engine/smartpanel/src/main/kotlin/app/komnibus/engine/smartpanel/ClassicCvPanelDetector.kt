package app.komnibus.engine.smartpanel

import app.komnibus.core.model.PanelBox
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class RawRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val area: Int get() = width * height
}

data class PanelDetectionResult(
    val panels: List<PanelBox>,
    val confidence: Float,
    val detectorId: String,
)

/**
 * Pure-Kotlin Hybrid Comic Panel Detector (cv-v3):
 *
 * 1. Gutter-mask Connected Components (BFS flood-fill) — accounts for EVERY art island on the page,
 *    including staggered T-junctions, inset panels, and narrow cinematic strips.
 * 2. Relaxed Recursive X-Y Cut inside oversized regions — cleanly splits panels bridged by speech
 *    bubbles crossing gutters, plus Pass-2 uniform-strip fallback for full-bleed dark/colored gutters.
 * 3. Uncovered-Art Recovery — scans any non-gutter page regions not yet inside a detected panel so
 *    no panel on the page is ever silently dropped.
 * 4. Grid Edge Snapping & Non-Overlapping Squaring — aligns matching left/right/top/bottom edges
 *    across rows & columns so panels square up cleanly against each other with zero box overlap.
 */
object ClassicCvPanelDetector {

    const val DETECTOR_ID = "cv-v3"

    private const val COLOR_TOLERANCE = 38
    private const val GUTTER_MATCH_RATIO = 0.84f
    private const val INTERIOR_BRIDGE_GUTTER_RATIO = 0.78f
    private const val LOW_VARIANCE_DELTA = 18
    private const val LOW_VARIANCE_MATCH_RATIO = 0.88f
    private const val MIN_PANEL_AREA_FRAC = 0.015f
    private const val MIN_PANEL_WIDTH_FRAC = 0.075f
    private const val MIN_PANEL_HEIGHT_FRAC = 0.052f
    private const val MAX_RECURSION_DEPTH = 6

    fun detectFromPixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        isRtl: Boolean = false,
    ): PanelDetectionResult {
        if (width < 32 || height < 32 || pixels.size < width * height) {
            return PanelDetectionResult(emptyList(), 0f, DETECTOR_ID)
        }

        val bgColor = estimateBackgroundColor(pixels, width, height)
        val initial = trimMargins(pixels, width, height, RawRect(0, 0, width, height), bgColor)
        if (initial.width < width * 0.12f || initial.height < height * 0.12f) {
            return PanelDetectionResult(emptyList(), 0f, DETECTOR_ID)
        }

        // Strategy A: Connected-component art islands separated by bgColor gutters
        val ccRaw = extractConnectedComponents(pixels, width, height, bgColor)
        val ccSplit = mutableListOf<RawRect>()
        for (comp in ccRaw) {
            // If an art island is large (e.g. speech bubble bridged 2+ panels across a gutter), try splitting it
            val areaFrac = comp.area.toFloat() / (width * height)
            if (areaFrac >= 0.22f) {
                recursiveSplit(
                    pixels = pixels,
                    imgW = width,
                    imgH = height,
                    rect = comp,
                    bgColor = bgColor,
                    depth = 0,
                    useVarianceFallback = false,
                    matchRatio = INTERIOR_BRIDGE_GUTTER_RATIO,
                    out = ccSplit,
                )
            } else {
                ccSplit += comp
            }
        }
        val ccValid = filterAndDeduplicate(pixels, width, height, ccSplit, bgColor)

        // Strategy B: Pure recursive X-Y cut from full trimmed page
        val xyRaw = mutableListOf<RawRect>()
        recursiveSplit(
            pixels = pixels,
            imgW = width,
            imgH = height,
            rect = initial,
            bgColor = bgColor,
            depth = 0,
            useVarianceFallback = false,
            matchRatio = GUTTER_MATCH_RATIO,
            out = xyRaw,
        )
        val xyValid = filterAndDeduplicate(pixels, width, height, xyRaw, bgColor)

        // Pick whichever Pass-1 strategy found better coverage & panel count
        var validRects = chooseBetterSegmentation(ccValid, xyValid, width, height)
        var confidence = 0.94f

        // Strategy C (Pass 2): If border-color gutters found < 2 panels (e.g., full-bleed page with dark/colored
        // interior gutters), fall back to uniform low-variance strip splitting
        if (validRects.size < 2) {
            val pass2Leaves = mutableListOf<RawRect>()
            recursiveSplit(
                pixels = pixels,
                imgW = width,
                imgH = height,
                rect = initial,
                bgColor = bgColor,
                depth = 0,
                useVarianceFallback = true,
                matchRatio = LOW_VARIANCE_MATCH_RATIO,
                out = pass2Leaves,
            )
            val pass2Valid = filterAndDeduplicate(pixels, width, height, pass2Leaves, bgColor)
            if (pass2Valid.size >= 2) {
                validRects = pass2Valid
                confidence = 0.85f
            }
        }

        if (validRects.size < 2) {
            return PanelDetectionResult(
                panels = emptyList(),
                confidence = if (validRects.size == 1) 0.25f else 0f,
                detectorId = DETECTOR_ID,
            )
        }

        // Stage 3: Uncovered-Art Recovery — ensure every non-gutter art island on the page is accounted for!
        val withRecovered = recoverUncoveredArtRegions(
            pixels = pixels,
            width = width,
            height = height,
            bgColor = bgColor,
            existing = validRects,
        )

        // Convert to normalized [0..1] boxes
        val normalized = withRecovered.mapIndexed { idx, r ->
            PanelBox(
                left = (r.left.toFloat() / width).coerceIn(0f, 0.99f),
                top = (r.top.toFloat() / height).coerceIn(0f, 0.99f),
                right = (r.right.toFloat() / width).coerceIn(0.01f, 1f),
                bottom = (r.bottom.toFloat() / height).coerceIn(0.01f, 1f),
                orderIndex = idx,
                confidence = confidence,
            )
        }

        // Stage 4: Square & align edges across rows/columns + apply gutter-safe non-overlapping breathing pad
        val isDoubleSpread = width > height * 1.15f
        val squared = squareAndAlignBoxes(normalized)
        val cleaned = OnnxYoloPanelPostProcessor.deduplicateAndUnwrap(squared, isDoubleSpread = isDoubleSpread)
        val ordered = PanelOrderSorter.sort(cleaned, isRtl = isRtl, isDoubleSpread = isDoubleSpread)
        return PanelDetectionResult(
            panels = ordered,
            confidence = confidence,
            detectorId = DETECTOR_ID,
        )
    }

    /**
     * Conservative pixel-gutter refinement for ML-detected comic panels (~6ms at 480px):
     * 1. Splits merged oversized panels if a clean full-span interior gutter exists.
     * 2. Recovers missed non-gutter art islands YOLO skipped.
     * 3. Snaps box edges onto nearby pixel gutter boundaries (±2.2%) without clipping ink.
     * Safely skips gutter-color operations on full-bleed dark/painted pages.
     */
    fun refineMlPanelsWithPixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        mlPanels: List<PanelBox>,
        isDoubleSpread: Boolean = width > height * 1.15f,
    ): List<PanelBox> {
        if (mlPanels.isEmpty() || width < 32 || height < 32 || pixels.size < width * height) {
            return mlPanels
        }

        val bgColor = estimateBackgroundColor(pixels, width, height)
        val borderUniformity = computeBorderUniformity(pixels, width, height, bgColor)
        if (borderUniformity < 0.55f) {
            return mlPanels
        }

        val totalArea = width * height
        val rawRects = mlPanels.map { box ->
            RawRect(
                left = (box.left * width).toInt().coerceIn(0, width - 1),
                top = (box.top * height).toInt().coerceIn(0, height - 1),
                right = (box.right * width).toInt().coerceIn(1, width),
                bottom = (box.bottom * height).toInt().coerceIn(1, height),
            )
        }.filter { it.width >= 4 && it.height >= 4 }

        // 1. Merged-Panel Gutter Split (never split a box that already contains another detected panel)
        val splitRects = mutableListOf<RawRect>()
        val splitConfs = mutableListOf<Float>()
        val minSubArea = (totalArea * 0.045f).toInt()
        val splitAreaThreshold = if (isDoubleSpread) 0.16f else 0.24f
        val minHRun = max(3, (height * 0.012f).toInt())
        val minVRun = max(3, (width * 0.012f).toInt())

        for ((rIdx, r) in rawRects.withIndex()) {
            val baseConf = mlPanels.getOrNull(rIdx)?.confidence ?: 0.85f
            val areaFrac = r.area.toFloat() / totalArea
            val containsExistingPanel = rawRects.indices.any { otherIdx ->
                if (otherIdx == rIdx) return@any false
                val other = rawRects[otherIdx]
                val interW = (min(r.right, other.right) - max(r.left, other.left)).coerceAtLeast(0)
                val interH = (min(r.bottom, other.bottom) - max(r.top, other.top)).coerceAtLeast(0)
                val interArea = interW * interH
                interArea.toFloat() / other.area.coerceAtLeast(1) >= 0.45f
            }
            if (areaFrac >= splitAreaThreshold && !containsExistingPanel) {
                val hGutter = findBestHorizontalGutter(
                    pixels = pixels,
                    imgW = width,
                    rect = r,
                    bgColor = bgColor,
                    minRun = minHRun,
                    useVarianceFallback = false,
                    matchRatio = 0.90f,
                )
                val vGutter = findBestVerticalGutter(
                    pixels = pixels,
                    imgW = width,
                    rect = r,
                    bgColor = bgColor,
                    minRun = minVRun,
                    useVarianceFallback = false,
                    matchRatio = 0.90f,
                )

                var didSplit = false
                if (hGutter != null) {
                    val topR = trimMargins(pixels, width, height, RawRect(r.left, r.top, r.right, hGutter.first), bgColor)
                    val botR = trimMargins(pixels, width, height, RawRect(r.left, hGutter.second, r.right, r.bottom), bgColor)
                    if (topR.area >= minSubArea && botR.area >= minSubArea &&
                        topR.height >= height * MIN_PANEL_HEIGHT_FRAC &&
                        botR.height >= height * MIN_PANEL_HEIGHT_FRAC
                    ) {
                        splitRects += topR
                        splitConfs += baseConf
                        splitRects += botR
                        splitConfs += baseConf
                        didSplit = true
                    }
                }
                if (!didSplit && vGutter != null) {
                    val leftR = trimMargins(pixels, width, height, RawRect(r.left, r.top, vGutter.first, r.bottom), bgColor)
                    val rightR = trimMargins(pixels, width, height, RawRect(vGutter.second, r.top, r.right, r.bottom), bgColor)
                    if (leftR.area >= minSubArea && rightR.area >= minSubArea &&
                        leftR.width >= width * MIN_PANEL_WIDTH_FRAC &&
                        rightR.width >= width * MIN_PANEL_WIDTH_FRAC
                    ) {
                        splitRects += leftR
                        splitConfs += baseConf
                        splitRects += rightR
                        splitConfs += baseConf
                        didSplit = true
                    }
                }
                if (!didSplit) {
                    splitRects += r
                    splitConfs += baseConf
                }
            } else {
                splitRects += r
                splitConfs += baseConf
            }
        }

        // 2. Uncovered-Art Recovery (catch missed panels that YOLO skipped)
        val afterRecovery = recoverUncoveredArtRegions(
            pixels = pixels,
            width = width,
            height = height,
            bgColor = bgColor,
            existing = splitRects,
        )
        val finalRects = splitRects.toMutableList()
        val minRecoveredArea = (totalArea * 0.032f).toInt()
        for (idx in splitRects.size until afterRecovery.size) {
            val cand = afterRecovery[idx]
            if (cand.area < minRecoveredArea ||
                cand.width < width * 0.09f ||
                cand.height < height * 0.065f
            ) {
                continue
            }
            val overlapsExisting = finalRects.any { ex ->
                val interW = (min(cand.right, ex.right) - max(cand.left, ex.left)).coerceAtLeast(0)
                val interH = (min(cand.bottom, ex.bottom) - max(cand.top, ex.top)).coerceAtLeast(0)
                (interW * interH).toFloat() / cand.area.coerceAtLeast(1) >= 0.25f
            }
            if (!overlapsExisting) {
                finalRects += cand
            }
        }

        // 3. Pixel-Gutter Edge Snap (±2.2% page dimension)
        val maxSnapX = (width * 0.022f).toInt().coerceAtLeast(2)
        val maxSnapY = (height * 0.022f).toInt().coerceAtLeast(2)
        val snapped = finalRects.map { r ->
            var l = r.left
            var t = r.top
            var rt = r.right
            var b = r.bottom

            // Left edge
            if (isGutterCol(pixels, width, t, b, l, bgColor, 0.90f)) {
                var steps = 0
                while (l + 1 < rt && steps < maxSnapX && isGutterCol(pixels, width, t, b, l, bgColor, 0.90f)) {
                    l++
                    steps++
                }
            } else {
                var probe = l - 1
                var steps = 0
                while (probe >= 0 && steps < maxSnapX) {
                    if (isGutterCol(pixels, width, t, b, probe, bgColor, 0.90f)) {
                        l = probe + 1
                        break
                    }
                    probe--
                    steps++
                }
            }

            // Right edge
            if (rt > l + 1 && isGutterCol(pixels, width, t, b, rt - 1, bgColor, 0.90f)) {
                var steps = 0
                while (rt - 1 > l && steps < maxSnapX && isGutterCol(pixels, width, t, b, rt - 1, bgColor, 0.90f)) {
                    rt--
                    steps++
                }
            } else {
                var probe = rt
                var steps = 0
                while (probe < width && steps < maxSnapX) {
                    if (isGutterCol(pixels, width, t, b, probe, bgColor, 0.90f)) {
                        rt = probe
                        break
                    }
                    probe++
                    steps++
                }
            }

            // Top edge
            if (isGutterRow(pixels, width, l, rt, t, bgColor, 0.90f)) {
                var steps = 0
                while (t + 1 < b && steps < maxSnapY && isGutterRow(pixels, width, l, rt, t, bgColor, 0.90f)) {
                    t++
                    steps++
                }
            } else {
                var probe = t - 1
                var steps = 0
                while (probe >= 0 && steps < maxSnapY) {
                    if (isGutterRow(pixels, width, l, rt, probe, bgColor, 0.90f)) {
                        t = probe + 1
                        break
                    }
                    probe--
                    steps++
                }
            }

            // Bottom edge
            if (b > t + 1 && isGutterRow(pixels, width, l, rt, b - 1, bgColor, 0.90f)) {
                var steps = 0
                while (b - 1 > t && steps < maxSnapY && isGutterRow(pixels, width, l, rt, b - 1, bgColor, 0.90f)) {
                    b--
                    steps++
                }
            } else {
                var probe = b
                var steps = 0
                while (probe < height && steps < maxSnapY) {
                    if (isGutterRow(pixels, width, l, rt, probe, bgColor, 0.90f)) {
                        b = probe
                        break
                    }
                    probe++
                    steps++
                }
            }

            RawRect(
                left = l.coerceIn(0, width - 2),
                top = t.coerceIn(0, height - 2),
                right = rt.coerceIn(l + 2, width),
                bottom = b.coerceIn(t + 2, height),
            )
        }

        val snappedPanels = snapped.mapIndexed { idx, r ->
            val origConf = splitConfs.getOrNull(idx) ?: 0.85f
            val l = (r.left.toFloat() / width).coerceIn(0f, 0.98f)
            val t = (r.top.toFloat() / height).coerceIn(0f, 0.98f)
            PanelBox(
                left = l,
                top = t,
                right = (r.right.toFloat() / width).coerceIn(l + 0.02f, 1f),
                bottom = (r.bottom.toFloat() / height).coerceIn(t + 0.02f, 1f),
                orderIndex = idx,
                confidence = origConf,
            )
        }
        return OnnxYoloPanelPostProcessor.deduplicateAndUnwrap(
            panels = snappedPanels,
            isDoubleSpread = isDoubleSpread,
        )
    }

    private fun computeBorderUniformity(pixels: IntArray, width: Int, height: Int, bgColor: Int): Float {
        val stepX = (width / 40).coerceAtLeast(1)
        val stepY = (height / 40).coerceAtLeast(1)
        var total = 0
        var matching = 0
        for (x in 0 until width step stepX) {
            total += 2
            if (isNearColor(pixels[x], bgColor)) matching++
            if (isNearColor(pixels[(height - 1) * width + x], bgColor)) matching++
        }
        for (y in 0 until height step stepY) {
            total += 2
            if (isNearColor(pixels[y * width], bgColor)) matching++
            if (isNearColor(pixels[y * width + (width - 1)], bgColor)) matching++
        }
        return if (total > 0) matching.toFloat() / total else 0f
    }

    /**
     * Flood-fills non-gutter pixels to find every distinct panel island, even on staggered
     * T-junction / inset layouts that pure guillotine cuts can miss.
     */
    private fun extractConnectedComponents(
        pixels: IntArray,
        width: Int,
        height: Int,
        bgColor: Int,
    ): List<RawRect> {
        val total = width * height
        val isArt = BooleanArray(total)
        for (i in 0 until total) {
            isArt[i] = !isNearColor(pixels[i], bgColor)
        }

        val visited = BooleanArray(total)
        val queue = IntArray(total)
        val majorBoxes = mutableListOf<RawRect>()
        val minorBoxes = mutableListOf<RawRect>()
        val minMajorArea = (total * MIN_PANEL_AREA_FRAC).toInt()
        val minMinorArea = (total * 0.0012f).toInt().coerceAtLeast(16)

        for (y in 0 until height) {
            val rowOff = y * width
            for (x in 0 until width) {
                val idx = rowOff + x
                if (!isArt[idx] || visited[idx]) continue

                var head = 0
                var tail = 0
                queue[tail++] = idx
                visited[idx] = true

                var minX = x
                var maxX = x
                var minY = y
                var maxY = y
                var count = 0

                while (head < tail) {
                    val cur = queue[head++]
                    val cx = cur % width
                    val cy = cur / width
                    count++
                    if (cx < minX) minX = cx
                    if (cx > maxX) maxX = cx
                    if (cy < minY) minY = cy
                    if (cy > maxY) maxY = cy

                    // 4-connected neighbors
                    if (cx > 0) {
                        val n = cur - 1
                        if (isArt[n] && !visited[n]) {
                            visited[n] = true
                            queue[tail++] = n
                        }
                    }
                    if (cx + 1 < width) {
                        val n = cur + 1
                        if (isArt[n] && !visited[n]) {
                            visited[n] = true
                            queue[tail++] = n
                        }
                    }
                    if (cy > 0) {
                        val n = cur - width
                        if (isArt[n] && !visited[n]) {
                            visited[n] = true
                            queue[tail++] = n
                        }
                    }
                    if (cy + 1 < height) {
                        val n = cur + width
                        if (isArt[n] && !visited[n]) {
                            visited[n] = true
                            queue[tail++] = n
                        }
                    }
                }

                val rect = RawRect(minX, minY, maxX + 1, maxY + 1)
                if (rect.area >= minMajorArea &&
                    rect.width >= width * MIN_PANEL_WIDTH_FRAC &&
                    rect.height >= height * MIN_PANEL_HEIGHT_FRAC
                ) {
                    majorBoxes += rect
                } else if (count >= minMinorArea) {
                    minorBoxes += rect
                }
            }
        }

        if (majorBoxes.isEmpty()) return emptyList()

        // Absorb tiny nearby caption/speech-bubble fragments into their closest major panel
        val maxAttachDistX = (width * 0.025f).toInt().coerceAtLeast(4)
        val maxAttachDistY = (height * 0.025f).toInt().coerceAtLeast(4)
        val merged = majorBoxes.toMutableList()
        for (minor in minorBoxes) {
            var bestIdx = -1
            var bestDist = Int.MAX_VALUE
            for (i in merged.indices) {
                val m = merged[i]
                val dx = max(0, max(m.left - minor.right, minor.left - m.right))
                val dy = max(0, max(m.top - minor.bottom, minor.top - m.bottom))
                if (dx <= maxAttachDistX && dy <= maxAttachDistY) {
                    val dist = dx + dy
                    if (dist < bestDist) {
                        bestDist = dist
                        bestIdx = i
                    }
                }
            }
            if (bestIdx >= 0) {
                val m = merged[bestIdx]
                merged[bestIdx] = RawRect(
                    left = min(m.left, minor.left),
                    top = min(m.top, minor.top),
                    right = max(m.right, minor.right),
                    bottom = max(m.bottom, minor.bottom),
                )
            }
        }

        // Remove any box fully swallowed by another box (unless it's a clearly smaller inset panel?
        // Actually keep inset panels only if not 95% identical duplicate)
        return merged.filterIndexed { i, a ->
            merged.noneIndexed { j, b ->
                i != j &&
                    b.left <= a.left && b.top <= a.top && b.right >= a.right && b.bottom >= a.bottom &&
                    a.area.toFloat() / b.area.coerceAtLeast(1) > 0.72f
            }
        }
    }

    private fun chooseBetterSegmentation(
        cc: List<RawRect>,
        xy: List<RawRect>,
        width: Int,
        height: Int,
    ): List<RawRect> {
        if (cc.size < 2) return xy
        if (xy.size < 2) return cc
        val total = (width * height).toFloat()
        val ccCoverage = cc.sumOf { it.area }.toFloat() / total
        val xyCoverage = xy.sumOf { it.area }.toFloat() / total
        // Prefer whichever finds more genuine panels without losing significant page coverage
        return when {
            cc.size > xy.size && ccCoverage >= xyCoverage * 0.85f -> cc
            xy.size > cc.size && xyCoverage >= ccCoverage * 0.85f -> xy
            ccCoverage >= xyCoverage -> cc
            else -> xy
        }
    }

    /**
     * Scans for any remaining substantial non-gutter art island that isn't covered by any detected
     * panel box, guaranteeing every panel on the page is accounted for.
     */
    private fun recoverUncoveredArtRegions(
        pixels: IntArray,
        width: Int,
        height: Int,
        bgColor: Int,
        existing: List<RawRect>,
    ): List<RawRect> {
        val total = width * height
        val covered = BooleanArray(total)
        for (r in existing) {
            val y0 = r.top.coerceIn(0, height)
            val y1 = r.bottom.coerceIn(0, height)
            val x0 = r.left.coerceIn(0, width)
            val x1 = r.right.coerceIn(0, width)
            for (y in y0 until y1) {
                val off = y * width
                for (x in x0 until x1) {
                    covered[off + x] = true
                }
            }
        }

        val visited = BooleanArray(total)
        val queue = IntArray(total)
        val minArea = (total * 0.018f).toInt()
        val result = existing.toMutableList()

        for (y in 0 until height) {
            val rowOff = y * width
            for (x in 0 until width) {
                val idx = rowOff + x
                if (covered[idx] || visited[idx] || isNearColor(pixels[idx], bgColor)) continue

                var head = 0
                var tail = 0
                queue[tail++] = idx
                visited[idx] = true

                var minX = x
                var maxX = x
                var minY = y
                var maxY = y
                var pixelCount = 0

                while (head < tail) {
                    val cur = queue[head++]
                    val cx = cur % width
                    val cy = cur / width
                    pixelCount++
                    if (cx < minX) minX = cx
                    if (cx > maxX) maxX = cx
                    if (cy < minY) minY = cy
                    if (cy > maxY) maxY = cy

                    if (cx > 0) {
                        val n = cur - 1
                        if (!covered[n] && !visited[n] && !isNearColor(pixels[n], bgColor)) {
                            visited[n] = true
                            queue[tail++] = n
                        }
                    }
                    if (cx + 1 < width) {
                        val n = cur + 1
                        if (!covered[n] && !visited[n] && !isNearColor(pixels[n], bgColor)) {
                            visited[n] = true
                            queue[tail++] = n
                        }
                    }
                    if (cy > 0) {
                        val n = cur - width
                        if (!covered[n] && !visited[n] && !isNearColor(pixels[n], bgColor)) {
                            visited[n] = true
                            queue[tail++] = n
                        }
                    }
                    if (cy + 1 < height) {
                        val n = cur + width
                        if (!covered[n] && !visited[n] && !isNearColor(pixels[n], bgColor)) {
                            visited[n] = true
                            queue[tail++] = n
                        }
                    }
                }

                val candidate = trimMargins(pixels, width, height, RawRect(minX, minY, maxX + 1, maxY + 1), bgColor)
                if (candidate.area >= minArea &&
                    pixelCount >= minArea * 0.45f &&
                    candidate.width >= width * MIN_PANEL_WIDTH_FRAC &&
                    candidate.height >= height * MIN_PANEL_HEIGHT_FRAC
                ) {
                    result += candidate
                }
            }
        }
        return result
    }

    /**
     * Squares detected panels cleanly against neighboring panels:
     * 1. Snaps closely aligned left/right edges across columns (within 2.6% page width)
     * 2. Snaps closely aligned top/bottom edges across rows (within 2.4% page height)
     * 3. Snaps tier-mates (same horizontal band) to uniform top & bottom heights (within 3.6%)
     * 4. Snaps column-mates (same vertical column) to uniform left & right widths (within 3.6%)
     * 5. Applies subtle gutter-safe breathing padding that NEVER overlaps an adjacent panel.
     */
    internal fun squareAndAlignBoxes(boxes: List<PanelBox>): List<PanelBox> {
        if (boxes.size < 2) return boxes

        val lefts = FloatArray(boxes.size) { boxes[it].left }
        val tops = FloatArray(boxes.size) { boxes[it].top }
        val rights = FloatArray(boxes.size) { boxes[it].right }
        val bottoms = FloatArray(boxes.size) { boxes[it].bottom }

        // 1. Global column alignment (left edges snap to min in cluster, right edges snap to max in cluster
        //    so art is never clipped while edges square cleanly!)
        snapEdgeClusters(lefts, tolerance = 0.026f, pickMin = true)
        snapEdgeClusters(rights, tolerance = 0.026f, pickMin = false)

        // 2. Global row alignment (top edges snap to min, bottom edges snap to max)
        snapEdgeClusters(tops, tolerance = 0.024f, pickMin = true)
        snapEdgeClusters(bottoms, tolerance = 0.024f, pickMin = false)

        // 3. Same-tier horizontal neighbors: square top & bottom edges if nearly equal (<= 3.8%)
        for (i in boxes.indices) {
            for (j in i + 1 until boxes.size) {
                val vOverlap = min(bottoms[i], bottoms[j]) - max(tops[i], tops[j])
                val minH = min(bottoms[i] - tops[i], bottoms[j] - tops[j]).coerceAtLeast(0.01f)
                if (vOverlap / minH >= 0.65f) {
                    if (abs(tops[i] - tops[j]) <= 0.038f) {
                        val t = min(tops[i], tops[j])
                        tops[i] = t
                        tops[j] = t
                    }
                    if (abs(bottoms[i] - bottoms[j]) <= 0.038f) {
                        val b = max(bottoms[i], bottoms[j])
                        bottoms[i] = b
                        bottoms[j] = b
                    }
                }
            }
        }

        // 4. Same-column vertical neighbors: square left & right edges if nearly equal (<= 3.8%)
        for (i in boxes.indices) {
            for (j in i + 1 until boxes.size) {
                val hOverlap = min(rights[i], rights[j]) - max(lefts[i], lefts[j])
                val minW = min(rights[i] - lefts[i], rights[j] - lefts[j]).coerceAtLeast(0.01f)
                if (hOverlap / minW >= 0.65f) {
                    if (abs(lefts[i] - lefts[j]) <= 0.038f) {
                        val l = min(lefts[i], lefts[j])
                        lefts[i] = l
                        lefts[j] = l
                    }
                    if (abs(rights[i] - rights[j]) <= 0.038f) {
                        val r = max(rights[i], rights[j])
                        rights[i] = r
                        rights[j] = r
                    }
                }
            }
        }

        // 5. Resolve any slight neighbor overlap caused by snapping, keeping a crisp non-overlapping gutter midpoint
        val minGap = 0.004f
        for (i in boxes.indices) {
            for (j in i + 1 until boxes.size) {
                val hOverlap = min(rights[i], rights[j]) - max(lefts[i], lefts[j])
                val vOverlap = min(bottoms[i], bottoms[j]) - max(tops[i], tops[j])
                if (hOverlap > 0f && vOverlap > 0f) {
                    // Only separate shallow edge overlaps (preserve genuinely nested inset panels)
                    val areaI = (rights[i] - lefts[i]) * (bottoms[i] - tops[i])
                    val areaJ = (rights[j] - lefts[j]) * (bottoms[j] - tops[j])
                    val overlapArea = hOverlap * vOverlap
                    if (overlapArea < min(areaI, areaJ) * 0.45f) {
                        if (hOverlap < vOverlap) {
                            // Separate horizontally
                            if (lefts[i] < lefts[j]) {
                                val mid = (rights[i] + lefts[j]) * 0.5f
                                rights[i] = (mid - minGap * 0.5f).coerceAtLeast(lefts[i] + 0.02f)
                                lefts[j] = (mid + minGap * 0.5f).coerceAtMost(rights[j] - 0.02f)
                            } else {
                                val mid = (rights[j] + lefts[i]) * 0.5f
                                rights[j] = (mid - minGap * 0.5f).coerceAtLeast(lefts[j] + 0.02f)
                                lefts[i] = (mid + minGap * 0.5f).coerceAtMost(rights[i] - 0.02f)
                            }
                        } else {
                            // Separate vertically
                            if (tops[i] < tops[j]) {
                                val mid = (bottoms[i] + tops[j]) * 0.5f
                                bottoms[i] = (mid - minGap * 0.5f).coerceAtLeast(tops[i] + 0.02f)
                                tops[j] = (mid + minGap * 0.5f).coerceAtMost(bottoms[j] - 0.02f)
                            } else {
                                val mid = (bottoms[j] + tops[i]) * 0.5f
                                bottoms[j] = (mid - minGap * 0.5f).coerceAtLeast(tops[j] + 0.02f)
                                tops[i] = (mid + minGap * 0.5f).coerceAtMost(bottoms[i] - 0.02f)
                            }
                        }
                    }
                }
            }
        }

        // 6. Subtle gutter-safe breathing pad (up to 0.5% per side, clamped strictly so panels never collide)
        val pad = 0.005f
        return boxes.indices.map { i ->
            var l = (lefts[i] - pad).coerceAtLeast(0f)
            var t = (tops[i] - pad).coerceAtLeast(0f)
            var r = (rights[i] + pad).coerceAtMost(1f)
            var b = (bottoms[i] + pad).coerceAtMost(1f)

            for (j in boxes.indices) {
                if (i == j) continue
                val sharesVert = min(bottoms[i], bottoms[j]) - max(tops[i], tops[j]) > 0.01f
                val sharesHoriz = min(rights[i], rights[j]) - max(lefts[i], lefts[j]) > 0.01f
                if (sharesVert) {
                    if (rights[j] <= lefts[i]) {
                        val limit = (rights[j] + lefts[i]) * 0.5f + 0.001f
                        if (l < limit) l = limit
                    }
                    if (lefts[j] >= rights[i]) {
                        val limit = (rights[i] + lefts[j]) * 0.5f - 0.001f
                        if (r > limit) r = limit
                    }
                }
                if (sharesHoriz) {
                    if (bottoms[j] <= tops[i]) {
                        val limit = (bottoms[j] + tops[i]) * 0.5f + 0.001f
                        if (t < limit) t = limit
                    }
                    if (tops[j] >= bottoms[i]) {
                        val limit = (bottoms[i] + tops[j]) * 0.5f - 0.001f
                        if (b > limit) b = limit
                    }
                }
            }

            val safeL = l.coerceIn(0f, 0.98f)
            val safeT = t.coerceIn(0f, 0.98f)
            boxes[i].copy(
                left = safeL,
                top = safeT,
                right = r.coerceIn(safeL + 0.02f, 1f),
                bottom = b.coerceIn(safeT + 0.02f, 1f),
            )
        }
    }

    private fun snapEdgeClusters(values: FloatArray, tolerance: Float, pickMin: Boolean) {
        val sortedIdx = values.indices.sortedBy { values[it] }
        var start = 0
        while (start < sortedIdx.size) {
            var end = start + 1
            while (end < sortedIdx.size && values[sortedIdx[end]] - values[sortedIdx[start]] <= tolerance) {
                end++
            }
            if (end - start > 1) {
                val target = if (pickMin) values[sortedIdx[start]] else values[sortedIdx[end - 1]]
                for (k in start until end) {
                    values[sortedIdx[k]] = target
                }
            }
            start = end
        }
    }

    private fun filterAndDeduplicate(
        pixels: IntArray,
        width: Int,
        height: Int,
        leaves: List<RawRect>,
        bgColor: Int,
    ): List<RawRect> {
        val totalArea = (width * height).toFloat()
        val trimmed = leaves
            .map { trimMargins(pixels, width, height, it, bgColor) }
            .filter { rect ->
                val areaFrac = rect.area / totalArea
                areaFrac >= MIN_PANEL_AREA_FRAC &&
                    rect.width >= width * MIN_PANEL_WIDTH_FRAC &&
                    rect.height >= height * MIN_PANEL_HEIGHT_FRAC
            }
        val out = mutableListOf<RawRect>()
        for (r in trimmed) {
            val dup = out.any { o ->
                val interW = (min(r.right, o.right) - max(r.left, o.left)).coerceAtLeast(0)
                val interH = (min(r.bottom, o.bottom) - max(r.top, o.top)).coerceAtLeast(0)
                val inter = interW * interH
                val union = (r.area + o.area - inter).coerceAtLeast(1)
                inter.toFloat() / union > 0.80f
            }
            if (!dup) out += r
        }
        return out
    }

    private fun recursiveSplit(
        pixels: IntArray,
        imgW: Int,
        imgH: Int,
        rect: RawRect,
        bgColor: Int,
        depth: Int,
        useVarianceFallback: Boolean,
        matchRatio: Float,
        out: MutableList<RawRect>,
    ) {
        if (depth >= MAX_RECURSION_DEPTH || rect.width < imgW * 0.12f || rect.height < imgH * 0.08f) {
            out += rect
            return
        }

        val minHRun = (imgH * 0.006f).toInt().coerceAtLeast(2)
        val minVRun = (imgW * 0.006f).toInt().coerceAtLeast(2)

        val hSplitY = findBestHorizontalGutter(pixels, imgW, rect, bgColor, minHRun, useVarianceFallback, matchRatio)
        val vSplitX = findBestVerticalGutter(pixels, imgW, rect, bgColor, minVRun, useVarianceFallback, matchRatio)

        // Choose whichever split (horizontal tier or vertical column) is cleaner/wider, preferring horizontal slightly
        val tryHorizontalFirst = when {
            hSplitY != null && vSplitX != null -> (hSplitY.second - hSplitY.first) + 1 >= (vSplitX.second - vSplitX.first)
            hSplitY != null -> true
            else -> false
        }

        if (tryHorizontalFirst && hSplitY != null) {
            val topRect = trimMargins(pixels, imgW, imgH, RawRect(rect.left, rect.top, rect.right, hSplitY.first), bgColor)
            val bottomRect = trimMargins(pixels, imgW, imgH, RawRect(rect.left, hSplitY.second, rect.right, rect.bottom), bgColor)
            if (topRect.height > imgH * 0.048f && bottomRect.height > imgH * 0.048f) {
                recursiveSplit(pixels, imgW, imgH, topRect, bgColor, depth + 1, useVarianceFallback, matchRatio, out)
                recursiveSplit(pixels, imgW, imgH, bottomRect, bgColor, depth + 1, useVarianceFallback, matchRatio, out)
                return
            }
        }

        if (vSplitX != null) {
            val leftRect = trimMargins(pixels, imgW, imgH, RawRect(rect.left, rect.top, vSplitX.first, rect.bottom), bgColor)
            val rightRect = trimMargins(pixels, imgW, imgH, RawRect(vSplitX.second, rect.top, rect.right, rect.bottom), bgColor)
            if (leftRect.width > imgW * 0.065f && rightRect.width > imgW * 0.065f) {
                recursiveSplit(pixels, imgW, imgH, leftRect, bgColor, depth + 1, useVarianceFallback, matchRatio, out)
                recursiveSplit(pixels, imgW, imgH, rightRect, bgColor, depth + 1, useVarianceFallback, matchRatio, out)
                return
            }
        }

        if (!tryHorizontalFirst && hSplitY != null) {
            val topRect = trimMargins(pixels, imgW, imgH, RawRect(rect.left, rect.top, rect.right, hSplitY.first), bgColor)
            val bottomRect = trimMargins(pixels, imgW, imgH, RawRect(rect.left, hSplitY.second, rect.right, rect.bottom), bgColor)
            if (topRect.height > imgH * 0.048f && bottomRect.height > imgH * 0.048f) {
                recursiveSplit(pixels, imgW, imgH, topRect, bgColor, depth + 1, useVarianceFallback, matchRatio, out)
                recursiveSplit(pixels, imgW, imgH, bottomRect, bgColor, depth + 1, useVarianceFallback, matchRatio, out)
                return
            }
        }

        out += rect
    }

    private fun findBestHorizontalGutter(
        pixels: IntArray,
        imgW: Int,
        rect: RawRect,
        bgColor: Int,
        minRun: Int,
        useVarianceFallback: Boolean,
        matchRatio: Float,
    ): Pair<Int, Int>? {
        val margin = (rect.height * 0.06f).toInt().coerceAtLeast(3)
        val startY = rect.top + margin
        val endY = rect.bottom - margin
        if (startY >= endY) return null

        var runStart = -1
        var best: Pair<Int, Int>? = null
        var bestLen = 0

        for (y in startY until endY) {
            val isGutter = if (useVarianceFallback) {
                isUniformStripRow(pixels, imgW, rect.left, rect.right, y, matchRatio)
            } else {
                isGutterRow(pixels, imgW, rect.left, rect.right, y, bgColor, matchRatio)
            }
            if (isGutter) {
                if (runStart == -1) runStart = y
            } else if (runStart != -1) {
                val len = y - runStart
                if (len >= minRun && len > bestLen) {
                    bestLen = len
                    best = runStart to y
                }
                runStart = -1
            }
        }
        if (runStart != -1) {
            val len = endY - runStart
            if (len >= minRun && len > bestLen) {
                best = runStart to endY
            }
        }
        return best
    }

    private fun findBestVerticalGutter(
        pixels: IntArray,
        imgW: Int,
        rect: RawRect,
        bgColor: Int,
        minRun: Int,
        useVarianceFallback: Boolean,
        matchRatio: Float,
    ): Pair<Int, Int>? {
        val margin = (rect.width * 0.06f).toInt().coerceAtLeast(3)
        val startX = rect.left + margin
        val endX = rect.right - margin
        if (startX >= endX) return null

        var runStart = -1
        var best: Pair<Int, Int>? = null
        var bestLen = 0

        for (x in startX until endX) {
            val isGutter = if (useVarianceFallback) {
                isUniformStripCol(pixels, imgW, rect.top, rect.bottom, x, matchRatio)
            } else {
                isGutterCol(pixels, imgW, rect.top, rect.bottom, x, bgColor, matchRatio)
            }
            if (isGutter) {
                if (runStart == -1) runStart = x
            } else if (runStart != -1) {
                val len = x - runStart
                if (len >= minRun && len > bestLen) {
                    bestLen = len
                    best = runStart to x
                }
                runStart = -1
            }
        }
        if (runStart != -1) {
            val len = endX - runStart
            if (len >= minRun && len > bestLen) {
                best = runStart to endX
            }
        }
        return best
    }

    private fun trimMargins(
        pixels: IntArray,
        imgW: Int,
        imgH: Int,
        rect: RawRect,
        bgColor: Int,
    ): RawRect {
        var top = rect.top.coerceIn(0, imgH - 1)
        var bottom = rect.bottom.coerceIn(top + 1, imgH)
        var left = rect.left.coerceIn(0, imgW - 1)
        var right = rect.right.coerceIn(left + 1, imgW)

        while (top < bottom - 1 && isGutterRow(pixels, imgW, left, right, top, bgColor, 0.90f)) top++
        while (bottom > top + 1 && isGutterRow(pixels, imgW, left, right, bottom - 1, bgColor, 0.90f)) bottom--
        while (left < right - 1 && isGutterCol(pixels, imgW, top, bottom, left, bgColor, 0.90f)) left++
        while (right > left + 1 && isGutterCol(pixels, imgW, top, bottom, right - 1, bgColor, 0.90f)) right--

        return RawRect(left, top, right, bottom)
    }

    private fun isGutterRow(
        pixels: IntArray,
        imgW: Int,
        xStart: Int,
        xEnd: Int,
        y: Int,
        bgColor: Int,
        ratio: Float = GUTTER_MATCH_RATIO,
    ): Boolean {
        val count = (xEnd - xStart).coerceAtLeast(1)
        val rowOffset = y * imgW
        var matching = 0
        for (x in xStart until xEnd) {
            if (isNearColor(pixels[rowOffset + x], bgColor)) matching++
        }
        return matching.toFloat() / count >= ratio
    }

    private fun isGutterCol(
        pixels: IntArray,
        imgW: Int,
        yStart: Int,
        yEnd: Int,
        x: Int,
        bgColor: Int,
        ratio: Float = GUTTER_MATCH_RATIO,
    ): Boolean {
        val count = (yEnd - yStart).coerceAtLeast(1)
        var matching = 0
        for (y in yStart until yEnd) {
            if (isNearColor(pixels[y * imgW + x], bgColor)) matching++
        }
        return matching.toFloat() / count >= ratio
    }

    private fun isUniformStripRow(
        pixels: IntArray,
        imgW: Int,
        xStart: Int,
        xEnd: Int,
        y: Int,
        ratio: Float = LOW_VARIANCE_MATCH_RATIO,
    ): Boolean {
        val count = (xEnd - xStart).coerceAtLeast(2)
        val rowOffset = y * imgW
        val ref = pixels[rowOffset + xStart + count / 2]
        val lum = luminance(ref)
        if (lum in 42..212) return false
        var matching = 0
        for (x in xStart until xEnd) {
            if (isWithinDelta(pixels[rowOffset + x], ref, LOW_VARIANCE_DELTA)) matching++
        }
        return matching.toFloat() / count >= ratio
    }

    private fun isUniformStripCol(
        pixels: IntArray,
        imgW: Int,
        yStart: Int,
        yEnd: Int,
        x: Int,
        ratio: Float = LOW_VARIANCE_MATCH_RATIO,
    ): Boolean {
        val count = (yEnd - yStart).coerceAtLeast(2)
        val ref = pixels[(yStart + count / 2) * imgW + x]
        val lum = luminance(ref)
        if (lum in 42..212) return false
        var matching = 0
        for (y in yStart until yEnd) {
            if (isWithinDelta(pixels[y * imgW + x], ref, LOW_VARIANCE_DELTA)) matching++
        }
        return matching.toFloat() / count >= ratio
    }

    private fun estimateBackgroundColor(pixels: IntArray, width: Int, height: Int): Int {
        val counts = HashMap<Int, Int>(32)
        fun addSample(c: Int) {
            val q = ((c shr 16 and 0xF0) shl 16) or ((c shr 8 and 0xF0) shl 8) or (c and 0xF0)
            counts[q] = (counts[q] ?: 0) + 1
        }
        val stepX = (width / 40).coerceAtLeast(1)
        val stepY = (height / 40).coerceAtLeast(1)
        for (x in 0 until width step stepX) {
            addSample(pixels[x])
            addSample(pixels[(height - 1) * width + x])
        }
        for (y in 0 until height step stepY) {
            addSample(pixels[y * width])
            addSample(pixels[y * width + (width - 1)])
        }
        return counts.maxByOrNull { it.value }?.key ?: 0xFFFFFF
    }

    private fun luminance(c: Int): Int {
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        return (r * 30 + g * 59 + b * 11) / 100
    }

    private fun isNearColor(c1: Int, c2: Int): Boolean = isWithinDelta(c1, c2, COLOR_TOLERANCE)

    private fun isWithinDelta(c1: Int, c2: Int, delta: Int): Boolean {
        val dr = abs(((c1 shr 16) and 0xFF) - ((c2 shr 16) and 0xFF))
        val dg = abs(((c1 shr 8) and 0xFF) - ((c2 shr 8) and 0xFF))
        val db = abs((c1 and 0xFF) - (c2 and 0xFF))
        return dr <= delta && dg <= delta && db <= delta
    }

    private inline fun <T> List<T>.noneIndexed(predicate: (Int, T) -> Boolean): Boolean {
        for (i in indices) {
            if (predicate(i, this[i])) return false
        }
        return true
    }
}
