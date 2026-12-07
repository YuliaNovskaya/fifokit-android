package com.fifokit.shared.finance

import kotlinx.datetime.*
import kotlin.test.Test
import kotlin.test.assertEquals

class WorkingWeekGoalTest {
    @Test fun skipsWeeksWithoutWork() {
        val first = LocalDate(2026, 10, 12) // Monday
        val goal = FinancialGoal(
            targetAmount = 200.0,
            currentAmount = 0.0,
            contributionPerPay = 100.0,
            contributionTiming = GoalContributionTiming.WORKING_WEEK
        )
        val result = FinancialGoalCalculator.calculate(goal, first) { date ->
            // Only the first and third weeks have work.
            val elapsed = first.daysUntil(date)
            elapsed in 0..4 || elapsed in 14..18
        }
        assertEquals(2, result?.contributionsRequired)
        assertEquals(18, result?.daysRequired)
    }
}
