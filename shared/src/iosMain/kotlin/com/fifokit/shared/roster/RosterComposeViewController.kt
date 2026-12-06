package com.fifokit.shared.roster

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ComposeUIViewController
import com.fifokit.shared.ui.FifokitIosTheme
import com.fifokit.shared.ui.FifokitPanel
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSUserDefaults
import platform.UIKit.UIViewController

private val monthNames = listOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December"
)

fun rosterComposeViewController(navigation: IosRosterNavigation, actions: IosRosterActions): UIViewController {
    val formatter = NSDateFormatter().apply { dateFormat = "yyyy-MM-dd" }
    val today = RosterStartDate.parseIso(formatter.stringFromDate(NSDate())) ?: RosterStartDate(2026, 11, 1)
    val store = IosRosterStore(NSUserDefaults.standardUserDefaults).apply { migrate(today) }
    val currentMonth = CalendarMonth(today.year, today.month)
    return ComposeUIViewController {
        var active by remember { mutableStateOf(store.active()) }
        var rosters by remember { mutableStateOf(store.all()) }
        var regions by remember { mutableStateOf(store.regions()) }
        var draft by remember { mutableStateOf<IosRosterSnapshot?>(null) }
        var month by remember { mutableStateOf(currentMonth) }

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
                actions.rosterDeleted(store.sharingKey(id))
                active = store.delete(id)
                rosters = store.all()
                closeEditor()
            })
        }

        FifokitIosTheme {
            Surface(modifier = Modifier.fillMaxSize()) {
                val transfer = remember(roster, regions) {
                    roster?.id?.let { roster.transfer(store.sharingKey(it), regions) }
                }
                IosAppShell(
                        roster = roster, transfer = transfer, navigation = navigation, actions = actions,
                        month = RosterStartDate(month.year, month.month, 1).toIsoString(),
                        holidayRegions = regions, onHolidayRegionsChanged = { selection ->
                            store.setRegions(selection)
                            regions = selection
                            roster?.id?.let { actions.rosterSaved(roster.transfer(store.sharingKey(it), selection)) }
                        },
                        currentYear = today.year, isEditing = draft != null,
                        onLeaveEditor = { if (draft != null) closeEditor() },
                        onEditRoster = { draft = roster ?: IosRosterSnapshot(startDate = today) }
                    ) {
                        val initial = draft
                        if (initial != null) editor(initial)
                        else if (roster == null) Column(Modifier.fillMaxWidth().padding(24.dp)) {
                            Button(onClick = { draft = IosRosterSnapshot(startDate = today) }) { Text("Create roster") }
                            if (!navigation.signedIn) TextButton(onClick = { navigation.page = "account" }) { Text("Sign in") }
                        } else IosRosterCalendar(
                            roster, rosters, regions, month, today, onMonth = { month = it },
                            onSelect = { selected ->
                                selected.id?.let { store.activate(it) }
                                active = selected
                                month = currentMonth
                            },
                            onNew = { draft = IosRosterSnapshot(startDate = today) }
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
    onMonth: (CalendarMonth) -> Unit,
    onSelect: (IosRosterSnapshot) -> Unit,
    onNew: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }
    var selectedDay by remember(month, roster.id) { mutableStateOf<Int?>(null) }
    val start = roster.startDate
    val firstOffset = month.daysFrom(start.year, start.month, start.day)
    val todayOffset = (today.toEpochMillis() - start.toEpochMillis()) / 86_400_000L
    val schedule = roster.schedule
    val holidays = remember(month, regions) {
        (1..month.daysInMonth).associateWith { day ->
            regions.mapNotNull { it.holidayOn(month.year, month.month, day)?.name }.distinct()
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Roster Calendar", style = MaterialTheme.typography.headlineMedium)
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
        if (todayOffset < 0) {
            val days = -todayOffset
            Text("Roster starts in " + days + if (days == 1L) " day" else " days")
        }
        schedule.status(todayOffset)?.let { status ->
            Text("Today: " + status.period.type.label + " — day " + status.dayInPeriod + " of " + status.period.days)
        }
        val missing = regions.filterNot { it.hasCoverageFor(month.year) }
        if (missing.isNotEmpty()) {
            Text("Holiday dates not available for " + missing.joinToString { it.name } + " " + month.year,
                color = MaterialTheme.colorScheme.error)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            OutlinedButton(onClick = { onMonth(month.previous()) }) { Text("Previous") }
            TextButton(onClick = { onMonth(CalendarMonth(today.year, today.month)) }) { Text("Today") }
            OutlinedButton(onClick = { onMonth(month.next()) }) { Text("Next") }
        }
        RosterMonthGrid(
            monthTitle = monthNames[month.month - 1] + " " + month.year,
            daysInMonth = month.daysInMonth, firstWeekday = month.firstWeekday, firstDayOffset = firstOffset,
            todayDayOffset = todayOffset, pattern = schedule.pattern, schedule = schedule,
            selectedDay = selectedDay, onDaySelected = { selectedDay = it },
            isPublicHoliday = { holidays[it].orEmpty().isNotEmpty() }
        )
        selectedDay?.let { day ->
            val offset = firstOffset + day - 1
            val period = schedule.status(offset)?.period
            FifokitPanel {
                Text("Selected: " + monthNames[month.month - 1] + " " + day)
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
                    for (name in names) Text(day.toString() + " " + monthNames[month.month - 1] + ": " + name)
                }
            }
        }
    }
}
