package com.fifokit.shared.finance

import com.fifokit.shared.roster.PeriodType
import com.fifokit.shared.roster.RosterPattern
import com.fifokit.shared.roster.RosterPeriod
import com.fifokit.shared.roster.RosterSchedule
import com.fifokit.shared.roster.RosterStartDate
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals

class RosterPayShiftGeneratorTest {

    @Test fun salaryProjectionPreservesCycleAndBalancesMonthlyBase() {
        val annualShifts = eightSixShifts(LocalDate(2026, 1, 1), LocalDate(2026, 12, 31), true)
        assertEquals(208, annualShifts.size)
        assertEquals(setOf("WORK"), annualShifts.map { it.rosterStatus }.toSet())
        assertEquals(LocalDate(2026, 1, 5), annualShifts.first().start.date)
        val profile = PayProfile(basis = AdvancedPayBasis.ANNUAL_SALARY, baseRate = 120000.0)
        val annual = PayCalculationEngine.calculate(profile, annualShifts)
        assertEquals(2496.0, annual.totalHours, 0.001)
        assertEquals(120000.0, annual.totalGross, 0.001)

        val monthlyShifts = (1..12).map { month ->
            val from = LocalDate(2026, month, 1)
            val until = (if (month == 12) LocalDate(2027, 1, 1) else LocalDate(2026, month + 1, 1)).plusDays(-1)
            eightSixShifts(from, until, true)
        }
        assertEquals(annualShifts.map { it.start }, monthlyShifts.flatten().map { it.start })
        val monthlyResults = monthlyShifts.map { shifts ->
            PayCalculationEngine.calculate(profile, shifts,
                annualSalaryPeriodFraction = shifts.size.toDouble() / annualShifts.size)
        }
        assertEquals(120000.0, monthlyResults.sumOf { it.totalGross }, 0.001)
        val december = monthlyResults.last()
        assertEquals(16, december.shifts.size)
        assertEquals(192.0, december.totalHours, 0.001)
        assertEquals(9230.76923076923, december.totalGross, 0.001)
        assertEquals(576.923076923077, december.totalGross / december.shifts.size, 0.001)
        val expectedDecemberDates = ((7..14).toList() + (21..28).toList())
            .map { LocalDate(2026, 12, it) }
        assertEquals(expectedDecemberDates, december.shifts.map { it.shift.start.date })
    }

    @Test fun calculationWithoutProjectionStillStartsOnTheRosterDate() {
        val shifts = eightSixShifts(LocalDate(2026, 1, 1), LocalDate(2026, 12, 31))
        assertEquals(56, shifts.size)
        assertEquals(LocalDate(2026, 9, 28), shifts.first().start.date)
    }

    @Test fun customProjectionKeepsDayNightAndOffPositionsBeforeTheAnchor() {
        val shifts = customShifts(LocalDate(2026, 1, 5))
        assertEquals(
            listOf(LocalDate(2026, 1, 2), LocalDate(2026, 1, 3), LocalDate(2026, 1, 5)),
            shifts.map { it.start.date }
        )
        assertEquals(listOf(PayShiftType.DAY, PayShiftType.NIGHT, PayShiftType.DAY),
            shifts.map { it.shiftType })
        assertEquals(listOf("DAY", "NIGHT", "DAY"), shifts.map { it.rosterStatus })
        assertEquals(LocalDate(2026, 1, 4), shifts[1].end.date)
    }

    @Test fun projectionDoesNotRepeatOrBackfillShutdownRosters() {
        val shifts = customShifts(LocalDate(2026, 1, 31), shutdown = true)
        assertEquals(listOf(LocalDate(2026, 1, 5), LocalDate(2026, 1, 6)),
            shifts.map { it.start.date })
    }

    private fun eightSixShifts(
        from: LocalDate, until: LocalDate, projectRepeatingRoster: Boolean = false
    ): List<PaidShift> = RosterPayShiftGenerator.generate(
        from = from, until = until,
        rosterStart = RosterStartDate(2026, 9, 28), schedule = RosterSchedule(RosterPattern.EIGHT_SIX),
        dayStart = LocalTime(7, 0), nightStart = LocalTime(19, 0),
        hoursPerShift = 12.0, defaultShiftType = PayShiftType.DAY,
        projectRepeatingRoster = projectRepeatingRoster
    )

    private fun customShifts(until: LocalDate, shutdown: Boolean = false): List<PaidShift> =
        RosterPayShiftGenerator.generate(
            from = LocalDate(2026, 1, 1), until = until,
            rosterStart = RosterStartDate(2026, 1, 5),
            schedule = RosterSchedule(periods = listOf(
                RosterPeriod(PeriodType.DAY, 1),
                RosterPeriod(PeriodType.NIGHT, 1),
                RosterPeriod(PeriodType.OFF, 1)
            ), shutdown = shutdown),
            dayStart = LocalTime(7, 0), nightStart = LocalTime(19, 0),
            hoursPerShift = 12.0, defaultShiftType = PayShiftType.DAY,
            projectRepeatingRoster = true
        )
}
