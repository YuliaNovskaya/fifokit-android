package com.fifokit.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val darkColors = darkColorScheme(
    primary = FifoOrange,
    onPrimary = FifoBackground,
    primaryContainer = Color(0xFF493214),
    onPrimaryContainer = Color(0xFFFFDDA8),
    secondary = FifoOrange,
    onSecondary = FifoBackground,
    secondaryContainer = Color(0xFF493214),
    onSecondaryContainer = Color(0xFFFFDDA8),
    tertiary = Color(0xFFC4B5FD),
    onTertiary = Color(0xFF251548),
    tertiaryContainer = Color(0xFF48326E),
    onTertiaryContainer = Color(0xFFEADDFF),
    background = FifoBackground,
    onBackground = FifoWhite,
    surface = FifoSurface,
    onSurface = FifoWhite,
    surfaceVariant = FifoSurfaceVariant,
    onSurfaceVariant = FifoTextSecondary,
    surfaceTint = Color.Transparent,
    surfaceContainer = FifoSurface,
    surfaceContainerLow = Color(0xFF161616),
    surfaceContainerLowest = FifoBackground,
    surfaceContainerHigh = Color(0xFF303030),
    surfaceContainerHighest = Color(0xFF383838),
    surfaceBright = Color(0xFF383838),
    surfaceDim = FifoBackground,
    outline = Color(0xFF858585),
    outlineVariant = Color(0xFF444444)
)

private val lightColors = lightColorScheme(
    primary = FifoLightAccent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEADDFF),
    onPrimaryContainer = Color(0xFF21005D),
    secondary = FifoLightAccent,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE8DEF8),
    onSecondaryContainer = Color(0xFF1D192B),
    tertiary = Color(0xFF60408B),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFEADDFF),
    onTertiaryContainer = Color(0xFF251548),
    background = Color(0xFFF8F8F8),
    onBackground = FifoBackground,
    surface = Color.White,
    onSurface = FifoBackground,
    surfaceVariant = Color(0xFFF0F0F0),
    onSurfaceVariant = Color(0xFF505050),
    surfaceTint = Color.Transparent,
    surfaceContainer = Color(0xFFF0F0F0),
    surfaceContainerLow = Color(0xFFF5F5F5),
    surfaceContainerLowest = Color.White,
    surfaceContainerHigh = Color(0xFFE7E7E7),
    surfaceContainerHighest = Color(0xFFDEDEDE),
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFE7E7E7),
    outline = Color(0xFF707070),
    outlineVariant = Color(0xFFC5C5C5)
)

@Composable
fun isFifokitDarkTheme(appearance: String): Boolean =
    when (appearance) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }

@Composable
fun FIFOKITTheme(
    dark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (dark) darkColors else lightColors,
        typography = Typography,
        content = content
    )
}
