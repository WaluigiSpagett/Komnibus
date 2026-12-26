package app.komnibus.core.ui.theme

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
import app.komnibus.core.model.AppVisualStyle
import app.komnibus.core.model.DarkThemePalette
import app.komnibus.core.model.LightThemePalette
import app.komnibus.core.model.ThemeColorMode

// Light Mode Default ("Four-Color Classic"): Classic Comic Crimson, Action Yellow & Crisp Paper
val KomnibusHeroRed = Color(0xFFE62429)
val KomnibusHeroYellow = Color(0xFFFFCC00)
val KomnibusInkBlack = Color(0xFF101218)

// Dark Mode Default ("Brooding on Gargoyles"): Shadow Cobalt, Signal Ice & True Pitch Black
val KomnibusNoirBlue = Color(0xFF0476F2)
val KomnibusSignalIce = Color(0xFF38BDF8)
val KomnibusPitchBlack = Color(0xFF05070C)
val KomnibusNoirPanel = Color(0xFF0E131E)
val KomnibusNoirElevated = Color(0xFF161F30)

val LocalKomnibusStyle = staticCompositionLocalOf { AppVisualStyle.COMIC_HERO }
val LocalKomnibusIsDark = staticCompositionLocalOf { true }
val LocalKomnibusLightPalette = staticCompositionLocalOf { LightThemePalette.FOUR_COLOR_CLASSIC }
val LocalKomnibusDarkPalette = staticCompositionLocalOf { DarkThemePalette.CAPED_NOIR }
val LocalKomnibusEInkMode = staticCompositionLocalOf { false }

data class LightPaletteSpec(
    val palette: LightThemePalette,
    val displayName: String,
    val subtitle: String,
    val issueTag: String,
    val previewBg: Color,
    val previewPrimary: Color,
    val previewSecondary: Color,
)

data class DarkPaletteSpec(
    val palette: DarkThemePalette,
    val displayName: String,
    val subtitle: String,
    val issueTag: String,
    val previewBg: Color,
    val previewPrimary: Color,
    val previewSecondary: Color,
)

val LightPaletteSpecs: List<LightPaletteSpec> = listOf(
    LightPaletteSpec(
        palette = LightThemePalette.FOUR_COLOR_CLASSIC,
        displayName = "Four-Color Classic",
        subtitle = "Friendly Neighborhood Pulp • Hero Crimson, Action Yellow & Newsprint",
        issueTag = "ISSUE #01",
        previewBg = Color(0xFFF8F7F2),
        previewPrimary = KomnibusHeroRed,
        previewSecondary = KomnibusHeroYellow,
    ),
    LightPaletteSpec(
        palette = LightThemePalette.UP_UP_AND_AWAY,
        displayName = "Up, Up & Away!",
        subtitle = "Big Blue Boy Scout • Sky Cobalt, Sunburst Gold & Cloud Paper",
        issueTag = "CAPE #01",
        previewBg = Color(0xFFF4F8FD),
        previewPrimary = Color(0xFF1565C0),
        previewSecondary = Color(0xFFFBC02D),
    ),
    LightPaletteSpec(
        palette = LightThemePalette.POWER_RING_DAYLIGHT,
        displayName = "In Brightest Day!",
        subtitle = "Cosmic Space Cop • Hero Emerald, Starlight Lime & Mint Paper",
        issueTag = "RING #01",
        previewBg = Color(0xFFF2FAF5),
        previewPrimary = Color(0xFF0F8A43),
        previewSecondary = Color(0xFFA3E635),
    ),
    LightPaletteSpec(
        palette = LightThemePalette.SORCERER_SUPREME_ISH,
        displayName = "Mystic Cape & Mustache",
        subtitle = "Astral Sanctum • Royal Amethyst, Enchanted Gold & Parchment",
        issueTag = "SPELL #01",
        previewBg = Color(0xFFF8F5FC),
        previewPrimary = Color(0xFF7C3AED),
        previewSecondary = Color(0xFFF59E0B),
    ),
    LightPaletteSpec(
        palette = LightThemePalette.FLAME_ON_SQUAD,
        displayName = "Atomic Orange!",
        subtitle = "Super-Science Family • Flame Tangerine, Rocket Teal & Silver Paper",
        issueTag = "BLAST #01",
        previewBg = Color(0xFFFFF8F3),
        previewPrimary = Color(0xFFEA580C),
        previewSecondary = Color(0xFF06B6D4),
    ),
    LightPaletteSpec(
        palette = LightThemePalette.BUBBLEGUM_BRAWLER,
        displayName = "Pow! Zap! Magenta!",
        subtitle = "Pop-Art Rebel • Shocking Pink, Electric Cyan & Bright Paper",
        issueTag = "POW #01",
        previewBg = Color(0xFFFFF5FA),
        previewPrimary = Color(0xFFDB2777),
        previewSecondary = Color(0xFF22D3EE),
    ),
)

