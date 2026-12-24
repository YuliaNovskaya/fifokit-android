package com.fifokit.app.ui.roster

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

internal data class CalendarCellPalette(
    val work: Color,
    val off: Color,
    val day: Color,
    val night: Color,
    val holiday: Color,
    val outsideRoster: Color
) {
    fun background(status: String?): Color = when (status) {
        "WORK" -> work
        "OFF" -> off
        "DAY" -> day
        "NIGHT" -> night
        else -> outsideRoster
    }
}

@Composable
internal fun calendarCellPalette() = CalendarCellPalette(
    work = Color(0xFFC4B5FD),
    // Resolve opacity once, so overlapping calendar layers cannot darken OFF.
    off = Color(0xFFF5A623).copy(alpha = 0.48f)
        .compositeOver(MaterialTheme.colorScheme.background),
    day = Color(0xFF23AD23),
    night = Color(0xFF3949AB),
    holiday = Color(0xFFF48FB1),
    outsideRoster = MaterialTheme.colorScheme.surface
)

// Pick the higher-contrast ink after the fill has been composited.
internal fun calendarCellInk(background: Color): Color =
    if (background.luminance() > 0.1791288f) Color.Black else Color.White

/**
 * A single roster, or Me above Them. Matching known states merge only when
 * both holiday flags match. Otherwise PH occupies the right half of its band.
 */
@Composable
internal fun RosterStatusCell(
    date: LocalDate,
    status: String?,
    holiday: Boolean,
    modifier: Modifier = Modifier,
    compare: Boolean = false,
    partnerStatus: String? = null,
    partnerHoliday: Boolean = false
) {
    val palette = calendarCellPalette()
    val measurer = rememberTextMeasurer()
    val merged = compare && status != null && status == partnerStatus &&
        holiday == partnerHoliday
    val description = buildString {
        append(date.toString())
        if (compare) {
            append(", Me: ${status ?: "outside roster"}")
            if (holiday) append(", public holiday for me")
            append(", Them: ${partnerStatus ?: "outside roster"}")
            if (partnerHoliday) append(", public holiday for them")
        } else {
            append(", ${status ?: "outside roster"}")
            if (holiday) append(", public holiday")
        }
    }

    Canvas(modifier.semantics { contentDescription = description }) {
        val width = size.width
        val height = size.height
        val half = height / 2f
        val regions = mutableListOf<Pair<Rect, Color>>()

        fun region(left: Float, top: Float, right: Float, bottom: Float, fill: Color) {
            val rect = Rect(left, top, right, bottom)
            regions += rect to fill
            drawRect(fill, topLeft = rect.topLeft, size = rect.size)
        }

        fun band(top: Float, bottom: Float, value: String?, isHoliday: Boolean) {
            val fill = palette.background(value)
            if (isHoliday) {
                region(0f, top, width / 2f, bottom, fill)
                region(width / 2f, top, width, bottom, palette.holiday)
            } else {
                region(0f, top, width, bottom, fill)
            }
        }

        if (!compare || merged) {
            val fill = palette.background(status)
            region(0f, 0f, width, half, if (holiday) palette.holiday else fill)
            region(0f, half, width, height, fill)
        } else {
            band(0f, half, status, holiday)
            band(half, height, partnerStatus, partnerHoliday)
        }

        fun label(value: String, y: Float, fontSize: Float, weight: FontWeight) {
            if (value.isEmpty()) return
            val style = TextStyle(
                fontSize = fontSize.sp,
                lineHeight = fontSize.sp,
                fontWeight = weight,
                platformStyle = PlatformTextStyle(includeFontPadding = false)
            )
            var layout = measurer.measure(value, style, softWrap = false, maxLines = 1)
            val availableWidth = (width - 2.dp.toPx()).coerceAtLeast(1f)
            if (layout.size.width > availableWidth) {
                layout = measurer.measure(
                    value,
                    style.copy(fontSize = (fontSize * availableWidth / layout.size.width).sp),
                    softWrap = false,
                    maxLines = 1
                )
            }
            val origin = Offset((width - layout.size.width) / 2f, height * y - layout.size.height / 2f)
            // Text may span a shift/PH boundary. Each part uses its own fill's ink.
            regions.forEach { (rect, fill) ->
                clipRect(rect.left, rect.top, rect.right, rect.bottom) {
                    drawText(layout, color = calendarCellInk(fill), topLeft = origin)
                }
            }
        }

        when {
            merged -> {
                label(date.dayOfMonth.toString(), 0.25f, 14f, FontWeight.Bold)
                label("BOTH", 0.60f, 8f, FontWeight.SemiBold)
                label(status.orEmpty(), 0.83f, 12f, FontWeight.SemiBold)
            }
            compare -> {
                label(date.dayOfMonth.toString(), 0.14f, 12f, FontWeight.Bold)
                label(status.orEmpty(), 0.38f, 12f, FontWeight.SemiBold)
                label(partnerStatus.orEmpty(), 0.75f, 12f, FontWeight.SemiBold)
            }
            else -> {
                label(date.dayOfMonth.toString(), 0.25f, 14f, FontWeight.Bold)
                label(status.orEmpty(), 0.75f, 12f, FontWeight.SemiBold)
            }
        }
    }
}
