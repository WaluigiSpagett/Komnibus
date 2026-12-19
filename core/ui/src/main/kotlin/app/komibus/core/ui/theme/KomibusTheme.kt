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

// Light Mode ("Marvel Newsstand"): Classic Comic Crimson, Action Yellow & Crisp Page White
val KomibusMarvelRed = Color(0xFFE62429)
val KomibusMarvelYellow = Color(0xFFFFCC00)
val KomibusInkBlack = Color(0xFF101218)

// Dark Mode ("DC Gotham Noir"): Iconic DC Hero Blue, Electric Ice Blue & True Pitch Black
val KomibusDcHeroBlue = Color(0xFF0476F2)
val KomibusDcIceBlue = Color(0xFF38BDF8)
val KomibusGothamBlack = Color(0xFF05070C)
val KomibusGothamPanel = Color(0xFF0E131E)
val KomibusGothamElevated = Color(0xFF161F30)

val LocalKomibusStyle = staticCompositionLocalOf { AppVisualStyle.COMIC_HERO }
val LocalKomibusIsDark = staticCompositionLocalOf { true }

/**
 * "DC Gotham Noir" Comic Hero Dark Mode:
 * True pitch-black ink backdrop with Iconic DC Hero Cobalt Blue primary buttons/mastheads,
 * pure white typography, Electric Ice Blue highlights, and crisp steel-blue panel borders.
 */
private val ComicHeroDarkColors = darkColorScheme(
    primary = KomibusDcHeroBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF0B254B),
    onPrimaryContainer = Color(0xFFD6E9FF),
    secondary = KomibusDcIceBlue,
    onSecondary = Color(0xFF021A29),
    secondaryContainer = Color(0xFF0B2C40),
    onSecondaryContainer = Color(0xFFC8EEFF),
    tertiary = Color(0xFF60A5FA),
    onTertiary = Color(0xFF03152B),
    tertiaryContainer = Color(0xFF112645),
    onTertiaryContainer = Color(0xFFDCEBFF),
    background = KomibusGothamBlack,
    onBackground = Color(0xFFF5F8FF),
    surface = KomibusGothamPanel,
    onSurface = Color(0xFFF5F8FF),
    surfaceVariant = KomibusGothamElevated,
    onSurfaceVariant = Color(0xFFA6B6D0),
    outline = Color(0xFF28426E),
    outlineVariant = Color(0xFF1A2B47),
)

/**
 * "Marvel Newsstand" Comic Hero Light Mode:
 * Iconic Marvel Crimson Red, Classic Comic Action Yellow accents, crisp white newsprint pages,
 * and bold pitch-black ink panel borders.
 */
private val ComicHeroLightColors = lightColorScheme(
    primary = KomibusMarvelRed,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE0DF),
    onPrimaryContainer = Color(0xFF410002),
    secondary = KomibusMarvelYellow,
    onSecondary = KomibusInkBlack,
    secondaryContainer = Color(0xFFFFF3BF),
    onSecondaryContainer = Color(0xFF2B2100),
    tertiary = Color(0xFFD97706),
    onTertiary = Color.White,
    background = Color(0xFFF8F7F2),
    onBackground = KomibusInkBlack,
    surface = Color(0xFFFFFFFF),
    onSurface = KomibusInkBlack,
    surfaceVariant = Color(0xFFEEECE5),
    onSurfaceVariant = Color(0xFF4B5263),
    outline = Color(0xFF141720),
    outlineVariant = Color(0xFFD7D4CA),
)

private val CleanMaterialDarkColors = darkColorScheme(
    primary = Color(0xFF60A5FA),
    onPrimary = Color(0xFF001B3E),
    primaryContainer = Color(0xFF15345C),
    onPrimaryContainer = Color(0xFFD6E6FF),
    secondary = Color(0xFF93C5FD),
    onSecondary = Color(0xFF002140),
    background = Color(0xFF0E1014),
    onBackground = Color(0xFFECEEF2),
    surface = Color(0xFF15181F),
    onSurface = Color(0xFFECEEF2),
    surfaceVariant = Color(0xFF202530),
    onSurfaceVariant = Color(0xFFADB3C0),
    outline = Color(0xFF3A404D),
    outlineVariant = Color(0xFF282D38),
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
    outlineVariant = Color(0xFFE4E7EC),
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
