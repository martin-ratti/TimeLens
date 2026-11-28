package com.timelens.app.data.local.db

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TimeLensMigrationTest {

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        TimeLensDatabase::class.java
    )

    @Test
    fun migrate1To2_preservesDataDeduplicatesAppsAndCreatesIndices() {
        helper.createDatabase(TEST_DB, 1).apply {
            execSQL(
                """
                INSERT INTO daily_usage (date, totalScreenTimeMs, totalUnlocks, longestSessionMs, longestSessionApp, topAppPackage, topAppTimeMs, totalSessions, peakHour)
                VALUES ('2026-09-29', 7200000, 32, 1800000, 'com.whatsapp', 'com.whatsapp', 3600000, 14, 20)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO app_daily_usage (date, packageName, appName, totalTimeMs, sessionCount, longestSessionMs, category)
                VALUES ('2026-09-29', 'com.whatsapp', 'WhatsApp Old', 1200000, 3, 600000, 'COMMUNICATION')
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO app_daily_usage (date, packageName, appName, totalTimeMs, sessionCount, longestSessionMs, category)
                VALUES ('2026-09-29', 'com.whatsapp', 'WhatsApp Latest', 3600000, 8, 1800000, 'COMMUNICATION')
                """.trimIndent()
            )
            close()
        }

        val migratedDb = helper.runMigrationsAndValidate(
            TEST_DB,
            2,
            true,
            TimeLensDatabase.MIGRATION_1_2
        )

        migratedDb.query("SELECT productiveHour, totalScreenTimeMs FROM daily_usage WHERE date = '2026-09-29'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(9, cursor.getInt(0))
            assertEquals(7200000L, cursor.getLong(1))
        }

        migratedDb.query("SELECT appName, totalTimeMs FROM app_daily_usage WHERE date = '2026-09-29' AND packageName = 'com.whatsapp'").use { cursor ->
            assertEquals(1, cursor.count)
            assertTrue(cursor.moveToFirst())
            assertEquals("WhatsApp Latest", cursor.getString(0))
            assertEquals(3600000L, cursor.getLong(1))
        }

        migratedDb.close()
    }

    companion object {
        private const val TEST_DB = "timelens-migration-test"
    }
}
