package com.fifokit.app.widgets

import androidx.compose.ui.graphics.Color
import androidx.glance.color.ColorProvider as DayNightColorProvider
import androidx.glance.unit.ColorProvider
import com.fifokit.app.ui.theme.FifoBackground
import com.fifokit.app.ui.theme.FifoDayShift
import com.fifokit.app.ui.theme.FifoNightShift
import com.fifokit.app.ui.theme.FifoSurface
import com.fifokit.app.domain.roster.RosterSegmentType
import com.fifokit.app.ui.theme.FifoLightAccent
import com.fifokit.app.ui.theme.FifoOrange

internal class RosterWidgetPalette(private val appearance: String) {
    private fun adaptive(light: Color, dark: Color): ColorProvider =
        when (appearance) {
            "light" -> ColorProvider(light)
            "dark" -> ColorProvider(dark)
            else -> DayNightColorProvider(day = light, night = dark)
        }

    val background = adaptive(Color(0xFFFAFAFA), FifoBackground)
    val inactive = adaptive(Color.White, FifoSurface)
    val foreground = adaptive(FifoBackground, Color.White)
    val secondary = adaptive(Color(0xFF525252), Color(0xFFC7C7C7))
    val accent = adaptive(FifoLightAccent, FifoOrange)

    val holiday = ColorProvider(Color(0xFF633B48))
    val holidayText = ColorProvider(Color(0xFFFFD8E4))

    fun shift(type: RosterSegmentType?): ColorProvider =
        when (type) {
            RosterSegmentType.WORK -> ColorProvider(FifoOrange)
            RosterSegmentType.DAY -> ColorProvider(FifoDayShift)
            RosterSegmentType.NIGHT -> ColorProvider(FifoNightShift)
            RosterSegmentType.OFF -> ColorProvider(Color(0xFFC4B5FD))
            null -> inactive
        }

    fun shiftText(type: RosterSegmentType?): ColorProvider =
        when (type) {
            RosterSegmentType.WORK, RosterSegmentType.DAY, RosterSegmentType.OFF ->
                ColorProvider(FifoBackground)
            RosterSegmentType.NIGHT -> ColorProvider(Color.White)
            null -> foreground
        }
}
