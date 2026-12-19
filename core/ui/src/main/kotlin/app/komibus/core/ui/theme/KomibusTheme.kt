package app.komibus.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val KomibusCrimson = Color(0xFFE62429)
private val KomibusCrimsonDark = Color(0xFFFF5449)
private val KomibusCobalt = Color(0xFF3B82F6)
private val KomibusGold = Color(0xFFF59E0B)

private val KomibusDarkColors = darkColorScheme(
    primary = KomibusCrimsonDark,
    onPrimary = Color(0xFF280002),
    primaryContainer = Color(0xFF5C0B0E),
    onPrimaryContainer = Color(0xFFFFDAD6),
    secondary = KomibusCobalt,
    onSecondary = Color(0xFF001D4A),
    secondaryContainer = Color(0xFF162B4E),
    onSecondaryContainer = Color(0xFFD6E3FF),
    tertiary = KomibusGold,
    onTertiary = Color(0xFF2B1900),
    background = Color(0xFF0C0D10),
    onBackground = Color(0xFFF3F4F6),
    surface = Color(0xFF121419),
    onSurface = Color(0xFFF3F4F6),
    surfaceVariant = Color(0xFF1C1F26),
    onSurfaceVariant = Color(0xFFAEB4C0),
    outline = Color(0xFF343946),
)

private val KomibusLightColors = lightColorScheme(
    primary = KomibusCrimson,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDAD6),
    onPrimaryContainer = Color(0xFF410002),
    secondary = Color(0xFF1D4ED8),
    onSecondary = Color.White,
    background = Color(0xFFF9FAFB),
    onBackground = Color(0xFF111318),
    surface = Color.White,
    onSurface = Color(0xFF111318),
    surfaceVariant = Color(0xFFEEF0F4),
    onSurfaceVariant = Color(0xFF4B5563),
)

@Composable
fun KomibusTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && darkTheme -> dynamicDarkColorScheme(context)
        dynamicColor && !darkTheme -> dynamicLightColorScheme(context)
        darkTheme -> KomibusDarkColors
        else -> KomibusLightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content,
    )
}
