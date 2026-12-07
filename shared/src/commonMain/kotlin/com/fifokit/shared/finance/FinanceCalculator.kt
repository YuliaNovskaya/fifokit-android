package com.fifokit.shared.finance

import com.fifokit.shared.roster.CalendarMonth
import com.fifokit.shared.roster.RosterCalculator
import com.fifokit.shared.roster.RosterSchedule
import com.fifokit.shared.roster.PeriodType
import com.fifokit.shared.roster.HolidayRegion
import com.fifokit.shared.roster.RosterPattern
import com.fifokit.shared.roster.RosterStartDate

/** Gross-pay calculation matching the existing Android basic pay calculator. */
object FinanceCalculator {
    fun calculateLocalPay(
        weekdayHourlyRate: Double,
        weekdayBaseHours: Double,
        weekdayOvertimeHourlyRate: Double,
        weekdayOvertimeHours: Double,
        saturdayHourlyRate: Double,
        saturdayHours: Double,
        sundayHourlyRate: Double,
        sundayHours: Double,
        saturdayExtraRate: Double = 0.0,
        saturdayExtraHours: Double = 0.0,
        sundayExtraRate: Double = 0.0,
        sundayExtraHours: Double = 0.0
    ): LocalPayResult {

        val weekdayBaseGross =
            weekdayHourlyRate *
                    weekdayBaseHours *
                    5.0

        val weekdayOvertimeGross =
            weekdayOvertimeHourlyRate *
                    weekdayOvertimeHours *
                    5.0

        val weekdayGross =
            weekdayBaseGross +
                    weekdayOvertimeGross

        val saturdayGross =
            saturdayHourlyRate * saturdayHours + saturdayExtraRate * saturdayExtraHours

        val sundayGross =
            sundayHourlyRate * sundayHours + sundayExtraRate * sundayExtraHours

        val weeklyGross =
            weekdayGross +
                    saturdayGross +
                    sundayGross

        val weeklyHours =
            (
                weekdayBaseHours +
                        weekdayOvertimeHours
            ) * 5.0 +
                    saturdayHours + saturdayExtraHours +
                    sundayHours + sundayExtraHours

        val annualHours =
            weeklyHours * 52.0

        val annualisedGross =
            weeklyGross * 52.0

        val effectiveHourlyRate =
            if (annualHours > 0.0) {
                annualisedGross /
                        annualHours
            } else {
                0.0
            }

        return LocalPayResult(
            weekdayGrossPerWeek =
                weekdayGross,
            saturdayGrossPerWeek =
                saturdayGross,
            sundayGrossPerWeek =
                sundayGross,
            weekdayBaseGrossPerWeek =
                weekdayBaseGross,
            weekdayOvertimeGrossPerWeek =
                weekdayOvertimeGross,
            weeklyGross =
                weeklyGross,
            annualisedGross =
                annualisedGross,
            annualHours =
                annualHours,
            effectiveHourlyRate =
                effectiveHourlyRate
        )
    }

    fun grossPerWorkDay(input: PayInput): Double = when (input.rateType) {
        PayRateType.HOURLY -> input.rate * input.hoursPerWorkDay + input.allowancePerWorkDay
        PayRateType.DAILY -> input.rate + input.allowancePerWorkDay
        PayRateType.ANNUAL_SALARY -> input.rate
    }

    fun calculateAnnualEarnings(
        input: PayInput,
        pattern: RosterPattern,
        rosterStartDate: RosterStartDate,
        year: Int
    ): EarningsResult = calculateAnnualEarnings(
        input, rosterStartDate, pattern.workDays, pattern.offDays, year
    )

    fun calculateAnnualEarnings(
        input: PayInput,
        rosterStartDate: RosterStartDate,
        workDays: Int,
        offDays: Int,
        year: Int
    ): EarningsResult = calculate(input, rosterStartDate, year) { offset ->
        RosterCalculator.isWorkDay(offset, workDays, offDays)
    }

    fun calculateAnnualEarnings(
        input: PayInput, schedule: RosterSchedule, rosterStartDate: RosterStartDate, year: Int,
        regions: Set<HolidayRegion> = emptySet()
    ): EarningsResult {
        return calculate(input, rosterStartDate, year, regions) { offset ->
            schedule.status(offset)?.period?.let { it.type != PeriodType.OFF } == true
        }
    }

    private fun calculate(
        input: PayInput, rosterStartDate: RosterStartDate, year: Int,
        regions: Set<HolidayRegion> = emptySet(), isWork: (Long) -> Boolean
    ): EarningsResult {
        require(input.rate.isFinite() && input.rate > 0.0)
        require(input.hoursPerWorkDay.isFinite() && input.hoursPerWorkDay > 0.0)
        require(input.allowancePerWorkDay.isFinite() && input.allowancePerWorkDay >= 0.0)
        require(year in 1..9999)

        val firstDayOffset = CalendarMonth(year, 1).daysFrom(
            rosterStartDate.year, rosterStartDate.month, rosterStartDate.day
        )
        val daysInYear = (1..12).sumOf { CalendarMonth(year, it).daysInMonth }
        var workDaysPerYear = 0
        var holidaysWorked = 0
        var offset = firstDayOffset
        for (month in 1..12) {
            for (day in 1..CalendarMonth(year, month).daysInMonth) {
                if (offset >= 0 && isWork(offset)) {
                    workDaysPerYear++
                    if (regions.any { it.holidayOn(year, month, day) != null }) holidaysWorked++
                }
                offset++
            }
        }
        val workHoursPerYear = workDaysPerYear * input.hoursPerWorkDay
        val base = when (input.rateType) {
            PayRateType.HOURLY -> input.rate * workHoursPerYear
            PayRateType.DAILY -> input.rate * workDaysPerYear
            PayRateType.ANNUAL_SALARY -> input.rate
        }
        val allowances = input.allowancePerWorkDay * workDaysPerYear
        val pip = when (input.pipType) {
            PipType.NONE -> 0.0
            PipType.PER_HOUR -> input.pipValue * workHoursPerYear
            PipType.PER_DAY -> input.pipValue * workDaysPerYear
            PipType.PERCENT_BASE -> base * input.pipValue / 100.0
            PipType.FIXED_AMOUNT -> input.pipValue
        }
        val equivalent = when (input.rateType) {
            PayRateType.HOURLY -> null
            PayRateType.DAILY -> input.rate / input.hoursPerWorkDay
            PayRateType.ANNUAL_SALARY -> if (workHoursPerYear > 0) input.rate / workHoursPerYear else null
        }
        return EarningsResult(
            workDaysPerYear = workDaysPerYear,
            restDaysPerYear = daysInYear - workDaysPerYear,
            workHoursPerYear = workHoursPerYear,
            baseEarnings = base,
            allowances = allowances,
            totalGrossEarnings = base + allowances + pip,
            pipEarnings = pip, equivalentHourlyRate = equivalent, publicHolidaysWorked = holidaysWorked
        )
    }
}
