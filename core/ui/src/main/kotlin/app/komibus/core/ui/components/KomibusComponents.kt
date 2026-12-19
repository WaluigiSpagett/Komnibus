package app.komibus.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.komibus.core.model.AppVisualStyle
import app.komibus.core.ui.theme.KomibusCrimsonVibrant
import app.komibus.core.ui.theme.LocalKomibusStyle
import coil3.compose.AsyncImage

/**
 * Subtle procedural comic halftone dot pattern drawn natively on GPU Canvas.
 * Only visible in [AppVisualStyle.COMIC_HERO].
 */
@Composable
fun HalftoneDotBackdrop(
    modifier: Modifier = Modifier,
    dotColor: Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
    spacingDp: Float = 14f,
) {
    if (LocalKomibusStyle.current != AppVisualStyle.COMIC_HERO) return
    Canvas(modifier = modifier) {
        val spacing = spacingDp.dp.toPx()
        var row = 0
        var y = spacing * 0.5f
        while (y < size.height) {
            val xOffset = if (row % 2 == 0) 0f else spacing * 0.5f
            var x = xOffset + spacing * 0.5f
            val fade = (1f - (y / size.height.coerceAtLeast(1f))).coerceIn(0.15f, 1f)
            val radius = (1.8.dp.toPx() * fade).coerceAtLeast(0.7f)
            while (x < size.width) {
                drawCircle(
                    color = dotColor.copy(alpha = dotColor.alpha * fade),
                    radius = radius,
                    center = Offset(x, y),
                )
                x += spacing
            }
            y += spacing
            row++
        }
    }
}

@Composable
fun KomibusBrandWordmark(
    modifier: Modifier = Modifier,
) {
    val style = LocalKomibusStyle.current
    if (style == AppVisualStyle.COMIC_HERO) {
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                color = KomibusCrimsonVibrant,
                shape = RoundedCornerShape(4.dp),
            ) {
                Text(
                    text = "KOMIBUS",
                    color = Color.White,
                    fontWeight = FontWeight.Black,
                    fontSize = 19.sp,
                    letterSpacing = 1.6.sp,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                )
            }
            Text(
                text = "OPEN ARCHIVE",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    } else {
        Text(
            text = "Komibus",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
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
    val isHero = LocalKomibusStyle.current == AppVisualStyle.COMIC_HERO
    Row(
        modifier = modifier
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
                        .width(4.dp)
                        .height(18.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
            Text(
                text = if (isHero) title.uppercase() else title,
                style = if (isHero) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                fontWeight = if (isHero) FontWeight.Black else FontWeight.Bold,
                letterSpacing = if (isHero) 0.9.sp else 0.sp,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (actionLabel != null && onActionClick != null) {
            TextButton(onClick = onActionClick) {
                Text(
                    text = if (isHero) actionLabel.uppercase() else actionLabel,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = if (isHero) 0.6.sp else 0.sp,
                )
            }
        }
    }
}

/**
 * Marvel/WEBTOON-inspired Hero "Continue Reading" card with GPU-blurred cover backdrop,
 * crisp 2:3 comic poster art, progress bar, and instant Resume pill.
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
) {
    val isHero = LocalKomibusStyle.current == AppVisualStyle.COMIC_HERO
    val shape = RoundedCornerShape(if (isHero) 16.dp else 14.dp)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = shape,
        border = if (isHero) BorderStroke(1.2.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.8f)) else null,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isHero) 6.dp else 1.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isHero) 196.dp else 152.dp),
        ) {
            if (isHero && coverUrl != null) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(18.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0xE8090A0F),
                                    Color(0xCC090A0F),
                                    Color(0x99090A0F),
                                ),
                            ),
                        ),
                )
                HalftoneDotBackdrop(
                    modifier = Modifier.fillMaxSize(),
                    dotColor = Color.White.copy(alpha = 0.08f),
                )
            } else if (isHero) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primaryContainer,
                                    MaterialTheme.colorScheme.surface,
                                ),
                            ),
                        ),
                )
                HalftoneDotBackdrop(modifier = Modifier.fillMaxSize())
            }

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Crisp 2:3 comic poster thumbnail
                Box(
                    modifier = Modifier
                        .height(if (isHero) 160.dp else 118.dp)
                        .aspectRatio(0.67f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    if (coverUrl != null) {
                        AsyncImage(
                            model = coverUrl,
                            contentDescription = workTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.AutoStories,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(32.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    val primaryTextColor = if (isHero) Color.White else MaterialTheme.colorScheme.onSurface
                    val secondaryTextColor = if (isHero) Color.White.copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurfaceVariant

                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = if (isHero) 0.92f else 0.14f),
                        shape = RoundedCornerShape(4.dp),
                    ) {
                        Text(
                            text = if (isHero) "NOW READING" else "Continue Reading",
                            color = if (isHero) Color.White else MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.9.sp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = workTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryTextColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "$entryTitle  •  $pageSummary",
                        style = MaterialTheme.typography.bodySmall,
                        color = secondaryTextColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { progressFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = if (isHero) Color.White.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant,
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = onClick,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = Color.White,
                        ),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isHero) "RESUME ISSUE" else "Resume",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.ExtraBold,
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
@Composable
fun ComicPosterCard(
    title: String,
    subtitle: String?,
    coverUrl: String?,
    badge: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isHero = LocalKomibusStyle.current == AppVisualStyle.COMIC_HERO
    val shape = RoundedCornerShape(if (isHero) 12.dp else 10.dp)

    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = shape,
        border = if (isHero) BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)) else null,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isHero) 4.dp else 1.dp),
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
                    }
                }

                // Bottom vignette for legibility in Comic Hero mode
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
                    Surface(
                        color = if (isHero) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp),
                    ) {
                        Text(
                            text = if (isHero) badge.uppercase() else badge,
                            color = if (isHero) Color.White else MaterialTheme.colorScheme.onSecondaryContainer,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Black,
                            fontSize = 10.sp,
                            letterSpacing = 0.6.sp,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (isHero) FontWeight.ExtraBold else FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun KomibusEmptyStateCard(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    ctaLabel: String? = null,
    onCtaClick: (() -> Unit)? = null,
) {
    val isHero = LocalKomibusStyle.current == AppVisualStyle.COMIC_HERO
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(if (isHero) 16.dp else 14.dp),
        border = if (isHero) BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)) else null,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isHero) 0.55f else 0.65f),
        ),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            if (isHero) {
                HalftoneDotBackdrop(
                    modifier = Modifier.matchParentSize(),
                    dotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(12.dp)
                            .size(30.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (isHero) FontWeight.ExtraBold else FontWeight.SemiBold,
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
                        shape = RoundedCornerShape(if (isHero) 8.dp else 20.dp),
                    ) {
                        Text(
                            text = if (isHero) ctaLabel.uppercase() else ctaLabel,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}
