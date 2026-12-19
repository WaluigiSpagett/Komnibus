package app.komibus.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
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
import app.komibus.core.model.DarkThemePalette
import app.komibus.core.model.ThemeColorMode

// Light Mode ("Marvel Newsstand"): Classic Comic Crimson, Action Yellow & Crisp Page White
val KomibusMarvelRed = Color(0xFFE62429)
val KomibusMarvelYellow = Color(0xFFFFCC00)
val KomibusInkBlack = Color(0xFF101218)

// Dark Mode Default ("DC Gotham Noir"): Iconic DC Hero Blue, Electric Ice Blue & True Pitch Black
val KomibusDcHeroBlue = Color(0xFF0476F2)
val KomibusDcIceBlue = Color(0xFF38BDF8)
val KomibusGothamBlack = Color(0xFF05070C)
val KomibusGothamPanel = Color(0xFF0E131E)
val KomibusGothamElevated = Color(0xFF161F30)

val LocalKomibusStyle = staticCompositionLocalOf { AppVisualStyle.COMIC_HERO }
val LocalKomibusIsDark = staticCompositionLocalOf { true }
val LocalKomibusDarkPalette = staticCompositionLocalOf { DarkThemePalette.GOTHAM_NOIR }

/**
 * Display metadata & swatch preview colors for each character-inspired Dark Mode palette.
 */
data class DarkPaletteSpec(
    val palette: DarkThemePalette,
    val displayName: String,
    val subtitle: String,
    val issueTag: String,
    val previewBg: Color,
    val previewPrimary: Color,
    val previewSecondary: Color,
)

val DarkPaletteSpecs: List<DarkPaletteSpec> = listOf(
    DarkPaletteSpec(
        palette = DarkThemePalette.GOTHAM_NOIR,
        displayName = "Gotham Noir",
        subtitle = "Batman • DC Cobalt Blue & Pitch Black",
        issueTag = "GOTHAM #01",
        previewBg = KomibusGothamBlack,
        previewPrimary = KomibusDcHeroBlue,
        previewSecondary = KomibusDcIceBlue,
    ),
    DarkPaletteSpec(
        palette = DarkThemePalette.SPIDER_SYMBIOTE,
        displayName = "Spider-Verse Symbiote",
        subtitle = "Miles & Venom • Crimson, Obsidian & Bio-Cyan",
        issueTag = "SYMBIOTE #01",
        previewBg = Color(0xFF08060D),
        previewPrimary = Color(0xFFFF244C),
        previewSecondary = Color(0xFF00E5FF),
    ),
    DarkPaletteSpec(
        palette = DarkThemePalette.EMERALD_LANTERN,
        displayName = "Emerald Corps",
        subtitle = "Green Lantern • Willpower Emerald & Cosmic Gold",
        issueTag = "LANTERN #01",
        previewBg = Color(0xFF050D09),
        previewPrimary = Color(0xFF00D964),
        previewSecondary = Color(0xFFFFD54F),
    ),
    DarkPaletteSpec(
        palette = DarkThemePalette.WAKANDA_VIBRANIUM,
        displayName = "Vibranium Noir",
        subtitle = "Black Panther • Kinetic Violet & Wakanda Gold",
        issueTag = "WAKANDA #01",
        previewBg = Color(0xFF0A0614),
        previewPrimary = Color(0xFFA855F7),
        previewSecondary = Color(0xFFFACC15),
    ),
    DarkPaletteSpec(
        palette = DarkThemePalette.HELLS_KITCHEN,
        displayName = "Hell's Kitchen",
        subtitle = "Daredevil • Devil Crimson & Streetlamp Amber",
        issueTag = "KITCHEN #01",
        previewBg = Color(0xFF0F0708),
        previewPrimary = Color(0xFFDC2626),
        previewSecondary = Color(0xFFF59E0B),
    ),
)

fun DarkThemePalette.spec(): DarkPaletteSpec =
    DarkPaletteSpecs.firstOrNull { it.palette == this } ?: DarkPaletteSpecs.first()

