package com.timelens.app.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.PowerManager
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/** Refresca los widgets de la pantalla de inicio con los datos más recientes. */
class WidgetUpdateWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val isImmediate = inputData.getBoolean(KEY_IS_IMMEDIATE, false)
            if (!isImmediate) {
                val powerManager = applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                if (powerManager?.isInteractive == false) {
                    return Result.success()
                }
            }

            val glanceManager = GlanceAppWidgetManager(applicationContext)
            val ringIds = glanceManager.getGlanceIds(TimeLensRingWidget::class.java)
            val summaryIds = glanceManager.getGlanceIds(TimeLensSummaryWidget::class.java)

            if (ringIds.isEmpty() && summaryIds.isEmpty()) {
                cancelPeriodic(applicationContext)
                return Result.success()
            }

            // Calculamos y cacheamos el snapshot una sola vez para compartirlo entre ambos widgets
            WidgetDataLoader.load(applicationContext, forceRefresh = true)

            if (ringIds.isNotEmpty()) {
                TimeLensRingWidget().updateAll(applicationContext)
            }
            if (summaryIds.isNotEmpty()) {
                TimeLensSummaryWidget().updateAll(applicationContext)
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val PERIODIC_NAME = "TimeLensWidgetPeriodicUpdate"
        private const val IMMEDIATE_NAME = "TimeLensWidgetImmediateUpdate"
        private const val KEY_IS_IMMEDIATE = "IS_IMMEDIATE"

        fun hasActiveWidgets(context: Context): Boolean {
            return try {
                val appWidgetManager = AppWidgetManager.getInstance(context) ?: return false
                val ringIds = appWidgetManager.getAppWidgetIds(
                    ComponentName(context, TimeLensRingWidgetReceiver::class.java)
                )
                val summaryIds = appWidgetManager.getAppWidgetIds(
                    ComponentName(context, TimeLensSummaryWidgetReceiver::class.java)
                )
                ringIds.isNotEmpty() || summaryIds.isNotEmpty()
            } catch (e: Exception) {
                false
            }
        }

        fun schedulePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiresBatteryNotLow(true)
                .build()
            val request = PeriodicWorkRequestBuilder<WidgetUpdateWorker>(30, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun cancelPeriodic(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_NAME)
        }

        fun refreshNow(context: Context) {
            if (!hasActiveWidgets(context)) return
            val request = OneTimeWorkRequestBuilder<WidgetUpdateWorker>()
                .setInputData(workDataOf(KEY_IS_IMMEDIATE to true))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                IMMEDIATE_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
