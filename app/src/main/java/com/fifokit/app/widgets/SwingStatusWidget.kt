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
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.fifokit.app.MainActivity
import com.fifokit.app.data.RosterPreferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class SwingStatusWidget :
    GlanceAppWidget() {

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

            val today =
                LocalDate.now()

            Log.d(
                "FIFOKITWidget",
                "Compose Swing roster=" +
                        (roster?.name
                            ?: "none") +
                        " id=" +
                        (roster?.id
                            ?: -1L)
            )

            SwingStatusContent(
                context = context,
                roster = roster,
                today = today,
                palette = RosterWidgetPalette(appearance)
            )
        }
    }
}

private val widgetDateFormatter =
    DateTimeFormatter
        .ofPattern("d MMM")

@Composable
private fun SwingStatusContent(
    context: Context,
    roster: WidgetRoster?,
    today: LocalDate,
    palette: RosterWidgetPalette
) {
    val openAppIntent =
        Intent(
            context,
            MainActivity::class.java
        ).putExtra(
            MainActivity
                .EXTRA_WIDGET_TYPE,
            MainActivity
                .WIDGET_TYPE_SWING_STATUS
        )

    val openAppAction =
        actionStartActivity(
            openAppIntent
        )

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(
                palette.background
            )
            .clickable(
                openAppAction
            )
            .padding(12.dp)
    ) {
        if (roster == null) {
            Text(
                text = "FIFOKIT",
                style = TextStyle(
                    color = palette.accent,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            )

            Text(
                text =
                    "No active roster",
                style = TextStyle(
                    color = palette.foreground,
                    fontSize = 20.sp,
                    fontWeight =
                        FontWeight.Bold
                )
            )

            Spacer(
                modifier =
                    GlanceModifier
                        .height(4.dp)
            )

            Text(
                text =
                    "Open FIFOKIT to create a roster",
                style = TextStyle(
                    color =
                        palette.secondary,
                    fontSize = 13.sp
                )
            )
        } else {
            val isBeforeStart =
                today.isBefore(
                    roster.startDate
                )

            val isAfterEnd =
                roster.isShutdownRoster &&
                        roster.endDate != null &&
                        today.isAfter(
                            roster.endDate
                        )

            val status =
                if (
                    roster.isCustomRoster &&
                    roster.scheduleSegments
                        .isNotEmpty()
                ) {
                    SwingStatusCalculator
                        .calculate(
                            date = today,
                            startDate =
                                roster.startDate,
                            segments =
                                roster.scheduleSegments,
                            repeat =
                                !roster.isShutdownRoster
                        )
                } else {
                    SwingStatusCalculator
                        .calculate(
                            date = today,
                            startDate =
                                roster.startDate,
                            workDays =
                                roster.workDays,
                            offDays =
                                roster.offDays
                        )
                }

            val shutdownEndDate = roster.endDate
            val isFinalShutdownPeriod =
                roster.isShutdownRoster &&
                        !isBeforeStart && !isAfterEnd &&
                        shutdownEndDate != null &&
                        status != null &&
                        (status.nextTransitionDate?.isAfter(shutdownEndDate) ?: true)

            val statusLabel =
                when {
                    isBeforeStart ->
                        if (roster.isShutdownRoster) {
                            "SHUTDOWN SOON"
                        } else {
                            "NOT STARTED"
                        }

                    isAfterEnd ->
                        "SHUTDOWN ENDED"

                    status?.isWorkDay == true ->
                        "ON SWING"

                    else ->
                        "OFF SWING"
                }

            val nextLabel =
                when {
                    isBeforeStart ->
                        "Starts"

                    isAfterEnd ->
                        "Ended"

                    isFinalShutdownPeriod ->
                        "Shutdown ends"

                    status?.isWorkDay == true ->
                        "R&R starts"

                    else ->
                        "Work starts"
                }

            val transitionDate =
                when {
                    isBeforeStart ->
                        roster.startDate

                    isAfterEnd || isFinalShutdownPeriod ->
                        shutdownEndDate ?: today

                    else ->
                        status?.nextTransitionDate
                            ?: (
                                roster.endDate
                                    ?: today
                            )
                }

            val periodText =
                when {
                    isBeforeStart ->
                        if (
                            roster.isShutdownRoster
                        ) {
                            "Shutdown roster"
                        } else {
                            roster.name
                        }

                    isAfterEnd ->
                        "Shutdown roster"

                    status != null ->
                        "Day " +
                                status.dayInPeriod +
                                " of " +
                                status.periodLength

                    else ->
                        "Roster inactive"
                }

            val changeText =
                when {
                    isBeforeStart ->
                        "Waiting to start"

                    isAfterEnd ->
                        "Roster inactive"

                    isFinalShutdownPeriod ->
                        if (today == shutdownEndDate) "Final day" else "Final shutdown swing"

                    status != null -> {
                        val days = status.daysUntilTransition.toLong()
                        "$days ${if (days == 1L) "day" else "days"} until change"
                    }

                    else ->
                        "Roster inactive"
                }

            Text(
                text = "FIFOKIT",
                style = TextStyle(
                    color = palette.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            )

            Spacer(
                modifier =
                    GlanceModifier
                        .height(2.dp)
            )

            Text(
                text = statusLabel,
                style = TextStyle(
                    color = palette.foreground,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
            )

            Text(
                text = periodText,
                style = TextStyle(
                    color = palette.secondary,
                    fontSize = 16.sp
                )
            )

            Text(
                text = changeText,
                style = TextStyle(
                    color = palette.secondary,
                    fontSize = 15.sp
                )
            )

            Text(
                text =
                    nextLabel +
                            " " +
                            transitionDate
                                .format(
                                    widgetDateFormatter
                                ),
                style = TextStyle(
                    color = palette.accent,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
            )

            Text(
                text = roster.name,
                style = TextStyle(
                    color = palette.secondary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
        }
    }
}
