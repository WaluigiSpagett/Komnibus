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

// Light Mode ("Silver Age Print"): punchy comic red on crisp newsprint white
val KomibusCrimson = Color(0xFFE62429)

// Dark Mode ("Midnight Variant Cover"): electric action yellow + neon cyan + hot punch magenta on midnight ink
val KomibusActionYellow = Color(0xFFFFD026)
val KomibusNeonCyan = Color(0xFF22D3EE)
val KomibusHotPunch = Color(0xFFFF3358)
val KomibusMidnightInk = Color(0xFF070913)
val KomibusMidnightPanel = Color(0xFF111626)
val KomibusMidnightElevated = Color(0xFF182036)

val LocalKomibusStyle = staticCompositionLocalOf { AppVisualStyle.COMIC_HERO }
val LocalKomibusIsDark = staticCompositionLocalOf { true }

/**
 * Distinct "Midnight Variant Cover" Comic Hero Dark Mode:
 * Electric Action Yellow primary (with pitch-black ink text for unmistakable comic pop),
 * Neon Cyan secondary highlights, Hot Punch tertiary badges, and crisp bright panel outlines.
 */
private val ComicHeroDarkColors = darkColorScheme(
    primary = KomibusActionYellow,
    onPrimary = Color(0xFF080A12),
    primaryContainer = Color(0xFF332905),
    onPrimaryContainer = Color(0xFFFFE98A),
    secondary = KomibusNeonCyan,
    onSecondary = Color(0xFF031922),
    secondaryContainer = Color(0xFF0C2B3B),
    onSecondaryContainer = Color(0xFFADF2FF),
    tertiary = KomibusHotPunch,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFF4A0A1B),
    onTertiaryContainer = Color(0xFFFFD9E0),
    background = KomibusMidnightInk,
    onBackground = Color(0xFFF6F8FF),
    surface = KomibusMidnightPanel,
    onSurface = Color(0xFFF6F8FF),
    surfaceVariant = KomibusMidnightElevated,
    onSurfaceVariant = Color(0xFFB3C0D9),
    outline = Color(0xFF3B4B72),
    outlineVariant = Color(0xFF24304C),
)

/**
 * Classic "Silver Age Print" Comic Hero Light Mode:
 * Bright comic book crimson on warm newsprint white with crisp black ink borders.
 */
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
    background = Color(0xFFF6F5F0),
    onBackground = Color(0xFF101218),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF101218),
    surfaceVariant = Color(0xFFEBE9E2),
    onSurfaceVariant = Color(0xFF4B5263),
    outline = Color(0xFF181B24),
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
        fontWeight = FontWeight.Black,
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

    CompositionLocalProvider(
        LocalKomibusStyle provides visualStyle,
        LocalKomibusIsDark provides darkTheme,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            content = content,
        )
    }
}
