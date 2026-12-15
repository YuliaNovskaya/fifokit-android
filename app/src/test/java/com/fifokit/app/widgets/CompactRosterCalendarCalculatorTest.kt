package com.fifokit.app.widgets

import com.fifokit.app.domain.roster.AustralianState
import com.fifokit.app.domain.roster.RosterScheduleSegment
import com.fifokit.app.domain.roster.RosterSegmentType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class CompactRosterCalendarCalculatorTest {

    private val roster =
        WidgetRoster(
            id = 1L,
            name = "Site Roster",
            startDate = LocalDate.of(2026, 9, 1),
            workDays = 14,
            offDays = 7,
            selectedStates =
                setOf(AustralianState.WA)
        )

    @Test
    fun `month cells align to Monday-first grid`() {
        val cells =
            CompactRosterCalendarCalculator
                .monthCells(
                    month = YearMonth.of(2026, 9),
                    roster = roster,
                    today = LocalDate.of(2026, 9, 30)
                )

        assertEquals(35, cells.size)
        assertEquals(null, cells.first())
        assertEquals(
            LocalDate.of(2026, 9, 1),
            cells[1]?.date
        )
    }

    @Test
    fun `month cells mark roster today and holiday`() {
        val cells =
            CompactRosterCalendarCalculator
                .monthCells(
                    month = YearMonth.of(2026, 9),
                    roster = roster,
                    today = LocalDate.of(2026, 9, 30)
                )
                .filterNotNull()

        val restDay =
            cells.first {
                it.date == LocalDate.of(2026, 9, 15)
            }

        val workDay =
            cells.first {
                it.date == LocalDate.of(2026, 9, 22)
            }

        val holiday =
            cells.first {
                it.date == LocalDate.of(2026, 9, 28)
            }

        val today =
            cells.first {
                it.date == LocalDate.of(2026, 9, 30)
            }

        assertFalse(restDay.isWorkDay)
        assertTrue(workDay.isWorkDay)
        assertTrue(holiday.isPublicHoliday)
        assertTrue(today.isToday)
    }

    @Test
    fun `six week month distinguishes inactive days and holidays`() {
        val start = LocalDate.of(2026, 3, 3)
        val cells = CompactRosterCalendarCalculator.monthCells(
            month = YearMonth.of(2026, 3),
            roster = roster.copy(startDate = start),
            today = start
        )
        assertEquals(42, cells.size)
        val days = cells.filterNotNull().associateBy { it.date.dayOfMonth }
        val labourDay = days.getValue(2)
        assertTrue(labourDay.isPublicHoliday)
        assertFalse(labourDay.isRosterActive)
        assertEquals(null, labourDay.displayShift)
        assertEquals(RosterSegmentType.WORK, days.getValue(3).displayShift)
        assertEquals(RosterSegmentType.OFF, days.getValue(17).displayShift)
    }

    @Test
    fun `shutdown holiday retains its shift and after shutdown days are inactive`() {
        val shutdown = roster.copy(
            startDate = LocalDate.of(2026, 3, 1),
            isCustomRoster = true,
            isShutdownRoster = true,
            endDate = LocalDate.of(2026, 3, 3),
            scheduleSegments = listOf(
                RosterScheduleSegment(type = RosterSegmentType.DAY, days = 1),
                RosterScheduleSegment(type = RosterSegmentType.NIGHT, days = 1),
                RosterScheduleSegment(type = RosterSegmentType.OFF, days = 1)
            )
        )
        val days = CompactRosterCalendarCalculator.monthCells(
            month = YearMonth.of(2026, 3),
            roster = shutdown,
            today = LocalDate.of(2026, 3, 2)
        ).filterNotNull().associateBy { it.date.dayOfMonth }

        assertTrue(days.getValue(2).isPublicHoliday)
        assertTrue(days.getValue(2).isToday)
        assertEquals(RosterSegmentType.NIGHT, days.getValue(2).displayShift)
        assertEquals(RosterSegmentType.OFF, days.getValue(3).displayShift)
        assertFalse(days.getValue(4).isRosterActive)
        assertEquals(null, days.getValue(4).displayShift)
    }
}
