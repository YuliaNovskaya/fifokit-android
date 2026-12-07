package com.fifokit.shared.finance

import kotlin.math.ceil
import kotlinx.datetime.*

/** Mirrors Android's financial-goal contribution calculation. */
object FinancialGoalCalculator {
    fun calculate(goal: FinancialGoal): FinancialGoalResult {
        require(goal.targetAmount.isFinite() && goal.targetAmount > 0)
        require(goal.currentAmount.isFinite() && goal.currentAmount >= 0)
        require(goal.contributionPerPay.isFinite() && goal.contributionPerPay >= 0)
        require(goal.payFrequencyDays > 0)

        val remaining = (goal.targetAmount - goal.currentAmount).coerceAtLeast(0.0)
        if (remaining == 0.0 || goal.contributionPerPay == 0.0) {
            return FinancialGoalResult(remaining, 0, 0)
        }
        val count = ceil(remaining / goal.contributionPerPay)
        require(count <= Int.MAX_VALUE.toDouble() / goal.payFrequencyDays) {
            "Goal projection exceeds the supported range"
        }
        val required = count.toInt()
        return FinancialGoalResult(
            amountRemaining = remaining,
            contributionsRequired = required,
            daysRequired = required * goal.payFrequencyDays
        )
    }

    internal fun calculate(
        goal: FinancialGoal,
        fromDate: LocalDate,
        isWorkDay: (LocalDate) -> Boolean
    ): FinancialGoalResult? {

        if (goal.contributionTiming == GoalContributionTiming.FIXED_DAYS) {
            return calculate(goal)
        }

        if (goal.contributionTiming == GoalContributionTiming.WORKING_WEEK) {
            val remainingAmount = (goal.targetAmount - goal.currentAmount).coerceAtLeast(0.0)
            if (remainingAmount == 0.0 || goal.contributionPerPay <= 0.0)
                return FinancialGoalResult(remainingAmount, 0, 0)
            val count = ceil(remainingAmount / goal.contributionPerPay).toInt()
            var checked = 0
            var contributions = 0
            var date = fromDate
            while (checked < 36500 && contributions < count) {
                // Contribute on the last working day of each ISO week.
                val endOfWeek = date.plusDays((7 - date.dayOfWeek.isoDayNumber).toLong())
                var cursor = date
                var lastWorkDay: LocalDate? = null
                while (cursor <= endOfWeek) {
                    if (isWorkDay(cursor)) lastWorkDay = cursor
                    cursor = cursor.plusDays(1)
                }
                if (lastWorkDay != null) {
                    date = lastWorkDay
                    contributions++
                    if (contributions == count) break
                }
                date = endOfWeek.plusDays(1)
                checked += 7
            }
            if (contributions < count) return null
            return FinancialGoalResult(remainingAmount, count,
                fromDate.daysUntil(date).coerceAtLeast(0))
        }

        val remaining =
            (
                goal.targetAmount -
                        goal.currentAmount
            ).coerceAtLeast(0.0)

        if (remaining == 0.0) {
            return FinancialGoalResult(
                amountRemaining = 0.0,
                contributionsRequired = 0,
                daysRequired = 0
            )
        }

        if (goal.contributionPerPay <= 0.0) {
            return FinancialGoalResult(
                amountRemaining = remaining,
                contributionsRequired = 0,
                daysRequired = 0
            )
        }

        val contributionsRequired =
            ceil(
                remaining /
                        goal.contributionPerPay
            ).toInt()

        var completedSwings = 0
        var date = fromDate
        var daysChecked = 0
        val maxDaysToCheck = 36500

        while (
            completedSwings <
            contributionsRequired &&
            daysChecked <
            maxDaysToCheck
        ) {
            if (
                isWorkDay(date) &&
                !isWorkDay(
                    date.plusDays(1)
                )
            ) {
                completedSwings++
            }

            if (
                completedSwings <
                contributionsRequired
            ) {
                date = date.plusDays(1)
                daysChecked++
            }
        }

        if (
            completedSwings <
            contributionsRequired
        ) {
            return null
        }

        return FinancialGoalResult(
            amountRemaining = remaining,
            contributionsRequired =
                contributionsRequired,
            daysRequired =
                fromDate.daysUntil(date)
                    .coerceAtLeast(0)
        )
    }
}
