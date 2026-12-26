package com.fifokit.app.domain.finance

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.LocalDate
import java.time.LocalTime
import java.time.DayOfWeek
import com.fifokit.app.domain.model.RosterPattern

class PayCalculationEngineTest {
    private fun shift(start: String, end: String) =
        PaidShift(LocalDateTime.parse(start), LocalDateTime.parse(end))

    @Test fun weekendBoundaryUsesActualDates() {
        val result = PayCalculationEngine.calculate(
            PayProfile(
                baseRate = 50.0,
                rateRules = listOf(
                    RateRule("sat", category = DayCategory.SATURDAY, value = 75.0),
                    RateRule("sun", category = DayCategory.SUNDAY, value = 100.0)
                )
            ),
            listOf(shift("2026-10-09T22:00:00", "2026-10-11T02:00:00"))
        )
        assertEquals(2100.0, result.totalGross, 0.001) // Fri 2h, Sat 24h, Sun 2h
        assertEquals(28.0, result.totalHours, 0.001)
    }

    @Test fun overtimeTierChangesAtThreshold() {
        val result = PayCalculationEngine.calculate(
            PayProfile(
                baseRate = 50.0,
                overtimeRules = listOf(
                    OvertimeRule("ot1", afterHours = 8.0, untilHours = 10.0, value = 1.5),
                    OvertimeRule("ot2", afterHours = 10.0, value = 2.0)
                )
            ),
            listOf(shift("2026-10-12T06:00:00", "2026-10-12T18:00:00"))
        )
        assertEquals(750.0, result.totalGross, 0.001)
    }

    @Test fun annualSalaryIsNotOvertimeByDefault() {
        val result = PayCalculationEngine.calculate(
            PayProfile(
                basis = AdvancedPayBasis.ANNUAL_SALARY,
                baseRate = 120000.0,
                overtimeRules = listOf(OvertimeRule("ot", afterHours = 8.0, value = 2.0))
            ),
            listOf(shift("2026-10-12T06:00:00", "2026-10-12T18:00:00")),
            annualSalaryPeriodFraction = 1.0 / 52.0
        )
        assertEquals(120000.0 / 52.0, result.totalGross, 0.001)
    }

    @Test fun advancedPipPerHourIncreasesEstimatedPay() {
        val result = PayCalculationEngine.calculate(
            PayProfile(baseRate = 50.0, pipType = PipType.PER_HOUR, pipValue = 5.0),
            listOf(shift("2026-10-12T07:00:00", "2026-10-12T19:00:00"))
        )
        assertEquals(660.0, result.totalGross, 0.001)
    }

    @Test fun salaryPercentagePipAppliesOncePerPeriod() {
        val result = PayCalculationEngine.calculate(
            PayProfile(basis = AdvancedPayBasis.ANNUAL_SALARY, baseRate = 120000.0,
                pipType = PipType.PERCENT_BASE, pipValue = 10.0),
            listOf(shift("2026-10-12T07:00:00", "2026-10-12T19:00:00")),
            annualSalaryPeriodFraction = 1.0 / 12.0
        )
        assertEquals(11000.0, result.totalGross, 0.001)
    }

    @Test fun nightWindowContinuesPastMidnight() {
        val result = PayCalculationEngine.calculate(
            PayProfile(baseRate = 50.0, rateRules = listOf(
                RateRule("night", fromTime = java.time.LocalTime.of(22, 0),
                    untilTime = java.time.LocalTime.of(6, 0), value = 70.0)
            )),
            listOf(shift("2026-10-12T21:00:00", "2026-10-13T07:00:00"))
        )
        assertEquals(660.0, result.totalGross, 0.001)
    }

    @Test fun publicHolidayOverridesWeekendWhenConfigured() {
        val result = PayCalculationEngine.calculate(
            PayProfile(baseRate = 50.0, rateRules = listOf(
                RateRule("sat", category = DayCategory.SATURDAY, value = 75.0),
                RateRule("ph", category = DayCategory.PUBLIC_HOLIDAY, value = 125.0)
            )),
            listOf(shift("2026-10-10T08:00:00", "2026-10-10T16:00:00")),
            publicHolidays = setOf(java.time.LocalDate.of(2026, 10, 10))
        )
        assertEquals(1000.0, result.totalGross, 0.001)
    }