val DarkPaletteSpecs: List<DarkPaletteSpec> = listOf(
    DarkPaletteSpec(
        palette = DarkThemePalette.CAPED_NOIR,
        displayName = "Brooding on Gargoyles",
        subtitle = "Billionaire Night Owl • Shadow Cobalt, Signal Ice & Pitch Black",
        issueTag = "NOIR #01",
        previewBg = KomnibusPitchBlack,
        previewPrimary = KomnibusNoirBlue,
        previewSecondary = KomnibusSignalIce,
    ),
    DarkPaletteSpec(
        palette = DarkThemePalette.HELLS_ALLEY,
        displayName = "Blind Justice Alley",
        subtitle = "Rooftop Lawyer by Night • Devil Crimson, Streetlamp Amber & Alley Shadow",
        issueTag = "ALLEY #01",
        previewBg = Color(0xFF0F0708),
        previewPrimary = Color(0xFFDC2626),
        previewSecondary = Color(0xFFF59E0B),
    ),
    DarkPaletteSpec(
        palette = DarkThemePalette.SYMBIOTE_MIDNIGHT,
        displayName = "We Are... Gooey",
        subtitle = "Midnight Anti-Hero • Neon Crimson, Bio-Teal & Obsidian",
        issueTag = "OOZE #01",
        previewBg = Color(0xFF08060D),
        previewPrimary = Color(0xFFFF244C),
        previewSecondary = Color(0xFF00E5FF),
    ),
    DarkPaletteSpec(
        palette = DarkThemePalette.DONT_MAKE_ME_ANGRY,
        displayName = "Lab Accident Glow",
        subtitle = "Purple Pants Required • Radioactive Green & Shredded Violet",
        issueTag = "SMASH #01",
        previewBg = Color(0xFF060B07),
        previewPrimary = Color(0xFF22C55E),
        previewSecondary = Color(0xFFC084FC),
    ),
    DarkPaletteSpec(
        palette = DarkThemePalette.ROYAL_CLAW,
        displayName = "Cat-Suit Royalty",
        subtitle = "Stealth Monarch • Kinetic Violet, Sovereign Gold & Indigo",
        issueTag = "CLAW #01",
        previewBg = Color(0xFF0A0614),
        previewPrimary = Color(0xFFA855F7),
        previewSecondary = Color(0xFFFACC15),
    ),
    DarkPaletteSpec(
        palette = DarkThemePalette.BILLIONAIRE_TIN_CAN,
        displayName = "Cave-Built Tin Can",
        subtitle = "Powered-Armor HUD • Arc Cyan, Hot-Rod Gold & Carbon Black",
        issueTag = "MK-42",
        previewBg = Color(0xFF070A10),
        previewPrimary = Color(0xFF06B6D4),
        previewSecondary = Color(0xFFF59E0B),
    ),
    DarkPaletteSpec(
        palette = DarkThemePalette.SILVER_SPECTER,
        displayName = "Fist of the Full Moon",
        subtitle = "All-White Cape at Night • Lunar Silver, Steel Mist & Pure Black",
        issueTag = "MOON #01",
        previewBg = Color(0xFF050608),
        previewPrimary = Color(0xFFE2E8F0),
        previewSecondary = Color(0xFF94A3B8),
    ),
)

fun LightThemePalette.spec(): LightPaletteSpec =
    LightPaletteSpecs.firstOrNull { it.palette == this } ?: LightPaletteSpecs.first()

fun DarkThemePalette.spec(): DarkPaletteSpec =
    DarkPaletteSpecs.firstOrNull { it.palette == this } ?: DarkPaletteSpecs.first()

// =============================================================================
// HERO LIGHT COLOR SCHEMES (6 DISTINCT HUE FAMILIES)
// =============================================================================

