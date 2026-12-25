package app.komnibus.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.komnibus.core.model.AppVisualStyle
import app.komnibus.core.model.DarkThemePalette
import app.komnibus.core.model.LightThemePalette
import app.komnibus.core.model.ThemeColorMode
import app.komnibus.core.ui.theme.DarkPaletteSpecs
import app.komnibus.core.ui.theme.LightPaletteSpecs

/**
 * Live UI Style, Color Mode & 14 Hero-Themed Light/Dark Palette switcher.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceBottomSheet(
    visualStyle: AppVisualStyle,
    themeColorMode: ThemeColorMode,
    lightThemePalette: LightThemePalette,
    darkThemePalette: DarkThemePalette,
    useDynamicColor: Boolean,
    onSelectVisualStyle: (AppVisualStyle) -> Unit,
    onSelectColorMode: (ThemeColorMode) -> Unit,
    onSelectLightPalette: (LightThemePalette) -> Unit,
    onSelectDarkPalette: (DarkThemePalette) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Appearance & Hero Themes",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )

            Text(
                text = "Choose Comic Hero or Clean Material 3, plus ${LightPaletteSpecs.size} Light and ${DarkPaletteSpecs.size} Dark distinct pulp palettes.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                StyleOptionCard(
                    title = "Comic Hero",
                    description = "Halftone dot textures, comic ink borders, masthead badges & hero palettes",
                    selected = visualStyle == AppVisualStyle.COMIC_HERO,
                    onClick = { onSelectVisualStyle(AppVisualStyle.COMIC_HERO) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
                StyleOptionCard(
                    title = "Clean Material 3",
                    description = "Minimalist, calm surfaces with zero comic ornaments",
                    selected = visualStyle == AppVisualStyle.CLEAN_MATERIAL,
                    onClick = { onSelectVisualStyle(AppVisualStyle.CLEAN_MATERIAL) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Color Mode",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeColorMode.entries.forEach { mode ->
                        FilterChip(
                            selected = themeColorMode == mode,
                            onClick = { onSelectColorMode(mode) },
                            label = {
                                Text(
                                    when (mode) {
                                        ThemeColorMode.DARK -> "Dark"
                                        ThemeColorMode.LIGHT -> "Light"
                                        ThemeColorMode.SYSTEM -> "System"
                                    },
                                )
                            },
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Hero Light Themes (${LightPaletteSpecs.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                LightPaletteSpecs.forEach { spec ->
                    PaletteRow(
                        displayName = spec.displayName,
                        subtitle = spec.subtitle,
                        previewBg = spec.previewBg,
                        previewPrimary = spec.previewPrimary,
                        previewSecondary = spec.previewSecondary,
                        isDarkCard = false,
                        selected = lightThemePalette == spec.palette && !useDynamicColor,
                        onClick = {
                            if (useDynamicColor) onToggleDynamicColor(false)
                            if (themeColorMode == ThemeColorMode.DARK) onSelectColorMode(ThemeColorMode.LIGHT)
                            onSelectLightPalette(spec.palette)
                        },
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Hero Dark Themes (${DarkPaletteSpecs.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                DarkPaletteSpecs.forEach { spec ->
                    PaletteRow(
                        displayName = spec.displayName,
                        subtitle = spec.subtitle,
                        previewBg = spec.previewBg,
                        previewPrimary = spec.previewPrimary,
                        previewSecondary = spec.previewSecondary,
                        isDarkCard = true,
                        selected = darkThemePalette == spec.palette && !useDynamicColor,
                        onClick = {
                            if (useDynamicColor) onToggleDynamicColor(false)
                            if (themeColorMode == ThemeColorMode.LIGHT) onSelectColorMode(ThemeColorMode.DARK)
                            onSelectDarkPalette(spec.palette)
                        },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Material You Dynamic Color",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = "Adapt accent colors from your Android wallpaper",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = useDynamicColor,
                    onCheckedChange = onToggleDynamicColor,
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun PaletteRow(
    displayName: String,
    subtitle: String,
    previewBg: Color,
    previewPrimary: Color,
    previewSecondary: Color,
    isDarkCard: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val selectedTextColor = if (isDarkCard) Color.White else Color(0xFF101218)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) previewPrimary else MaterialTheme.colorScheme.outlineVariant,
        ),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                previewBg
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            },
        ),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            HalftoneDotBackdrop(
                modifier = Modifier.matchParentSize(),
                dotColor = previewPrimary.copy(alpha = if (selected) 0.16f else 0.08f),
                spacingDp = 11f,
                fadeDirection = HalftoneFadeDirection.CORNER_RADIAL,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                    SwatchCircle(color = previewBg, border = if (isDarkCard) Color.White.copy(alpha = 0.45f) else Color.Black.copy(alpha = 0.35f))
                    SwatchCircle(color = previewPrimary, border = Color.White.copy(alpha = 0.75f))
                    SwatchCircle(color = previewSecondary, border = Color.Black.copy(alpha = 0.45f))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) selectedTextColor else MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (selected) selectedTextColor.copy(alpha = 0.80f) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (selected) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(previewPrimary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = if (previewPrimary.red * 0.3f + previewPrimary.green * 0.59f + previewPrimary.blue * 0.11f > 0.7f) {
                                Color.Black
                            } else {
                                Color.White
                            },
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SwatchCircle(color: Color, border: Color) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(color)
            .border(1.5.dp, border, CircleShape),
    )
}

@Composable
private fun StyleOptionCard(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
        ),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            },
        ),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.ExtraBold,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
