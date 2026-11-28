package com.timelens.app.data.local.prefs

import android.content.Context
import android.content.SharedPreferences
import com.timelens.app.domain.model.AppCategory
import com.timelens.app.domain.model.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UserPreferencesManager(
    private val prefs: SharedPreferences
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(
        context.getSharedPreferences("timelens_user_prefs", Context.MODE_PRIVATE)
    )

    private val _dailyGoalHours = MutableStateFlow(prefs.getInt(KEY_DAILY_GOAL_HOURS, 6).coerceIn(1, 24))
    val dailyGoalHours: StateFlow<Int> = _dailyGoalHours.asStateFlow()

    private val _notificationsEnabled = MutableStateFlow(prefs.getBoolean(KEY_NOTIFICATIONS_ENABLED, true))
    val notificationsEnabled: StateFlow<Boolean> = _notificationsEnabled.asStateFlow()

    private val savedThemeMode = prefs.getString(KEY_THEME_MODE, null)
        ?: if (prefs.getBoolean(KEY_DARK_THEME_ENABLED, true)) ThemeMode.DARK.name else ThemeMode.LIGHT.name

    private val _themeMode = MutableStateFlow(
        runCatching { ThemeMode.valueOf(savedThemeMode) }
            .getOrDefault(ThemeMode.DARK)
    )
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _darkThemeEnabled = MutableStateFlow(_themeMode.value != ThemeMode.LIGHT)
    val darkThemeEnabled: StateFlow<Boolean> = _darkThemeEnabled.asStateFlow()

    private val _summaryHour = MutableStateFlow(prefs.getInt(KEY_SUMMARY_HOUR, DEFAULT_SUMMARY_HOUR).coerceIn(0, 23))
    val summaryHour: StateFlow<Int> = _summaryHour.asStateFlow()

    private val _summaryMinute = MutableStateFlow(prefs.getInt(KEY_SUMMARY_MINUTE, DEFAULT_SUMMARY_MINUTE).coerceIn(0, 59))
    val summaryMinute: StateFlow<Int> = _summaryMinute.asStateFlow()

    private val _quietHoursEnabled = MutableStateFlow(prefs.getBoolean(KEY_QUIET_HOURS_ENABLED, true))
    val quietHoursEnabled: StateFlow<Boolean> = _quietHoursEnabled.asStateFlow()

    private val _quietStartHour = MutableStateFlow(prefs.getInt(KEY_QUIET_START_HOUR, DEFAULT_QUIET_START_HOUR).coerceIn(0, 23))
    val quietStartHour: StateFlow<Int> = _quietStartHour.asStateFlow()

    private val _quietEndHour = MutableStateFlow(prefs.getInt(KEY_QUIET_END_HOUR, DEFAULT_QUIET_END_HOUR).coerceIn(0, 23))
    val quietEndHour: StateFlow<Int> = _quietEndHour.asStateFlow()

    init {
        if (prefs.contains("dynamic_color_enabled")) {
            prefs.edit().remove("dynamic_color_enabled").apply()
        }
    }

    private fun loadAppLimits(): Map<String, Int> {
        val rawSet = prefs.getStringSet(KEY_APP_LIMITS_SET, emptySet()) ?: emptySet()
        return rawSet.mapNotNull { entry ->
            val colonIndex = entry.lastIndexOf(':')
            if (colonIndex > 0 && colonIndex < entry.length - 1) {
                val pkg = entry.substring(0, colonIndex)
                val mins = entry.substring(colonIndex + 1).toIntOrNull()
                if (mins != null && mins > 0) pkg to mins else null
            } else null
        }.toMap()
    }

    private fun loadCustomCategories(): Map<String, AppCategory> {
        val rawSet = prefs.getStringSet(KEY_CUSTOM_CATEGORIES_SET, emptySet()) ?: emptySet()
        return rawSet.mapNotNull { entry ->
            val colonIndex = entry.lastIndexOf(':')
            if (colonIndex > 0 && colonIndex < entry.length - 1) {
                val pkg = entry.substring(0, colonIndex)
                val catName = entry.substring(colonIndex + 1)
                val category = runCatching { AppCategory.valueOf(catName) }.getOrNull()
                if (category != null) pkg to category else null
            } else null
        }.toMap()
    }

    private fun loadIgnoredPackages(): Set<String> {
        return prefs.getStringSet(KEY_IGNORED_PACKAGES_SET, emptySet())
            ?.filter { it.isNotBlank() }
            ?.toSet()
            ?: emptySet()
    }

    private val _appLimits = MutableStateFlow(loadAppLimits())
    val appLimits: StateFlow<Map<String, Int>> = _appLimits.asStateFlow()

    private val _customCategories = MutableStateFlow(loadCustomCategories())
    val customCategories: StateFlow<Map<String, AppCategory>> = _customCategories.asStateFlow()

    private val _ignoredPackages = MutableStateFlow(loadIgnoredPackages())
    val ignoredPackages: StateFlow<Set<String>> = _ignoredPackages.asStateFlow()

    fun setAppLimit(packageName: String, minutes: Int) {
        if (packageName.isBlank() || minutes <= 0) return
        val updated = _appLimits.value.toMutableMap()
        updated[packageName] = minutes
        val set = HashSet(updated.map { "${it.key}:${it.value}" })
        prefs.edit().putStringSet(KEY_APP_LIMITS_SET, set).apply()
        _appLimits.value = updated
    }

    fun removeAppLimit(packageName: String) {
        val updated = _appLimits.value.toMutableMap()
        updated.remove(packageName)
        val set = HashSet(updated.map { "${it.key}:${it.value}" })
        prefs.edit().putStringSet(KEY_APP_LIMITS_SET, set).apply()
        _appLimits.value = updated
    }

    fun getAppLimit(packageName: String): Int? {
        return _appLimits.value[packageName]
    }

    fun setCustomCategory(packageName: String, category: AppCategory) {
        if (packageName.isBlank()) return
        val updated = _customCategories.value.toMutableMap()
        updated[packageName] = category
        val set = HashSet(updated.map { "${it.key}:${it.value.name}" })
        prefs.edit().putStringSet(KEY_CUSTOM_CATEGORIES_SET, set).apply()
        _customCategories.value = updated
    }

    fun removeCustomCategory(packageName: String) {
        val updated = _customCategories.value.toMutableMap()
        if (updated.remove(packageName) == null) return
        val set = HashSet(updated.map { "${it.key}:${it.value.name}" })
        prefs.edit().putStringSet(KEY_CUSTOM_CATEGORIES_SET, set).apply()
        _customCategories.value = updated
    }

    fun getCustomCategory(packageName: String): AppCategory? {
        return _customCategories.value[packageName]
    }

    fun addIgnoredPackage(packageName: String) {
        val trimmed = packageName.trim()
        if (trimmed.isEmpty()) return
        val updated = _ignoredPackages.value + trimmed
        prefs.edit().putStringSet(KEY_IGNORED_PACKAGES_SET, HashSet(updated)).apply()
        _ignoredPackages.value = updated
    }

    fun removeIgnoredPackage(packageName: String) {
        val updated = _ignoredPackages.value - packageName
        prefs.edit().putStringSet(KEY_IGNORED_PACKAGES_SET, HashSet(updated)).apply()
        _ignoredPackages.value = updated
    }

    fun isPackageIgnored(packageName: String): Boolean {
        return packageName in _ignoredPackages.value
    }

    fun setDailyGoalHours(hours: Int) {
        val safeHours = hours.coerceIn(1, 24)
        prefs.edit().putInt(KEY_DAILY_GOAL_HOURS, safeHours).apply()
        _dailyGoalHours.value = safeHours
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NOTIFICATIONS_ENABLED, enabled).apply()
        _notificationsEnabled.value = enabled
    }

    fun setDailySummaryTime(hour: Int, minute: Int) {
        val safeHour = hour.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)
        prefs.edit()
            .putInt(KEY_SUMMARY_HOUR, safeHour)
            .putInt(KEY_SUMMARY_MINUTE, safeMinute)
            .apply()
        _summaryHour.value = safeHour
        _summaryMinute.value = safeMinute
    }

    fun setQuietHoursEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_QUIET_HOURS_ENABLED, enabled).apply()
        _quietHoursEnabled.value = enabled
    }

    fun setQuietHours(startHour: Int, endHour: Int) {
        val safeStart = startHour.coerceIn(0, 23)
        val safeEnd = endHour.coerceIn(0, 23)
        prefs.edit()
            .putInt(KEY_QUIET_START_HOUR, safeStart)
            .putInt(KEY_QUIET_END_HOUR, safeEnd)
            .apply()
        _quietStartHour.value = safeStart
        _quietEndHour.value = safeEnd
    }

    fun setThemeMode(mode: ThemeMode) {
        val isDark = mode != ThemeMode.LIGHT
        prefs.edit()
            .putString(KEY_THEME_MODE, mode.name)
            .putBoolean(KEY_DARK_THEME_ENABLED, isDark)
            .apply()
        _themeMode.value = mode
        _darkThemeEnabled.value = isDark
    }

    fun setDarkThemeEnabled(enabled: Boolean) {
        val mode = if (enabled) ThemeMode.DARK else ThemeMode.LIGHT
        setThemeMode(mode)
    }

    fun restoreAllPreferences(
        dailyGoalHours: Int,
        notificationsEnabled: Boolean,
        themeMode: ThemeMode,
        summaryHour: Int,
        summaryMinute: Int,
        quietHoursEnabled: Boolean,
        quietStartHour: Int,
        quietEndHour: Int,
        appLimits: Map<String, Int>,
        customCategories: Map<String, AppCategory>,
        ignoredPackages: Set<String>
    ) {
        val safeGoal = dailyGoalHours.coerceIn(1, 24)
        val safeSummaryHour = summaryHour.coerceIn(0, 23)
        val safeSummaryMinute = summaryMinute.coerceIn(0, 59)
        val safeQuietStart = quietStartHour.coerceIn(0, 23)
        val safeQuietEnd = quietEndHour.coerceIn(0, 23)
        val safeLimits = appLimits.filter { it.key.isNotBlank() && it.value > 0 }
        val safeCategories = customCategories.filter { it.key.isNotBlank() }
        val safeIgnored = ignoredPackages.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val isDark = themeMode != ThemeMode.LIGHT

        prefs.edit()
            .putInt(KEY_DAILY_GOAL_HOURS, safeGoal)
            .putBoolean(KEY_NOTIFICATIONS_ENABLED, notificationsEnabled)
            .putString(KEY_THEME_MODE, themeMode.name)
            .putBoolean(KEY_DARK_THEME_ENABLED, isDark)
            .putInt(KEY_SUMMARY_HOUR, safeSummaryHour)
            .putInt(KEY_SUMMARY_MINUTE, safeSummaryMinute)
            .putBoolean(KEY_QUIET_HOURS_ENABLED, quietHoursEnabled)
            .putInt(KEY_QUIET_START_HOUR, safeQuietStart)
            .putInt(KEY_QUIET_END_HOUR, safeQuietEnd)
            .putStringSet(KEY_APP_LIMITS_SET, HashSet(safeLimits.map { "${it.key}:${it.value}" }))
            .putStringSet(KEY_CUSTOM_CATEGORIES_SET, HashSet(safeCategories.map { "${it.key}:${it.value.name}" }))
            .putStringSet(KEY_IGNORED_PACKAGES_SET, HashSet(safeIgnored))
            .apply()

        _dailyGoalHours.value = safeGoal
        _notificationsEnabled.value = notificationsEnabled
        _themeMode.value = themeMode
        _darkThemeEnabled.value = isDark
        _summaryHour.value = safeSummaryHour
        _summaryMinute.value = safeSummaryMinute
        _quietHoursEnabled.value = quietHoursEnabled
        _quietStartHour.value = safeQuietStart
        _quietEndHour.value = safeQuietEnd
        _appLimits.value = safeLimits
        _customCategories.value = safeCategories
        _ignoredPackages.value = safeIgnored
    }

    companion object {
        const val DEFAULT_SUMMARY_HOUR = 22
        const val DEFAULT_SUMMARY_MINUTE = 0
        const val DEFAULT_QUIET_START_HOUR = 23
        const val DEFAULT_QUIET_END_HOUR = 8

        private const val KEY_DAILY_GOAL_HOURS = "daily_goal_hours"
        private const val KEY_NOTIFICATIONS_ENABLED = "notifications_enabled"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_DARK_THEME_ENABLED = "dark_theme_enabled"
        private const val KEY_SUMMARY_HOUR = "daily_summary_hour"
        private const val KEY_SUMMARY_MINUTE = "daily_summary_minute"
        private const val KEY_QUIET_HOURS_ENABLED = "quiet_hours_enabled"
        private const val KEY_QUIET_START_HOUR = "quiet_start_hour"
        private const val KEY_QUIET_END_HOUR = "quiet_end_hour"
        private const val KEY_APP_LIMITS_SET = "app_limits_set"
        private const val KEY_CUSTOM_CATEGORIES_SET = "custom_categories_set"
        private const val KEY_IGNORED_PACKAGES_SET = "ignored_packages_set"
    }
}