private val FourColorClassicLightColors = lightColorScheme(
    primary = KomnibusHeroRed,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE0DF),
    onPrimaryContainer = Color(0xFF410002),
    secondary = KomnibusHeroYellow,
    onSecondary = KomnibusInkBlack,
    secondaryContainer = Color(0xFFFFF0A6),
    onSecondaryContainer = KomnibusInkBlack,
    tertiary = Color(0xFFD97706),
    onTertiary = Color.White,
    background = Color(0xFFF8F7F2),
    onBackground = KomnibusInkBlack,
    surface = Color(0xFFFFFFFF),
    onSurface = KomnibusInkBlack,
    surfaceVariant = Color(0xFFEEECE4),
    onSurfaceVariant = Color(0xFF424754),
    outline = Color(0xFF141720),
    outlineVariant = Color(0xFFD7D4CA),
)

private val UpUpAndAwayLightColors = lightColorScheme(
    primary = Color(0xFF1565C0),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD8E8FF),
    onPrimaryContainer = Color(0xFF001C3B),
    secondary = Color(0xFFFBC02D),
    onSecondary = KomnibusInkBlack,
    secondaryContainer = Color(0xFFFFF1B8),
    onSecondaryContainer = KomnibusInkBlack,
    tertiary = Color(0xFFD32F2F),
    onTertiary = Color.White,
    background = Color(0xFFF4F8FD),
    onBackground = KomnibusInkBlack,
    surface = Color(0xFFFFFFFF),
    onSurface = KomnibusInkBlack,
    surfaceVariant = Color(0xFFE7EFFA),
    onSurfaceVariant = Color(0xFF3E4B5E),
    outline = Color(0xFF102038),
    outlineVariant = Color(0xFFC8D7EB),
)

private val PowerRingDaylightLightColors = lightColorScheme(
    primary = Color(0xFF0F8A43),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD1FAE5),
    onPrimaryContainer = Color(0xFF022C16),
    secondary = Color(0xFFA3E635),
    onSecondary = Color(0xFF102006),
    secondaryContainer = Color(0xFFECFCCB),
    onSecondaryContainer = Color(0xFF142908),
    tertiary = Color(0xFF059669),
    onTertiary = Color.White,
    background = Color(0xFFF2FAF5),
    onBackground = Color(0xFF0D1B13),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0D1B13),
    surfaceVariant = Color(0xFFE3F2E8),
    onSurfaceVariant = Color(0xFF385242),
    outline = Color(0xFF0F291A),
    outlineVariant = Color(0xFFC2DEC9),
)

private val SorcererSupremeLightColors = lightColorScheme(
    primary = Color(0xFF7C3AED),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEDE9FE),
    onPrimaryContainer = Color(0xFF26095B),
    secondary = Color(0xFFF59E0B),
    onSecondary = KomnibusInkBlack,
    secondaryContainer = Color(0xFFFEF3C7),
    onSecondaryContainer = Color(0xFF291800),
    tertiary = Color(0xFFA855F7),
    onTertiary = Color.White,
    background = Color(0xFFF8F5FC),
    onBackground = Color(0xFF181124),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF181124),
    surfaceVariant = Color(0xFFEDE6F7),
    onSurfaceVariant = Color(0xFF4F4266),
    outline = Color(0xFF23133D),
    outlineVariant = Color(0xFFD8CCE9),
)

private val FlameOnSquadLightColors = lightColorScheme(
    primary = Color(0xFFEA580C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFEDD5),
    onPrimaryContainer = Color(0xFF3F1400),
    secondary = Color(0xFF06B6D4),
    onSecondary = Color(0xFF001E24),
    secondaryContainer = Color(0xFFCFFAFE),
    onSecondaryContainer = Color(0xFF00242B),
    tertiary = Color(0xFFF97316),
    onTertiary = Color.White,
    background = Color(0xFFFFF8F3),
    onBackground = Color(0xFF1F130C),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1F130C),
    surfaceVariant = Color(0xFFF8ECE2),
    onSurfaceVariant = Color(0xFF5D4638),
    outline = Color(0xFF2D160A),
    outlineVariant = Color(0xFFE9D4C3),
)

private val BubblegumBrawlerLightColors = lightColorScheme(
    primary = Color(0xFFDB2777),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFCE7F3),
    onPrimaryContainer = Color(0xFF440423),
    secondary = Color(0xFF22D3EE),
    onSecondary = Color(0xFF002026),
    secondaryContainer = Color(0xFFCFFAFE),
    onSecondaryContainer = Color(0xFF002329),
    tertiary = Color(0xFFEC4899),
    onTertiary = Color.White,
    background = Color(0xFFFFF5FA),
    onBackground = Color(0xFF210F19),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF210F19),
    surfaceVariant = Color(0xFFF7E6F0),
    onSurfaceVariant = Color(0xFF5E3F51),
    outline = Color(0xFF2E0E20),
    outlineVariant = Color(0xFFE8CADB),
)

