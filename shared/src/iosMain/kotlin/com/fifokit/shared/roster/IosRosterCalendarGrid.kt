package com.fifokit.shared.roster

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fifokit.shared.ui.FifoOrange

internal object IosCalendarColors {
    val work = FifoOrange
    val day = Color(0xFF23AD23)
    val night = Color(0xFF3949AB)
    val off = Color(0xFFC4B5FD)
    // Android's calendar uses the default dark Material PH colour pair.
    private val androidHolidayColors = darkColorScheme()
    val holiday = androidHolidayColors.tertiaryContainer
    val holidayText = androidHolidayColors.onTertiaryContainer

    @Composable
    fun background(type: PeriodType?): Color = when (type) {
        PeriodType.WORK -> work
        PeriodType.DAY -> day
        PeriodType.NIGHT -> night
        PeriodType.OFF -> off
        null -> MaterialTheme.colorScheme.surface
    }

    @Composable
    fun foreground(type: PeriodType?): Color = when (type) {
        PeriodType.WORK, PeriodType.DAY, PeriodType.OFF -> Color(0xFF111111)
        PeriodType.NIGHT -> Color.White
        else -> MaterialTheme.colorScheme.onSurface
    }
}

@Composable
internal fun IosRosterMonthGrid(
    month: CalendarMonth,
    start: RosterStartDate,
    schedule: RosterSchedule,
    today: RosterStartDate,
    regions: Set<HolidayRegion>,
    modifier: Modifier = Modifier,
    selectedDay: Int? = null,
    onDaySelected: ((Int) -> Unit)? = null,
    compact: Boolean = false
) {
    val firstOffset = month.daysFrom(start.year, start.month, start.day)
    val todayOffset = (today.toEpochMillis() - start.toEpochMillis()) / 86_400_000L
    val weekCount = if (compact) 6 else (month.firstWeekday + month.daysInMonth + 6) / 7
    Column(modifier, verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 0.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = if (compact) 0.dp else 4.dp)) {
            for (name in listOf("M", "T", "W", "T", "F", "S", "S")) {
                Text(name, Modifier.weight(1f), textAlign = TextAlign.Center,
                    fontSize = if (compact) 9.sp else 12.sp, fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        for (week in 0 until weekCount) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 0.dp)) {
                for (weekday in 0 until 7) {
                    val day = week * 7 + weekday - month.firstWeekday + 1
                    val size = Modifier.weight(1f).aspectRatio(1f)
                        .then(if (compact) Modifier else Modifier.padding(2.dp))
                    if (day !in 1..month.daysInMonth) {
                        Spacer(size)
                    } else {
                        val offset = firstOffset + day - 1
                        val period = schedule.status(offset)?.period?.type
                        val holiday = regions.any { it.holidayOn(month.year, month.month, day) != null }
                        val isToday = offset == todayOffset
                        val isStart = offset == 0L
                        val isSelected = selectedDay == day
                        val shape = RoundedCornerShape(if (compact) 3.dp else 6.dp)
                        val shiftColor = IosCalendarColors.background(period)
                        val shiftText = IosCalendarColors.foreground(period)
                        val topText = if (holiday) IosCalendarColors.holidayText else shiftText
                        val outline = when {
                            isToday -> MaterialTheme.colorScheme.onSurface
                            isStart -> MaterialTheme.colorScheme.outline
                            else -> Color.Transparent
                        }
                        Box(size.clip(shape).background(shiftColor)
                            .then(if (onDaySelected != null) Modifier.clickable { onDaySelected(day) } else Modifier)
                            .semantics(mergeDescendants = true) {
                                contentDescription = "$day ${iosMonthNames[month.month - 1]} ${month.year}, " +
                                    (period?.label ?: if (offset < 0) "Before roster starts" else "After shutdown ends") +
                                    (if (holiday) ", public holiday" else "") +
                                    (if (isToday) ", today" else "") +
                                    (if (isStart) ", roster start" else "")
                                selected = isSelected
                            }) {
                            Column(Modifier.fillMaxSize()) {
                                Box(Modifier.weight(1f).fillMaxWidth()
                                    .background(if (holiday) IosCalendarColors.holiday else shiftColor),
                                    contentAlignment = Alignment.Center) {
                                    if (!compact) {
                                        Row(verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(day.toString(), fontSize = 15.sp, lineHeight = 17.sp,
                                                fontWeight = if (isToday) FontWeight.ExtraBold else FontWeight.SemiBold,
                                                color = if (isToday) MaterialTheme.colorScheme.surface else topText,
                                                modifier = Modifier
                                                    .background(if (isToday) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                                        RoundedCornerShape(4.dp))
                                                    .padding(horizontal = 3.dp))
                                            if (holiday) Text("PH", fontSize = 8.sp, lineHeight = 10.sp,
                                                fontWeight = FontWeight.Bold, color = topText)
                                        }
                                    }
                                }
                                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    if (!compact && period != null) {
                                        Text(period.name, fontSize = 10.sp, lineHeight = 12.sp,
                                            fontWeight = FontWeight.SemiBold, color = shiftText, maxLines = 1)
                                    }
                                }
                            }
                            if (compact) {
                                Text(day.toString(), fontSize = 9.sp, lineHeight = 11.sp,
                                    fontWeight = if (isToday) FontWeight.ExtraBold else FontWeight.Medium,
                                    color = if (holiday) IosCalendarColors.holidayText else shiftText,
                                    modifier = Modifier.align(Alignment.Center)
                                        .background(if (holiday) IosCalendarColors.holiday else Color.Transparent,
                                            RoundedCornerShape(2.dp)))
                            }
                            // Draw outlines above both halves so PH fills cannot hide today.
                            Box(Modifier.matchParentSize().border(
                                if (isToday) (if (compact) 2.dp else 3.dp) else 1.dp, outline, shape))
                            if (isSelected) Box(Modifier.matchParentSize().padding(4.dp)
                                .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(3.dp)))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun IosRosterYearGrid(
    year: Int,
    start: RosterStartDate,
    schedule: RosterSchedule,
    today: RosterStartDate,
    regions: Set<HolidayRegion>
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in 0 until 6) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (column in 0 until 2) {
                    val month = CalendarMonth(year, row * 2 + column + 1)
                    Surface(Modifier.weight(1f), shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant) {
                        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(iosMonthNames[month.month - 1], Modifier.fillMaxWidth(),
                                style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                            IosRosterMonthGrid(month, start, schedule, today, regions, compact = true)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun IosCalendarLegend(schedule: RosterSchedule) {
    val types = if (schedule.custom) schedule.periods.map { it.type }.toSet()
        else setOf(PeriodType.WORK, PeriodType.OFF)
    val labels = buildList {
        for (type in listOf(PeriodType.DAY, PeriodType.NIGHT, PeriodType.WORK, PeriodType.OFF)) {
            if (type in types) add(Triple(type.name, IosCalendarColors.background(type), IosCalendarColors.foreground(type)))
        }
        add(Triple("PH", IosCalendarColors.holiday, IosCalendarColors.holidayText))
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((label, background, foreground) in labels) {
                Surface(shape = MaterialTheme.shapes.small, color = background, contentColor = foreground) {
                    Text(label, Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Text("Thick border = today · Thin border = roster start",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("PH = public holiday · Blank = outside roster",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
