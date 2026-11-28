package com.timelens.app.data.local.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.timelens.app.data.local.db.entity.AppDailyUsageEntity
import com.timelens.app.data.local.db.entity.DailyUsageEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DailyUsageDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(dailyUsage: DailyUsageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAppUsages(apps: List<AppDailyUsageEntity>)

    @Query("DELETE FROM app_daily_usage WHERE date = :date")
    suspend fun deleteAppUsagesByDate(date: String)

    @Transaction
    suspend fun saveDayWithApps(
        dailyUsage: DailyUsageEntity,
        apps: List<AppDailyUsageEntity>
    ) {
        insertOrUpdate(dailyUsage)
        deleteAppUsagesByDate(dailyUsage.date)
        val distinctApps = apps.distinctBy { it.packageName }
        if (distinctApps.isNotEmpty()) {
            insertAppUsages(distinctApps)
        }
    }

    @Query("SELECT * FROM daily_usage WHERE date = :date")
    suspend fun getByDate(date: String): DailyUsageEntity?

    @Query("SELECT * FROM daily_usage ORDER BY date DESC LIMIT :limit")
    suspend fun getLastDays(limit: Int = 7): List<DailyUsageEntity>

    @Query("SELECT * FROM daily_usage ORDER BY date DESC")
    suspend fun getAllDays(): List<DailyUsageEntity>

    @Query("SELECT date FROM daily_usage")
    suspend fun getAllDates(): List<String>

    @Query("SELECT * FROM daily_usage ORDER BY date DESC LIMIT 7")
    fun observeWeeklyTrend(): Flow<List<DailyUsageEntity>>

    @Query("SELECT AVG(totalScreenTimeMs) FROM daily_usage WHERE date >= :fromDate")
    suspend fun getAverageScreenTime(fromDate: String): Long?

    @Query("DELETE FROM daily_usage WHERE date < :beforeDate")
    suspend fun deleteOlderThan(beforeDate: String)

    @Query("DELETE FROM daily_usage WHERE date = :date")
    suspend fun deleteByDate(date: String)

    @Query("DELETE FROM daily_usage WHERE longestSessionMs = 0 AND totalScreenTimeMs > 0")
    suspend fun deleteArtificialRecords()
}
