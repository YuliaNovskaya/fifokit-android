package com.fifokit.shared.roster

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import com.fifokit.shared.ui.FifokitIosTheme
import com.fifokit.shared.ui.FifokitPanel
import com.fifokit.shared.ui.FifoOrange
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ComposeUIViewController
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSUserDefaults
import platform.UIKit.UIViewController

private val monthNames = listOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December"
)

private const val START_DATE_KEY = "com.fifokit.roster.startDate"
private const val ROSTER_NAME_KEY = "com.fifokit.roster.name"
private const val PATTERN_KEY = "com.fifokit.roster.pattern"
private const val HOLIDAY_REGION_KEY = "com.fifokit.roster.holidayRegion"

@OptIn(ExperimentalMaterial3Api::class)
fun rosterComposeViewController(): UIViewController {
    val preferences = NSUserDefaults.standardUserDefaults
    val dateFormatter = NSDateFormatter().apply { dateFormat = "yyyy-MM-dd" }
    val today = RosterStartDate.parseIso(dateFormatter.stringFromDate(NSDate()))
    val defaultStart = today ?: RosterStartDate(2026, 11, 1)
    val rosterStore = IosRosterStore(preferences).apply { ensureMigrated(defaultStart) }
    val initialRoster = rosterStore.load(rosterStore.activeId())
        ?: error("No active roster after migration")

    return ComposeUIViewController {
        var displayedMonth by remember {
            mutableStateOf(CalendarMonth(initialRoster.startDate.year, initialRoster.startDate.month))
        }
        var rosterStart by remember { mutableStateOf(initialRoster.startDate) }
        var rosterName by remember { mutableStateOf(initialRoster.name) }
        var activeRosterId by remember { mutableStateOf(initialRoster.id) }
        var rosterIds by remember { mutableStateOf(rosterStore.ids()) }
        var selectedPattern by remember { mutableStateOf(initialRoster.pattern) }
        var holidayRegion by remember { mutableStateOf(initialRoster.holidayRegion) }
        var rosterMenuExpanded by remember { mutableStateOf(false) }
        var selectedDay by remember(displayedMonth, activeRosterId) { mutableStateOf<Int?>(null) }

        // Keep setup edits as drafts until the user generates their roster.
        var isEditing by remember { mutableStateOf(false) }
        var editName by remember { mutableStateOf(rosterName) }
        var editStart by remember { mutableStateOf(rosterStart) }
        var editPattern by remember { mutableStateOf(selectedPattern) }
        var editRegion by remember { mutableStateOf(holidayRegion) }
        var showDatePicker by remember { mutableStateOf(false) }
        var regionMenuExpanded by remember { mutableStateOf(false) }

        fun startEditing() {
            editName = rosterName
            editStart = rosterStart
            editPattern = selectedPattern
            editRegion = holidayRegion
            showDatePicker = false
            isEditing = true
        }

        fun useRoster(roster: IosRosterSnapshot) {
            rosterStore.activate(roster.id)
            activeRosterId = roster.id
            rosterName = roster.name
            rosterStart = roster.startDate
            selectedPattern = roster.pattern
            holidayRegion = roster.holidayRegion
            displayedMonth = CalendarMonth(roster.startDate.year, roster.startDate.month)
            showDatePicker = false
            isEditing = false
        }

        val todayOffset = today?.let {
            CalendarMonth(it.year, it.month).daysFrom(
                rosterStart.year, rosterStart.month, rosterStart.day
            ) + it.day - 1
        }
        val status = todayOffset?.takeIf { it >= 0L }?.let {
            rosterSwingStatus(it, selectedPattern)
        }

        FifokitIosTheme {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                IosAppShell(
                    rosterName = rosterName,
                    rosterStart = rosterStart,
                    pattern = selectedPattern,
                    holidayRegion = holidayRegion,
                    currentYear = today?.year ?: rosterStart.year,
                    onEditRoster = { startEditing() }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (isEditing) {
                            Text("Roster Setup", style = MaterialTheme.typography.headlineMedium)
                            Text("Roster name", style = MaterialTheme.typography.labelLarge)
                            OutlinedTextField(
                                value = editName,
                                onValueChange = { editName = it },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("e.g. My Roster") }
                            )
                            Text("Choose your roster", style = MaterialTheme.typography.titleMedium)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                for (pattern in RosterPattern.entries) {
                                    if (editPattern == pattern) {
                                        Button(
                                            modifier = Modifier.weight(1f),
                                            onClick = { editPattern = pattern }
                                        ) { Text(pattern.label) }
                                    } else {
                                        OutlinedButton(
                                            modifier = Modifier.weight(1f),
                                            onClick = { editPattern = pattern }
                                        ) { Text(pattern.label) }
                                    }
                                }
                            }
                            Text("First work day", style = MaterialTheme.typography.titleMedium)
                            OutlinedButton(
                                onClick = { showDatePicker = true },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(editStart.toIsoString())
                            }
                            if (showDatePicker) {
                                val pickerState = rememberDatePickerState(
                                    initialSelectedDateMillis = editStart.toEpochMillis()
                                )
                                DatePickerDialog(
                                    onDismissRequest = { showDatePicker = false },
                                    confirmButton = {
                                        TextButton(onClick = {
                                            pickerState.selectedDateMillis?.let { millis ->
                                                editStart = RosterStartDate.fromEpochMillis(millis)
                                            }
                                            showDatePicker = false
                                        }) { Text("OK") }
                                    },
                                    dismissButton = {
                                        TextButton(onClick = { showDatePicker = false }) {
                                            Text("Cancel")
                                        }
                                    }
                                ) {
                                    DatePicker(state = pickerState)
                                }
                            }
                            Text("Public holidays", style = MaterialTheme.typography.titleMedium)
                            OutlinedButton(
                                onClick = { regionMenuExpanded = true },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(editRegion.displayName)
                            }
                            DropdownMenu(
                                expanded = regionMenuExpanded,
                                onDismissRequest = { regionMenuExpanded = false }
                            ) {
                                for (region in HolidayRegion.entries) {
                                    DropdownMenuItem(
                                        text = { Text(region.displayName) },
                                        onClick = {
                                            editRegion = region
                                            regionMenuExpanded = false
                                        }
                                    )
                                }
                            }
                            OutlinedButton(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { isEditing = false; showDatePicker = false }
                            ) {
                                Text("Cancel")
                            }
                            Button(
                                modifier = Modifier.fillMaxWidth(),
                                enabled = editName.isNotBlank(),
                                onClick = {
                                    rosterName = editName.trim()
                                    rosterStart = editStart
                                    selectedPattern = editPattern
                                    holidayRegion = editRegion
                                    rosterStore.update(
                                        activeRosterId,
                                        name = rosterName,
                                        startDate = rosterStart,
                                        pattern = selectedPattern,
                                        holidayRegion = holidayRegion
                                    )
                                    displayedMonth = CalendarMonth(
                                        rosterStart.year, rosterStart.month
                                    )
                                    isEditing = false
                                    showDatePicker = false
                                }
                            ) {
                                Text("Generate roster")
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                            ) {
                                Text(
                                    "Roster Calendar",
                                    style = MaterialTheme.typography.headlineMedium
                                )
                                TextButton(onClick = { startEditing() }) {
                                    Text("Edit")
                                }
                            }
                            OutlinedButton(
                                onClick = { rosterMenuExpanded = true },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Roster: $rosterName")
                            }
                            DropdownMenu(
                                expanded = rosterMenuExpanded,
                                onDismissRequest = { rosterMenuExpanded = false }
                            ) {
                                for (id in rosterIds) {
                                    val saved = rosterStore.load(id)
                                    if (saved != null) {
                                        DropdownMenuItem(
                                            text = { Text(saved.name) },
                                            onClick = {
                                                rosterMenuExpanded = false
                                                useRoster(saved)
                                            }
                                        )
                                    }
                                }
                                DropdownMenuItem(
                                    text = { Text("+ New roster") },
                                    onClick = {
                                        rosterMenuExpanded = false
                                        val created = rosterStore.create(today ?: rosterStart)
                                        rosterIds = rosterStore.ids()
                                        useRoster(created)
                                        startEditing()
                                    }
                                )
                            }
                if (todayOffset != null && todayOffset < 0L) {
                    Text(
                        "Roster starts in ${-todayOffset} day${if (todayOffset == -1L) "" else "s"}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                if (status != null) {
                    Text(
                        "Today: ${if (status.isWorking) "Work" else "Off"} — " +
                            "day ${status.dayInSwing} of ${status.swingLength}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                            if (!holidayRegion.hasCoverageFor(displayedMonth.year)) {
                                Text(
                                    "Holiday dates not available for ${holidayRegion.name} ${displayedMonth.year}",
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    OutlinedButton(onClick = { displayedMonth = displayedMonth.previous() }) {
                        Text("Previous")
                    }
                    TextButton(
                        enabled = today != null,
                        onClick = {
                            today?.let { displayedMonth = CalendarMonth(it.year, it.month) }
                        }
                    ) {
                        Text("Today")
                    }
                    OutlinedButton(onClick = { displayedMonth = displayedMonth.next() }) {
                        Text("Next")
                    }
                }
                RosterMonthGrid(
                    monthTitle = "${monthNames[displayedMonth.month - 1]} ${displayedMonth.year}",
                    daysInMonth = displayedMonth.daysInMonth,
                    firstWeekday = displayedMonth.firstWeekday,
                    firstDayOffset = displayedMonth.daysFrom(
                        rosterStart.year, rosterStart.month, rosterStart.day
                    ),
                    todayDayOffset = todayOffset,
                    pattern = selectedPattern,
                    selectedDay = selectedDay,
                    onDaySelected = { selectedDay = it },
                    isPublicHoliday = { day ->
                        holidayRegion.holidayOn(displayedMonth.year, displayedMonth.month, day) != null
                    }
                )
                selectedDay?.let { day ->
                    val details = rosterDayDetails(
                        date = RosterStartDate(displayedMonth.year, displayedMonth.month, day),
                        rosterStart = rosterStart,
                        pattern = selectedPattern,
                        region = holidayRegion,
                        today = today
                    )
                    FifokitPanel {
                        Text("Selected: ${monthNames[displayedMonth.month - 1]} $day",
                            style = MaterialTheme.typography.titleMedium)
                        Text(
                            when {
                                details.isBeforeStart -> "Before roster starts"
                                details.isWorkDay -> "Work day"
                                else -> "Day off"
                            }
                        )
                        details.holidayName?.let { Text("Public holiday: $it") }
                    }
                }
                val monthHolidays = (1..displayedMonth.daysInMonth).mapNotNull { day ->
                    holidayRegion.holidayOn(displayedMonth.year, displayedMonth.month, day)
                }
                if (monthHolidays.isNotEmpty()) {
                    FifokitPanel {
                        Text("Public holidays this month", style = MaterialTheme.typography.titleMedium)
                        for (holiday in monthHolidays) {
                            Text("${holiday.day} ${monthNames[holiday.month - 1]}: ${holiday.name}",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                        }
                    }
                }
            }
        }
    }
}
