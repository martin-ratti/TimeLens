package com.timelens.app.data.backup

import com.timelens.app.domain.model.AppCategory
import com.timelens.app.domain.model.AppUsageInfo
import com.timelens.app.domain.model.DaySummary
import com.timelens.app.domain.model.Session
import com.timelens.app.domain.model.ThemeMode
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class LocalBackupSerializerTest {

    @Test
    fun `encode and decode roundtrip preserves preferences and days`() {
        val payload = TimeLensBackupPayload(
            exportedAtIso = "2026-11-28T15:00:00Z",
            preferences = BackupPreferences(
                dailyGoalHours = 5,
                notificationsEnabled = true,
                themeMode = ThemeMode.LIGHT,
                summaryHour = 21,
                summaryMinute = 30,
                quietHoursEnabled = true,
                quietStartHour = 22,
                quietEndHour = 7,
                appLimits = mapOf("com.instagram.android" to 45),
                customCategories = mapOf("com.whatsapp" to AppCategory.PRODUCTIVITY),
                ignoredPackages = setOf("com.spam.app")
            ),
            days = listOf(
                DaySummary(
                    date = LocalDate.of(2026, 11, 28),
                    totalScreenTimeMs = 5_400_000L,
                    totalUnlocks = 24,
                    topApps = listOf(
                        AppUsageInfo(
                            packageName = "com.whatsapp",
                            appName = "WhatsApp \"Beta\"",
                            totalTimeMs = 3_600_000L,
                            sessionCount = 12,
                            longestSessionMs = 900_000L,
                            category = AppCategory.COMMUNICATION
                        )
                    ),
                    longestSession = Session(
                        packageName = "com.whatsapp",
                        appName = "WhatsApp \"Beta\"",
                        startTimeMs = 0L,
                        endTimeMs = 900_000L,
                        durationMs = 900_000L
                    ),
                    peakHour = 20,
                    productiveHour = 10,
                    totalSessions = 15
                )
            )
        )

        val encoded = LocalBackupSerializer.encode(payload)
        val decodedResult = LocalBackupSerializer.decode(encoded)

        assertTrue(decodedResult.isSuccess)
        val decoded = decodedResult.getOrThrow()
        assertEquals(payload.preferences, decoded.preferences)
        assertEquals(1, decoded.days.size)
        assertEquals("WhatsApp \"Beta\"", decoded.days.first().topApps.first().appName)
        assertEquals(5_400_000L, decoded.days.first().totalScreenTimeMs)
    }

    @Test
    fun `decode rejects unsupported schema version or invalid JSON`() {
        val badSchema = """{"schemaVersion": 99, "preferences": {}, "days": []}"""
        assertTrue(LocalBackupSerializer.decode(badSchema).isFailure)

        val invalidJson = """{not valid json"""
        assertTrue(LocalBackupSerializer.decode(invalidJson).isFailure)
    }
}
