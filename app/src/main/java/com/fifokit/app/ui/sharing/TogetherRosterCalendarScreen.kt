package com.fifokit.app.ui.sharing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fifokit.app.domain.model.RosterPattern
import com.fifokit.app.domain.roster.RosterCalculator
import com.fifokit.app.domain.roster.RosterScheduleCalculator
import com.fifokit.app.domain.roster.RosterScheduleCodec
import com.fifokit.app.domain.sharing.SharedRoster
import com.fifokit.app.ui.roster.RosterSetupViewModel
import com.fifokit.app.ui.roster.RosterStatusCell
import com.fifokit.app.ui.roster.calendarCellPalette
import com.fifokit.app.ui.roster.calendarCellInk
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import com.fifokit.app.domain.sharing.RosterOverlapCalculator
import java.time.format.DateTimeFormatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.fifokit.app.domain.roster.PublicHolidayProvider
import com.fifokit.app.domain.roster.AustralianState
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.analytics.logEvent
import com.fifokit.app.analytics.AnalyticsEvents
import com.fifokit.app.domain.sharing.FamilyPlanningCalculator
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import com.fifokit.app.ui.components.FifokitBackButton
import com.fifokit.app.ui.components.FifokitTopBar
import com.fifokit.app.ui.components.calendarHorizontalSwipe
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TogetherRosterCalendarScreen(
    viewModel: RosterSetupViewModel,
    sharedRoster: SharedRoster,
    onSharedRoster: () -> Unit,
    onBack: () -> Unit
) {

    val context = LocalContext.current

    val analytics = remember(context) {
        FirebaseAnalytics.getInstance(context)
    }

    val partnerRoster = sharedRoster.roster

    val partnerStates =
        partnerRoster.selectedStates
            .mapNotNull { stateName ->
                runCatching {
                    AustralianState.valueOf(stateName)
                }.getOrNull()
            }
            .toSet()
            .ifEmpty {
                setOf(AustralianState.WA)
            }

    LaunchedEffect(partnerRoster.id) {
        analytics.logEvent(
            AnalyticsEvents.TOGETHER_CALENDAR_VIEWED,
            null
        )

        analytics.logEvent(
            AnalyticsEvents.FAMILY_PLANNING_SUMMARY_VIEWED,
            null
        )
    }


    val partnerStartDate =
        runCatching {
            LocalDate.parse(partnerRoster.startDate)
        }.getOrElse {
            LocalDate.now()
        }

    var month by remember {
        mutableStateOf(YearMonth.now())
    }
    var showMyRosterOnly by remember { mutableStateOf(false) }

    val decodedPartnerSegments =
        RosterScheduleCodec.decode(
            partnerRoster.scheduleSegmentsJson
        )

    val partnerScheduleSegments =
        if (
            partnerRoster.isCustomRoster &&
            decodedPartnerSegments.isEmpty()
        ) {
            RosterScheduleCalculator
                .legacyRepeatingSequence(
                    workDays =
                        partnerRoster.customWorkDays,
                    offDays =
                        partnerRoster.customOffDays
                )
        } else {
            decodedPartnerSegments
        }

    fun partnerIsWorkDay(date: LocalDate): Boolean {
        return if (partnerRoster.isCustomRoster) {

            RosterScheduleCalculator
                .isWorkDay(
                    date = date,
                    startDate =
                        partnerStartDate,
                    segments =
                        partnerScheduleSegments,
                    repeat =
                        !partnerRoster
                            .isShutdownRoster
                )

        } else {

            val pattern =
                runCatching {
                    RosterPattern.valueOf(partnerRoster.pattern)
                }.getOrDefault(
                    RosterPattern.TWO_ONE
                )

            RosterCalculator.isWorkDay(
                date = date,
                startDate = partnerStartDate,
                pattern = pattern
            )
        }
    }

    fun partnerStatusOn(date: LocalDate): String? {
        if (date.isBefore(partnerStartDate)) return null
        if (partnerRoster.isCustomRoster) {
            return RosterScheduleCalculator.statusOn(
                date = date,
                startDate = partnerStartDate,
                segments = partnerScheduleSegments,
                repeat = !partnerRoster.isShutdownRoster
            )?.segment?.type?.name
        }
        return if (partnerIsWorkDay(date)) "WORK" else "OFF"
    }

    fun myStatusOn(date: LocalDate): String? {
        if (!viewModel.isRosterActive(date)) return null
        if (viewModel.isCustomRoster) return viewModel.scheduleStatusOn(date)?.segment?.type?.name
        return if (viewModel.isWorkDay(date)) "WORK" else "OFF"
    }

    val cellPalette = calendarCellPalette()
    // Only explicit OFF days count as available shared time.
    // Dates before a roster starts or after a shutdown ends are unavailable.
    val planningSummary =
        FamilyPlanningCalculator.calculate(
            fromDate = LocalDate.now(),
            myIsWorkDay = { date -> myStatusOn(date) != "OFF" },
            partnerIsWorkDay = { date -> partnerStatusOn(date) != "OFF" }
        )

    // Keep the monthly total tied to the month displayed in the calendar.
    val sharedOffDaysInDisplayedMonth =
        (1..month.lengthOfMonth()).count { day ->
            val date = month.atDay(day)
            myStatusOn(date) == "OFF" && partnerStatusOn(date) == "OFF"
        }

    val dateFormatter =
        DateTimeFormatter.ofPattern(
            "d MMM",
            Locale.getDefault()
        )

    val nextSharedOff =
        planningSummary.nextSharedOffPeriod

    val displayedMonthName =
        month.month.getDisplayName(
            TextStyle.FULL,
            Locale.getDefault()
        )

    val firstDayOffset =
        month.atDay(1).dayOfWeek.value - 1

    val cells =
        buildList<LocalDate?> {
            repeat(firstDayOffset) {
                add(null)
            }

            for (day in 1..month.lengthOfMonth()) {
                add(month.atDay(day))
            }
        }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            FifokitTopBar(
                title = "Together",
                onBack = onBack
            )
        }
    ) { innerPadding ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .calendarHorizontalSwipe(
                    onPrevious = {
                        month = month.minusMonths(1)
                    },
                    onNext = {
                        month = month.plusMonths(1)
                    }
                )
                .verticalScroll(
                    rememberScrollState()
                )
                .padding(horizontal = 16.dp)
        ) {

            Text(
                text =
                    "${viewModel.rosterName} + ${partnerRoster.name}",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(
                modifier = Modifier.height(16.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {

                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = { showMyRosterOnly = true }
                ) {
                    Text("My roster")
                }

                androidx.compose.material3.Button(
                    modifier = Modifier.weight(1f),
                    onClick = { showMyRosterOnly = false }
                ) {
                    Text("Together")
                }
            }

            Spacer(
                modifier = Modifier.height(12.dp)
            )
            if (!showMyRosterOnly) Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {

                Column(
                    modifier = Modifier.padding(12.dp)
                ) {

                    Text(
                        text = "Shared time",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )

                    Spacer(
                        modifier = Modifier.height(4.dp)
                    )

                    Text(
                        text =
                            "$sharedOffDaysInDisplayedMonth shared days off in $displayedMonthName",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )

                    Text(
                        text =
                            "${planningSummary.sharedOffDaysNext3Months} shared days off in the next 3 months",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )

                    planningSummary.nextSharedWeekend
                        ?.let { weekend ->

                            Text(
                                text =
                                    "Next free weekend: " +
                                            "${weekend.startDate.format(dateFormatter)} - " +
                                            weekend.endDate.format(dateFormatter),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                        }

                    planningSummary.longestSharedOffPeriod
                        ?.let { period ->

                            Text(
                                text =
                                    "Longest break: " +
                                            if (
                                                period.startDate ==
                                                period.endDate
                                            ) {
                                                period.startDate
                                                    .format(dateFormatter)
                                            } else {
                                                "${period.startDate.format(dateFormatter)} - " +
                                                        "${period.endDate.format(dateFormatter)} " +
                                                        "(${period.days} days)"
                                            },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                        }
                }
            }

            Spacer(
                modifier = Modifier.height(12.dp)
            )

            if (!showMyRosterOnly) nextSharedOff?.let { period ->

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {

                            month =
                                YearMonth.from(
                                    period.startDate
                                )

                            analytics.logEvent(
                                AnalyticsEvents.SHARED_TIME_CARD_CLICKED,
                                null
                            )
                        },
                    shape = MaterialTheme.shapes.medium,
                    color =
                        MaterialTheme.colorScheme.surfaceVariant
                ) {

                    Column(
                        modifier = Modifier.padding(16.dp)
                    ) {

                        Text(
                            text = "Upcoming shared time",
                            style = MaterialTheme.typography.titleMedium
                        )

                        Spacer(
                            modifier = Modifier.height(6.dp)
                        )

                        Text(
                            text =
                                if (
                                    period.startDate ==
                                    period.endDate
                                ) {
                                    "Shared day off: ${
                                        period.startDate.format(
                                            dateFormatter
                                        )
                                    }"
                                } else {
                                    "${
                                        period.startDate.format(
                                            dateFormatter
                                        )
                                    } - ${
                                        period.endDate.format(
                                            dateFormatter
                                        )
                                    } (${period.days} days)"
                                },
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )

                        Spacer(
                            modifier = Modifier.height(4.dp)
                        )

                        Text(
                            text = "Tap to view in calendar",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(
                modifier = Modifier.height(20.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {

                TextButton(
                    onClick = {
                        month = month.minusMonths(1)
                    }
                ) {
                    Text("<")
                }

                Text(
                    text =
                        "${
                            month.month.getDisplayName(
                                TextStyle.FULL,
                                Locale.getDefault()
                            )
                        } ${month.year}",
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )

                TextButton(
                    onClick = {
                        month = month.plusMonths(1)
                    }
                ) {
                    Text(">")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth()
            ) {
                listOf(
                    "M", "T", "W", "T", "F", "S", "S"
                ).forEach { day ->

                    Text(
                        text = day,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(
                modifier = Modifier.height(8.dp)
            )

            val calendarRowCount =
                (cells.size + 6) / 7

            BoxWithConstraints(
                modifier =
                    Modifier.fillMaxWidth()
            ) {
                val cellSize =
                    maxWidth / 7

                LazyVerticalGrid(
                    columns =
                        GridCells.Fixed(7),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(
                            cellSize *
                                    calendarRowCount
                        ),
                    userScrollEnabled = false
                ) {

                    items(cells) { date ->

                    if (date == null) {

                        Spacer(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .padding(2.dp)
                        )

                    } else {

                        val myStatus = myStatusOn(date)
                        val partnerStatus = partnerStatusOn(date)
                        val myPublicHoliday = PublicHolidayProvider.isPublicHoliday(
                            date, viewModel.selectedStates
                        )
                        val partnerPublicHoliday = PublicHolidayProvider.isPublicHoliday(
                            date, partnerStates
                        )
                        Surface(
                            modifier = Modifier.aspectRatio(1f).padding(2.dp),
                            shape = MaterialTheme.shapes.small,
                            color = cellPalette.background(myStatus)
                        ) {
                            RosterStatusCell(
                                date = date,
                                status = myStatus,
                                holiday = myPublicHoliday,
                                modifier = Modifier.fillMaxSize(),
                                compare = !showMyRosterOnly,
                                partnerStatus = partnerStatus,
                                partnerHoliday = partnerPublicHoliday
                            )
                        }
                    }
                    }
                }
            }

            Spacer(
                modifier = Modifier.height(12.dp)
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!showMyRosterOnly) {
                    Text(
                        "Top = Me · Bottom = Them · BOTH = matching states",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("WORK", "DAY", "NIGHT", "OFF", "PH").forEach { label ->
                        val fill = if (label == "PH") cellPalette.holiday else cellPalette.background(label)
                        TogetherLegendChip(label, fill, calendarCellInk(fill))
                    }
                }
                Text(
                    "PH = public holiday · Blank = outside roster",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun TogetherLegendChip(
    text: String,
    background: Color,
    contentColor: Color
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = background,
        contentColor = contentColor
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(
                horizontal = 10.dp,
                vertical = 6.dp
            ),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = contentColor
        )
    }
}