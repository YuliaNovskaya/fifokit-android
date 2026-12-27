package com.fifokit.shared.roster

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ComposeUIViewController
import com.fifokit.shared.ui.FifokitIosTheme
import com.fifokit.shared.ui.FifokitPanel
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSUserDefaults
import platform.UIKit.UIViewController

internal val iosMonthNames = listOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December"
)

fun rosterComposeViewController(navigation: IosRosterNavigation, actions: IosRosterActions): UIViewController {
    val formatter = NSDateFormatter().apply { dateFormat = "yyyy-MM-dd" }
    val today = RosterStartDate.parseIso(formatter.stringFromDate(NSDate())) ?: RosterStartDate(2026, 11, 1)
    val store = IosRosterStore(NSUserDefaults.standardUserDefaults).apply { migrate(today) }
    return ComposeUIViewController {
        val currentToday = remember(navigation.dateRevision) {
            RosterStartDate.parseIso(formatter.stringFromDate(NSDate())) ?: today
        }
        val currentMonth = CalendarMonth(currentToday.year, currentToday.month)
        var active by remember { mutableStateOf(store.active()) }
        var rosters by remember { mutableStateOf(store.all()) }
        var regions by remember { mutableStateOf(store.regions()) }
        var draft by remember { mutableStateOf<IosRosterSnapshot?>(null) }
        var month by remember { mutableStateOf(currentMonth) }
        var yearView by remember { mutableStateOf(false) }
        LaunchedEffect(navigation.pro) { if (!navigation.pro) yearView = false }

        LaunchedEffect(navigation.settingsRevision) {
            active = store.active()
            rosters = store.all()
            regions = store.regions()
        }

        fun closeEditor() {
            draft = null
            month = currentMonth
        }

        val roster = active
        val editor: @Composable (IosRosterSnapshot) -> Unit = { initial ->
            IosRosterEditor(initial = initial, onCancel = ::closeEditor, onSave = { changes ->
                val saved = store.save(changes)
                active = saved
                actions.rosterSaved(saved.transfer(store.sharingKey(requireNotNull(saved.id)), regions))
                rosters = store.all()
                closeEditor()
            }, onDelete = { id ->
                val key = store.sharingKey(id)
                active = store.delete(id)
                actions.rosterDeleted(key)
                rosters = store.all()
                closeEditor()
            })
        }

        FifokitIosTheme(appearance = navigation.appearance) {
            Surface(modifier = Modifier.fillMaxSize()) {
                val transfer = remember(roster, regions) {
                    roster?.id?.let { roster.transfer(store.sharingKey(it), regions) }
                }
                IosAppShell(
                        roster = roster, transfer = transfer, navigation = navigation, actions = actions,
                        month = RosterStartDate(month.year, month.month, 1).toIsoString(),
                        holidayRegions = regions,
                        isEditing = draft != null,
                        onLeaveEditor = { if (draft != null) closeEditor() },
                        onEditRoster = { draft = roster ?: IosRosterSnapshot(startDate = currentToday) }
                    ) {
                        val initial = draft
                        if (initial != null) editor(initial)
                        else if (roster == null) Column(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Button(onClick = { draft = IosRosterSnapshot(startDate = currentToday) }) { Text("Create roster") }
                            if (!navigation.signedIn) TextButton(onClick = { navigation.page = "account" }) { Text("Sign in") }
                        } else IosRosterCalendar(
                            roster, rosters, regions, month, currentToday,
                            yearView = yearView, onMonth = { month = it },
                            onStep = { step ->
                                // Read the live state, including across rapid consecutive gestures.
                                month = if (yearView) CalendarMonth(month.year + step, month.month)
                                    else if (step < 0) month.previous() else month.next()
                            },
                            onMonthView = { yearView = false },
                            onYearView = {
                                if (navigation.pro) yearView = true
                                else navigation.page = "yearRosterPro"
                            },
                            onSelect = { selected ->
                                selected.id?.let { store.activate(it) }
                                actions.selectionChanged()
                                active = selected
                                month = currentMonth
                            },
                            onNew = { draft = IosRosterSnapshot(startDate = currentToday) }
                        )
                    }
            }
        }
    }
}