    @Test fun casualLoadingAndPerShiftAllowance() {
        val result = PayCalculationEngine.calculate(
            PayProfile(baseRate = 40.0, employmentType = EmploymentType.CASUAL,
                casualLoadingPercent = 25.0,
                allowances = listOf(Allowance("travel", "Travel", 30.0, AllowanceFrequency.PER_SHIFT))),
            listOf(shift("2026-10-12T08:00:00", "2026-10-12T16:00:00"))
        )
        assertEquals(430.0, result.totalGross, 0.001)
    }

    @Test fun weeklyOvertimeStartsAfterWeeklyThreshold() {
        val result = PayCalculationEngine.calculate(
            PayProfile(baseRate = 40.0, overtimeRules = listOf(
                OvertimeRule("weekly", period = OvertimePeriod.WEEK, afterHours = 8.0, value = 1.5)
            )),
            listOf(
                shift("2026-10-12T08:00:00", "2026-10-12T16:00:00"),
                shift("2026-10-13T08:00:00", "2026-10-13T12:00:00")
            )
        )
        assertEquals(560.0, result.totalGross, 0.001)
    }

    @Test fun zeroWeekendRateFallsBackToBaseThroughOvertimeTiers() {
        val result = PayCalculationEngine.calculate(
            PayProfile(baseRate = 50.0, pipType = PipType.PER_HOUR, pipValue = 5.0,
                rateRules = listOf(RateRule("day", category = DayCategory.SATURDAY,
                    shiftType = PayShiftType.DAY, value = 0.0)),
                overtimeRules = listOf(
                    OvertimeRule("ot1", afterHours = 8.0, untilHours = 10.0, value = 1.5),
                    OvertimeRule("ot2", afterHours = 10.0, value = 2.0)
                )),
            listOf(shift("2026-10-10T07:00:00", "2026-10-10T19:00:00"))
        )
        assertEquals(810.0, result.totalGross, 0.001)
    }

    @Test fun optionalWeekendsNeedNoWeekendRules() {
        val result = PayCalculationEngine.calculate(
            PayProfile(baseRate = 40.0),
            listOf(shift("2026-10-12T08:00:00", "2026-10-12T16:00:00"))
        )
        assertEquals(320.0, result.totalGross, 0.001)
    }

    @Test fun dailyPayUsesAnExplicitWeekdayRateWithoutAddingTheBaseTwice() {
        val result = PayCalculationEngine.calculate(
            PayProfile(basis = AdvancedPayBasis.DAILY, baseRate = 600.0,
                rateRules = listOf(RateRule("weekday", category = DayCategory.WEEKDAY,
                    shiftType = PayShiftType.DAY, value = 100.0))),
            listOf(shift("2026-12-21T07:00:00", "2026-12-21T19:00:00"))
        )
        assertEquals(1200.0, result.totalGross, 0.001)
        assertEquals(600.0, result.rateAdjustments, 0.001)
        assertEquals(600.0, result.shifts.single().baseGross, 0.001)
        assertEquals(100.0, result.shifts.single().lines.single().hourlyRate, 0.001)
    }

