package com.fifokit.shared.roster

enum class PeriodType(val label: String) {
    WORK("Work"), DAY("Day"), NIGHT("Night"), OFF("Off")
}

data class RosterPeriod(val type: PeriodType, val days: Int) {
    init { require(days in 1..99) }
}

data class PeriodStatus(val period: RosterPeriod, val dayInPeriod: Int)

data class RosterSchedule(
    val pattern: RosterPattern = RosterPattern.TWO_ONE,
    val periods: List<RosterPeriod> = emptyList(),
    val shutdown: Boolean = false
) {
    init { require(!shutdown || periods.isNotEmpty()) }

    val custom: Boolean get() = periods.isNotEmpty()
    val label: String get() = when {
        shutdown -> "Shutdown"
        custom -> "Custom"
        else -> pattern.label
    }
    val duration: Long = periods.sumOf { it.days.toLong() }

    fun status(offset: Long): PeriodStatus? {
        if (offset < 0) return null
        if (!custom) {
            val swing = rosterSwingStatus(offset, pattern)
            val type = if (swing.isWorking) PeriodType.WORK else PeriodType.OFF
            return PeriodStatus(RosterPeriod(type, swing.swingLength), swing.dayInSwing)
        }
        if (shutdown && offset >= duration) return null
        var position = offset % duration
        for (period in periods) {
            if (position < period.days) return PeriodStatus(period, position.toInt() + 1)
            position -= period.days
        }
        return null
    }

    fun workOn(date: RosterStartDate, start: RosterStartDate): Boolean? {
        val offset = (date.toEpochMillis() - start.toEpochMillis()) / 86_400_000L
        return status(offset)?.let { it.period.type != PeriodType.OFF }
    }

    fun encodePeriods(): String {
        if (!custom) return ""
        val mode = if (shutdown) "S" else "C"
        return mode + ":" + periods.joinToString(",") { it.type.name + ":" + it.days }
    }

    companion object {
        fun decode(pattern: RosterPattern, encoded: String): RosterSchedule? {
            if (encoded.isEmpty()) return RosterSchedule(pattern)
            val mode = encoded.substringBefore(':')
            if (mode != "C" && mode != "S") return null
            val periods = encoded.substringAfter(':', "").split(',').map { field ->
                val type = PeriodType.entries.find { it.name == field.substringBefore(':') } ?: return null
                val days = field.substringAfter(':', "").toIntOrNull()?.takeIf { it in 1..99 } ?: return null
                RosterPeriod(type, days)
            }
            return RosterSchedule(pattern, periods, shutdown = mode == "S")
        }
    }
}
