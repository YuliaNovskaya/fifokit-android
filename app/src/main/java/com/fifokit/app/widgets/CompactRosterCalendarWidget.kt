package com.fifokit.app.widgets

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.fifokit.app.MainActivity
import com.fifokit.app.data.RosterPreferences
import kotlinx.coroutines.flow.first
import com.fifokit.app.domain.roster.RosterSegmentType
import com.fifokit.app.domain.pro.ProEntitlementManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale

class CompactRosterCalendarWidget :
    GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(
        context: Context,
        id: GlanceId
    ) {
        val dataSource =
            RosterWidgetDataSource(
                context
            )

        withContext(Dispatchers.IO) {
            dataSource.prepare()
        }

        val appearanceFlow = RosterPreferences(context.applicationContext).appearance
        val initialAppearance = appearanceFlow.first()

        provideContent {
            val appearance by appearanceFlow.collectAsState(initial = initialAppearance)
            val roster by
                dataSource
                    .observeActiveRoster()
                    .collectAsState(
                        initial = null
                    )

            val entitlement by
                ProEntitlementManager
                    .entitlement
                    .collectAsState()

            val today =
                LocalDate.now()

            val month =
                YearMonth.from(today)

            Log.d(
                "FIFOKITWidget",
                "Compose Calendar isPro=" +
                        entitlement.isPro +
                        " roster=" +
                        (roster?.name
                            ?: "none") +
                        " id=" +
                        (roster?.id
                            ?: -1L)
            )

            CompactRosterCalendarContent(
                context = context,
                roster = roster,
                isPro =
                    entitlement.isPro,
                month = month,
                today = today,
                palette = RosterWidgetPalette(appearance)
            )
        }
    }
}

@Composable
private fun CompactRosterCalendarContent(
    context: Context,
    roster: WidgetRoster?,
    isPro: Boolean,
    month: YearMonth,
    today: LocalDate,
    palette: RosterWidgetPalette
) {
    // Use the compact layout at the default 4 x 2 widget size.
    val tight = LocalSize.current.height < 160.dp
    val openIntent =
        Intent(
            context,
            MainActivity::class.java
        )
            .putExtra(
                MainActivity
                    .EXTRA_WIDGET_TYPE,
                MainActivity
                    .WIDGET_TYPE_COMPACT_CALENDAR
            )

    if (!isPro) {
        openIntent.putExtra(
            MainActivity
                .EXTRA_WIDGET_DESTINATION,
            MainActivity
                .WIDGET_DESTINATION_PRO
        )
    }

    val openAction =
        actionStartActivity(
            openIntent
        )

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(
                palette.background
            )
            .clickable(
                openAction
            )
            .padding(if (tight) 4.dp else 8.dp)
    ) {
        when {
            !isPro -> {
                Text(
                    text =
                        "ROSTER CALENDAR",
                    style = TextStyle(
                        color =
                            palette.foreground,
                        fontSize = 18.sp,
                        fontWeight =
                            FontWeight.Bold
                    )
                )

                Text(
                    text =
                        "FIFOKIT Pro · Tap to unlock",
                    style = TextStyle(
                        color =
                            palette.accent,
                        fontSize = 12.sp,
                        fontWeight =
                            FontWeight.Bold
                    )
                )
            }

            roster == null -> {
                Text(
                    text =
                        "No active roster",
                    style = TextStyle(
                        color =
                            palette.foreground,
                        fontSize = 18.sp,
                        fontWeight =
                            FontWeight.Bold
                    )
                )

                Text(
                    text =
                        "Open FIFOKIT to create a roster",
                    style = TextStyle(
                        color =
                            palette.secondary,
                        fontSize = 11.sp
                    )
                )
            }

            else -> {
                Text(
                    text =
                        "FIFOKIT · " +
                                month.month
                                    .getDisplayName(
                                        JavaTextStyle
                                            .FULL,
                                        Locale
                                            .getDefault()
                                    ) +
                                " " +
                                month.year,
                    style = TextStyle(
                        color = palette.foreground,
                        fontSize = if (tight) 12.sp else 15.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )

                if (!tight) {
                    Text(
                        text = roster.name,
                        style = TextStyle(color = palette.secondary, fontSize = 11.sp),
                        maxLines = 1
                    )
                }

                WeekdayRow(palette, tight)

                CompactCalendarRows(
                    days = CompactRosterCalendarCalculator.monthCells(
                        month = month,
                        roster = roster,
                        today = today
                    ),
                    modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                    palette = palette,
                    tight = tight
                )

                CompactCalendarLegend(roster, palette, tight)
            }
        }
    }
}

