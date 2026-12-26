package com.fifokit.shared.finance

import kotlinx.datetime.*

import kotlin.math.min

/**
 * Advanced pay engine. Rules are supplied from the worker's agreement.
 * Explicit day rates replace the base amount for matching shift hours in every pay basis.
 * Salary is treated as a period amount, not as automatic overtime entitlement.
 */
internal object PayCalculationEngine {
    fun calculate(
        profile: PayProfile,
        shifts: List<PaidShift>,
        publicHolidays: Set<LocalDate> = emptySet(),
        annualSalaryPeriodFraction: Double = 1.0,
        salaryBaseByShift: Map<LocalDateTime, Double> = emptyMap()
    ): PayBreakdown {
        require(profile.baseRate >= 0.0)
        require(profile.pipValue >= 0.0)
        require(profile.casualLoadingPercent >= 0.0)
        require(annualSalaryPeriodFraction >= 0.0)
        require(profile.overtimeRules.all {
            it.afterHours >= 0.0 && (it.untilHours == null || it.untilHours > it.afterHours)
        })
        require(salaryBaseByShift.values.all { it.isFinite() && it >= 0.0 })
        val salary = if (profile.basis == AdvancedPayBasis.ANNUAL_SALARY) profile.baseRate * annualSalaryPeriodFraction else 0.0
        val ordered = shifts.sortedBy { it.start }
        val seenSwings = mutableSetOf<String>()
        val weeklyHours = mutableMapOf<LocalDate, Double>()
        val calculated = ordered.map { shift ->
            require(profile.effectiveFrom == null || shift.start.date >= profile.effectiveFrom)
            require(profile.effectiveUntil == null || shift.start.date <= profile.effectiveUntil)
            val hours = minutesBetween(shift.start, shift.end) / 60.0
            require(hours > 0.0)
            val allocatedSalary = if (profile.basis == AdvancedPayBasis.ANNUAL_SALARY) {
                salaryBaseByShift[shift.start] ?: (salary / ordered.size)
            } else 0.0
            val baseHourlyRate = when (profile.basis) {
                AdvancedPayBasis.HOURLY -> profile.baseRate
                AdvancedPayBasis.DAILY -> profile.baseRate / hours
                AdvancedPayBasis.ANNUAL_SALARY -> allocatedSalary / hours
            }
            var elapsedShift = 0.0
            var current = shift.start
            val lines = mutableListOf<PayLine>()
            while (current < shift.end) {
                val nextMidnight = current.date.plusDays(1).atTime(0, 0)
                val nextRuleBoundary = profile.rateRules.flatMap { rule ->
                    listOfNotNull(rule.fromTime, rule.untilTime)
                }.map { time ->
                    var boundary = current.date.atTime(time)
                    if (boundary <= current) boundary = boundary.date.plusDays(1).atTime(boundary.time)
                    boundary
                }.filter { it > current }.minOrNull()
                val end = listOfNotNull(shift.end, nextMidnight, nextRuleBoundary).minOrNull()!!
                val segmentHours = minutesBetween(current, end) / 60.0
                val category = when {
                    current.date in publicHolidays -> DayCategory.PUBLIC_HOLIDAY
                    current.dayOfWeek == DayOfWeek.SATURDAY -> DayCategory.SATURDAY
                    current.dayOfWeek == DayOfWeek.SUNDAY -> DayCategory.SUNDAY
                    else -> DayCategory.WEEKDAY
                }
                val applicable = profile.rateRules.filter { rule ->
                    // A zero-valued absolute rate means no override; use the base rate.
                    !(rule.valueType == RateValueType.HOURLY_AMOUNT &&
                        rule.combination == RateCombination.REPLACE && rule.value <= 0.0) &&
                    (rule.category == null || rule.category == category) &&
                    (rule.weekday == null || rule.weekday == current.dayOfWeek) &&
                    (rule.shiftType == null || rule.shiftType == shift.shiftType) &&
                    matchesTimeWindow(current.time, rule.fromTime, rule.untilTime)
                }.sortedWith(compareByDescending<RateRule> { it.priority }.thenBy { it.id })
                val week = current.date.mondayOfWeek()
                var used = 0.0
                while (used < segmentHours - 0.000001) {
                    val weekWorked = weeklyHours[week] ?: 0.0
                    val progress = elapsedShift + used
                    val activeOvertime = profile.overtimeRules.filter { rule ->
                        val consumed = if (rule.period == OvertimePeriod.SHIFT) progress else weekWorked
                        consumed >= rule.afterHours && (rule.untilHours == null || consumed < rule.untilHours)
                    }.maxWithOrNull(compareBy<OvertimeRule> { it.priority }.thenBy { it.id })
                    val nextThreshold = profile.overtimeRules.mapNotNull { rule ->
                        val consumed = if (rule.period == OvertimePeriod.SHIFT) progress else weekWorked
                        listOfNotNull(rule.afterHours, rule.untilHours)
                            .filter { it > consumed + 0.000001 }.minOrNull()?.minus(consumed)
                    }.minOrNull()
                    val slice = min(segmentHours - used, nextThreshold ?: (segmentHours - used))
                    var rate = baseHourlyRate
                    val ids = mutableListOf<String>()
                    applicable.forEach { rule ->
                        if (rule.combination == RateCombination.REPLACE && ids.any { it.startsWith("replace:") }) return@forEach
                        rate = applyRate(rate, rule.value, rule.valueType, rule.combination)
                        ids += (if (rule.combination == RateCombination.REPLACE) "replace:" else "") + rule.id
                    }
                    if (profile.basis == AdvancedPayBasis.HOURLY && activeOvertime != null) {
                        rate = applyRate(rate, activeOvertime.value, activeOvertime.valueType, activeOvertime.combination)
                        ids += activeOvertime.id
                    }
                    if (profile.basis == AdvancedPayBasis.HOURLY && profile.employmentType == EmploymentType.CASUAL) {
                        rate *= 1.0 + profile.casualLoadingPercent / 100.0
                    }
                    val start = current.plusSeconds((used * 3600).toLong())
                    val finish = start.plusSeconds((slice * 3600).toLong())
                    lines += PayLine(start, finish, slice, rate, rate * slice, ids)
                    used += slice
                    weeklyHours[week] = weekWorked + slice
                }
                elapsedShift += segmentHours
                current = end
            }
            val baseGross = when (profile.basis) {
                AdvancedPayBasis.HOURLY -> lines.sumOf { it.gross }
                AdvancedPayBasis.DAILY -> profile.baseRate
                AdvancedPayBasis.ANNUAL_SALARY -> 0.0
            }
            // Explicit day rates replace the base pay already included for those hours.
            val rateAdjustment = if (profile.basis == AdvancedPayBasis.HOURLY) 0.0 else
                lines.sumOf { it.gross - it.hours * baseHourlyRate }
            val shiftGross = baseGross
            val allowanceAmount = profile.allowances.sumOf { allowance ->
                when (allowance.frequency) {
                    AllowanceFrequency.PER_HOUR -> allowance.amount * hours
                    AllowanceFrequency.PER_SHIFT -> allowance.amount
                    AllowanceFrequency.PER_SWING ->
                        if (shift.swingId != null && seenSwings.add(allowance.id + ":" + shift.swingId)) allowance.amount else 0.0
                    else -> 0.0
                }
            }
            val pipPerShift = when (profile.pipType) {
                PipType.PER_HOUR -> profile.pipValue * hours
                PipType.PER_DAY -> profile.pipValue
                PipType.PERCENT_BASE ->
                    if (profile.basis == AdvancedPayBasis.ANNUAL_SALARY) 0.0
                    else shiftGross * profile.pipValue / 100.0
                PipType.NONE, PipType.FIXED_AMOUNT -> 0.0
            }
            ShiftPayBreakdown(
                shift, if (profile.basis == AdvancedPayBasis.HOURLY) lines
                    else lines.filter { it.appliedRuleIds.isNotEmpty() },
                shiftGross, allowanceAmount + pipPerShift,
                shiftGross + rateAdjustment + allowanceAmount + pipPerShift,
                rateAdjustment = rateAdjustment, allocatedBaseSalary = allocatedSalary
            )
        }
        val fixed = profile.allowances.sumOf { allowance ->
            when (allowance.frequency) {
                AllowanceFrequency.FIXED -> allowance.amount
                AllowanceFrequency.WEEKLY -> {
                    val weeks = ordered.map { it.start.date.mondayOfWeek() }.toSet().size
                    allowance.amount * weeks
                }
                else -> 0.0
            }
        }
        val periodPip = when (profile.pipType) {
            PipType.FIXED_AMOUNT -> profile.pipValue
            PipType.PERCENT_BASE ->
                if (profile.basis == AdvancedPayBasis.ANNUAL_SALARY) salary * profile.pipValue / 100.0 else 0.0
            else -> 0.0
        }
        val total = calculated.sumOf { it.totalGross } + fixed + salary + periodPip
        val totalHours = ordered.sumOf { minutesBetween(it.start, it.end) / 60.0 }
        return PayBreakdown(calculated, fixed + salary + periodPip, totalHours, total, if (totalHours > 0) total / totalHours else 0.0)
    }


