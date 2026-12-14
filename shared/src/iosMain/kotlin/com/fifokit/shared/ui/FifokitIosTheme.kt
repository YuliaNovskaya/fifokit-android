package com.fifokit.shared.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val FifoBackground = Color(0xFF111111)
val FifoSurface = Color(0xFF1B1B1B)
val FifoSurfaceVariant = Color(0xFF242424)
val FifoOrange = Color(0xFFF5A623)
val FifoWhite = Color(0xFFFFFFFF)
val FifoTextSecondary = Color(0xFFB3B3B3)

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

// Deeper orange keeps text and controls readable on light surfaces.
private val lightColors = lightColorScheme(
    primary = Color(0xFFA85B00),
    onPrimary = Color.White,
    primaryContainer = FifoOrange,
    onPrimaryContainer = FifoBackground,
    secondary = Color(0xFFA85B00),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFDDA8),
    onSecondaryContainer = Color(0xFF332000),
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

private val typography = Typography(
    headlineMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 26.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 22.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 18.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.Normal, fontSize = 16.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 14.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp)
)

@Composable
fun FifokitIosTheme(appearance: String = "system", content: @Composable () -> Unit) {
    val dark = when (appearance) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    MaterialTheme(colorScheme = if (dark) darkColors else lightColors, typography = typography, content = content)
}

@Composable
fun FifokitPanel(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp), content = content)
    }
}
