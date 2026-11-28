package com.timelens.app.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.timelens.app.data.local.prefs.UserPreferencesManager
import com.timelens.app.domain.repository.UsageRepository
import com.timelens.app.domain.usecase.GetWellnessReportUseCase
import com.timelens.app.notification.TimeLensNotificationManager
import com.timelens.app.util.TimeFormatter
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

class DailySummaryWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface DailySummaryEntryPoint {
        fun repository(): UsageRepository
        fun notificationManager(): TimeLensNotificationManager
        fun prefsManager(): UserPreferencesManager
        fun wellnessReportUseCase(): GetWellnessReportUseCase
    }

    override suspend fun doWork(): Result {
        val isManualTest = inputData.getBoolean("IS_MANUAL_TEST", false)
        return try {
            val entryPoint = EntryPointAccessors.fromApplication(
                applicationContext,
                DailySummaryEntryPoint::class.java
            )
            val prefs = entryPoint.prefsManager()
            if (!prefs.notificationsEnabled.value) {
                return Result.success()
            }

            val summaryHour = prefs.summaryHour.value
            val summaryMinute = prefs.summaryMinute.value
            val repository = entryPoint.repository()

            if (!repository.hasUsagePermission()) {
                if (!isManualTest) {
                    NotificationWorkScheduler.scheduleNextDaySummaryFromWorker(
                        context = applicationContext,
                        hour = summaryHour,
                        minute = summaryMinute
                    )
                }
                return Result.success()
            }

            val currentHour = LocalTime.now().hour
            val today = LocalDate.now()
            val alertPrefs = applicationContext.getSharedPreferences("timelens_alerts_state", Context.MODE_PRIVATE)

            if (isManualTest || isWithinNightSummaryWindow(currentHour, summaryHour)) {
                val targetDate = resolveTargetSummaryDate(today, currentHour, summaryHour, isManualTest)
                val targetDateStr = targetDate.toString()

                val alreadySentToday = !isManualTest &&
                    alertPrefs.getString("last_daily_summary_date", null) == targetDateStr

                if (!alreadySentToday) {
                    val notificationManager = entryPoint.notificationManager()
                    val wellnessUseCase = entryPoint.wellnessReportUseCase()

                    val summary = if (targetDate == today) {
                        repository.getTodaySummary(includeIcons = false)
                    } else {
                        repository.getDaySummary(targetDate) ?: repository.getTodaySummary(includeIcons = false)
                    }
                    val previousDay = repository.getDaySummary(targetDate.minusDays(1))
                    val goal = prefs.dailyGoalHours.value

                    val comparisonText = if (previousDay != null && previousDay.totalScreenTimeMs > 0) {
                        TimeFormatter.formatPercentageChange(summary.totalScreenTimeMs, previousDay.totalScreenTimeMs)
                    } else {
                        "Límite: ${goal}h"
                    }

                    val summaryTimeLabel = String.format(Locale.getDefault(), "%02d:%02d", summaryHour, summaryMinute)
                    val report = wellnessUseCase(
                        summary = summary,
                        yesterday = previousDay,
                        goalHours = goal,
                        isNightReview = true,
                        summaryTimeLabel = summaryTimeLabel
                    )

                    val shown = notificationManager.showDailySummaryNotification(
                        summary = summary,
                        comparisonText = comparisonText,
                        insight = report.primaryInsight
                    )
                    if (shown && !isManualTest) {
                        alertPrefs.edit().putString("last_daily_summary_date", targetDateStr).apply()
                    }
                }
            }

            // Reprogramar el siguiente resumen diario AL FINAL usando APPEND_OR_REPLACE para no auto-cancelarse
            if (!isManualTest) {
                NotificationWorkScheduler.scheduleNextDaySummaryFromWorker(
                    context = applicationContext,
                    hour = summaryHour,
                    minute = summaryMinute
                )
            }

            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
            Result.retry()
        }
    }

    companion object {
        fun isWithinNightSummaryWindow(hour: Int, summaryHour: Int = 22): Boolean {
            val normalizedHour = ((hour % 24) + 24) % 24
            val base = ((summaryHour % 24) + 24) % 24
            return (-2..3).any { offset ->
                ((base + offset + 24) % 24) == normalizedHour
            }
        }

        fun resolveTargetSummaryDate(
            today: LocalDate,
            currentHour: Int,
            summaryHour: Int = 22,
            isManualTest: Boolean = false
        ): LocalDate {
            if (isManualTest) return today
            val normalizedHour = ((currentHour % 24) + 24) % 24
            val base = ((summaryHour % 24) + 24) % 24
            // Si la hora programada es nocturna (ej. 21..23) y Doze la demoró a la madrugada (00..03), corresponde al día anterior
            return if (base >= 20 && normalizedHour in 0..3) {
                today.minusDays(1)
            } else {
                today
            }
        }
    }
}
