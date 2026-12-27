package app.komnibus.feature.reader.notes

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.komnibus.core.model.NoteThread
import app.komnibus.core.model.StickyNoteVisibilityMode
import app.komnibus.engine.notes.MappedRect
import app.komnibus.engine.notes.PageImageRectMapper
import kotlin.math.roundToInt

/**
 * Translucent frosted-glass sticky note overlay rendered in normalized page-image coordinates
 * so notes stay glued to the exact panel/bubble across Single Page, 2-Page Spreads, Webtoon
 * vertical scroll, pinch-zoom, and Smart Panel camera glides.
 *
 * - **Press & hold** any sticky note to peek underneath (fades smoothly to ~10% ghost outline).
 * - **Tap** a sticky note to open its two-way reply thread & emoji reactions.
 * - **Drag** the colored top tape strip on your own sticky note to reposition it.
 */
@Composable
fun ReaderNotesOverlay(
    threads: List<NoteThread>,
    unmatchedThreads: List<NoteThread> = emptyList(),
    visibilityMode: StickyNoteVisibilityMode,
    myAuthorId: String,
    imageWidth: Int,
    imageHeight: Int,
    isFillWidthWebtoon: Boolean = false,
    highlightedNoteId: String? = null,
    scale: Float = 1f,
    translationX: Float = 0f,
    translationY: Float = 0f,
    onOpenThread: (NoteThread) -> Unit,
    onMoveNote: (noteId: String, xNorm: Float, yNorm: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (visibilityMode == StickyNoteVisibilityMode.HIDDEN || (threads.isEmpty() && unmatchedThreads.isEmpty())) {
        return
    }
    val density = LocalDensity.current

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val viewportW = with(density) { maxWidth.toPx() }
        val viewportH = with(density) { maxHeight.toPx() }

        val imageRect: MappedRect = remember(viewportW, viewportH, imageWidth, imageHeight, isFillWidthWebtoon) {
            if (isFillWidthWebtoon) {
                PageImageRectMapper.computeFillWidthRect(
                    containerWidth = viewportW,
                    imageWidth = imageWidth.toFloat(),
                    imageHeight = imageHeight.toFloat(),
                )
            } else {
                PageImageRectMapper.computeFitRect(
                    containerWidth = viewportW,
                    containerHeight = viewportH,
                    imageWidth = imageWidth.toFloat(),
                    imageHeight = imageHeight.toFloat(),
                )
            }
        }

        threads.forEach { thread ->
            val note = thread.note
            val isMine = note.authorId == myAuthorId
            val isHighlighted = note.id == highlightedNoteId

            val mapped = PageImageRectMapper.normalizedToViewport(
                normX = note.xNorm,
                normY = note.yNorm,
                imageRect = imageRect,
                viewportWidth = viewportW,
                viewportHeight = viewportH,
                scale = scale,
                translationX = translationX,
                translationY = translationY,
            )

            when (visibilityMode) {
                StickyNoteVisibilityMode.COLLAPSED_PINS -> {
                    val pinSizePx = with(density) { 30.dp.toPx() }
                    val minPinX = imageRect.left.roundToInt()
                    val maxPinX = (imageRect.right - pinSizePx).roundToInt().coerceAtLeast(minPinX)
                    val minPinY = imageRect.top.roundToInt()
                    val maxPinY = (imageRect.bottom - pinSizePx).roundToInt().coerceAtLeast(minPinY)
                    CollapsedStickyPin(
                        thread = thread,
                        isHighlighted = isHighlighted,
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    x = (mapped.x - pinSizePx * 0.5f).roundToInt().coerceIn(minPinX, maxPinX),
                                    y = (mapped.y - pinSizePx * 0.5f).roundToInt().coerceIn(minPinY, maxPinY),
                                )
                            },
                        onClick = { onOpenThread(thread) },
                    )
                }

                StickyNoteVisibilityMode.FULL_STICKIES -> {
                    var dragOffsetX by remember(note.id, note.xNorm, note.yNorm) { mutableFloatStateOf(0f) }
                    var dragOffsetY by remember(note.id, note.xNorm, note.yNorm) { mutableFloatStateOf(0f) }
                    var measuredHeightPx by remember(note.id) { mutableFloatStateOf(0f) }
                    val minWidthPx = with(density) { 96.dp.toPx() }
                    val insetPx = with(density) { 2.dp.toPx() }

                    val cardRect = PageImageRectMapper.computeStickyCardRect(
                        xNorm = note.xNorm,
                        yNorm = note.yNorm,
                        widthNorm = note.widthNorm,
                        imageRect = imageRect,
                        measuredHeightPx = measuredHeightPx.takeIf { it > 0f },
                        minWidthPx = minWidthPx,
                        insetPx = insetPx,
                        dragOffsetX = dragOffsetX,
                        dragOffsetY = dragOffsetY,
                    )
                    val latestCardLeft by rememberUpdatedState(cardRect.left)
                    val latestCardTop by rememberUpdatedState(cardRect.top)
                    val latestImageRect by rememberUpdatedState(imageRect)
                    val latestViewportW by rememberUpdatedState(viewportW)
                    val latestViewportH by rememberUpdatedState(viewportH)
                    val latestScale by rememberUpdatedState(scale)
                    val latestTx by rememberUpdatedState(translationX)
                    val latestTy by rememberUpdatedState(translationY)
                    val latestOnMoveNote by rememberUpdatedState(onMoveNote)
                    val latestOnOpenThread by rememberUpdatedState(onOpenThread)
                    val latestWidthNorm by rememberUpdatedState(note.widthNorm)
                    val stickyWidthDp = with(density) { cardRect.width.toDp() }
                    val clampedLeft = cardRect.left.roundToInt()
                    val clampedTop = cardRect.top.roundToInt()

                    FrostedStickyNoteCard(
                        thread = thread,
                        isMine = isMine,
                        isHighlighted = isHighlighted,
                        modifier = Modifier
                            .width(stickyWidthDp)
                            .onSizeChanged { if (it.height > 0) measuredHeightPx = it.height.toFloat() }
                            .offset { IntOffset(clampedLeft, clampedTop) },
                        onTap = { latestOnOpenThread(thread) },
                        onDragDelta = { dx, dy ->
                            dragOffsetX += dx
                            dragOffsetY += dy
                        },
                        onDragCancelled = {
                            dragOffsetX = 0f
                            dragOffsetY = 0f
                        },
                        onDragFinished = {
                            val newNorm = PageImageRectMapper.viewportToNormalized(
                                viewportX = latestCardLeft,
                                viewportY = latestCardTop,
                                imageRect = latestImageRect,
                                viewportWidth = latestViewportW,
                                viewportHeight = latestViewportH,
                                scale = latestScale,
                                translationX = latestTx,
                                translationY = latestTy,
                            )
                            if (newNorm != null) {
                                val safe = PageImageRectMapper.clampStickyPosition(
                                    xNorm = newNorm.x,
                                    yNorm = newNorm.y,
                                    widthNorm = latestWidthNorm,
                                )
                                latestOnMoveNote(note.id, safe.x, safe.y)
                            }
                            dragOffsetX = 0f
                            dragOffsetY = 0f
                        },
                    )
                }

                StickyNoteVisibilityMode.HIDDEN -> Unit
            }
        }

        // Visual-check safety dock: notes whose perceptual dHash did not match this page (even ±2)
        // never awkwardly cover unrelated artwork.
        if (unmatchedThreads.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                unmatchedThreads.take(3).forEach { thread ->
                    Surface(
                        color = Color(0xCC1E1E24),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, Color(thread.note.authorColorHex).copy(alpha = 0.8f)),
                        modifier = Modifier.clickable { onOpenThread(thread) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = Color(0xFFFBBF24),
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = "Unmatched note (${thread.note.authorName.take(6)})",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FrostedStickyNoteCard(
    thread: NoteThread,
    isMine: Boolean,
    isHighlighted: Boolean,
    onTap: () -> Unit,
    onDragDelta: (Float, Float) -> Unit,
    onDragFinished: () -> Unit,
    modifier: Modifier = Modifier,
    onDragCancelled: () -> Unit = {},
) {
    val note = thread.note
    val accent = Color(note.authorColorHex)
    var isPeeking by remember(note.id) { mutableStateOf(false) }
    var isDragging by remember(note.id) { mutableStateOf(false) }
    val latestOnTap by rememberUpdatedState(onTap)
    val latestOnDragDelta by rememberUpdatedState(onDragDelta)
    val latestOnDragFinished by rememberUpdatedState(onDragFinished)
    val latestOnDragCancelled by rememberUpdatedState(onDragCancelled)

    val cardAlpha by animateFloatAsState(
        targetValue = if (isPeeking) 0.10f else 1.0f,
        animationSpec = spring(stiffness = 700f),
        label = "sticky_peek_alpha",
    )

    val reactionCounts = remember(thread.reactions) {
        thread.reactions.filter { !it.removed }
            .groupBy { it.emoji }
            .mapValues { it.value.size }
            .entries
            .take(3)
    }

    val shape = RoundedCornerShape(topStart = 4.dp, topEnd = 10.dp, bottomEnd = 10.dp, bottomStart = 10.dp)

    Column(
        modifier = modifier
            .alpha(cardAlpha)
            .shadow(if (isPeeking) 0.dp else 5.dp, shape)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xD4FFFBEB),
                        Color(0xC2F8FAFC),
                    ),
                ),
            )
            .border(
                width = if (isHighlighted) 2.dp else 1.dp,
                color = if (isHighlighted) accent else accent.copy(alpha = 0.65f),
                shape = shape,
            )
            .pointerInput(note.id) {
                detectTapGestures(
                    onTap = { latestOnTap() },
                    onPress = {
                        // Press & hold peeks underneath smoothly until finger lifts (suppressed during drag)
                        val releasedEarly = kotlinx.coroutines.withTimeoutOrNull(160L) {
                            tryAwaitRelease()
                            true
                        } ?: false
                        if (!releasedEarly && !isDragging) {
                            isPeeking = true
                            tryAwaitRelease()
                            isPeeking = false
                        }
                    },
                )
            },
    ) {
        // Colored top tape bar (also drag handle for author's own notes)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(accent.copy(alpha = 0.88f))
                .then(
                    if (isMine) {
                        Modifier.pointerInput(note.id) {
                            detectDragGestures(
                                onDragStart = {
                                    isDragging = true
                                    isPeeking = false
                                },
                                onDragEnd = {
                                    isDragging = false
                                    latestOnDragFinished()
                                },
                                onDragCancel = {
                                    isDragging = false
                                    latestOnDragCancelled()
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    latestOnDragDelta(dragAmount.x, dragAmount.y)
                                },
                            )
                        }
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = 7.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (isMine) {
                    Icon(
                        Icons.Rounded.DragIndicator,
                        contentDescription = "Drag sticky note",
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(12.dp),
                    )
                }
                Text(
                    text = note.authorName.ifBlank { "Reader" },
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = "Hold peek",
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 8.sp,
                fontWeight = FontWeight.Medium,
            )
        }

        // Crisp note body text OR vector doodle strokes on translucent frosted card
        if (note.inkStrokes.isNotEmpty()) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp)
                    .padding(horizontal = 6.dp, vertical = 5.dp),
            ) {
                note.inkStrokes.forEach { stroke ->
                    if (stroke.points.size >= 2) {
                        val path = Path().apply {
                            moveTo(stroke.points.first().x * size.width, stroke.points.first().y * size.height)
                            stroke.points.drop(1).forEach { pt ->
                                lineTo(pt.x * size.width, pt.y * size.height)
                            }
                        }
                        drawPath(
                            path = path,
                            color = Color(stroke.colorHex),
                            style = Stroke(width = 4.5f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                    }
                }
            }
        } else {
            Text(
                text = note.body,
                color = Color(0xFF14181F),
                fontSize = 12.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }

        // Compact bottom pills: emoji reactions + reply count
        if (reactionCounts.isNotEmpty() || thread.replies.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 6.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                reactionCounts.forEach { (emoji, count) ->
                    Surface(
                        color = accent.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = if (count > 1) "$emoji $count" else emoji,
                            fontSize = 10.sp,
                            color = Color(0xFF14181F),
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                if (thread.replies.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Icon(
                            Icons.Rounded.ChatBubbleOutline,
                            contentDescription = "Replies",
                            tint = Color(0xFF475569),
                            modifier = Modifier.size(11.dp),
                        )
                        Text(
                            text = thread.replies.size.toString(),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF334155),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CollapsedStickyPin(
    thread: NoteThread,
    isHighlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val note = thread.note
    val accent = Color(note.authorColorHex)
    val badgeCount = thread.replies.size + thread.reactions.count { !it.removed }
    Box(
        modifier = modifier
            .size(30.dp)
            .clickable(onClick = onClick),
    ) {
        Surface(
            color = accent.copy(alpha = 0.94f),
            shape = CircleShape,
            shadowElevation = 4.dp,
            border = BorderStroke(if (isHighlighted) 2.5.dp else 1.5.dp, Color.White),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = note.authorName.firstOrNull()?.uppercase() ?: "N",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
        if (badgeCount > 0) {
            Surface(
                color = Color(0xFF0F172A),
                shape = CircleShape,
                border = BorderStroke(1.dp, Color.White),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(14.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = badgeCount.coerceAtMost(9).toString(),
                        color = Color.White,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}
