package com.timelens.app.data.repository

import com.timelens.app.data.local.db.dao.AppDailyUsageDao
import com.timelens.app.data.local.db.dao.DailyUsageDao
import com.timelens.app.data.local.db.entity.toDomain
import com.timelens.app.data.local.db.entity.toEntity
import com.timelens.app.data.local.usage.UsageDataSource
import com.timelens.app.domain.model.AppDetailInfo
import com.timelens.app.domain.model.AppUsageInfo
import com.timelens.app.domain.model.DaySummary
import com.timelens.app.domain.model.Session
import com.timelens.app.domain.repository.UsageRepository
import com.timelens.app.domain.util.MetricsResult
import com.timelens.app.domain.util.SessionCalculator
import com.timelens.app.domain.util.UsageEventModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

@Singleton
class UsageRepositoryImpl @Inject constructor(
    private val dataSource: UsageDataSource,
    private val dailyUsageDao: DailyUsageDao,
    private val appDailyUsageDao: AppDailyUsageDao
) : UsageRepository {

    private data class PersistedSnapshot(
        val date: LocalDate,
        val totalScreenTimeMs: Long,
        val totalUnlocks: Int,
        val totalSessions: Int,
        val topAppPackage: String?
    )

    @Volatile
    private var lastHistoricalSyncDate: LocalDate? = null

    @Volatile
    private var cachedTodayEvents: List<UsageEventModel>? = null

    @Volatile
    private var cachedTodayMetrics: MetricsResult? = null

    @Volatile
    private var cachedTodayDate: LocalDate? = null

    @Volatile
    private var cachedTodayFetchMs: Long = 0L

    @Volatile
    private var cachedTodaySummary: DaySummary? = null

    @Volatile
    private var cachedTodaySummaryHasIcons: Boolean = false

    @Volatile
    private var cachedTodaySummaryFetchMs: Long = 0L

    @Volatile
    private var lastPersistedSnapshot: PersistedSnapshot? = null

    private val cacheTtlMs = 15_000L
    private val summaryCacheTtlMs = 5_000L

    private companion object {
        const val MAX_RETENTION_DAYS = 30
        const val MAX_USAGE_EVENTS_BACKFILL_DAYS = 10
        const val PERSIST_TIME_DELTA_THRESHOLD_MS = 60_000L
    }

    private fun startOfDayMillis(date: LocalDate, zoneId: ZoneId = ZoneId.systemDefault()): Long {
        return date.atStartOfDay(zoneId).toInstant().toEpochMilli()
    }

    private fun endOfDayMillis(date: LocalDate, zoneId: ZoneId = ZoneId.systemDefault()): Long {
        return date.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli() - 1L
    }

    override fun invalidateCache() {
        cachedTodayEvents = null
        cachedTodayMetrics = null
        cachedTodayDate = null
        cachedTodayFetchMs = 0L
        cachedTodaySummary = null
        cachedTodaySummaryHasIcons = false
        cachedTodaySummaryFetchMs = 0L
        lastPersistedSnapshot = null
    }

    override fun resolveAppName(packageName: String): String {
        return dataSource.getAppName(packageName)
    }

    override suspend fun getTodaySummary(includeIcons: Boolean): DaySummary = withContext(Dispatchers.IO) {
        val today = LocalDate.now()
        val now = System.currentTimeMillis()
        val existingSummary = cachedTodaySummary
        if (
            existingSummary != null &&
            existingSummary.date == today &&
            (now - cachedTodaySummaryFetchMs) < summaryCacheTtlMs &&
            (!includeIcons || cachedTodaySummaryHasIcons)
        ) {
            return@withContext existingSummary
        }

        val startMs = startOfDayMillis(today)
        val events = dataSource.getDailyEventModels()
        val metrics = SessionCalculator.calculateMetricsFromModels(
            eventsList = events,
            startTimeMs = startMs,
            isEligibleApp = { dataSource.isAppEligibleForStats(it) },
            currentHour = LocalTime.now().hour,
            isLiveDay = true
        )

        cachedTodayEvents = events
        cachedTodayMetrics = metrics
        cachedTodayDate = today
        cachedTodayFetchMs = now

        val validEntries = metrics.appUsageMap.entries
            .filter { it.value > 0L }
            .sortedByDescending { it.value }

        val totalTime = validEntries.sumOf { it.value }
        val topApps = validEntries.take(25).map { (packageName, totalTimeMs) ->
            AppUsageInfo(
                packageName = packageName,
                appName = dataSource.getAppName(packageName),
                icon = if (includeIcons) dataSource.getAppIconBitmap(packageName) else null,
                totalTimeMs = totalTimeMs,
                sessionCount = metrics.appSessionCountMap[packageName] ?: 0,
                longestSessionMs = metrics.appLongestSessionMap[packageName] ?: 0L,
                category = dataSource.getAppCategory(packageName)
            )
        }

        val longestSessionAppInfo = topApps.find { it.packageName == metrics.longestSessionAppPackage }

        val longestSession = if (metrics.longestSessionAppPackage != null && metrics.longestSessionMs > 0) {
            Session(
                packageName = metrics.longestSessionAppPackage,
                appName = longestSessionAppInfo?.appName ?: dataSource.getAppName(metrics.longestSessionAppPackage),
                durationMs = metrics.longestSessionMs,
                startTimeMs = metrics.longestSessionStartTimeMs,
                endTimeMs = metrics.longestSessionEndTimeMs
            )
        } else null

        val summary = DaySummary(
            date = today,
            totalScreenTimeMs = totalTime,
            totalUnlocks = metrics.totalUnlocks,
            topApps = topApps,
            longestSession = longestSession,
            peakHour = metrics.peakHour,
            productiveHour = metrics.productiveHour,
            totalSessions = metrics.totalSessions
        )

        if (dataSource.hasUsagePermission() && shouldPersistSnapshot(summary)) {
            saveDaySummary(summary)
            lastPersistedSnapshot = PersistedSnapshot(
                date = summary.date,
                totalScreenTimeMs = summary.totalScreenTimeMs,
                totalUnlocks = summary.totalUnlocks,
                totalSessions = summary.totalSessions,
                topAppPackage = summary.topApps.firstOrNull()?.packageName
            )
        }
        cachedTodaySummary = summary
        cachedTodaySummaryHasIcons = includeIcons
        cachedTodaySummaryFetchMs = System.currentTimeMillis()

        summary
    }

    private fun shouldPersistSnapshot(summary: DaySummary): Boolean {
        val prev = lastPersistedSnapshot ?: return true
        if (prev.date != summary.date) return true
        if (abs(summary.totalScreenTimeMs - prev.totalScreenTimeMs) >= PERSIST_TIME_DELTA_THRESHOLD_MS) return true
        if (summary.totalUnlocks != prev.totalUnlocks) return true
        if (summary.totalSessions != prev.totalSessions) return true
        if (summary.topApps.firstOrNull()?.packageName != prev.topAppPackage) return true
        return false
    }

    override suspend fun getAppUsageToday(includeIcons: Boolean): List<AppUsageInfo> = withContext(Dispatchers.IO) {
        val today = LocalDate.now()
        val now = System.currentTimeMillis()
        val cachedMetrics = cachedTodayMetrics
        val isCacheFresh = cachedMetrics != null &&
            cachedTodayDate == today &&
            (now - cachedTodayFetchMs) < cacheTtlMs

        val metrics = if (isCacheFresh) {
            cachedMetrics!!
        } else {
            val startMs = startOfDayMillis(today)
            val events = dataSource.getDailyEventModels()
            SessionCalculator.calculateMetricsFromModels(
                eventsList = events,
                startTimeMs = startMs,
                isEligibleApp = { dataSource.isAppEligibleForStats(it) },
                currentHour = LocalTime.now().hour,
                isLiveDay = true
            ).also {
                cachedTodayEvents = events
                cachedTodayMetrics = it
                cachedTodayDate = today
                cachedTodayFetchMs = now
            }
        }

        metrics.appUsageMap.map { (packageName, totalTimeMs) ->
            AppUsageInfo(
                packageName = packageName,
                appName = dataSource.getAppName(packageName),
                icon = if (includeIcons) dataSource.getAppIconBitmap(packageName) else null,
                totalTimeMs = totalTimeMs,
                sessionCount = metrics.appSessionCountMap[packageName] ?: 0,
                longestSessionMs = metrics.appLongestSessionMap[packageName] ?: 0L,
                category = dataSource.getAppCategory(packageName)
            )
        }.filter { it.totalTimeMs > 0 }
            .sortedByDescending { it.totalTimeMs }
    }

    override suspend fun getSessions(packageName: String, date: LocalDate): List<Session> = withContext(Dispatchers.IO) {
        if (!dataSource.hasUsagePermission()) return@withContext emptyList()
        val today = LocalDate.now()
        val zoneId = ZoneId.systemDefault()
        val startMs = startOfDayMillis(date, zoneId)
        val endMs = if (date == today) System.currentTimeMillis() else endOfDayMillis(date, zoneId)
        val queryStartMs = (startMs - SessionCalculator.MIDNIGHT_LOOKBACK_MS).coerceAtLeast(0L)
        val events = if (date == today && cachedTodayDate == today && cachedTodayEvents != null &&
            (System.currentTimeMillis() - cachedTodayFetchMs) < cacheTtlMs
        ) {
            cachedTodayEvents!!
        } else {
            dataSource.getEventModelsForRange(queryStartMs, endMs)
        }
        val appName = dataSource.getAppName(packageName)
        SessionCalculator.extractAppSessionsFromModels(
            eventsList = events,
            targetPackage = packageName,
            appName = appName,
            startTimeMs = startMs,
            endTimeMs = if (date == today) null else endMs,
            evalCurrentTime = endMs,
            isLiveDay = (date == today)
        ).sortedByDescending { it.startTimeMs }
    }

    override suspend fun getDaySummary(date: LocalDate): DaySummary? = withContext(Dispatchers.IO) {
        val dateString = date.toString()
        val entity = dailyUsageDao.getByDate(dateString) ?: return@withContext null
        val appEntities = appDailyUsageDao.getByDate(dateString).distinctBy { it.packageName }

        val topApps = appEntities.take(5).map {
            it.toDomain(dataSource.getAppIconBitmap(it.packageName))
        }

        entity.toDomain(topApps, dataSource.getAppName(entity.longestSessionApp))
    }

    override suspend fun getWeeklyTrend(): List<DaySummary> = getTrend(7)

    override suspend fun getTrend(days: Int): List<DaySummary> = withContext(Dispatchers.IO) {
        val safeDays = days.coerceIn(1, MAX_RETENTION_DAYS)
        syncRealHistoricalDays()
        val entities = dailyUsageDao.getLastDays(safeDays)
        if (entities.isEmpty()) return@withContext emptyList()

        val appsByDate = appDailyUsageDao.getByDates(entities.map { it.date }).groupBy { it.date }
        entities.map { entity ->
            val appEntities = appsByDate[entity.date].orEmpty().distinctBy { it.packageName }
            val topApps = appEntities.take(5).map { appEntity ->
                appEntity.toDomain(icon = null)
            }
            entity.toDomain(topApps, dataSource.getAppName(entity.longestSessionApp))
        }.sortedBy { it.date }
    }

    override suspend fun getExportableDays(limit: Int): List<DaySummary> = withContext(Dispatchers.IO) {
        val safeLimit = limit.coerceIn(1, MAX_RETENTION_DAYS)
        val entities = dailyUsageDao.getLastDays(safeLimit)
        if (entities.isEmpty()) return@withContext emptyList()
        val appsByDate = appDailyUsageDao.getByDates(entities.map { it.date }).groupBy { it.date }
        entities.map { entity ->
            val appEntities = appsByDate[entity.date].orEmpty().distinctBy { it.packageName }
            val topApps = appEntities.map { it.toDomain(icon = null) }
            entity.toDomain(topApps, dataSource.getAppName(entity.longestSessionApp))
        }.sortedBy { it.date }
    }

    override suspend fun restoreDaySummaries(days: List<DaySummary>) = withContext(Dispatchers.IO) {
        val cutoff = LocalDate.now().minusDays(MAX_RETENTION_DAYS.toLong())
        for (summary in days) {
            if (!summary.date.isBefore(cutoff)) {
                saveDaySummary(summary)
            }
        }
        invalidateCache()
    }

    private suspend fun syncRealHistoricalDays() {
        if (!dataSource.hasUsagePermission()) return
        val today = LocalDate.now()
        if (lastHistoricalSyncDate == today) return

        // Purgar inmediatamente cualquier residuo artificial, duplicado y registros desactualizados
        dailyUsageDao.deleteArtificialRecords()
        appDailyUsageDao.deleteOrphanedRecords()
        appDailyUsageDao.deleteDuplicateRecords()
        val cutoffDate = today.minusDays(MAX_RETENTION_DAYS.toLong()).toString()
        dailyUsageDao.deleteOlderThan(cutoffDate)
        appDailyUsageDao.deleteOlderThan(cutoffDate)

        val zoneId = ZoneId.systemDefault()
        val existingDates = dailyUsageDao.getAllDates().toHashSet()
        // Android conserva eventos detallados por ~7-10 días: acotamos la consulta de backfill a 10 días.
        for (i in 1..MAX_USAGE_EVENTS_BACKFILL_DAYS) {
            val date = today.minusDays(i.toLong())
            val dateString = date.toString()
            if (dateString in existingDates) continue

            val startMs = startOfDayMillis(date, zoneId)
            val endMs = endOfDayMillis(date, zoneId)
            val queryStartMs = (startMs - SessionCalculator.MIDNIGHT_LOOKBACK_MS).coerceAtLeast(0L)

            val events = dataSource.getEventModelsForRange(queryStartMs, endMs)
            if (events.isEmpty()) continue

            val summary = buildHistoricalDaySummary(date, events, startMs, endMs) ?: continue
            saveDaySummary(summary)
        }
        lastHistoricalSyncDate = today
    }

    private fun buildHistoricalDaySummary(
        date: LocalDate,
        events: List<UsageEventModel>,
        startMs: Long,
        endMs: Long
    ): DaySummary? {
        val metrics = SessionCalculator.calculateMetricsFromModels(
            eventsList = events,
            startTimeMs = startMs,
            isEligibleApp = { dataSource.isAppEligibleForStats(it) },
            evalCurrentTime = endMs,
            currentHour = 23,
            endTimeMs = endMs,
            isLiveDay = false
        )

        val validEntries = metrics.appUsageMap.entries
            .filter { it.value > 0L }
            .sortedByDescending { it.value }

        val totalTime = validEntries.sumOf { it.value }
        if (totalTime <= 0L) return null

        val topApps = validEntries.take(25).map { (packageName, totalTimeMs) ->
            AppUsageInfo(
                packageName = packageName,
                appName = dataSource.getAppName(packageName),
                icon = null,
                totalTimeMs = totalTimeMs,
                sessionCount = metrics.appSessionCountMap[packageName] ?: 0,
                longestSessionMs = metrics.appLongestSessionMap[packageName] ?: 0L,
                category = dataSource.getAppCategory(packageName)
            )
        }
        val longestSessionAppInfo = topApps.find { it.packageName == metrics.longestSessionAppPackage }
        val longestSession = if (metrics.longestSessionAppPackage != null && metrics.longestSessionMs > 0) {
            Session(
                packageName = metrics.longestSessionAppPackage,
                appName = longestSessionAppInfo?.appName ?: dataSource.getAppName(metrics.longestSessionAppPackage),
                durationMs = metrics.longestSessionMs,
                startTimeMs = metrics.longestSessionStartTimeMs,
                endTimeMs = metrics.longestSessionEndTimeMs
            )
        } else null

        return DaySummary(
            date = date,
            totalScreenTimeMs = totalTime,
            totalUnlocks = metrics.totalUnlocks,
            topApps = topApps,
            longestSession = longestSession,
            peakHour = metrics.peakHour,
            productiveHour = metrics.productiveHour,
            totalSessions = metrics.totalSessions
        )
    }

    override suspend fun getAppDetail(packageName: String): AppDetailInfo = withContext(Dispatchers.IO) {
        val today = LocalDate.now()
        val now = System.currentTimeMillis()
        val startMs = startOfDayMillis(today)
        val cachedEvents = cachedTodayEvents
        val cachedMetrics = cachedTodayMetrics
        val isCacheFresh = cachedTodayDate == today &&
            (now - cachedTodayFetchMs) < cacheTtlMs &&
            dataSource.isAppEligibleForStats(packageName)

        val events: List<UsageEventModel>
        val metrics: MetricsResult

        if (isCacheFresh && cachedEvents != null && cachedMetrics != null) {
            events = cachedEvents
            metrics = cachedMetrics
        } else {
            events = dataSource.getDailyEventModels()
            metrics = SessionCalculator.calculateMetricsFromModels(
                eventsList = events,
                startTimeMs = startMs,
                isEligibleApp = { pkg -> pkg == packageName || dataSource.isAppEligibleForStats(pkg) },
                currentHour = LocalTime.now().hour,
                isLiveDay = true
            )
        }

        val appName = dataSource.getAppName(packageName)
        val totalTimeMs = metrics.appUsageMap[packageName] ?: 0L
        val sessionCount = metrics.appSessionCountMap[packageName] ?: 0
        val longestSessionMs = metrics.appLongestSessionMap[packageName] ?: 0L
        val avgSessionMs = if (sessionCount > 0) totalTimeMs / sessionCount else 0L

        val sessions = SessionCalculator.extractAppSessionsFromModels(
            eventsList = events,
            targetPackage = packageName,
            appName = appName,
            startTimeMs = startMs,
            evalCurrentTime = now,
            isLiveDay = true
        ).sortedByDescending { it.startTimeMs }

        val hourlyUsage = SessionCalculator.calculateAppHourlyUsageFromModels(
            eventsList = events,
            targetPackage = packageName,
            evalCurrentTime = now,
            startTimeMs = startMs,
            isLiveDay = true
        )

        val todayDateStr = today.toString()
        val dbHistory = appDailyUsageDao.getAppHistory(packageName, 7)
            .filter { it.date != todayDateStr }
            .distinctBy { it.date }

        val historyList = mutableListOf<Pair<String, Long>>()
        historyList.addAll(dbHistory.map { it.date to it.totalTimeMs })
        if (totalTimeMs > 0L) {
            historyList.add(todayDateStr to totalTimeMs)
        }
        val weeklyHistory = historyList.sortedBy { it.first }

        val totalDailyScreenTimeMs = metrics.appUsageMap.values.sum()
        val peakHour = if (totalTimeMs > 0L) {
            hourlyUsage.maxByOrNull { it.value }?.key ?: 0
        } else {
            0
        }
        val weeklyAverageMs = if (weeklyHistory.isNotEmpty()) {
            weeklyHistory.map { it.second }.average().toLong()
        } else {
            0L
        }
        val lastUsedTimestampMs = events
            .filter { it.packageName == packageName && (it.eventType == 1 || it.eventType == 2) }
            .maxOfOrNull { it.timeStamp } ?: 0L

        AppDetailInfo(
            packageName = packageName,
            appName = appName,
            icon = dataSource.getAppIconBitmap(packageName),
            category = dataSource.getAppCategory(packageName),
            totalTimeMs = totalTimeMs,
            sessionCount = sessionCount,
            longestSessionMs = longestSessionMs,
            avgSessionMs = avgSessionMs,
            hourlyUsageMs = hourlyUsage,
            weeklyHistory = weeklyHistory,
            totalDailyScreenTimeMs = totalDailyScreenTimeMs,
            peakHour = peakHour,
            weeklyAverageMs = weeklyAverageMs,
            lastUsedTimestampMs = lastUsedTimestampMs,
            sessions = sessions
        )
    }

    override suspend fun saveDaySummary(summary: DaySummary) = withContext(Dispatchers.IO) {
        val dateString = summary.date.toString()
        val appEntities = summary.topApps.map { it.toEntity(dateString) }
        dailyUsageDao.saveDayWithApps(summary.toEntity(), appEntities)
    }

    override fun hasUsagePermission(): Boolean {
        return dataSource.hasUsagePermission()
    }
}
