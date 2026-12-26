package com.fifokit.shared.finance

import com.fifokit.shared.roster.*
import kotlinx.datetime.*

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.background
import androidx.compose.ui.text.font.FontWeight

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AdvancedPayPreviewScreen(
    schedule: RosterSchedule,
    rosterStartDate: RosterStartDate,
    selectedStates: Set<HolidayRegion>,
    store: IosFinanceStore,
    onBack: () -> Unit
) {
    var profile by remember { mutableStateOf(store.profile()) }
    var month by remember { mutableStateOf(today().let { CalendarMonth(it.year, it.monthNumber) }) }
    var dayStart by remember { mutableStateOf("07:00") }
    var nightStart by remember { mutableStateOf("19:00") }
    var shiftHours by remember { mutableStateOf("12") }
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<PayBreakdown?>(null) }
    var annualResult by remember { mutableStateOf<PayBreakdown?>(null) }
    var annualPublicHolidaysWorked by remember { mutableIntStateOf(0) }
    var monthlyPublicHolidaysWorked by remember { mutableIntStateOf(0) }
    var rosterBasedSalary by remember { mutableStateOf(false) }

    val calculateEstimate: () -> Unit = {
        result = null
        annualResult = null
        profile = store.profile()
        val hours = shiftHours.finiteNumber()
        val day = runCatching { LocalTime.parse(dayStart) }.getOrNull()
        val night = runCatching { LocalTime.parse(nightStart) }.getOrNull()
        error = when {
            profile.baseRate <= 0 -> "Save a positive base rate in Advanced pay settings"
            day == null || night == null -> "Enter valid shift start times (HH:mm)"
            hours == null || hours <= 0 || hours > 24 -> "Enter hours per shift between 0 and 24"
            month.year !in 2026..2027 && selectedStates.isNotEmpty() ->
                "Public holiday data is only available for 2026 and 2027. Clear selected states to calculate other years."
            else -> null
        }
        if (error == null) {
            runCatching {
                val shifts = RosterPayShiftGenerator.generate(
                    from = LocalDate(month.year, month.month, 1), until = LocalDate(month.year, month.month, month.daysInMonth),
                    rosterStart = rosterStartDate, schedule = schedule,
                    dayStart = day!!, nightStart = night!!,
                    hoursPerShift = hours!!, defaultShiftType = profile.shiftType,
                    projectRepeatingRoster = profile.basis == AdvancedPayBasis.ANNUAL_SALARY
                )
                val holidayStart = LocalDate(month.year, month.month, 1).plusDays(-1)
                val holidays = (0L..(month.daysInMonth + 1).toLong())
                    .map { holidayStart.plusDays(it) }
                    .filter { it.isHoliday(selectedStates) }.toSet()
                val yearStart = LocalDate(month.year, 1, 1)
                val yearEnd = LocalDate(month.year, 12, 31)
                val annualShifts = RosterPayShiftGenerator.generate(
                    from = yearStart, until = yearEnd,
                    rosterStart = rosterStartDate, schedule = schedule,
                    dayStart = day!!, nightStart = night!!,
                    hoursPerShift = hours!!, defaultShiftType = profile.shiftType,
                    projectRepeatingRoster = profile.basis == AdvancedPayBasis.ANNUAL_SALARY
                )
                val salaryBaseByShift = if (profile.basis == AdvancedPayBasis.ANNUAL_SALARY) {
                    PayCalculationEngine.allocateSalaryBase(
                        profile.baseRate, annualShifts, month.year, rosterBasedSalary)
                } else emptyMap()
                val annualHolidays = (-1L..yearLength(month.year).toLong())
                    .map { yearStart.plusDays(it) }
                    .filter { it.isHoliday(selectedStates) }.toSet()
                annualPublicHolidaysWorked = annualShifts.count { it.start.date in annualHolidays }
                monthlyPublicHolidaysWorked = shifts.count { it.start.date in holidays }
                annualResult = PayCalculationEngine.calculate(
                    profile, annualShifts, annualHolidays,
                    annualSalaryPeriodFraction = 1.0, salaryBaseByShift = salaryBaseByShift
                )
                val salaryFraction = if (profile.basis == AdvancedPayBasis.ANNUAL_SALARY && rosterBasedSalary) {
                    if (annualShifts.isEmpty()) 0.0 else shifts.size.toDouble() / annualShifts.size
                } else {
                    month.daysInMonth.toDouble() / yearLength(month.year)
                }
                PayCalculationEngine.calculate(profile, shifts, holidays,
                    annualSalaryPeriodFraction = salaryFraction, salaryBaseByShift = salaryBaseByShift)
            }.onSuccess { result = it }.onFailure { error = it.message ?: "Unable to calculate" }
        }
    }

    Scaffold(topBar = { FifokitTopBar(title = "Advanced pay estimate", onBack = onBack) }) { inner ->
        Column(Modifier.fillMaxSize().padding(inner).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Uses the active roster and saved Advanced pay settings.")
            if (profile.basis == AdvancedPayBasis.ANNUAL_SALARY && !schedule.shutdown) {
                Text("Salary estimates project the repeating roster across the full selected year.",
                    style = MaterialTheme.typography.bodySmall)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { month = month.previous(); if (result != null) calculateEstimate() }) { Text("Previous") }
                Text("${month.year}-${month.month.toString().padStart(2, '0')}")
                TextButton(onClick = { month = month.next(); if (result != null) calculateEstimate() }) { Text("Next") }
            }
            OutlinedTextField(value = dayStart, onValueChange = { dayStart = it; result = null },
                label = { Text("Day shift start (HH:mm)") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = nightStart, onValueChange = { nightStart = it; result = null },
                label = { Text("Night shift start (HH:mm)") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = shiftHours, onValueChange = { shiftHours = it; result = null },
                label = { Text("Hours per shift") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth())
            Text("These shift times are inputs for this estimate, not saved roster times. WORK segments use the selected shift type; ROTATING/CUSTOM without DAY/NIGHT segments currently default to DAY.")
            Button(modifier = Modifier.fillMaxWidth(), onClick = calculateEstimate) { Text("Calculate advanced estimate") }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (result != null && profile.basis == AdvancedPayBasis.ANNUAL_SALARY) {
                Text("Salary calculation method", style = MaterialTheme.typography.titleMedium)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!rosterBasedSalary) {
                        Button(onClick = {}, modifier = Modifier.weight(1f)) { Text("Calendar-based") }
                        TextButton(onClick = {
                            rosterBasedSalary = true
                            calculateEstimate()
                        }, modifier = Modifier.weight(1f)) { Text("Roster-based") }
                    } else {
                        TextButton(onClick = {
                            rosterBasedSalary = false
                            calculateEstimate()
                        }, modifier = Modifier.weight(1f)) { Text("Calendar-based") }
                        Button(onClick = {}, modifier = Modifier.weight(1f)) { Text("Roster-based") }
                    }
                }
                Text(
                    if (rosterBasedSalary) "Monthly salary allocated by rostered workdays; actual pay may differ."
                    else "Monthly salary prorated by calendar days.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            annualResult?.let { annual ->
                val rosterLabel = when {
                    schedule.shutdown -> "Shutdown sequence"
                    schedule.custom -> "Custom sequence"
                    else -> schedule.pattern.label
                }
                Text("Annual results — ${month.year}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Annual gross: ${FinanceFormatter.money(annual.totalGross)}",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Active roster: $rosterLabel")
                Text("Work days this year: ${annual.shifts.size}")
                Text("Work hours this year: ${decimal(annual.totalHours, 1)}")
                Text("Base: ${FinanceFormatter.money(advancedBaseGross(annual, profile, 1.0))}")
                if (annual.rateAdjustments != 0.0) Text("Rate adjustments: ${FinanceFormatter.money(annual.rateAdjustments)}")
                Text("PIP: ${FinanceFormatter.money(advancedPipGross(annual, profile, 1.0))}")
                Text("Allowances: ${FinanceFormatter.money(advancedAllowanceGross(annual, profile, 1.0))}")
                Text("Equivalent hourly rate: ${FinanceFormatter.money(annual.effectiveHourlyRate)} / hour")
                Text("Public holidays worked this year: $annualPublicHolidaysWorked")
                HorizontalDivider()
            }
            result?.let { r ->
                Text("Monthly results — ${monthTitle(month.month)} ${month.year}",
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Monthly gross: ${FinanceFormatter.money(r.totalGross)}",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Work days this month: ${r.shifts.size}")
                Text("Work hours this month: ${decimal(r.totalHours, 1)}")
                val salaryFraction = if (profile.basis == AdvancedPayBasis.ANNUAL_SALARY && rosterBasedSalary) {
                    val annualDays = annualResult?.shifts?.size ?: 0
                    if (annualDays == 0) 0.0 else r.shifts.size.toDouble() / annualDays
                } else month.daysInMonth.toDouble() / yearLength(month.year)
                Text("Base: ${FinanceFormatter.money(advancedBaseGross(r, profile, salaryFraction))}")
                if (r.rateAdjustments != 0.0) Text("Rate adjustments: ${FinanceFormatter.money(r.rateAdjustments)}")
                Text("PIP: ${FinanceFormatter.money(advancedPipGross(r, profile, salaryFraction))}")
                Text("Allowances: ${FinanceFormatter.money(advancedAllowanceGross(r, profile, salaryFraction))}")
                Text("Effective hourly rate: ${FinanceFormatter.money(r.effectiveHourlyRate)} / hour")
                Text("Public holidays worked this month: $monthlyPublicHolidaysWorked")
                HorizontalDivider()
                Text("Breakdown by shift — ${monthTitle(month.month)} ${month.year}",
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

                r.shifts.forEach { shift ->
                    val isHolidayShift = generateSequence(shift.shift.start.date) { it.plusDays(1) }
                        .takeWhile { it.atTime(0, 0) < shift.shift.end }
                        .any { it.isHoliday(selectedStates) }
                    val rosterStatus = shift.shift.rosterStatus ?: shift.shift.shiftType.name
                    val periodType = PeriodType.entries.firstOrNull { it.name == rosterStatus }
                    val shiftColor = IosCalendarColors.background(periodType)
                    val shiftTextColor = IosCalendarColors.ink(shiftColor)
                    val holidayColor = IosCalendarColors.holiday
                    val holidayTextColor = IosCalendarColors.holidayText
                    ElevatedCard(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.elevatedCardColors(
                            containerColor = shiftColor,
                            contentColor = shiftTextColor
                        )
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth().then(
                                if (isHolidayShift) Modifier.background(
                                    Brush.verticalGradient(
                                        0.0f to holidayColor,
                                        0.5f to holidayColor,
                                        0.5f to shiftColor,
                                        1.0f to shiftColor
                                    )
                                ) else Modifier
                            )
                        ) {
                        Column(modifier = Modifier.holidayTextContrast(isHolidayShift, holidayTextColor).padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("${shift.shift.start.shiftLabel()} — $rosterStatus",
                                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            if (profile.basis == AdvancedPayBasis.ANNUAL_SALARY) {
                                if (rosterBasedSalary) {
                                    val allocatedBase = shift.allocatedBaseSalary
                                    Text("Allocated base salary: ${FinanceFormatter.money(allocatedBase)}",
                                        fontWeight = FontWeight.SemiBold)
                                } else {
                                    Text("Salary included in monthly total", fontWeight = FontWeight.SemiBold)
                                    if (shift.rateAdjustment != 0.0) {
                                        Text("Base allocation for this shift: ${FinanceFormatter.money(shift.allocatedBaseSalary)}")
                                    }
                                }
                                if (shift.allowances != 0.0) {
                                    Text("Shift additions: ${FinanceFormatter.money(shift.allowances)}")
                                }
                                if (rosterBasedSalary && (shift.rateAdjustment != 0.0 || shift.allowances != 0.0)) {
                                    Text("Allocated shift total: ${FinanceFormatter.money(shift.allocatedBaseSalary + shift.totalGross)}",
                                        fontWeight = FontWeight.SemiBold)
                                }
                            } else {
                                Text("Shift gross: ${FinanceFormatter.money(shift.totalGross)}",
                                    fontWeight = FontWeight.SemiBold)
                            }
                            if (shift.rateAdjustment != 0.0) {
                                Text("Rate adjustment: ${FinanceFormatter.money(shift.rateAdjustment)}")
                            }
                            profile.allowances.filter {
                                it.frequency == AllowanceFrequency.PER_HOUR ||
                                it.frequency == AllowanceFrequency.PER_SHIFT
                            }.forEach { allowance ->
                                val amount = if (allowance.frequency == AllowanceFrequency.PER_HOUR)
                                    allowance.amount * minutesBetween(
                                        shift.shift.start, shift.shift.end
                                    ) / 60.0 else allowance.amount
                                Text("${allowance.name} (${allowance.frequency.name}): ${FinanceFormatter.money(amount)}")
                            }
                            shift.lines.forEach { line ->
                                Text("${line.start.shiftLabel()} – ${line.end.shiftLabel()}")
                                Text("${decimal(line.hours, 2)} h × ${FinanceFormatter.money(line.hourlyRate)} = ${FinanceFormatter.money(line.gross)}")
                            }
                        }
                        }
                    }
                }
                if (r.fixedAllowances != 0.0) Text("Period amount and fixed allowances: ${FinanceFormatter.money(r.fixedAllowances)}")
            }
        }
    }
}


private fun Modifier.holidayTextContrast(enabled: Boolean, holidayInk: Color): Modifier {
    if (!enabled) return this
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            // Recolour only text over the pink half; keep the shift half's own contrast.
            clipRect(bottom = size.height / 2f) {
                drawRect(holidayInk, blendMode = BlendMode.SrcIn)
            }
        }
}

private fun advancedBaseGross(result: PayBreakdown, profile: PayProfile, salaryFraction: Double): Double =
    if (profile.basis == AdvancedPayBasis.ANNUAL_SALARY) profile.baseRate * salaryFraction
    else result.shifts.sumOf { it.baseGross }

private fun advancedPipGross(result: PayBreakdown, profile: PayProfile, salaryFraction: Double): Double {
    val base = advancedBaseGross(result, profile, salaryFraction)
    return when (profile.pipType) {
        PipType.NONE -> 0.0
        PipType.PER_HOUR -> result.totalHours * profile.pipValue
        PipType.PER_DAY -> result.shifts.size * profile.pipValue
        PipType.PERCENT_BASE -> base * profile.pipValue / 100.0
        PipType.FIXED_AMOUNT -> profile.pipValue
    }
}

private fun advancedAllowanceGross(result: PayBreakdown, profile: PayProfile, salaryFraction: Double): Double =
    result.totalGross - advancedBaseGross(result, profile, salaryFraction) -
        advancedPipGross(result, profile, salaryFraction) - result.rateAdjustments
