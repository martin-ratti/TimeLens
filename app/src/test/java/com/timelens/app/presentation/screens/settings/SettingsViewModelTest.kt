package com.timelens.app.presentation.screens.settings

import android.content.Context
import android.content.Intent
import com.timelens.app.data.local.prefs.UserPreferencesManager
import com.timelens.app.domain.model.AppCategory
import com.timelens.app.domain.model.DaySummary
import com.timelens.app.domain.model.ThemeMode
import com.timelens.app.fakes.FakePreferencesHelper
import com.timelens.app.fakes.FakeUsageRepository
import com.timelens.app.fakes.MainDispatcherRule
import com.timelens.app.notification.TimeLensNotificationManager
import com.timelens.app.worker.NotificationWorkScheduler
import io.mockk.*
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class SettingsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var prefsManager: UserPreferencesManager
    private lateinit var fakeRepository: FakeUsageRepository
    private lateinit var notificationManager: TimeLensNotificationManager
    private lateinit var context: Context
    private lateinit var viewModel: SettingsViewModel

    @Before
    fun setUp() {
        mockkObject(NotificationWorkScheduler)

        every { NotificationWorkScheduler.scheduleAll(any(), any(), any(), any()) } just Runs
        every { NotificationWorkScheduler.scheduleDailySummary(any(), any(), any(), any(), any()) } just Runs
        every { NotificationWorkScheduler.cancelAll(any()) } just Runs
        every { NotificationWorkScheduler.triggerImmediateDailySummary(any()) } just Runs

        prefsManager = FakePreferencesHelper.createFakeUserPreferencesManager()
        fakeRepository = FakeUsageRepository()
        notificationManager = mockk(relaxed = true)
        context = mockk(relaxed = true)

        viewModel = SettingsViewModel(
            prefsManager = prefsManager,
            repository = fakeRepository,
            notificationManager = notificationManager,
            context = context
        )
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun `initial preferences match defaults`() {
        assertEquals(6, viewModel.dailyGoalHours.value)
        assertTrue(viewModel.notificationsEnabled.value)
        assertEquals(ThemeMode.DARK, viewModel.themeMode.value)
        assertEquals(22, viewModel.summaryHour.value)
        assertEquals(0, viewModel.summaryMinute.value)
        assertTrue(viewModel.quietHoursEnabled.value)
    }

    @Test
    fun `setDailyGoal updates preferences and state flow`() {
        viewModel.setDailyGoal(5)
        assertEquals(5, viewModel.dailyGoalHours.value)

        viewModel.setDailyGoal(9)
        assertEquals(9, viewModel.dailyGoalHours.value)
    }

    @Test
    fun `setThemeMode updates preferences and state flow`() {
        viewModel.setThemeMode(ThemeMode.LIGHT)
        assertEquals(ThemeMode.LIGHT, viewModel.themeMode.value)

        viewModel.setThemeMode(ThemeMode.SYSTEM)
        assertEquals(ThemeMode.SYSTEM, viewModel.themeMode.value)
    }

    @Test
    fun `setDailySummaryTime updates prefs and reschedules summary worker`() {
        viewModel.setDailySummaryTime(21, 30)

        assertEquals(21, viewModel.summaryHour.value)
        assertEquals(30, viewModel.summaryMinute.value)
        verify { NotificationWorkScheduler.scheduleDailySummary(context, 21, 30, false, any()) }
    }

    @Test
    fun `toggleNotifications true enables notifications and schedules workers`() {
        viewModel.toggleNotifications(true)

        assertTrue(viewModel.notificationsEnabled.value)
        verify { notificationManager.createNotificationChannels() }
        verify { NotificationWorkScheduler.scheduleAll(context, 22, 0, any()) }
    }

    @Test
    fun `toggleNotifications false disables notifications and cancels workers`() {
        viewModel.toggleNotifications(false)

        assertFalse(viewModel.notificationsEnabled.value)
        verify { NotificationWorkScheduler.cancelAll(context) }
        verify { notificationManager.cancelAll() }
    }

    @Test
    fun `sendTestNotification delegates to notification manager and returns result`() {
        every { notificationManager.showTestNotification() } returns true
        assertTrue(viewModel.sendTestNotification())

        every { notificationManager.showTestNotification() } returns false
        assertFalse(viewModel.sendTestNotification())
    }

    @Test
    fun `triggerDailySummaryTest calls NotificationWorkScheduler triggerImmediateDailySummary`() {
        viewModel.triggerDailySummaryTest()
        verify { NotificationWorkScheduler.triggerImmediateDailySummary(context) }
    }

    @Test
    fun `ignored packages and app limits invalidate cache or update state`() {
        viewModel.setAppLimit("com.instagram.android", 30)
        assertEquals(30, viewModel.appLimits.value["com.instagram.android"])

        viewModel.removeAppLimit("com.instagram.android")
        assertNull(viewModel.appLimits.value["com.instagram.android"])

        viewModel.addIgnoredPackage("com.test.app")
        assertTrue("com.test.app" in viewModel.ignoredPackages.value)
        assertEquals(1, fakeRepository.cacheInvalidatedCount)

        viewModel.removeIgnoredPackage("com.test.app")
        assertFalse("com.test.app" in viewModel.ignoredPackages.value)
        assertEquals(2, fakeRepository.cacheInvalidatedCount)
    }

    @Test
    fun `createBackupJson and restoreBackupJson roundtrip preferences and history`() = runTest {
        val today = LocalDate.now()
        fakeRepository.weeklyTrendList.add(
            DaySummary(
                date = today,
                totalScreenTimeMs = 3_600_000L,
                totalUnlocks = 18,
                topApps = emptyList(),
                longestSession = null,
                peakHour = 19,
                productiveHour = 10,
                totalSessions = 7
            )
        )
        viewModel.setDailyGoal(4)
        viewModel.setDailySummaryTime(21, 30)
        viewModel.setQuietHours(22, 7)
        viewModel.setAppLimit("com.whatsapp", 45)
        prefsManager.setCustomCategory("com.whatsapp", AppCategory.PRODUCTIVITY)
        viewModel.addIgnoredPackage("com.spam.app")

        val json = viewModel.createBackupJson()

        // Mutate state before restore
        viewModel.setDailyGoal(8)
        viewModel.removeAppLimit("com.whatsapp")
        fakeRepository.daySummaries.clear()

        val result = viewModel.restoreBackupJson(json)
        assertTrue(result.isSuccess)
        val summary = result.getOrThrow()
        assertEquals(1, summary.restoredDays)
        assertEquals(1, summary.restoredLimits)
        assertEquals(1, summary.restoredCategories)
        assertEquals(1, summary.restoredIgnored)
        assertEquals(4, viewModel.dailyGoalHours.value)
        assertEquals(21, viewModel.summaryHour.value)
        assertEquals(30, viewModel.summaryMinute.value)
        assertEquals(45, viewModel.appLimits.value["com.whatsapp"])
        assertEquals(AppCategory.PRODUCTIVITY, prefsManager.getCustomCategory("com.whatsapp"))
        assertTrue("com.spam.app" in viewModel.ignoredPackages.value)
        assertEquals(3_600_000L, fakeRepository.daySummaries[today]?.totalScreenTimeMs)
    }

    @Test
    fun `shareApp invokes callback with valid share intent`() {
        mockkStatic(Intent::class)
        val mockChooser = mockk<Intent>(relaxed = true)
        every { Intent.createChooser(any(), any()) } returns mockChooser

        var capturedIntent: Intent? = null
        viewModel.shareApp { chooserIntent ->
            capturedIntent = chooserIntent
        }

        assertNotNull(capturedIntent)
        assertEquals(mockChooser, capturedIntent)
        unmockkStatic(Intent::class)
    }

    @Test
    fun `exportDataCsv calls onEmpty when database has no records`() {
        fakeRepository.weeklyTrendList.clear()

        var emptyCalled = false
        viewModel.exportDataCsv(
            onSuccess = {},
            onEmpty = { emptyCalled = true }
        )

        assertTrue(emptyCalled)
    }

    @Test
    fun `sanitizeCsvCell neutralizes formula injection prefixes and escapes commas and quotes`() {
        assertEquals("'=cmd|' /C calc'!A0", SettingsViewModel.sanitizeCsvCell("=cmd|' /C calc'!A0"))
        assertEquals("'+SUM(A1:A2)", SettingsViewModel.sanitizeCsvCell("+SUM(A1:A2)"))
        assertEquals("'-100", SettingsViewModel.sanitizeCsvCell("-100"))
        assertEquals("'@IMPORTXML()", SettingsViewModel.sanitizeCsvCell("@IMPORTXML()"))
        assertEquals("\"App, Inc.\"", SettingsViewModel.sanitizeCsvCell("App, Inc."))
        assertEquals("\"App \"\"Pro\"\"\"", SettingsViewModel.sanitizeCsvCell("App \"Pro\""))
        assertEquals("com.whatsapp", SettingsViewModel.sanitizeCsvCell("com.whatsapp"))
    }
}
