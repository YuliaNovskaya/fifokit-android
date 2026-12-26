package com.fifokit.shared.finance

import kotlinx.datetime.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName

enum class WorkArrangement { FIFO, LOCAL }
enum class EmploymentType { FULL_TIME, PART_TIME, CASUAL }
enum class AdvancedPayBasis { HOURLY, DAILY, ANNUAL_SALARY }
enum class PayShiftType { DAY, NIGHT, ROTATING, CUSTOM }

@Serializable
internal data class PayProfile(
    val id: String = "advanced",
    val name: String = "My pay",
    val arrangement: WorkArrangement = WorkArrangement.FIFO,
    @SerialName("employment") val employmentType: EmploymentType = EmploymentType.FULL_TIME,
    val basis: AdvancedPayBasis = AdvancedPayBasis.HOURLY,
    val baseRate: Double = 0.0,
    val shiftType: PayShiftType = PayShiftType.DAY,
    val effectiveFrom: LocalDate? = null,
    val effectiveUntil: LocalDate? = null,
    @SerialName("casualLoading") val casualLoadingPercent: Double = 0.0,
    val pipType: PipType = PipType.NONE,
    val pipValue: Double = 0.0,
    @SerialName("rates") val rateRules: List<RateRule> = emptyList(),
    @SerialName("overtime") val overtimeRules: List<OvertimeRule> = emptyList(),
    val allowances: List<Allowance> = emptyList(),
    val schemaVersion: Int = 1
)

internal data class PaidShift(
    val start: LocalDateTime,
    val end: LocalDateTime,
    val shiftType: PayShiftType = PayShiftType.DAY,
    val swingId: String? = null,
    val rosterStatus: String? = null
) {
    init { require(end > start) { "Shift end must be after start" } }
}
