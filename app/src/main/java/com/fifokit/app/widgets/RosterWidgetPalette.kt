package com.fifokit.app.widgets

import androidx.compose.ui.graphics.Color
import androidx.glance.color.ColorProvider as DayNightColorProvider
import androidx.glance.unit.ColorProvider
import com.fifokit.app.ui.theme.FifoBackground
import com.fifokit.app.ui.theme.FifoLightAccent
import com.fifokit.app.ui.theme.FifoOrange
import com.fifokit.app.ui.theme.FifoSurfaceVariant

internal class RosterWidgetPalette(private val appearance: String) {
    private fun adaptive(light: Color, dark: Color): ColorProvider =
        when (appearance) {
            "light" -> ColorProvider(light)
            "dark" -> ColorProvider(dark)
            else -> DayNightColorProvider(day = light, night = dark)
        }

    val background = adaptive(Color(0xFFFAFAFA), FifoBackground)
    val surface = adaptive(Color(0xFFF0F0F0), FifoSurfaceVariant)
    val foreground = adaptive(FifoBackground, Color.White)
    val secondary = adaptive(Color(0xFF525252), Color(0xFFC7C7C7))
    val accent = adaptive(FifoLightAccent, FifoOrange)
}
