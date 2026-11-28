package com.timelens.app.domain.usecase

import androidx.compose.runtime.Immutable
import com.timelens.app.domain.model.DaySummary
import java.time.LocalDate
import javax.inject.Inject
import kotlin.math.roundToInt

@Immutable
data class WeekComparison(
    val currentWeekAvgMs: Long,
    val previousWeekAvgMs: Long,
    val deltaPercent: Int,
    val currentWeekDays: Int,
    val previousWeekDays: Int
)

@Immutable
data class HistoryInsights(
    val currentStreakDays: Int = 0,
    val bestStreakDays: Int = 0,
    val weekComparison: WeekComparison? = null
)

class CalculateHistoryInsightsUseCase @Inject constructor() {

    operator fun invoke(
        days: List<DaySummary>,
        goalHours: Int,
        today: LocalDate = LocalDate.now()
    ): HistoryInsights {
        if (days.isEmpty()) return HistoryInsights()
        val goalMs = goalHours.coerceAtLeast(1) * 3_600_000L
        val sorted = days.distinctBy { it.date }.sortedBy { it.date }

        val (currentStreak, bestStreak) = calculateStreaks(sorted, goalMs, today)
        val comparison = calculateWeekComparison(sorted, today)

        return HistoryInsights(
            currentStreakDays = currentStreak,
            bestStreakDays = bestStreak,
            weekComparison = comparison
        )
    }

    private fun calculateStreaks(
        sortedDays: List<DaySummary>,
        goalMs: Long,
        today: LocalDate
    ): Pair<Int, Int> {
        var best = 0
        var running = 0
        var prevDate: LocalDate? = null

        for (day in sortedDays) {
            val metGoal = day.totalScreenTimeMs in 1L..goalMs
            if (metGoal) {
                val isConsecutive = prevDate == null || prevDate.plusDays(1) == day.date
                running = if (isConsecutive) running + 1 else 1
                if (running > best) best = running
                prevDate = day.date
            } else {
                running = 0
                prevDate = day.date
            }
        }

        val lastDate = sortedDays.last().date
        val current = if (!lastDate.isBefore(today.minusDays(1))) {
            var streak = 0
            var expectedDate: LocalDate? = null
            for (i in sortedDays.indices.reversed()) {
                val day = sortedDays[i]
                if (expectedDate != null && day.date != expectedDate) {
                    break
                }
                if (day.totalScreenTimeMs in 1L..goalMs) {
                    streak++
                    expectedDate = day.date.minusDays(1)
                } else {
                    break
                }
            }
            streak
        } else {
            0
        }

        return current to best
    }

    private fun calculateWeekComparison(
        sortedDays: List<DaySummary>,
        today: LocalDate
    ): WeekComparison? {
        val currentStart = today.minusDays(6)
        val prevStart = today.minusDays(13)
        val prevEnd = today.minusDays(7)

        val currentWeek = sortedDays.filter { !it.date.isBefore(currentStart) && !it.date.isAfter(today) }
        val previousWeek = sortedDays.filter { !it.date.isBefore(prevStart) && !it.date.isAfter(prevEnd) }

        if (currentWeek.isEmpty() || previousWeek.isEmpty()) return null

        val currentAvg = currentWeek.sumOf { it.totalScreenTimeMs } / currentWeek.size
        val previousAvg = previousWeek.sumOf { it.totalScreenTimeMs } / previousWeek.size
        if (previousAvg <= 0L) return null

        val deltaPercent = (((currentAvg - previousAvg).toDouble() / previousAvg.toDouble()) * 100.0).roundToInt()
        return WeekComparison(
            currentWeekAvgMs = currentAvg,
            previousWeekAvgMs = previousAvg,
            deltaPercent = deltaPercent,
            currentWeekDays = currentWeek.size,
            previousWeekDays = previousWeek.size
        )
    }
}
