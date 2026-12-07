package com.fifokit.shared.finance

import com.fifokit.shared.roster.HolidayRegion
import com.fifokit.shared.roster.RosterStartDate
import kotlinx.datetime.*

internal fun LocalDate.plusDays(days: Long): LocalDate = plus(days, DateTimeUnit.DAY)
internal fun LocalDate.mondayOfWeek(): LocalDate = plusDays(1L - dayOfWeek.isoDayNumber)
internal fun LocalDate.toRosterDate() = RosterStartDate(year, monthNumber, dayOfMonth)
internal fun LocalDate.isHoliday(regions: Set<HolidayRegion>) =
    regions.any { it.holidayOn(year, monthNumber, dayOfMonth) != null }

// Contract shift times use local wall-clock arithmetic, including across midnight.
internal fun LocalDateTime.plusSeconds(seconds: Long): LocalDateTime =
    Instant.fromEpochSeconds(toInstant(TimeZone.UTC).epochSeconds + seconds).toLocalDateTime(TimeZone.UTC)

internal fun minutesBetween(start: LocalDateTime, end: LocalDateTime): Long =
    (end.toInstant(TimeZone.UTC).epochSeconds - start.toInstant(TimeZone.UTC).epochSeconds) / 60