@Composable
private fun WeekdayRow(palette: RosterWidgetPalette, tight: Boolean) {
    Row(modifier = GlanceModifier.fillMaxWidth()) {
        listOf("M", "T", "W", "T", "F", "S", "S").forEach { day ->
            Text(
                text = day,
                modifier = GlanceModifier.defaultWeight().padding(1.dp),
                style = TextStyle(
                    color = palette.secondary,
                    fontSize = if (tight) 8.sp else 10.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                ),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CompactCalendarRows(
    days: List<WidgetCalendarDay?>,
    modifier: GlanceModifier,
    palette: RosterWidgetPalette,
    tight: Boolean
) {
    Column(modifier = modifier) {
        days.chunked(7).forEach { week ->
            Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                week.forEach { day ->
                    val cellModifier = GlanceModifier.defaultWeight().fillMaxHeight()
                        .padding(horizontal = 1.dp, vertical = if (tight) 0.5.dp else 1.dp)
                    if (day == null) {
                        Spacer(modifier = cellModifier)
                    } else {
                        CompactCalendarDay(day, cellModifier, palette, tight)
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactCalendarDay(
    day: WidgetCalendarDay,
    modifier: GlanceModifier,
    palette: RosterWidgetPalette,
    tight: Boolean
) {
    val shift = palette.shift(day.displayShift)
    val shiftText = palette.shiftText(day.displayShift)
    val top = if (day.isPublicHoliday) palette.holiday else shift
    val todayInset = if (day.isToday) 1.dp else 0.dp

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = GlanceModifier.fillMaxSize()
                .cornerRadius(if (tight) 3.dp else 4.dp)
                .then(if (day.isToday) GlanceModifier.background(palette.foreground) else GlanceModifier)
                .padding(todayInset),
            contentAlignment = Alignment.Center
        ) {
            // Keep the PH colour on top and the roster shift on the bottom.
            Column(modifier = GlanceModifier.fillMaxSize()) {
                Box(GlanceModifier.fillMaxWidth().defaultWeight().background(top)) {}
                Box(GlanceModifier.fillMaxWidth().defaultWeight().background(shift)) {}
            }

            val numberBackground = when {
                day.isToday -> palette.foreground
                day.isPublicHoliday -> palette.holiday
                else -> shift
            }

            val numberColor = when {
                day.isToday -> palette.background
                day.isPublicHoliday -> palette.holidayText
                else -> shiftText
            }

            Text(
                text = day.date.dayOfMonth.toString(),
                modifier = GlanceModifier.background(numberBackground)
                    .padding(horizontal = if (day.isToday) 2.dp else 1.dp),
                style = TextStyle(
                    color = numberColor,
                    fontSize = if (tight) 8.sp else 11.sp,
                    fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Medium,
                    textAlign = TextAlign.Center
                ),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CompactCalendarLegend(
    roster: WidgetRoster,
    palette: RosterWidgetPalette,
    tight: Boolean
) {
    val types = if (
        (roster.isCustomRoster || roster.isShutdownRoster) &&
        roster.scheduleSegments.isNotEmpty()
    ) {
        roster.scheduleSegments.map { it.type }.toSet()
    } else {
        setOf(RosterSegmentType.WORK, RosterSegmentType.OFF)
    }

    val orderedTypes = listOf(
        RosterSegmentType.DAY,
        RosterSegmentType.NIGHT,
        RosterSegmentType.WORK,
        RosterSegmentType.OFF
    ).filter { it in types }

    Row(
        modifier = GlanceModifier.fillMaxWidth().padding(top = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically
    ) {
        orderedTypes.forEach { type ->
            Text(
                text = type.name,
                modifier = GlanceModifier.background(palette.shift(type))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
                style = TextStyle(
                    color = palette.shiftText(type),
                    fontSize = if (tight) 8.sp else 10.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                ),
                maxLines = 1
            )
            Spacer(modifier = GlanceModifier.width(4.dp))
        }
        Text(
            text = "PH",
            modifier = GlanceModifier.background(palette.holiday)
                .padding(horizontal = 4.dp, vertical = 1.dp),
            style = TextStyle(
                color = palette.holidayText,
                fontSize = if (tight) 8.sp else 10.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            ),
            maxLines = 1
        )
    }
}