private fun lightSchemeForPalette(palette: LightThemePalette): ColorScheme = when (palette) {
    LightThemePalette.FOUR_COLOR_CLASSIC -> FourColorClassicLightColors
    LightThemePalette.UP_UP_AND_AWAY -> UpUpAndAwayLightColors
    LightThemePalette.POWER_RING_DAYLIGHT -> PowerRingDaylightLightColors
    LightThemePalette.SORCERER_SUPREME_ISH -> SorcererSupremeLightColors
    LightThemePalette.FLAME_ON_SQUAD -> FlameOnSquadLightColors
    LightThemePalette.BUBBLEGUM_BRAWLER -> BubblegumBrawlerLightColors
}

// =============================================================================
// HERO DARK COLOR SCHEMES (7 DISTINCT DARK PALETTES)
// =============================================================================

private val CapedNoirDarkColors = darkColorScheme(
    primary = KomnibusNoirBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF0B254B),
    onPrimaryContainer = Color(0xFFD6E9FF),
    secondary = KomnibusSignalIce,
    onSecondary = Color(0xFF021A29),
    secondaryContainer = Color(0xFF0B2C40),
    onSecondaryContainer = Color(0xFFC8EEFF),
    tertiary = Color(0xFF60A5FA),
    onTertiary = Color(0xFF03152B),
    tertiaryContainer = Color(0xFF112645),
    onTertiaryContainer = Color(0xFFDCEBFF),
    background = KomnibusPitchBlack,
    onBackground = Color(0xFFF5F8FF),
    surface = KomnibusNoirPanel,
    onSurface = Color(0xFFF5F8FF),
    surfaceVariant = KomnibusNoirElevated,
    onSurfaceVariant = Color(0xFFA6B6D0),
    outline = Color(0xFF28426E),
    outlineVariant = Color(0xFF1A2B47),
)

