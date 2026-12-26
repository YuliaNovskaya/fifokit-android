package com.fifokit.shared.finance

import com.fifokit.shared.roster.PeriodType
import com.fifokit.shared.roster.RosterSchedule
import com.fifokit.shared.roster.RosterStartDate
import kotlinx.datetime.*

internal object RosterPayShiftGenerator {
    fun generate(
        from: LocalDate, until: LocalDate, rosterStart: RosterStartDate, schedule: RosterSchedule,
        dayStart: LocalTime, nightStart: LocalTime, hoursPerShift: Double, defaultShiftType: PayShiftType,
        projectRepeatingRoster: Boolean = false
    ): List<PaidShift> {
        require(until >= from && hoursPerShift > 0.0 && hoursPerShift <= 24.0)
        val minutes = (hoursPerShift * 60).toLong()
        require(minutes > 0)
        val firstOffset = from.toEpochDays().toLong() - rosterStart.toEpochMillis() / 86_400_000L
        // Salary projections use the start date to align a repeating cycle.
        val cycleLength = if (schedule.custom) schedule.duration else schedule.pattern.cycleLength.toLong()
        val projectCycle = projectRepeatingRoster && !schedule.shutdown && cycleLength > 0L
        return buildList {
            for (day in 0..from.daysUntil(until)) {
                val offset = firstOffset + day
                val lookupOffset = if (projectCycle) {
                    ((offset % cycleLength) + cycleLength) % cycleLength
                } else offset
                val period = schedule.status(lookupOffset)?.period ?: continue
                if (period.type == PeriodType.OFF) continue
                val shift = when (period.type) {
                    PeriodType.DAY -> PayShiftType.DAY
                    PeriodType.NIGHT -> PayShiftType.NIGHT
                    else -> if (defaultShiftType == PayShiftType.NIGHT) PayShiftType.NIGHT else PayShiftType.DAY
                }
                val start = from.plusDays(day.toLong()).atTime(if (shift == PayShiftType.NIGHT) nightStart else dayStart)
                add(PaidShift(start, start.plusSeconds(minutes * 60), shift, rosterStatus = period.type.name))
            }
        }
    }
}
