package com.timelens.app.domain.repository

import com.timelens.app.domain.model.AppDetailInfo
import com.timelens.app.domain.model.AppUsageInfo
import com.timelens.app.domain.model.DaySummary
import com.timelens.app.domain.model.Session
import java.time.LocalDate

interface UsageRepository {
    suspend fun getTodaySummary(includeIcons: Boolean = true): DaySummary
    suspend fun getAppUsageToday(includeIcons: Boolean = true): List<AppUsageInfo>
    suspend fun getSessions(packageName: String, date: LocalDate): List<Session>
    suspend fun getDaySummary(date: LocalDate): DaySummary?
    suspend fun getWeeklyTrend(): List<DaySummary>
    suspend fun getTrend(days: Int): List<DaySummary>
    suspend fun getAppDetail(packageName: String): AppDetailInfo
    suspend fun saveDaySummary(summary: DaySummary)
    suspend fun getExportableDays(limit: Int = 30): List<DaySummary>
    suspend fun restoreDaySummaries(days: List<DaySummary>)
    fun resolveAppName(packageName: String): String
    fun invalidateCache()
    fun hasUsagePermission(): Boolean
}