private val GothamNoirDarkColors = darkColorScheme(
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

private val SpiderSymbioteDarkColors = darkColorScheme(
    primary = Color(0xFFFF244C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF4A0A1B),
    onPrimaryContainer = Color(0xFFFFD9DF),
    secondary = Color(0xFF00E5FF),
    onSecondary = Color(0xFF001F24),
    secondaryContainer = Color(0xFF06333D),
    onSecondaryContainer = Color(0xFFC4F8FF),
    tertiary = Color(0xFFFF6B8B),
    onTertiary = Color(0xFF33000E),
    tertiaryContainer = Color(0xFF421121),
    onTertiaryContainer = Color(0xFFFFD9E2),
    background = Color(0xFF08060D),
    onBackground = Color(0xFFF8F5FC),
    surface = Color(0xFF120F1B),
    onSurface = Color(0xFFF8F5FC),
    surfaceVariant = Color(0xFF1D182B),
    onSurfaceVariant = Color(0xFFB5ACC9),
    outline = Color(0xFF5C223B),
    outlineVariant = Color(0xFF331B2E),
)

private val EmeraldLanternDarkColors = darkColorScheme(
    primary = Color(0xFF00D964),
    onPrimary = Color(0xFF00210D),
    primaryContainer = Color(0xFF073B20),
    onPrimaryContainer = Color(0xFFC6FFDC),
    secondary = Color(0xFFFFD54F),
    onSecondary = Color(0xFF261C00),
    secondaryContainer = Color(0xFF3B2F06),
    onSecondaryContainer = Color(0xFFFFF0B8),
    tertiary = Color(0xFF34D399),
    onTertiary = Color(0xFF002114),
    tertiaryContainer = Color(0xFF0B3A29),
    onTertiaryContainer = Color(0xFFC7FCE5),
    background = Color(0xFF050D09),
    onBackground = Color(0xFFF1FBF5),
    surface = Color(0xFF0B1711),
    onSurface = Color(0xFFF1FBF5),
    surfaceVariant = Color(0xFF13261D),
    onSurfaceVariant = Color(0xFF9EC2AF),
    outline = Color(0xFF1D593A),
    outlineVariant = Color(0xFF123624),
)

private val WakandaVibraniumDarkColors = darkColorScheme(
    primary = Color(0xFFA855F7),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF321459),
    onPrimaryContainer = Color(0xFFEEDBFF),
    secondary = Color(0xFFFACC15),
    onSecondary = Color(0xFF241B00),
    secondaryContainer = Color(0xFF3A2D05),
    onSecondaryContainer = Color(0xFFFFF1B3),
    tertiary = Color(0xFFC084FC),
    onTertiary = Color(0xFF270B45),
    tertiaryContainer = Color(0xFF3B1A63),
    onTertiaryContainer = Color(0xFFF2E2FF),
    background = Color(0xFF0A0614),
    onBackground = Color(0xFFF7F2FF),
    surface = Color(0xFF140D24),
    onSurface = Color(0xFFF7F2FF),
    surfaceVariant = Color(0xFF211638),
    onSurfaceVariant = Color(0xFFBBAAD4),
    outline = Color(0xFF533380),
    outlineVariant = Color(0xFF311F4D),
)

private val HellsKitchenDarkColors = darkColorScheme(
    primary = Color(0xFFDC2626),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF470D0D),
    onPrimaryContainer = Color(0xFFFFDAD6),
    secondary = Color(0xFFF59E0B),
    onSecondary = Color(0xFF261600),
    secondaryContainer = Color(0xFF3E2604),
    onSecondaryContainer = Color(0xFFFFE5B8),
    tertiary = Color(0xFFEF4444),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFF521313),
    onTertiaryContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0F0708),
    onBackground = Color(0xFFFCF4F4),
    surface = Color(0xFF1A0E10),
    onSurface = Color(0xFFFCF4F4),
    surfaceVariant = Color(0xFF28171A),
    onSurfaceVariant = Color(0xFFC9A9AE),
    outline = Color(0xFF6B2428),
    outlineVariant = Color(0xFF3D191B),
)

private fun darkSchemeForPalette(palette: DarkThemePalette): ColorScheme = when (palette) {
    DarkThemePalette.GOTHAM_NOIR -> GothamNoirDarkColors
    DarkThemePalette.SPIDER_SYMBIOTE -> SpiderSymbioteDarkColors
    DarkThemePalette.EMERALD_LANTERN -> EmeraldLanternDarkColors
    DarkThemePalette.WAKANDA_VIBRANIUM -> WakandaVibraniumDarkColors
    DarkThemePalette.HELLS_KITCHEN -> HellsKitchenDarkColors
}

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
    secondaryContainer = Color(0xFFFFF0A6),
    onSecondaryContainer = KomibusInkBlack,
    tertiary = Color(0xFFD97706),
    onTertiary = Color.White,
    background = Color(0xFFF8F7F2),
    onBackground = KomibusInkBlack,
    surface = Color(0xFFFFFFFF),
    onSurface = KomibusInkBlack,
    surfaceVariant = Color(0xFFEEECE4),
    onSurfaceVariant = Color(0xFF424754),
    outline = Color(0xFF141720),
    outlineVariant = Color(0xFFD7D4CA),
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
    darkThemePalette: DarkThemePalette = DarkThemePalette.GOTHAM_NOIR,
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
        darkTheme -> darkSchemeForPalette(darkThemePalette)
        visualStyle == AppVisualStyle.COMIC_HERO -> ComicHeroLightColors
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
        LocalKomibusDarkPalette provides darkThemePalette,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            content = content,
        )
    }
}
