package com.fifokit.shared.finance

import com.fifokit.shared.roster.RosterPattern
import com.fifokit.shared.roster.RosterStartDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class FinanceCalculatorTest {
    private val start = RosterStartDate(2026, 1, 1)

    @Test
    fun hourlyGrossMatchesBasicAndroidFormula() {
        val input = PayInput(PayRateType.HOURLY, rate = 50.0, hoursPerWorkDay = 12.0, allowancePerWorkDay = 100.0)
        val result = FinanceCalculator.calculateAnnualEarnings(input, RosterPattern.SEVEN_SEVEN, start, 2026)
        assertEquals(700.0, FinanceCalculator.grossPerWorkDay(input))
        assertEquals(183, result.workDaysPerYear)
        assertEquals(182, result.restDaysPerYear)
        assertEquals(2196.0, result.workHoursPerYear)
        assertEquals(128100.0, result.totalGrossEarnings)
    }

    @Test
    fun salaryAddsRosterAllowances() {
        val input = PayInput(PayRateType.ANNUAL_SALARY, rate = 100000.0, allowancePerWorkDay = 20.0)
        val result = FinanceCalculator.calculateAnnualEarnings(input, RosterPattern.SEVEN_SEVEN, start, 2026)
        assertEquals(100000.0, FinanceCalculator.grossPerWorkDay(input))
        assertEquals(103660.0, result.totalGrossEarnings)
    }

    @Test
    fun annualCalculationHandlesLeapYearsAndCustomCycle() {
        val result = FinanceCalculator.calculateAnnualEarnings(
            PayInput(PayRateType.DAILY, rate = 500.0),
            rosterStartDate = RosterStartDate(2028, 1, 1),
            workDays = 7, offDays = 7, year = 2028
        )
        assertEquals(184, result.workDaysPerYear)
        assertEquals(182, result.restDaysPerYear)
        assertEquals(92000.0, result.totalGrossEarnings)
    }

    @Test
    fun negativeAllowanceIsRejected() {
        assertFailsWith<IllegalArgumentException> {
            FinanceCalculator.calculateAnnualEarnings(
                PayInput(rate = 50.0, allowancePerWorkDay = -1.0),
                RosterPattern.TWO_ONE, start, 2026
            )
        }
    }

    @Test
    fun standardRosterSkipsDatesBeforeStartAndIncludesPip() {
        val result = FinanceCalculator.calculateAnnualEarnings(
            PayInput(rate = 50.0, pipType = PipType.PER_DAY, pipValue = 10.0),
            RosterPattern.SEVEN_SEVEN, RosterStartDate(2026, 12, 31), 2026
        )
        assertEquals(1, result.workDaysPerYear)
        assertEquals(610.0, result.totalGrossEarnings)
    }

    @Test
    fun localRatesIncludeBothWeekendBands() {
        val result = FinanceCalculator.calculateLocalPay(
            weekdayHourlyRate = 40.0, weekdayBaseHours = 8.0,
            weekdayOvertimeHourlyRate = 60.0, weekdayOvertimeHours = 2.0,
            saturdayHourlyRate = 60.0, saturdayHours = 2.0,
            sundayHourlyRate = 80.0, sundayHours = 1.0,
            saturdayExtraRate = 80.0, saturdayExtraHours = 3.0,
            sundayExtraRate = 100.0, sundayExtraHours = 2.0
        )
        assertEquals(2840.0, result.weeklyGross)
        assertEquals(147680.0, result.annualisedGross)
    }
}