    /** Use the same per-shift salary base in annual and monthly rate adjustments. */
    fun allocateSalaryBase(
        annualSalary: Double, annualShifts: List<PaidShift>, year: Int, rosterBased: Boolean
    ): Map<LocalDateTime, Double> {
        require(annualSalary.isFinite() && annualSalary >= 0.0)
        require(annualShifts.all { it.start.year == year })
        if (annualShifts.isEmpty()) return emptyMap()
        if (rosterBased) {
            val perShift = annualSalary / annualShifts.size
            return annualShifts.associate { it.start to perShift }
        }
        val daysInYear = LocalDate(year, 1, 1).daysUntil(LocalDate(year + 1, 1, 1))
        return annualShifts.groupBy { it.start.monthNumber }.flatMap { (month, shifts) ->
            val first = LocalDate(year, month, 1)
            val next = if (month == 12) LocalDate(year + 1, 1, 1) else LocalDate(year, month + 1, 1)
            val monthBase = annualSalary * first.daysUntil(next) / daysInYear
            val perShift = monthBase / shifts.size
            shifts.map { it.start to perShift }
        }.toMap()
    }

    private fun matchesTimeWindow(time: LocalTime, from: LocalTime?, until: LocalTime?): Boolean {
        if (from == null && until == null) return true
        if (from == null) return until != null && time < until
        if (until == null) return time >= from
        if (from == until) return true
        return if (from < until) {
            time >= from && time < until
        } else {
            time >= from || time < until
        }
    }

    private fun applyRate(base: Double, value: Double, type: RateValueType, combination: RateCombination): Double {
        require(value >= 0.0)
        val calculated = when (type) {
            RateValueType.HOURLY_AMOUNT -> value
            RateValueType.MULTIPLIER -> base * value
            RateValueType.ADDITIVE_PER_HOUR -> value
        }
        return if (combination == RateCombination.ADD) base + calculated else calculated
    }
}
