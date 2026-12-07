package com.fifokit.shared.finance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.fifokit.shared.roster.PeriodType
import com.fifokit.shared.roster.RosterSchedule
import com.fifokit.shared.roster.RosterStartDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun IosAnnualEarningsScreen(
    schedule: RosterSchedule,
    rosterStart: RosterStartDate,
    saved: PayInput,
    onBack: () -> Unit
) {
    var type by remember(saved) { mutableStateOf(saved.rateType) }
    var rate by remember(saved) { mutableStateOf(saved.rate.takeUnless { it == 0.0 }?.toString().orEmpty()) }
    var hours by remember(saved) { mutableStateOf(saved.hoursPerWorkDay.toString()) }
    var allowance by remember(saved) {
        mutableStateOf(saved.allowancePerWorkDay.takeUnless { it == 0.0 }?.toString().orEmpty())
    }
    var result by remember(saved, schedule, rosterStart) { mutableStateOf<EarningsResult?>(null) }
    var error by remember(saved, schedule, rosterStart) { mutableStateOf<String?>(null) }
    fun clearResult() {
        result = null
        error = null
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("Annual Earnings") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
                windowInsets = WindowInsets(0, 0, 0, 0)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding)
                .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val label = if (schedule.custom && !schedule.shutdown) {
                val offDays = schedule.periods.filter { it.type == PeriodType.OFF }.sumOf { it.days }
                "${schedule.duration - offDays}/$offDays"
            } else schedule.label
            Text("Active roster: $label")
            Text("Roster start: ${rosterStart.toIsoString()}")
            Text("Pay type")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PayRateType.entries.forEach { option ->
                    TextButton(onClick = { type = option; clearResult() }) {
                        Text(when (option) {
                            PayRateType.HOURLY -> "Hourly"
                            PayRateType.DAILY -> "Daily"
                            PayRateType.ANNUAL_SALARY -> "Salary"
                        })
                    }
                }
            }
            val keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal)
            OutlinedTextField(
                value = rate, onValueChange = { rate = it; clearResult() },
                label = {
                    Text(when (type) {
                        PayRateType.HOURLY -> "Hourly rate"
                        PayRateType.DAILY -> "Daily rate"
                        PayRateType.ANNUAL_SALARY -> "Annual salary"
                    })
                },
                modifier = Modifier.fillMaxWidth(), keyboardOptions = keyboard, singleLine = true
            )
            OutlinedTextField(
                value = hours, onValueChange = { hours = it; clearResult() },
                label = { Text(if (type == PayRateType.HOURLY) "Hours per work day" else "Hours per work day (for annual hours)") },
                modifier = Modifier.fillMaxWidth(), keyboardOptions = keyboard, singleLine = true
            )
            OutlinedTextField(
                value = allowance, onValueChange = { allowance = it; clearResult() },
                label = { Text("Allowance per work day") },
                modifier = Modifier.fillMaxWidth(), keyboardOptions = keyboard, singleLine = true
            )
            Button(modifier = Modifier.fillMaxWidth(), onClick = {
                clearResult()
                val payRate = rate.finiteNumber()
                val workHours = hours.finiteNumber()
                val dailyAllowance = allowance.finiteNumber() ?: 0.0
                when {
                    payRate == null || payRate <= 0 -> error = "Enter a valid pay rate"
                    workHours == null || workHours <= 0 -> error = "Enter valid work hours"
                    dailyAllowance < 0 -> error = "Allowance cannot be negative"
                    else -> result = FinanceCalculator.calculateAnnualEarnings(
                        PayInput(type, payRate, workHours, dailyAllowance), schedule, rosterStart, today().year
                    )
                }
            }) { Text("Calculate annual earnings") }
            error?.let { Text(it) }
            result?.let { earnings ->
                Text("Work days: ${earnings.workDaysPerYear}")
                Text("Off days: ${earnings.restDaysPerYear}")
                Text("Work hours: ${decimal(earnings.workHoursPerYear, 1)}")
                val baseLabel = if (type == PayRateType.ANNUAL_SALARY) "Annual salary" else "Base earnings"
                Text("$baseLabel: ${FinanceFormatter.money(earnings.baseEarnings)}")
                Text("Allowances: ${FinanceFormatter.money(earnings.allowances)}")
                Text("Total gross earnings: ${FinanceFormatter.money(earnings.totalGrossEarnings)}")
            }
        }
    }
}
