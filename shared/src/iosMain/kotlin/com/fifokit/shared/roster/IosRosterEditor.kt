@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.fifokit.shared.roster

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fifokit.shared.ui.FifokitBackButton

private val shortMonths = "Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec".split(' ')

internal fun RosterStartDate.displayDate(withYear: Boolean = true): String {
    val text = day.toString().padStart(2, '0') + " " + shortMonths[month - 1]
    return if (withYear) "$text $year" else text
}

@Composable
internal fun IosRosterEditor(
    initial: IosRosterSnapshot,
    onCancel: () -> Unit,
    onSave: (IosRosterSnapshot) -> Unit,
    onDelete: (Int) -> Unit
) {
    var name by remember(initial) { mutableStateOf(initial.name) }
    var start by remember(initial) { mutableStateOf(initial.startDate) }
    var schedule by remember(initial) { mutableStateOf(initial.schedule) }
    var previousPeriods by remember(initial) { mutableStateOf(initial.schedule.periods) }
    var pickDate by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val isNew = initial.id == null

    fun updatePeriods(periods: List<RosterPeriod>) {
        schedule = schedule.copy(periods = periods)
        previousPeriods = periods
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 8.dp)) {
            Text(if (isNew) "Create roster" else "Edit roster", Modifier.align(Alignment.Center),
                style = MaterialTheme.typography.titleLarge)
            FifokitBackButton(onClick = onCancel, modifier = Modifier.align(Alignment.CenterEnd))
        }
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Roster name")
            OutlinedTextField(
                value = name, onValueChange = { name = it }, singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(if (schedule.shutdown) "e.g. KCGM Shutdown" else "e.g. My Roster") }
            )
            Text("Choose your roster")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (pattern in RosterPattern.entries) {
                    EditorChoice(pattern.label, !schedule.custom && schedule.pattern == pattern, Modifier.weight(1f)) {
                        schedule = RosterSchedule(pattern)
                    }
                }
            }
            EditorChoice("Custom", schedule.custom && !schedule.shutdown, Modifier.fillMaxWidth()) {
                val periods = if (schedule.custom) schedule.periods else listOf(
                    RosterPeriod(PeriodType.WORK, previousPeriods.firstOrNull { it.type != PeriodType.OFF }?.days
                        ?: if (previousPeriods.isEmpty()) 14 else 1),
                    RosterPeriod(PeriodType.OFF, previousPeriods.firstOrNull { it.type == PeriodType.OFF }?.days
                        ?: if (previousPeriods.isEmpty()) 7 else 1)
                )
                previousPeriods = periods
                schedule = RosterSchedule(schedule.pattern, periods)
            }
            EditorChoice("Shutdown", schedule.shutdown, Modifier.fillMaxWidth()) {
                val periods = if (schedule.custom) schedule.periods else listOf(RosterPeriod(PeriodType.WORK, 7))
                previousPeriods = periods
                schedule = RosterSchedule(schedule.pattern, periods, shutdown = true)
            }
            if (schedule.custom) {
                Text(if (schedule.shutdown) "Shutdown periods" else "Roster sequence")
                Text(if (schedule.shutdown) "These periods run once. Add more periods later as the shutdown plan becomes known."
                    else "The full sequence repeats continuously.")
                schedule.periods.forEachIndexed { index, period ->
                    fun replacePeriod(value: RosterPeriod) =
                        updatePeriods(schedule.periods.mapIndexed { i, old -> if (i == index) value else old })
                    Text("Period " + (index + 1))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (type in PeriodType.entries) {
                            EditorChoice(type.name, type == period.type, Modifier.widthIn(min = 72.dp)) {
                                replacePeriod(period.copy(type = type))
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = { replacePeriod(period.copy(days = (period.days - 1).coerceAtLeast(1))) }) { Text("-") }
                        Text(period.days.toString() + if (period.days == 1) " day" else " days")
                        OutlinedButton(onClick = { replacePeriod(period.copy(days = (period.days + 1).coerceAtMost(99))) }) { Text("+") }
                    }
                    if (schedule.periods.size > 1) {
                        TextButton(onClick = { updatePeriods(schedule.periods.filterIndexed { i, _ -> i != index }) }) {
                            Text("Remove period")
                        }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (type in PeriodType.entries) {
                        OutlinedButton(onClick = { updatePeriods(schedule.periods + RosterPeriod(type, 1)) }) {
                            Text("+ " + type.name)
                        }
                    }
                }
                if (schedule.shutdown) {
                    val end = RosterStartDate.fromEpochMillis(start.toEpochMillis() + (schedule.duration - 1) * 86_400_000L)
                    Text("Current plan: " + start.displayDate(false) + " – " + end.displayDate())
                }
            }
            Text(when {
                schedule.shutdown -> "Shutdown plan start date"
                schedule.custom -> "Sequence start date"
                else -> "First work day"
            })
            OutlinedButton(onClick = { pickDate = true }, modifier = Modifier.fillMaxWidth()) { Text(start.displayDate()) }
            OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
            Button(onClick = { onSave(initial.copy(name = name, startDate = start, schedule = schedule)) },
                modifier = Modifier.fillMaxWidth()) {
                Text(if (schedule.shutdown) "Save shutdown roster" else "Generate roster")
            }
            if (!isNew) {
                TextButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) { Text("Delete roster") }
            }
        }
    }
    if (pickDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = start.toEpochMillis())
        DatePickerDialog(onDismissRequest = { pickDate = false }, confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { start = RosterStartDate.fromEpochMillis(it) }
                pickDate = false
            }) { Text("OK") }
        }, dismissButton = {
            TextButton(onClick = { pickDate = false }) { Text("Cancel") }
        }) { DatePicker(state = state) }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete " + name.trim().ifBlank { "My Roster" } + "?") },
            text = { Text("This roster will be deleted. If it is shared, shared access will also stop.") },
            confirmButton = { TextButton(onClick = {
                confirmDelete = false
                initial.id?.let(onDelete)
            }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun EditorChoice(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    if (selected) Button(onClick = onClick, modifier = modifier) { Text(label, maxLines = 1) }
    else OutlinedButton(onClick = onClick, modifier = modifier) { Text(label, maxLines = 1) }
}
