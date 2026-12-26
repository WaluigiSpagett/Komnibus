package app.komnibus.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.komnibus.core.model.AppVisualStyle
import app.komnibus.core.ui.theme.LocalKomnibusDarkPalette
import app.komnibus.core.ui.theme.LocalKomnibusEInkMode
import app.komnibus.core.ui.theme.LocalKomnibusIsDark
import app.komnibus.core.ui.theme.LocalKomnibusLightPalette
import app.komnibus.core.ui.theme.LocalKomnibusStyle
import app.komnibus.core.ui.theme.spec
import coil3.compose.AsyncImage

/**
 * Crisp hard-offset comic-panel drop shadow for authentic graphic-novel framing in [AppVisualStyle.COMIC_HERO].
 * Uses DC Hero Cobalt Blue offset in Dark mode and crisp Ink Black offset in Marvel Light mode.
 */
@Composable
fun Modifier.comicPanelFrameShadow(
    cornerRadius: Dp = 12.dp,
    offsetDp: Dp = 4.dp,
): Modifier {
    val isHero = LocalKomnibusStyle.current == AppVisualStyle.COMIC_HERO
    if (!isHero) return this
    val isDark = LocalKomnibusIsDark.current
    val shadowColor = if (isDark) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.36f)
    } else {
        Color(0xFF101218).copy(alpha = 0.24f)
    }
    return this.drawBehind {
        val off = offsetDp.toPx()
        val r = cornerRadius.toPx()
        drawRoundRect(
            color = shadowColor,
            topLeft = Offset(off, off),
            size = size,
            cornerRadius = CornerRadius(r, r),
        )
    }
}

enum class HalftoneFadeDirection {
    TOP_TO_BOTTOM,
    BOTTOM_TO_TOP,
    CORNER_RADIAL,
    SUBTLE_UNIFORM,
}

/**
 * Subtle procedural comic halftone dot pattern drawn natively on GPU Canvas.
 * Only visible in [AppVisualStyle.COMIC_HERO].
 */
@Composable
fun HalftoneDotBackdrop(
    modifier: Modifier = Modifier,
    dotColor: Color = if (LocalKomnibusIsDark.current) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
    } else {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
    },
    spacingDp: Float = 13f,
    fadeDirection: HalftoneFadeDirection = HalftoneFadeDirection.TOP_TO_BOTTOM,
    maxDotRadiusDp: Float = 1.9f,
) {
    if (LocalKomnibusStyle.current != AppVisualStyle.COMIC_HERO || LocalKomnibusEInkMode.current) return
    Canvas(modifier = modifier) {
        val spacing = spacingDp.dp.toPx().coerceAtLeast(4f)
        val width = size.width.coerceAtLeast(1f)
        val height = size.height.coerceAtLeast(1f)
        val maxRadius = maxDotRadiusDp.dp.toPx()
        var row = 0
        var y = spacing * 0.5f
        while (y < height) {
            val xOffset = if (row % 2 == 0) 0f else spacing * 0.5f
            var x = xOffset + spacing * 0.5f
            val yNorm = (y / height).coerceIn(0f, 1f)
            while (x < width) {
                val fade = when (fadeDirection) {
                    HalftoneFadeDirection.TOP_TO_BOTTOM -> (1f - yNorm).coerceIn(0.12f, 1f)
                    HalftoneFadeDirection.BOTTOM_TO_TOP -> yNorm.coerceIn(0.12f, 1f)
                    HalftoneFadeDirection.CORNER_RADIAL -> {
                        val dx = 1f - (x / width).coerceIn(0f, 1f)
                        val dy = (y / height).coerceIn(0f, 1f)
                        val dist = kotlin.math.sqrt(dx * dx + dy * dy)
                        (1f - dist * 0.95f).coerceIn(0f, 1f)
                    }
                    HalftoneFadeDirection.SUBTLE_UNIFORM -> 0.55f
                }
                if (fade > 0.08f) {
                    val radius = (maxRadius * fade).coerceAtLeast(0.7f)
                    drawCircle(
                        color = dotColor.copy(alpha = dotColor.alpha * fade),
                        radius = radius,
                        center = Offset(x, y),
                    )
                }
                x += spacing
            }
            y += spacing
            row++
        }
    }
}

