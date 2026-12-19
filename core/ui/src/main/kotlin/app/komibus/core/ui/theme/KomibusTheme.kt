package app.komibus.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.komibus.core.model.AppVisualStyle
import app.komibus.core.model.ThemeColorMode

val KomibusCrimson = Color(0xFFE62429)
val KomibusCrimsonVibrant = Color(0xFFFF3B3F)
val KomibusCobalt = Color(0xFF3B82F6)
val KomibusGold = Color(0xFFF59E0B)
val KomibusInkBlack = Color(0xFF090A0F)
val KomibusPanelSurface = Color(0xFF13161E)
val KomibusPanelElevated = Color(0xFF1B1F2B)

val LocalKomibusStyle = staticCompositionLocalOf { AppVisualStyle.COMIC_HERO }

private val ComicHeroDarkColors = darkColorScheme(
    primary = KomibusCrimsonVibrant,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF4F0A0D),
    onPrimaryContainer = Color(0xFFFFDAD6),
    secondary = KomibusCobalt,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF14284B),
    onSecondaryContainer = Color(0xFFD6E3FF),
    tertiary = KomibusGold,
    onTertiary = Color(0xFF2B1900),
    background = KomibusInkBlack,
    onBackground = Color(0xFFF5F7FA),
    surface = KomibusPanelSurface,
    onSurface = Color(0xFFF5F7FA),
    surfaceVariant = KomibusPanelElevated,
    onSurfaceVariant = Color(0xFFA8B0C2),
    outline = Color(0xFF2F3647),
)

private val ComicHeroLightColors = lightColorScheme(
    primary = KomibusCrimson,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE0DF),
    onPrimaryContainer = Color(0xFF410002),
    secondary = Color(0xFF1D4ED8),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDBEAFE),
    onSecondaryContainer = Color(0xFF1E3A8A),
    tertiary = Color(0xFFD97706),
    onTertiary = Color.White,
    background = Color(0xFFF6F5F0), // crisp subtle comic newsprint tint
    onBackground = Color(0xFF101218),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF101218),
    surfaceVariant = Color(0xFFEBE9E2),
    onSurfaceVariant = Color(0xFF4B5263),
    outline = Color(0xFF232733),
)

private val CleanMaterialDarkColors = darkColorScheme(
    primary = Color(0xFFE57373),
    onPrimary = Color(0xFF2B0002),
    primaryContainer = Color(0xFF5A1D20),
    onPrimaryContainer = Color(0xFFFFDAD6),
    secondary = Color(0xFF90CAF9),
    onSecondary = Color(0xFF002140),
    background = Color(0xFF101216),
    onBackground = Color(0xFFECEEF2),
    surface = Color(0xFF171A20),
    onSurface = Color(0xFFECEEF2),
    surfaceVariant = Color(0xFF22262F),
    onSurfaceVariant = Color(0xFFADB3C0),
    outline = Color(0xFF3A404D),
)

private val CleanMaterialLightColors = lightColorScheme(
    primary = Color(0xFFC62828),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE5E5),
    onPrimaryContainer = Color(0xFF410002),
    secondary = Color(0xFF2563EB),
    onSecondary = Color.White,
    background = Color(0xFFFAFAFC),
    onBackground = Color(0xFF14161A),
    surface = Color.White,
    onSurface = Color(0xFF14161A),
    surfaceVariant = Color(0xFFF0F2F6),
    onSurfaceVariant = Color(0xFF525866),
    outline = Color(0xFFD0D5DD),
)

private val ComicHeroTypography = Typography(
    displaySmall = TextStyle(
        fontWeight = FontWeight.Black,
        fontSize = 32.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.ExtraBold,
        fontSize = 26.sp,
        letterSpacing = (-0.25).sp,
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.ExtraBold,
        fontSize = 20.sp,
        letterSpacing = 0.sp,
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        letterSpacing = 0.2.sp,
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        letterSpacing = 0.6.sp,
    ),
)

@Composable
fun KomibusTheme(
    visualStyle: AppVisualStyle = AppVisualStyle.COMIC_HERO,
    themeColorMode: ThemeColorMode = ThemeColorMode.DARK,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeColorMode) {
        ThemeColorMode.DARK -> true
        ThemeColorMode.LIGHT -> false
        ThemeColorMode.SYSTEM -> isSystemInDarkTheme()
    }
    val context = LocalContext.current

    val colorScheme = when {
        dynamicColor && darkTheme -> dynamicDarkColorScheme(context)
        dynamicColor && !darkTheme -> dynamicLightColorScheme(context)
        visualStyle == AppVisualStyle.COMIC_HERO && darkTheme -> ComicHeroDarkColors
        visualStyle == AppVisualStyle.COMIC_HERO && !darkTheme -> ComicHeroLightColors
        darkTheme -> CleanMaterialDarkColors
        else -> CleanMaterialLightColors
    }

    val typography = if (visualStyle == AppVisualStyle.COMIC_HERO) {
        ComicHeroTypography
    } else {
        Typography()
    }

    CompositionLocalProvider(LocalKomibusStyle provides visualStyle) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            content = content,
        )
    }
}
