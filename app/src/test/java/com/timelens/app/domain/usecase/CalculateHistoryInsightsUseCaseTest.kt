package com.timelens.app.domain.usecase

import com.timelens.app.domain.model.DaySummary
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class CalculateHistoryInsightsUseCaseTest {

    private val useCase = CalculateHistoryInsightsUseCase()

    private fun day(date: LocalDate, hours: Double) = DaySummary(
        date = date,
        totalScreenTimeMs = (hours * 3_600_000L).toLong(),
        totalUnlocks = 10,
        topApps = emptyList(),
        longestSession = null,
        peakHour = 15,
        productiveHour = 10,
        totalSessions = 4
    )

    @Test
    fun `calculates current streak, best streak and week-over-week comparison accurately`() {
        val today = LocalDate.of(2026, 11, 28)
        val days = listOf(
            // Previous week (13..7 days ago): avg 6h (all > 4h goal -> streak 0)
            day(today.minusDays(13), 6.0),
            day(today.minusDays(12), 6.0),
            day(today.minusDays(11), 6.0),
            day(today.minusDays(10), 6.0),
            day(today.minusDays(8), 6.0),
            // Current week (last 7 days): avg 3h (all <= 4h goal -> 4-day streak at the end)
            day(today.minusDays(3), 3.0),
            day(today.minusDays(2), 3.0),
            day(today.minusDays(1), 3.0),
            day(today, 3.0)
        )

        val insights = useCase(days = days, goalHours = 4, today = today)

        assertEquals(4, insights.currentStreakDays)
        assertEquals(4, insights.bestStreakDays)
        assertNotNull(insights.weekComparison)
        assertEquals(-50, insights.weekComparison?.deltaPercent)
    }

    @Test
    fun `returns null weekComparison when previous week has no data`() {
        val today = LocalDate.of(2026, 11, 28)
        val days = listOf(
            day(today.minusDays(1), 2.0),
            day(today, 2.5)
        )

        val insights = useCase(days = days, goalHours = 5, today = today)

        assertEquals(2, insights.currentStreakDays)
        assertEquals(2, insights.bestStreakDays)
        assertNull(insights.weekComparison)
    }
}
