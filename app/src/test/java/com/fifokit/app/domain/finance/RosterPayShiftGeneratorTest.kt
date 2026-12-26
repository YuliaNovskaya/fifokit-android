package com.fifokit.app.domain.finance

import com.fifokit.app.domain.model.RosterPattern
import com.fifokit.app.domain.roster.RosterScheduleSegment
import com.fifokit.app.domain.roster.RosterSegmentType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class RosterPayShiftGeneratorTest {
    @Test fun customDayNightOffSequenceCreatesActualDatedShifts() {
        val start = LocalDate.of(2026, 10, 9)
        val shifts = RosterPayShiftGenerator.generate(
            from = start,
            until = start.plusDays(2),
            rosterStart = start,
            pattern = RosterPattern.entries.first(),
            isCustomRoster = true,
            isShutdownRoster = false,
            segments = listOf(
                RosterScheduleSegment(type = RosterSegmentType.DAY, days = 1),
                RosterScheduleSegment(type = RosterSegmentType.NIGHT, days = 1),
                RosterScheduleSegment(type = RosterSegmentType.OFF, days = 1)
            ),
            dayStart = LocalTime.of(7, 0),
            nightStart = LocalTime.of(19, 0),
            hoursPerShift = 12.0,
            defaultShiftType = PayShiftType.DAY
        )
        assertEquals(2, shifts.size)
        assertEquals(PayShiftType.DAY, shifts[0].shiftType)
        assertEquals(PayShiftType.NIGHT, shifts[1].shiftType)
        assertEquals(LocalDate.of(2026, 10, 11), shifts[1].end.toLocalDate())
    }

    @Test fun salaryProjectionPreservesCycleAndBalancesMonthlyBase() {
        val annualShifts = eightSixShifts(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31), true)
        assertEquals(208, annualShifts.size)
        assertEquals(setOf("WORK"), annualShifts.map { it.rosterStatus }.toSet())
        assertEquals(LocalDate.of(2026, 1, 5), annualShifts.first().start.toLocalDate())
        val profile = PayProfile(basis = AdvancedPayBasis.ANNUAL_SALARY, baseRate = 120000.0)
        val annual = PayCalculationEngine.calculate(profile, annualShifts)
        assertEquals(2496.0, annual.totalHours, 0.001)
        assertEquals(120000.0, annual.totalGross, 0.001)

        val monthlyShifts = (1..12).map { month ->
            val from = LocalDate.of(2026, month, 1)
            val until = from.plusMonths(1).minusDays(1)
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
            .map { LocalDate.of(2026, 12, it) }
        assertEquals(expectedDecemberDates, december.shifts.map { it.shift.start.toLocalDate() })
    }

    @Test fun calculationWithoutProjectionStillStartsOnTheRosterDate() {
        val shifts = eightSixShifts(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31))
        assertEquals(56, shifts.size)
        assertEquals(LocalDate.of(2026, 9, 28), shifts.first().start.toLocalDate())
    }

    @Test fun customProjectionKeepsDayNightAndOffPositionsBeforeTheAnchor() {
        val shifts = customShifts(LocalDate.of(2026, 1, 5))
        assertEquals(
            listOf(LocalDate.of(2026, 1, 2), LocalDate.of(2026, 1, 3), LocalDate.of(2026, 1, 5)),
            shifts.map { it.start.toLocalDate() }
        )
        assertEquals(listOf(PayShiftType.DAY, PayShiftType.NIGHT, PayShiftType.DAY),
            shifts.map { it.shiftType })
        assertEquals(listOf("DAY", "NIGHT", "DAY"), shifts.map { it.rosterStatus })
        assertEquals(LocalDate.of(2026, 1, 4), shifts[1].end.toLocalDate())
    }

    @Test fun projectionDoesNotRepeatOrBackfillShutdownRosters() {
        val shifts = customShifts(LocalDate.of(2026, 1, 31), shutdown = true)
        assertEquals(listOf(LocalDate.of(2026, 1, 5), LocalDate.of(2026, 1, 6)),
            shifts.map { it.start.toLocalDate() })
    }

    private fun eightSixShifts(
        from: LocalDate, until: LocalDate, projectRepeatingRoster: Boolean = false
    ): List<PaidShift> = RosterPayShiftGenerator.generate(
        from = from, until = until,
        rosterStart = LocalDate.of(2026, 9, 28), pattern = RosterPattern.EIGHT_SIX,
        isCustomRoster = false, isShutdownRoster = false, segments = emptyList(),
        dayStart = LocalTime.of(7, 0), nightStart = LocalTime.of(19, 0),
        hoursPerShift = 12.0, defaultShiftType = PayShiftType.DAY,
        projectRepeatingRoster = projectRepeatingRoster
    )

    private fun customShifts(until: LocalDate, shutdown: Boolean = false): List<PaidShift> =
        RosterPayShiftGenerator.generate(
            from = LocalDate.of(2026, 1, 1), until = until,
            rosterStart = LocalDate.of(2026, 1, 5), pattern = RosterPattern.EIGHT_SIX,
            isCustomRoster = true, isShutdownRoster = shutdown,
            segments = listOf(
                RosterScheduleSegment(type = RosterSegmentType.DAY, days = 1),
                RosterScheduleSegment(type = RosterSegmentType.NIGHT, days = 1),
                RosterScheduleSegment(type = RosterSegmentType.OFF, days = 1)
            ),
            dayStart = LocalTime.of(7, 0), nightStart = LocalTime.of(19, 0),
            hoursPerShift = 12.0, defaultShiftType = PayShiftType.DAY,
            projectRepeatingRoster = true
        )
}
