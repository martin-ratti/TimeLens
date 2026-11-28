package com.timelens.app.presentation.screens.settings

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingWorkPolicy
import com.timelens.app.data.backup.BackupPreferences
import com.timelens.app.data.backup.BackupRestoreSummary
import com.timelens.app.data.backup.LocalBackupSerializer
import com.timelens.app.data.backup.TimeLensBackupPayload
import com.timelens.app.data.local.db.entity.DailyUsageEntity
import com.timelens.app.data.local.prefs.UserPreferencesManager
import com.timelens.app.domain.model.AppUsageInfo
import com.timelens.app.domain.model.DaySummary
import com.timelens.app.domain.model.ThemeMode
import com.timelens.app.domain.repository.UsageRepository
import com.timelens.app.notification.TimeLensNotificationManager
import com.timelens.app.util.TimeFormatter
import com.timelens.app.worker.NotificationWorkScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val prefsManager: UserPreferencesManager,
    private val repository: UsageRepository,
    private val notificationManager: TimeLensNotificationManager,
    @ApplicationContext private val context: Context
) : ViewModel() {

    val dailyGoalHours: StateFlow<Int> = prefsManager.dailyGoalHours
    val notificationsEnabled: StateFlow<Boolean> = prefsManager.notificationsEnabled
    val themeMode: StateFlow<ThemeMode> = prefsManager.themeMode
    val summaryHour: StateFlow<Int> = prefsManager.summaryHour
    val summaryMinute: StateFlow<Int> = prefsManager.summaryMinute
    val quietHoursEnabled: StateFlow<Boolean> = prefsManager.quietHoursEnabled
    val quietStartHour: StateFlow<Int> = prefsManager.quietStartHour
    val quietEndHour: StateFlow<Int> = prefsManager.quietEndHour
    val appLimits: StateFlow<Map<String, Int>> = prefsManager.appLimits
    val ignoredPackages: StateFlow<Set<String>> = prefsManager.ignoredPackages

    private val _todayApps = MutableStateFlow<List<AppUsageInfo>>(emptyList())
    val todayApps: StateFlow<List<AppUsageInfo>> = _todayApps.asStateFlow()

    fun setDailyGoal(hours: Int) {
        prefsManager.setDailyGoalHours(hours)
    }

    fun setThemeMode(mode: ThemeMode) {
        prefsManager.setThemeMode(mode)
    }

    fun toggleNotifications(enabled: Boolean) {
        prefsManager.setNotificationsEnabled(enabled)
        if (enabled) {
            notificationManager.createNotificationChannels()
            NotificationWorkScheduler.scheduleAll(
                context = context,
                summaryHour = prefsManager.summaryHour.value,
                summaryMinute = prefsManager.summaryMinute.value,
                summaryPolicy = ExistingWorkPolicy.REPLACE
            )
        } else {
            NotificationWorkScheduler.cancelAll(context)
            notificationManager.cancelAll()
        }
    }

    fun setDailySummaryTime(hour: Int, minute: Int) {
        prefsManager.setDailySummaryTime(hour, minute)
        if (prefsManager.notificationsEnabled.value) {
            NotificationWorkScheduler.scheduleDailySummary(
                context = context,
                hour = prefsManager.summaryHour.value,
                minute = prefsManager.summaryMinute.value,
                forceNextDay = false,
                policy = ExistingWorkPolicy.REPLACE
            )
        }
    }

    fun setQuietHoursEnabled(enabled: Boolean) {
        prefsManager.setQuietHoursEnabled(enabled)
    }

    fun setQuietHours(startHour: Int, endHour: Int) {
        prefsManager.setQuietHours(startHour, endHour)
    }

    fun refreshTodayApps() {
        viewModelScope.launch {
            try {
                if (repository.hasUsagePermission()) {
                    _todayApps.value = repository.getAppUsageToday(includeIcons = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Ignorar error puntual al listar apps
            }
        }
    }

    fun setAppLimit(packageName: String, minutes: Int) {
        prefsManager.setAppLimit(packageName, minutes)
    }

    fun removeAppLimit(packageName: String) {
        prefsManager.removeAppLimit(packageName)
    }

    fun addIgnoredPackage(packageName: String) {
        prefsManager.addIgnoredPackage(packageName)
        repository.invalidateCache()
        refreshTodayApps()
    }

    fun removeIgnoredPackage(packageName: String) {
        prefsManager.removeIgnoredPackage(packageName)
        repository.invalidateCache()
        refreshTodayApps()
    }

    fun resolveAppName(packageName: String): String {
        return repository.resolveAppName(packageName)
    }

    fun sendTestNotification(): Boolean {
        return notificationManager.showTestNotification()
    }

    fun triggerDailySummaryTest() {
        NotificationWorkScheduler.triggerImmediateDailySummary(context)
    }

    fun shareApp(onSuccess: (Intent) -> Unit) {
        val shareMessage = """
            ⏱️ ¡Te recomiendo TimeLens!
            
            Una app para tomar el control de tu tiempo de pantalla, descubrir tus horarios pico y crear hábitos digitales más saludables.
            
            🛡️ 100% privada, funciona offline y sin rastreadores.
            Conoce más en: https://github.com/martin-ratti/TimeLens
        """.trimIndent()

        val sendIntent = Intent().apply {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_TEXT, shareMessage)
            type = "text/plain"
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }

        val chooser = Intent.createChooser(sendIntent, "Compartir TimeLens").apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }

        onSuccess(chooser)
    }

    fun exportDataCsv(onSuccess: (Intent) -> Unit, onEmpty: () -> Unit = {}) {
        viewModelScope.launch {
            val days = repository.getExportableDays(30).sortedBy { it.date }
            if (days.isEmpty()) {
                onEmpty()
                return@launch
            }
            val csvContent = buildCsvContentFromSummaries(days)

            val sendIntent = Intent().apply {
                action = Intent.ACTION_SEND
                putExtra(Intent.EXTRA_SUBJECT, "TimeLens - Historial de Uso (CSV)")
                type = "text/csv"
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
            }

            try {
                val baseDir = context.cacheDir ?: File(System.getProperty("java.io.tmpdir") ?: ".")
                val exportDir = File(baseDir, "exports").apply { mkdirs() }
                val csvFile = File(exportDir, "timelens_uso_${LocalDate.now()}.csv")
                csvFile.writeText(csvContent, Charsets.UTF_8)
                val pkgName = context.packageName?.takeIf { it.isNotBlank() } ?: "com.timelens.app"
                val authority = "$pkgName.fileprovider"
                val uri = FileProvider.getUriForFile(context, authority, csvFile)
                sendIntent.putExtra(Intent.EXTRA_STREAM, uri)
            } catch (e: Exception) {
                sendIntent.putExtra(Intent.EXTRA_TEXT, csvContent)
            }

            val chooser = Intent.createChooser(sendIntent, "Exportar datos CSV").apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
            }
            onSuccess(chooser)
        }
    }

    suspend fun createBackupJson(): String {
        val days = repository.getExportableDays(30)
        val payload = TimeLensBackupPayload(
            exportedAtIso = Instant.now().toString(),
            preferences = BackupPreferences(
                dailyGoalHours = prefsManager.dailyGoalHours.value,
                notificationsEnabled = prefsManager.notificationsEnabled.value,
                themeMode = prefsManager.themeMode.value,
                summaryHour = prefsManager.summaryHour.value,
                summaryMinute = prefsManager.summaryMinute.value,
                quietHoursEnabled = prefsManager.quietHoursEnabled.value,
                quietStartHour = prefsManager.quietStartHour.value,
                quietEndHour = prefsManager.quietEndHour.value,
                appLimits = prefsManager.appLimits.value,
                customCategories = prefsManager.customCategories.value,
                ignoredPackages = prefsManager.ignoredPackages.value
            ),
            days = days
        )
        return LocalBackupSerializer.encode(payload)
    }

    suspend fun restoreBackupJson(rawJson: String): Result<BackupRestoreSummary> {
        val decoded = LocalBackupSerializer.decode(rawJson)
        if (decoded.isFailure) {
            return Result.failure(decoded.exceptionOrNull() ?: IllegalArgumentException("JSON inválido"))
        }
        val payload = decoded.getOrThrow()
        val p = payload.preferences
        prefsManager.restoreAllPreferences(
            dailyGoalHours = p.dailyGoalHours,
            notificationsEnabled = p.notificationsEnabled,
            themeMode = p.themeMode,
            summaryHour = p.summaryHour,
            summaryMinute = p.summaryMinute,
            quietHoursEnabled = p.quietHoursEnabled,
            quietStartHour = p.quietStartHour,
            quietEndHour = p.quietEndHour,
            appLimits = p.appLimits,
            customCategories = p.customCategories,
            ignoredPackages = p.ignoredPackages
        )
        repository.restoreDaySummaries(payload.days)
        if (p.notificationsEnabled) {
            NotificationWorkScheduler.scheduleAll(
                context = context,
                summaryHour = p.summaryHour,
                summaryMinute = p.summaryMinute,
                summaryPolicy = ExistingWorkPolicy.REPLACE
            )
        } else {
            NotificationWorkScheduler.cancelAll(context)
        }
        return Result.success(
            BackupRestoreSummary(
                restoredDays = payload.days.size,
                restoredLimits = p.appLimits.size,
                restoredCategories = p.customCategories.size,
                restoredIgnored = p.ignoredPackages.size
            )
        )
    }

    companion object {
        private val FORMULA_PREFIXES = setOf('=', '+', '-', '@', '\t', '\r')

        fun sanitizeCsvCell(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return ""
            val formulaSafe = if (trimmed.first() in FORMULA_PREFIXES) {
                "'$trimmed"
            } else {
                trimmed
            }
            return if (formulaSafe.contains(',') || formulaSafe.contains('"') || formulaSafe.contains('\n')) {
                "\"${formulaSafe.replace("\"", "\"\"")}\""
            } else {
                formulaSafe
            }
        }

        fun buildCsvContent(days: List<DailyUsageEntity>): String {
            return buildString {
                appendLine("Fecha,TiempoTotalMinutos,TiempoFormateado,Desbloqueos,SesionesTotales,HoraPico,HoraProductiva,AppPrincipal,SesionMasLargaMinutos")
                for (day in days) {
                    val totalMin = day.totalScreenTimeMs / 60000L
                    val formatted = sanitizeCsvCell(TimeFormatter.formatMillisToShort(day.totalScreenTimeMs))
                    val longestMin = day.longestSessionMs / 60000L
                    val dateCell = sanitizeCsvCell(day.date)
                    val topAppCell = sanitizeCsvCell(day.topAppPackage)
                    val peakCell = sanitizeCsvCell("${day.peakHour}:00")
                    val productiveCell = sanitizeCsvCell("${day.productiveHour}:00")
                    appendLine("$dateCell,$totalMin,$formatted,${day.totalUnlocks},${day.totalSessions},$peakCell,$productiveCell,$topAppCell,$longestMin")
                }
            }
        }

        fun buildCsvContentFromSummaries(days: List<DaySummary>): String {
            return buildString {
                appendLine("Fecha,TiempoTotalMinutos,TiempoFormateado,Desbloqueos,SesionesTotales,HoraPico,HoraProductiva,AppPrincipal,SesionMasLargaMinutos")
                for (day in days) {
                    val totalMin = day.totalScreenTimeMs / 60000L
                    val formatted = sanitizeCsvCell(TimeFormatter.formatMillisToShort(day.totalScreenTimeMs))
                    val longestMin = (day.longestSession?.durationMs ?: 0L) / 60000L
                    val dateCell = sanitizeCsvCell(day.date.toString())
                    val topAppCell = sanitizeCsvCell(day.topApps.firstOrNull()?.packageName ?: "")
                    val peakCell = sanitizeCsvCell("${day.peakHour}:00")
                    val productiveCell = sanitizeCsvCell("${day.productiveHour}:00")
                    appendLine("$dateCell,$totalMin,$formatted,${day.totalUnlocks},${day.totalSessions},$peakCell,$productiveCell,$topAppCell,$longestMin")
                }
            }
        }
    }
}
