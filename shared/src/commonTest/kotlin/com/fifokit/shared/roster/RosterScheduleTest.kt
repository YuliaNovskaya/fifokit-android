package com.fifokit.shared.roster

import com.fifokit.shared.finance.FinanceCalculator
import com.fifokit.shared.finance.PayInput
import com.fifokit.shared.finance.PayRateType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RosterScheduleTest {
    private val periods = listOf(RosterPeriod(PeriodType.DAY, 2), RosterPeriod(PeriodType.NIGHT, 1),
        RosterPeriod(PeriodType.OFF, 2))
    private val start = RosterStartDate(2026, 12, 29)

    @Test
    fun repeatedAndFiniteSchedulesHaveDifferentBoundaries() {
        val cycle = RosterSchedule(periods = periods)
        val shutdown = cycle.copy(shutdown = true)
        assertNull(cycle.status(-1))
        assertEquals(PeriodStatus(periods[0], 2), cycle.status(1))
        assertEquals(PeriodStatus(periods[1], 1), shutdown.status(2))
        assertEquals(PeriodStatus(periods[2], 2), shutdown.status(4))
        assertEquals(PeriodStatus(periods[0], 1), cycle.status(5))
        assertNull(shutdown.status(5))
        assertNull(shutdown.workOn(RosterStartDate(2027, 1, 3), start))
    }

    @Test
    fun presetSharingAndStoredCustomSequencesRoundTrip() {
        val preset = RosterShareData("Site", start, RosterPattern.TWO_ONE, HolidayRegion.WA)
        val legacy = "FIFOKIT1:4:Site|2026-12-29|TWO_ONE|WA"
        assertEquals(legacy, RosterShareCode.encode(preset))
        assertEquals(preset, RosterShareCode.decode(legacy))
        val shutdown = RosterSchedule(periods = periods, shutdown = true)
        val custom = preset.copy(schedule = shutdown)
        assertEquals(custom, RosterShareCode.decode(RosterShareCode.encode(custom)))
        assertEquals(shutdown, RosterSchedule.decode(shutdown.pattern, shutdown.encodePeriods()))
        assertNull(RosterSchedule.decode(shutdown.pattern, "S:NIGHT:0"))
        assertNull(RosterSchedule.decode(shutdown.pattern, "S:WORK:100"))
    }

    @Test
    fun earningsAndOverlapRespectShutdownEnd() {
        val schedule = RosterSchedule(periods = periods, shutdown = true)
        val input = PayInput(rateType = PayRateType.DAILY, rate = 100.0)
        assertEquals(3, FinanceCalculator.calculateAnnualEarnings(input, schedule, start, 2026).workDaysPerYear)
        assertEquals(0, FinanceCalculator.calculateAnnualEarnings(input, schedule, start, 2027).workDaysPerYear)
        val summary = RosterOverlapCalculator.calculate(start, start, schedule.pattern,
            start, schedule.pattern, 30, schedule, schedule)
        assertEquals(2, summary.sharedOffDays)
        assertEquals(RosterStartDate(2027, 1, 2), summary.nextSharedOffPeriod?.endDate)
    }
}
