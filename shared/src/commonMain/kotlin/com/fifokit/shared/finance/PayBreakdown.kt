package com.fifokit.shared.finance

import kotlinx.datetime.LocalDateTime

internal data class PayLine(
    val start: LocalDateTime,
    val end: LocalDateTime,
    val hours: Double,
    val hourlyRate: Double,
    val gross: Double,
    val appliedRuleIds: List<String>
)

internal data class ShiftPayBreakdown(
    val shift: PaidShift,
    val lines: List<PayLine>,
    val baseGross: Double,
    val allowances: Double,
    val totalGross: Double,
    val rateAdjustment: Double = 0.0,
    val allocatedBaseSalary: Double = 0.0
)

internal data class PayBreakdown(
    val shifts: List<ShiftPayBreakdown>,
    val fixedAllowances: Double,
    val totalHours: Double,
    val totalGross: Double,
    val effectiveHourlyRate: Double
) {
    val rateAdjustments: Double get() = shifts.sumOf { it.rateAdjustment }
}