/**
 * Full-screen layered comic-page halftone backdrop for [AppVisualStyle.COMIC_HERO]:
 * - Gentle Ben-Day paper grain across the entire screen so every view has comic texture & life
 * - Bolder top-to-bottom masthead halftone fade
 * - Subtle bottom-to-top footer halftone wash
 * Renders nothing in [AppVisualStyle.CLEAN_MATERIAL].
 */
@Composable
fun ComicPaperBackdrop(
    modifier: Modifier = Modifier,
    topHeightDp: Float = 220f,
    bottomHeightDp: Float = 112f,
) {
    if (LocalKomnibusStyle.current != AppVisualStyle.COMIC_HERO || LocalKomnibusEInkMode.current) return
    val isDark = LocalKomnibusIsDark.current
    Box(modifier = modifier.fillMaxSize()) {
        HalftoneDotBackdrop(
            modifier = Modifier.fillMaxSize(),
            dotColor = MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.085f else 0.055f),
            spacingDp = 16f,
            fadeDirection = HalftoneFadeDirection.SUBTLE_UNIFORM,
            maxDotRadiusDp = 1.45f,
        )
        HalftoneDotBackdrop(
            modifier = Modifier
                .fillMaxWidth()
                .height(topHeightDp.dp),
            dotColor = MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.25f else 0.16f),
            spacingDp = 12f,
            fadeDirection = HalftoneFadeDirection.TOP_TO_BOTTOM,
            maxDotRadiusDp = 2.1f,
        )
        HalftoneDotBackdrop(
            modifier = Modifier
                .fillMaxWidth()
                .height(bottomHeightDp.dp)
                .align(Alignment.BottomCenter),
            dotColor = MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.15f else 0.10f),
            spacingDp = 12f,
            fadeDirection = HalftoneFadeDirection.BOTTOM_TO_TOP,
            maxDotRadiusDp = 1.85f,
        )
    }
}

/**
 * Iconic comic masthead wordmark:
 * Adapts its badge color and issue tag to the selected Light Hero or Dark Hero theme palette.
 */
@Composable
fun KomnibusBrandWordmark(
    modifier: Modifier = Modifier,
) {
    val lightPalette = LocalKomnibusLightPalette.current
    val darkPalette = LocalKomnibusDarkPalette.current
    val isDark = LocalKomnibusIsDark.current
    KomnibusPageTitleBadge(
        title = "Komnibus",
        tag = if (isDark) darkPalette.spec().issueTag else lightPalette.spec().issueTag,
        modifier = modifier,
    )
}

/**
 * Consistent comic-book masthead badge used across ALL top-level screens in [AppVisualStyle.COMIC_HERO]
 * (Marvel Red + Action Yellow + Ink Black in Light Mode; Character Dark Primary + Secondary in Dark Mode),
 * gracefully falling back to clean Material typography in [AppVisualStyle.CLEAN_MATERIAL].
 */
