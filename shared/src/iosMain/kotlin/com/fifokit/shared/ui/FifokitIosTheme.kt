package com.fifokit.shared.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Mirrors app/src/main/java/com/fifokit/app/ui/theme/Color.kt.
val FifoBackground = Color(0xFF111111)
val FifoSurface = Color(0xFF1B1B1B)
val FifoSurfaceVariant = Color(0xFF242424)
val FifoOrange = Color(0xFFF5A623)
val FifoWhite = Color(0xFFFFFFFF)
val FifoTextSecondary = Color(0xFFB3B3B3)

private val colors = darkColorScheme(
    primary = FifoOrange,
    onPrimary = FifoBackground,
    background = FifoBackground,
    onBackground = FifoWhite,
    surface = FifoSurface,
    onSurface = FifoWhite,
    surfaceVariant = FifoSurfaceVariant,
    onSurfaceVariant = FifoTextSecondary,
    outline = Color(0xFF525252),
    secondary = FifoOrange,
    onSecondary = FifoBackground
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
fun FifokitIosTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = typography, content = content)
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
        border = BorderStroke(1.dp, FifoSurfaceVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp), content = content)
    }
}
