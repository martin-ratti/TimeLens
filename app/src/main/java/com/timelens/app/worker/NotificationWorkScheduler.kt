package com.timelens.app.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

object NotificationWorkScheduler {

    private const val UNIQUE_WORK_SUMMARY = "DailySummaryWorker"
    private const val UNIQUE_WORK_ALERTS = "UsageAlertWorker"

    fun calculateNextSummaryDelayMillis(
        hour: Int = 22,
        minute: Int = 0,
        now: LocalDateTime = LocalDateTime.now(),
        forceNextDay: Boolean = false
    ): Long {
        val safeHour = hour.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)
        var targetTime = now.withHour(safeHour).withMinute(safeMinute).withSecond(0).withNano(0)
        if (forceNextDay || !now.isBefore(targetTime)) {
            targetTime = targetTime.plusDays(1)
        }
        return Duration.between(now, targetTime).toMillis().coerceAtLeast(60_000L)
    }

    fun calculateNext2200DelayMillis(
        now: LocalDateTime = LocalDateTime.now(),
        forceNextDay: Boolean = false
    ): Long = calculateNextSummaryDelayMillis(hour = 22, minute = 0, now = now, forceNextDay = forceNextDay)

    fun scheduleDailySummary(
        context: Context,
        hour: Int = 22,
        minute: Int = 0,
        forceNextDay: Boolean = false,
        policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP
    ) {
        val initialDelay = calculateNextSummaryDelayMillis(
            hour = hour,
            minute = minute,
            forceNextDay = forceNextDay
        )
        val summaryRequest = OneTimeWorkRequestBuilder<DailySummaryWorker>()
            .setInitialDelay(initialDelay, TimeUnit.MILLISECONDS)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            UNIQUE_WORK_SUMMARY,
            policy,
            summaryRequest
        )
    }

    fun scheduleNextDaySummaryFromWorker(
        context: Context,
        hour: Int,
        minute: Int
    ) {
        // APPEND_OR_REPLACE encadena el trabajo del día siguiente sin cancelar el worker en ejecución.
        scheduleDailySummary(
            context = context,
            hour = hour,
            minute = minute,
            forceNextDay = true,
            policy = ExistingWorkPolicy.APPEND_OR_REPLACE
        )
    }

    fun scheduleAll(
        context: Context,
        summaryHour: Int = 22,
        summaryMinute: Int = 0,
        summaryPolicy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP
    ) {
        val workManager = WorkManager.getInstance(context)

        // 1. Programar Resumen Diario dinámico con la hora elegida
        scheduleDailySummary(
            context = context,
            hour = summaryHour,
            minute = summaryMinute,
            forceNextDay = false,
            policy = summaryPolicy
        )

        // 2. Programar Alertas Periódicas (cada 15 min) respetando batería no baja
        val constraints = Constraints.Builder()
            .setRequiresBatteryNotLow(true)
            .build()

        val alertsRequest = PeriodicWorkRequestBuilder<UsageAlertWorker>(
            15, TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .build()

        workManager.enqueueUniquePeriodicWork(
            UNIQUE_WORK_ALERTS,
            ExistingPeriodicWorkPolicy.KEEP,
            alertsRequest
        )
    }

    fun cancelAll(context: Context) {
        val workManager = WorkManager.getInstance(context)
        workManager.cancelUniqueWork(UNIQUE_WORK_SUMMARY)
        workManager.cancelUniqueWork(UNIQUE_WORK_ALERTS)
    }

    fun triggerImmediateAlertCheck(context: Context) {
        val request = OneTimeWorkRequestBuilder<UsageAlertWorker>()
            .setInputData(workDataOf("IS_MANUAL_TEST" to true))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "UsageAlertWorker_Immediate",
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun triggerImmediateDailySummary(context: Context) {
        val request = OneTimeWorkRequestBuilder<DailySummaryWorker>()
            .setInputData(workDataOf("IS_MANUAL_TEST" to true))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "DailySummaryWorker_Immediate",
            ExistingWorkPolicy.REPLACE,
            request
        )
    }
}