@Composable
fun KomnibusPageTitleBadge(
    title: String,
    tag: String? = null,
    modifier: Modifier = Modifier,
) {
    val style = LocalKomnibusStyle.current
    val isDark = LocalKomnibusIsDark.current
    if (style == AppVisualStyle.COMIC_HERO) {
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primary,
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(
                    width = 1.6.dp,
                    color = if (isDark) MaterialTheme.colorScheme.secondary else Color(0xFF101218),
                ),
                modifier = Modifier
                    .weight(1f, fill = false)
                    .comicPanelFrameShadow(cornerRadius = 4.dp, offsetDp = 3.dp),
            ) {
                Text(
                    text = title.uppercase(),
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontWeight = FontWeight.Black,
                    fontSize = 18.sp,
                    letterSpacing = 1.2.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                )
            }
            if (!tag.isNullOrBlank()) {
                Surface(
                    color = if (isDark) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondary,
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(
                        width = 1.2.dp,
                        color = if (isDark) MaterialTheme.colorScheme.primary else Color(0xFF101218),
                    ),
                ) {
                    Text(
                        text = tag.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Black,
                        fontSize = 10.sp,
                        letterSpacing = 0.8.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        color = if (isDark) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSecondary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                    )
                }
            }
        }
    } else {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier,
        )
    }
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
) {
    val isHero = LocalKomnibusStyle.current == AppVisualStyle.COMIC_HERO
    val isDark = LocalKomnibusIsDark.current
    Box(
        modifier = modifier.fillMaxWidth(),
    ) {
        if (isHero) {
            HalftoneDotBackdrop(
                modifier = Modifier
                    .matchParentSize()
                    .padding(horizontal = 16.dp),
                dotColor = MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.13f else 0.085f),
                spacingDp = 9f,
                fadeDirection = HalftoneFadeDirection.CORNER_RADIAL,
                maxDotRadiusDp = 1.35f,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                if (isHero) {
                    Box(
                        modifier = Modifier
                            .width(5.dp)
                            .height(18.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
                Text(
                    text = if (isHero) title.uppercase() else title,
                    style = if (isHero) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                    fontWeight = if (isHero) FontWeight.Black else FontWeight.Bold,
                    letterSpacing = if (isHero) 1.0.sp else 0.sp,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (actionLabel != null && onActionClick != null) {
                TextButton(onClick = onActionClick) {
                    Text(
                        text = if (isHero) actionLabel.uppercase() else actionLabel,
                        fontWeight = FontWeight.Black,
                        color = if (isHero && isDark) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                        letterSpacing = if (isHero) 0.7.sp else 0.sp,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/**
 * Marvel/WEBTOON-inspired Hero "Continue Reading" card with GPU-blurred cover backdrop,
 * crisp 2:3 comic poster art, progress bar, and instant Resume CTA.
 */
@Composable
fun HeroContinueCard(
    workTitle: String,
    entryTitle: String,
    coverUrl: String?,
    progressFraction: Float,
    pageSummary: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeLabel: String? = null,
    onDismiss: (() -> Unit)? = null,
) {
    val isHero = LocalKomnibusStyle.current == AppVisualStyle.COMIC_HERO
    val isDark = LocalKomnibusIsDark.current
    val corner = 14.dp
    val shape = RoundedCornerShape(corner)
    val showDistinctEntry = entryTitle.isNotBlank() && !entryTitle.equals(workTitle, ignoreCase = true)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .comicPanelFrameShadow(cornerRadius = corner, offsetDp = 4.dp)
            .clickable(onClick = onClick),
        shape = shape,
        border = if (isHero) {
            BorderStroke(
                width = 1.6.dp,
                color = if (isDark) MaterialTheme.colorScheme.primary.copy(alpha = 0.75f) else Color(0xFF14161E),
            )
        } else {
            null
        },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isHero) 4.dp else 1.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (isHero) 208.dp else 176.dp),
        ) {
            if (isHero && !coverUrl.isNullOrBlank()) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .matchParentSize()
                        .blur(18.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle),
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0xEB05070C),
                                    Color(0xD205070C),
                                    Color(0x9E05070C),
                                ),
                            ),
                        ),
                )
                HalftoneDotBackdrop(
                    modifier = Modifier.matchParentSize(),
                    dotColor = if (isDark) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                    } else {
                        Color.White.copy(alpha = 0.10f)
                    },
                )
            } else if (isHero) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.surfaceVariant,
                                    MaterialTheme.colorScheme.surface,
                                ),
                            ),
                        ),
                )
                HalftoneDotBackdrop(modifier = Modifier.matchParentSize())
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .height(if (isHero) 158.dp else 120.dp)
                        .aspectRatio(0.67f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoStories,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp),
                    )
                    if (!coverUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = coverUrl,
                            contentDescription = workTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val hasDarkBackdrop = isHero && (!coverUrl.isNullOrBlank() || isDark)
                    val primaryTextColor = if (hasDarkBackdrop) Color.White else MaterialTheme.colorScheme.onSurface
                    val secondaryTextColor = if (hasDarkBackdrop) Color.White.copy(alpha = 0.80f) else MaterialTheme.colorScheme.onSurfaceVariant
                    val resolvedBadge = badgeLabel?.takeIf { it.isNotBlank() }
                        ?: if (isHero) "NOW READING" else "Continue Reading"

                    Surface(
                        color = if (isHero && isDark) {
                            MaterialTheme.colorScheme.primary
                        } else if (isHero) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        },
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier.padding(end = if (onDismiss != null) 34.dp else 0.dp),
                    ) {
                        Text(
                            text = if (isHero) resolvedBadge.uppercase() else resolvedBadge,
                            color = when {
                                isHero && isDark -> MaterialTheme.colorScheme.onPrimary
                                isHero -> MaterialTheme.colorScheme.onSecondary
                                else -> MaterialTheme.colorScheme.primary
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.7.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }

                    Text(
                        text = workTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryTextColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (showDistinctEntry) {
                        Text(
                            text = entryTitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = secondaryTextColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = pageSummary,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = secondaryTextColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Spacer(modifier = Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { progressFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = if (hasDarkBackdrop) Color.White.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant,
                    )

                    Spacer(modifier = Modifier.height(6.dp))
                    Button(
                        onClick = onClick,
                        shape = RoundedCornerShape(6.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isHero) "RESUME ISSUE" else "Resume",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

            if (onDismiss != null) {
                Surface(
                    onClick = onDismiss,
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.56f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .size(28.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Remove from Continue Reading",
                            tint = Color.White.copy(alpha = 0.92f),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Authentic 2:3 comic poster cover card used across Discovery Home & Library grids.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ComicPosterCard(
    title: String,
    subtitle: String?,
    coverUrl: String?,
    badge: String? = null,
    unreadCount: Int? = null,
    isSelected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isHero = LocalKomnibusStyle.current == AppVisualStyle.COMIC_HERO
    val isDark = LocalKomnibusIsDark.current
    val corner = 10.dp
    val shape = RoundedCornerShape(corner)

    Card(
        modifier = modifier
            .comicPanelFrameShadow(cornerRadius = corner, offsetDp = 3.dp)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        shape = shape,
        border = when {
            isSelected -> BorderStroke(width = 3.dp, color = MaterialTheme.colorScheme.primary)
            isHero -> BorderStroke(
                width = 1.5.dp,
                color = if (isDark) MaterialTheme.colorScheme.outline else Color(0xFF161922),
            )
            else -> null
        },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isHero) 3.dp else 1.dp),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.67f)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                if (coverUrl != null) {
                    AsyncImage(
                        model = coverUrl,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.secondaryContainer,
                                        MaterialTheme.colorScheme.surfaceVariant,
                                    ),
                                ),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoStories,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(34.dp),
                        )
                        HalftoneDotBackdrop(
                            modifier = Modifier.fillMaxSize(),
                            dotColor = MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.16f else 0.12f),
                            spacingDp = 9f,
                            fadeDirection = HalftoneFadeDirection.CORNER_RADIAL,
                            maxDotRadiusDp = 1.5f,
                        )
                    }
                }

                if (isHero) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f)),
                                ),
                            ),
                    )
                }

                if (!badge.isNullOrBlank()) {
                    val badgeBg = when {
                        isHero && !isDark -> MaterialTheme.colorScheme.secondary // Action Yellow corner box in Marvel Light
                        isHero && isDark -> MaterialTheme.colorScheme.primary // DC Hero Blue corner box in Gotham Dark
                        else -> MaterialTheme.colorScheme.secondaryContainer
                    }
                    val badgeFg = when {
                        isHero && !isDark -> MaterialTheme.colorScheme.onSecondary
                        isHero && isDark -> MaterialTheme.colorScheme.onPrimary
                        else -> MaterialTheme.colorScheme.onSecondaryContainer
                    }
                    Surface(
                        color = badgeBg,
                        shape = RoundedCornerShape(4.dp),
                        border = if (isHero) {
                            BorderStroke(1.2.dp, if (isDark) MaterialTheme.colorScheme.secondary else Color(0xFF101218))
                        } else {
                            null
                        },
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp),
                    ) {
                        Text(
                            text = if (isHero) badge.uppercase() else badge,
                            color = badgeFg,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Black,
                            fontSize = 10.sp,
                            letterSpacing = 0.6.sp,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }

                if (unreadCount != null && unreadCount > 0 && !isSelected) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp),
                    ) {
                        Text(
                            text = if (unreadCount > 99) "99+" else "$unreadCount",
                            color = MaterialTheme.colorScheme.onPrimary,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Black,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }

                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)),
                    )
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(26.dp)
                            .background(Color.White, CircleShape),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 78.dp),
            ) {
                HalftoneDotBackdrop(
                    modifier = Modifier.matchParentSize(),
                    dotColor = MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.14f else 0.09f),
                    spacingDp = 8f,
                    fadeDirection = HalftoneFadeDirection.CORNER_RADIAL,
                    maxDotRadiusDp = 1.35f,
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (isHero) FontWeight.ExtraBold else FontWeight.SemiBold,
                        minLines = 2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isHero && isDark) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        fontWeight = if (isHero) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