private val HellsAlleyDarkColors = darkColorScheme(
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

private val SymbioteMidnightDarkColors = darkColorScheme(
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

private val DontMakeMeAngryDarkColors = darkColorScheme(
    primary = Color(0xFF22C55E),
    onPrimary = Color(0xFF03210D),
    primaryContainer = Color(0xFF0C3B1E),
    onPrimaryContainer = Color(0xFFC9FCD9),
    secondary = Color(0xFFC084FC),
    onSecondary = Color(0xFF2B0B47),
    secondaryContainer = Color(0xFF3B1760),
    onSecondaryContainer = Color(0xFFF2E2FF),
    tertiary = Color(0xFF4ADE80),
    onTertiary = Color(0xFF03240F),
    background = Color(0xFF060B07),
    onBackground = Color(0xFFF2FBF4),
    surface = Color(0xFF0E1810),
    onSurface = Color(0xFFF2FBF4),
    surfaceVariant = Color(0xFF18291C),
    onSurfaceVariant = Color(0xFFA2C2A9),
    outline = Color(0xFF2A5B36),
    outlineVariant = Color(0xFF193821),
)

private val RoyalClawDarkColors = darkColorScheme(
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

private val BillionaireTinCanDarkColors = darkColorScheme(
    primary = Color(0xFF06B6D4),
    onPrimary = Color(0xFF001F26),
    primaryContainer = Color(0xFF083542),
    onPrimaryContainer = Color(0xFFC7F6FF),
    secondary = Color(0xFFF59E0B),
    onSecondary = Color(0xFF261500),
    secondaryContainer = Color(0xFF422603),
    onSecondaryContainer = Color(0xFFFFE6B8),
    tertiary = Color(0xFFEF4444),
    onTertiary = Color.White,
    background = Color(0xFF070A10),
    onBackground = Color(0xFFF3F8FC),
    surface = Color(0xFF101622),
    onSurface = Color(0xFFF3F8FC),
    surfaceVariant = Color(0xFF1B2436),
    onSurfaceVariant = Color(0xFFA5B5CC),
    outline = Color(0xFF1D5A6E),
    outlineVariant = Color(0xFF153647),
)

private val SilverSpecterDarkColors = darkColorScheme(
    primary = Color(0xFFE2E8F0),
    onPrimary = Color(0xFF080A0E),
    primaryContainer = Color(0xFF1E2430),
    onPrimaryContainer = Color(0xFFF8FAFC),
    secondary = Color(0xFF94A3B8),
    onSecondary = Color(0xFF090C12),
    secondaryContainer = Color(0xFF1F2633),
    onSecondaryContainer = Color(0xFFE2E8F0),
    tertiary = Color(0xFFCBD5E1),
    onTertiary = Color(0xFF0F141E),
    background = Color(0xFF050608),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF0D1016),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF171C26),
    onSurfaceVariant = Color(0xFFA0AEC0),
    outline = Color(0xFF475569),
    outlineVariant = Color(0xFF262E3D),
)

private fun darkSchemeForPalette(palette: DarkThemePalette): ColorScheme = when (palette) {
    DarkThemePalette.CAPED_NOIR -> CapedNoirDarkColors
    DarkThemePalette.HELLS_ALLEY -> HellsAlleyDarkColors
    DarkThemePalette.SYMBIOTE_MIDNIGHT -> SymbioteMidnightDarkColors
    DarkThemePalette.DONT_MAKE_ME_ANGRY -> DontMakeMeAngryDarkColors
    DarkThemePalette.ROYAL_CLAW -> RoyalClawDarkColors
    DarkThemePalette.BILLIONAIRE_TIN_CAN -> BillionaireTinCanDarkColors
    DarkThemePalette.SILVER_SPECTER -> SilverSpecterDarkColors
}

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
fun KomnibusTheme(
    visualStyle: AppVisualStyle = AppVisualStyle.COMIC_HERO,
    themeColorMode: ThemeColorMode = ThemeColorMode.DARK,
    lightThemePalette: LightThemePalette = LightThemePalette.FOUR_COLOR_CLASSIC,
    darkThemePalette: DarkThemePalette = DarkThemePalette.CAPED_NOIR,
    dynamicColor: Boolean = false,
    eInkMode: Boolean = false,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeColorMode) {
        ThemeColorMode.DARK -> true
        ThemeColorMode.LIGHT -> false
        ThemeColorMode.SYSTEM -> isSystemInDarkTheme()
    }
    val context = LocalContext.current

    val colorScheme = when {
        eInkMode && darkTheme -> darkColorScheme(
            primary = Color.White,
            onPrimary = Color.Black,
            secondary = Color.White,
            onSecondary = Color.Black,
            background = Color.Black,
            onBackground = Color.White,
            surface = Color.Black,
            onSurface = Color.White,
            surfaceVariant = Color(0xFF1A1A1A),
            onSurfaceVariant = Color(0xFFE5E5E5),
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color.Black,
            surfaceContainer = Color.Black,
            surfaceContainerHigh = Color(0xFF121212),
            outline = Color.White,
            outlineVariant = Color(0xFF666666),
        )
        eInkMode && !darkTheme -> lightColorScheme(
            primary = Color.Black,
            onPrimary = Color.White,
            secondary = Color.Black,
            onSecondary = Color.White,
            background = Color.White,
            onBackground = Color.Black,
            surface = Color.White,
            onSurface = Color.Black,
            surfaceVariant = Color(0xFFEDEDED),
            onSurfaceVariant = Color(0xFF222222),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color.White,
            surfaceContainer = Color.White,
            surfaceContainerHigh = Color(0xFFF2F2F2),
            outline = Color.Black,
            outlineVariant = Color(0xFF888888),
        )
        dynamicColor && darkTheme -> dynamicDarkColorScheme(context)
        dynamicColor && !darkTheme -> dynamicLightColorScheme(context)
        darkTheme -> darkSchemeForPalette(darkThemePalette)
        visualStyle == AppVisualStyle.COMIC_HERO -> lightSchemeForPalette(lightThemePalette)
        else -> CleanMaterialLightColors
    }

    val typography = if (visualStyle == AppVisualStyle.COMIC_HERO) {
        ComicHeroTypography
    } else {
        Typography()
    }

    CompositionLocalProvider(
        LocalKomnibusStyle provides visualStyle,
        LocalKomnibusIsDark provides darkTheme,
        LocalKomnibusLightPalette provides lightThemePalette,
        LocalKomnibusDarkPalette provides darkThemePalette,
        LocalKomnibusEInkMode provides eInkMode,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            content = content,
        )
    }
}