    @Test fun dailyNightPaySplitsHolidayHoursAndKeepsHolidayAboveSaturday() {
        val night = shift("2026-12-25T19:00:00", "2026-12-26T07:00:00")
            .copy(shiftType = PayShiftType.NIGHT)
        val result = PayCalculationEngine.calculate(
            PayProfile(basis = AdvancedPayBasis.DAILY, baseRate = 600.0,
                rateRules = listOf(
                    RateRule("weekday", category = DayCategory.WEEKDAY, shiftType = PayShiftType.NIGHT, value = 60.0),
                    RateRule("saturday", category = DayCategory.SATURDAY, shiftType = PayShiftType.NIGHT, value = 80.0),
                    RateRule("holiday-night", category = DayCategory.PUBLIC_HOLIDAY, shiftType = PayShiftType.NIGHT, value = 100.0),
                    RateRule("holiday-day", category = DayCategory.PUBLIC_HOLIDAY, shiftType = PayShiftType.DAY, value = 200.0)
                )),
            listOf(night), publicHolidays = setOf(LocalDate.of(2026, 12, 26))
        )
        assertEquals(1000.0, result.totalGross, 0.001) // 5 h at 60, then 7 holiday hours at 100.
        assertEquals(400.0, result.rateAdjustments, 0.001)
        assertEquals(listOf(5.0, 7.0), result.shifts.single().lines.map { it.hours })
        assertEquals(listOf(60.0, 100.0), result.shifts.single().lines.map { it.hourlyRate })
    }

    @Test fun salaryHolidayRateAdjustsOnlyTheBaseAlreadyAllocated() {
        val result = PayCalculationEngine.calculate(
            PayProfile(basis = AdvancedPayBasis.ANNUAL_SALARY, baseRate = 120000.0,
                rateRules = listOf(RateRule("holiday", category = DayCategory.PUBLIC_HOLIDAY, value = 100.0))),
            listOf(shift("2026-12-25T07:00:00", "2026-12-25T19:00:00")),
            publicHolidays = setOf(LocalDate.of(2026, 12, 25)),
            annualSalaryPeriodFraction = 1.0 / 208.0
        )
        assertEquals(1200.0, result.totalGross, 0.001)
        assertEquals(576.923076923077, result.shifts.single().allocatedBaseSalary, 0.001)
        assertEquals(623.076923076923, result.rateAdjustments, 0.001)
        assertEquals(1200.0, result.shifts.single().lines.single().gross, 0.001)
    }

    @Test fun salaryRateAdjustmentKeepsPipAndAllowancesSeparate() {
        val result = PayCalculationEngine.calculate(
            PayProfile(basis = AdvancedPayBasis.ANNUAL_SALARY, baseRate = 120000.0,
                pipType = PipType.PERCENT_BASE, pipValue = 10.0,
                allowances = listOf(Allowance("travel", "Travel", 30.0, AllowanceFrequency.PER_SHIFT)),
                rateRules = listOf(RateRule("holiday", category = DayCategory.PUBLIC_HOLIDAY, value = 100.0))),
            listOf(shift("2026-12-25T07:00:00", "2026-12-25T19:00:00")),
            publicHolidays = setOf(LocalDate.of(2026, 12, 25)),
            annualSalaryPeriodFraction = 1.0 / 208.0
        )
        assertEquals(1287.69230769231, result.totalGross, 0.001)
        assertEquals(623.076923076923, result.rateAdjustments, 0.001)
        assertEquals(30.0, result.shifts.single().allowances, 0.001)
    }

    @Test fun salarySpecificWeekdayRateLeavesOtherDaysAtTheirAllocatedBase() {
        val result = PayCalculationEngine.calculate(
            PayProfile(basis = AdvancedPayBasis.ANNUAL_SALARY, baseRate = 120000.0,
                rateRules = listOf(RateRule("monday", weekday = DayOfWeek.MONDAY, value = 100.0))),
            listOf(
                shift("2026-12-21T07:00:00", "2026-12-21T19:00:00"),
                shift("2026-12-22T07:00:00", "2026-12-22T19:00:00")
            ),
            annualSalaryPeriodFraction = 2.0 / 208.0
        )
        assertEquals(1776.92307692308, result.totalGross, 0.001)
        assertEquals(623.076923076923, result.shifts[0].rateAdjustment, 0.001)
        assertEquals(0.0, result.shifts[1].rateAdjustment, 0.001)
    }