fun KomnibusEmptyStateCard(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    ctaLabel: String? = null,
    onCtaClick: (() -> Unit)? = null,
) {
    val isHero = LocalKomnibusStyle.current == AppVisualStyle.COMIC_HERO
    val isDark = LocalKomnibusIsDark.current
    val corner = if (isHero) 14.dp else 14.dp

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .comicPanelFrameShadow(cornerRadius = corner, offsetDp = 3.dp),
        shape = RoundedCornerShape(corner),
        border = if (isHero) {
            BorderStroke(
                width = 1.5.dp,
                color = if (isDark) MaterialTheme.colorScheme.outline else Color(0xFF181B24),
            )
        } else {
            null
        },
        colors = CardDefaults.cardColors(
            containerColor = if (isHero) {
                MaterialTheme.colorScheme.surface
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
            },
        ),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            if (isHero) {
                HalftoneDotBackdrop(
                    modifier = Modifier.matchParentSize(),
                    dotColor = if (isDark) {
                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f)
                    } else {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.09f)
                    },
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Surface(
                    color = if (isHero && isDark) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.20f)
                    } else if (isHero) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = if (isHero) {
                        BorderStroke(
                            1.3.dp,
                            if (isDark) MaterialTheme.colorScheme.primary else Color(0xFF101218),
                        )
                    } else {
                        null
                    },
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(12.dp)
                            .size(30.dp),
                        tint = when {
                            isHero && isDark -> MaterialTheme.colorScheme.secondary
                            isHero -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.primary
                        },
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = if (isHero) title.uppercase() else title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (isHero) FontWeight.Black else FontWeight.SemiBold,
                    letterSpacing = if (isHero) 0.5.sp else 0.sp,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (ctaLabel != null && onCtaClick != null) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = onCtaClick,
                        shape = RoundedCornerShape(if (isHero) 6.dp else 20.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Text(
                            text = if (isHero) ctaLabel.uppercase() else ctaLabel,
                            fontWeight = FontWeight.Black,
                        )
                    }
                }
            }
        }
    }
}