@Composable
private fun IosRosterCalendar(
    roster: IosRosterSnapshot,
    rosters: List<IosRosterSnapshot>,
    regions: Set<HolidayRegion>,
    month: CalendarMonth,
    today: RosterStartDate,
    yearView: Boolean,
    onMonth: (CalendarMonth) -> Unit,
    onStep: (Int) -> Unit,
    onMonthView: () -> Unit,
    onYearView: () -> Unit,
    onSelect: (IosRosterSnapshot) -> Unit,
    onNew: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }
    var selectedDay by remember(month, roster.id) { mutableStateOf<Int?>(null) }
    val start = roster.startDate
    val firstOffset = month.daysFrom(start.year, start.month, start.day)
    val todayOffset = (today.toEpochMillis() - start.toEpochMillis()) / 86_400_000L
    val schedule = roster.schedule
    val end = if (schedule.shutdown)
        RosterStartDate.fromEpochMillis(start.toEpochMillis() + (schedule.duration - 1) * 86_400_000L) else null
    val holidays = remember(month, regions) {
        (1..month.daysInMonth).associateWith { day ->
            regions.mapNotNull {
                it.holidayOn(month.year, month.month, day)?.name?.removeSuffix(" holiday")
            }.distinct()
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Roster Calendar", modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box {
                OutlinedButton(onClick = { showMenu = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Roster: " + roster.name)
                }
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    for (saved in rosters) {
                        DropdownMenuItem(text = { Text(saved.name) }, onClick = { showMenu = false; onSelect(saved) })
                    }
                    DropdownMenuItem(text = { Text("+ New roster") }, onClick = { showMenu = false; onNew() })
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!yearView) Button(onClick = onMonthView, modifier = Modifier.weight(1f)) { Text("Month") }
                else OutlinedButton(onClick = onMonthView, modifier = Modifier.weight(1f)) { Text("Month") }
                if (yearView) Button(onClick = onYearView, modifier = Modifier.weight(1f)) { Text("Year") }
                else OutlinedButton(onClick = onYearView, modifier = Modifier.weight(1f)) { Text("Year · PRO") }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { onStep(-1) }, modifier = Modifier.size(48.dp).semantics {
                    contentDescription = if (yearView) "Previous year" else "Previous month"
                }) { Text("<", style = MaterialTheme.typography.titleLarge) }
                Text(if (yearView) month.year.toString() else iosMonthNames[month.month - 1] + " " + month.year,
                    modifier = Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                TextButton(onClick = { onStep(1) }, modifier = Modifier.size(48.dp).semantics {
                    contentDescription = if (yearView) "Next year" else "Next month"
                }) { Text(">", style = MaterialTheme.typography.titleLarge) }
            }
        }
        Text(when {
            schedule.shutdown -> "Shutdown · ${schedule.periods.size} periods · ends ${end?.toIsoString()}"
            schedule.custom -> "Custom sequence · ${schedule.periods.size} periods"
            else -> schedule.pattern.label + " roster"
        }, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val status = schedule.status(todayOffset)
            Text(when {
                todayOffset < 0 -> "Roster starts in " + -todayOffset + if (todayOffset == -1L) " day" else " days"
                status != null -> "Today: ${status.period.type.name} · day ${status.dayInPeriod} of ${status.period.days}"
                else -> "Shutdown ended " + end?.toIsoString().orEmpty()
            }, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = {
                selectedDay = null
                onMonth(CalendarMonth(today.year, today.month))
            }, modifier = Modifier.padding(start = 8.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
            ) { Text("Today", fontWeight = FontWeight.SemiBold) }
        }
        val missing = regions.filterNot { it.hasCoverageFor(month.year) }
        if (missing.isNotEmpty()) {
            Text("Holiday dates not available for " + missing.joinToString { it.name } + " " + month.year,
                color = MaterialTheme.colorScheme.error)
        }
        Box(Modifier.fillMaxWidth().iosCalendarSwipe(onStep = onStep)) {
            if (yearView) IosRosterYearGrid(month.year, start, schedule, today, regions)
            else IosRosterMonthGrid(month, start, schedule, today, regions,
                selectedDay = selectedDay, onDaySelected = { selectedDay = it })
        }
        if (!yearView) {
            Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary)) {
                Text(IosRosterPhrases.phraseFor(today, schedule.workOn(today, start) == true),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
            }
        }
        IosCalendarLegend(schedule)
        if (!yearView) {
            selectedDay?.let { day ->
                val offset = firstOffset + day - 1
                val period = schedule.status(offset)?.period
                FifokitPanel {
                    Text("Selected: " + iosMonthNames[month.month - 1] + " " + day)
                    Text(when (period?.type) {
                        PeriodType.WORK -> "Work day"
                        PeriodType.DAY -> "Day shift"
                        PeriodType.NIGHT -> "Night shift"
                        PeriodType.OFF -> "Day off"
                        null -> if (offset < 0) "Before roster starts" else "After shutdown ends"
                    })
                    holidays[day].orEmpty().forEach { Text("Public holiday: " + it) }
                }
            }
            if (holidays.values.any { it.isNotEmpty() }) {
                FifokitPanel {
                    Text("Public holidays this month", style = MaterialTheme.typography.titleMedium)
                    for ((day, names) in holidays) {
                        for (name in names) Text(day.toString() + " " + iosMonthNames[month.month - 1] + ": " + name)
                    }
                }
            }
        }
    }
}