    @Test fun lowerReplacementRatesAndUnmatchedRatesAreHandledExplicitly() {
        val day = shift("2026-12-21T07:00:00", "2026-12-21T19:00:00")
        val lower = PayCalculationEngine.calculate(
            PayProfile(basis = AdvancedPayBasis.DAILY, baseRate = 600.0,
                rateRules = listOf(RateRule("weekday", category = DayCategory.WEEKDAY, value = 40.0))),
            listOf(day)
        )
        assertEquals(480.0, lower.totalGross, 0.001)
        assertEquals(-120.0, lower.rateAdjustments, 0.001)
        val fallback = PayCalculationEngine.calculate(
            PayProfile(basis = AdvancedPayBasis.DAILY, baseRate = 600.0,
                rateRules = listOf(
                    RateRule("zero", category = DayCategory.WEEKDAY, value = 0.0),
                    RateRule("night", category = DayCategory.WEEKDAY, shiftType = PayShiftType.NIGHT, value = 100.0)
                )),
            listOf(day)
        )
        assertEquals(600.0, fallback.totalGross, 0.001)
        assertEquals(0.0, fallback.rateAdjustments, 0.001)
    }

    @Test fun salaryNightRateChangesOnlyOnTheHolidaySideOfNewYearMidnight() {
        val result = PayCalculationEngine.calculate(
            PayProfile(basis = AdvancedPayBasis.ANNUAL_SALARY, baseRate = 120000.0,
                rateRules = listOf(RateRule("holiday-night", category = DayCategory.PUBLIC_HOLIDAY,
                    shiftType = PayShiftType.NIGHT, value = 100.0))),
            listOf(shift("2026-12-31T19:00:00", "2027-01-01T07:00:00")
                .copy(shiftType = PayShiftType.NIGHT)),
            publicHolidays = setOf(LocalDate.of(2027, 1, 1)),
            annualSalaryPeriodFraction = 1.0 / 208.0
        )
        assertEquals(940.384615384615, result.totalGross, 0.001)
        assertEquals(363.461538461538, result.rateAdjustments, 0.001)
        assertEquals(7.0, result.shifts.single().lines.single().hours, 0.001)
    }

    @Test fun monthlySalaryAdjustmentsReconcileToAnnualInBothAllocationMethods() {
        val annualShifts = RosterPayShiftGenerator.generate(
            from = LocalDate.of(2026, 1, 1), until = LocalDate.of(2026, 12, 31),
            rosterStart = LocalDate.of(2026, 9, 28), pattern = RosterPattern.EIGHT_SIX,
            isCustomRoster = false, isShutdownRoster = false, segments = emptyList(),
            dayStart = LocalTime.of(7, 0), nightStart = LocalTime.of(19, 0),
            hoursPerShift = 12.0, defaultShiftType = PayShiftType.DAY, projectRepeatingRoster = true
        )
        val profile = PayProfile(basis = AdvancedPayBasis.ANNUAL_SALARY, baseRate = 120000.0,
            rateRules = listOf(RateRule("holiday", category = DayCategory.PUBLIC_HOLIDAY, value = 100.0)))
        val holidays = setOf(LocalDate.of(2026, 12, 25), LocalDate.of(2026, 12, 26))
        for (rosterBased in listOf(false, true)) {
            val allocations = PayCalculationEngine.allocateSalaryBase(120000.0, annualShifts, 2026, rosterBased)
            assertEquals(120000.0, allocations.values.sum(), 0.001)
            val annual = PayCalculationEngine.calculate(profile, annualShifts, holidays,
                salaryBaseByShift = allocations)
            val monthly = (1..12).map { month ->
                val shifts = annualShifts.filter { it.start.monthValue == month }
                val fraction = if (rosterBased) shifts.size.toDouble() / annualShifts.size else
                    LocalDate.of(2026, month, 1).lengthOfMonth().toDouble() / 365.0
                PayCalculationEngine.calculate(profile, shifts, holidays, fraction, allocations)
            }
            assertEquals(annual.totalGross, monthly.sumOf { it.totalGross }, 0.001)
            assertEquals(annual.rateAdjustments, monthly.sumOf { it.rateAdjustments }, 0.001)
            assertEquals(if (rosterBased) 121246.15384615385 else 121126.02739726027,
                annual.totalGross, 0.001)
            assertEquals(if (rosterBased) 10476.92307692308 else 11317.80821917808,
                monthly.last().totalGross, 0.001)
        }
    }
}
