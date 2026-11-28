package com.timelens.app.domain.util

import android.app.usage.UsageEvents
import com.timelens.app.domain.model.Session
import java.util.Calendar

data class UsageEventModel(
    val packageName: String?,
    val eventType: Int,
    val timeStamp: Long
)

data class MetricsResult(
    val totalUnlocks: Int,
    val longestSessionMs: Long,
    val longestSessionAppPackage: String?,
    val peakHour: Int,
    val productiveHour: Int = 9,
    val totalSessions: Int,
    val appUsageMap: Map<String, Long>,
    val appSessionCountMap: Map<String, Int>,
    val appLongestSessionMap: Map<String, Long> = emptyMap(),
    val longestSessionStartTimeMs: Long = 0L,
    val longestSessionEndTimeMs: Long = 0L
)

object SessionCalculator {

    const val MAX_MERGEABLE_PAUSE_MS = 5_000L
    const val MAX_SESSION_DURATION_MS = 12 * 60 * 60 * 1000L
    const val MIDNIGHT_LOOKBACK_MS = 6 * 60 * 60 * 1000L

    private fun distributeSessionAcrossHours(
        startMs: Long,
        endMs: Long,
        hourMap: MutableMap<Int, Long>,
        cal: Calendar
    ) {
        var cursor = startMs
        while (cursor < endMs) {
            cal.timeInMillis = cursor
            val hour = cal.get(Calendar.HOUR_OF_DAY)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            cal.add(Calendar.HOUR_OF_DAY, 1)
            val nextHourStart = cal.timeInMillis
            val segmentEnd = minOf(endMs, nextHourStart)
            val segmentDuration = (segmentEnd - cursor).coerceAtLeast(0L)
            if (segmentDuration > 0L) {
                hourMap[hour] = (hourMap[hour] ?: 0L) + segmentDuration
            }
            cursor = if (segmentEnd > cursor) segmentEnd else endMs
        }
    }

    fun calculateProductiveHour(
        hourUsageMap: Map<Int, Long>,
        activeWindowStart: Int = 8,
        activeWindowEnd: Int = 21,
        currentHour: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    ): Int {
        val validHours = when {
            currentHour < activeWindowStart -> (0..currentHour.coerceAtLeast(0)).toList()
            currentHour in activeWindowStart..activeWindowEnd -> (activeWindowStart..currentHour).toList()
            else -> (activeWindowStart..activeWindowEnd).toList()
        }
        if (validHours.isEmpty()) return currentHour.coerceIn(0, 23)

        return validHours.minByOrNull { hour ->
            hourUsageMap[hour] ?: 0L
        } ?: validHours.first()
    }

    fun calculateMetrics(
        eventsList: List<UsageEvents.Event>,
        startTimeMs: Long,
        isEligibleApp: (String) -> Boolean = { true },
        evalCurrentTime: Long? = null,
        currentHour: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
        endTimeMs: Long? = null,
        isLiveDay: Boolean = true
    ): MetricsResult {
        val models = eventsList.map {
            UsageEventModel(
                packageName = it.packageName,
                eventType = it.eventType,
                timeStamp = it.timeStamp
            )
        }
        return calculateMetricsFromModels(
            eventsList = models,
            startTimeMs = startTimeMs,
            isEligibleApp = isEligibleApp,
            evalCurrentTime = evalCurrentTime,
            currentHour = currentHour,
            endTimeMs = endTimeMs,
            isLiveDay = isLiveDay
        )
    }

    fun calculateMetricsFromModels(
        eventsList: List<UsageEventModel>,
        startTimeMs: Long,
        isEligibleApp: (String) -> Boolean = { true },
        evalCurrentTime: Long? = null,
        currentHour: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
        endTimeMs: Long? = null,
        isLiveDay: Boolean = true
    ): MetricsResult {
        var unlocks = 0
        var longestSessionMs = 0L
        var longestSessionAppPackage: String? = null
        var longestSessionStartTimeMs = 0L
        var longestSessionEndTimeMs = 0L
        val hourUsageMap = mutableMapOf<Int, Long>()
        val appUsageMap = mutableMapOf<String, Long>()
        val appSessionCountMap = mutableMapOf<String, Int>()
        val appLongestSessionMap = mutableMapOf<String, Long>()
        val sharedCal = Calendar.getInstance()

        var currentApp: String? = null
        var sessionStartTime: Long = 0L
        var pendingPauseTime: Long? = null

        fun recordSession(app: String, rawStart: Long, rawEnd: Long) {
            val start = maxOf(rawStart, startTimeMs)
            val end = if (endTimeMs != null) minOf(rawEnd, endTimeMs) else rawEnd
            if (end <= start || !isEligibleApp(app)) return
            val duration = end - start

            // Ignore corrupted sessions longer than 12 hours
            if (duration > MAX_SESSION_DURATION_MS) return

            appUsageMap[app] = (appUsageMap[app] ?: 0L) + duration
            appSessionCountMap[app] = (appSessionCountMap[app] ?: 0) + 1
            appLongestSessionMap[app] = maxOf(appLongestSessionMap[app] ?: 0L, duration)

            if (duration > longestSessionMs) {
                longestSessionMs = duration
                longestSessionAppPackage = app
                longestSessionStartTimeMs = start
                longestSessionEndTimeMs = end
            }

            distributeSessionAcrossHours(start, end, hourUsageMap, sharedCal)
        }

        fun closeCurrentSession(endTime: Long) {
            val app = currentApp ?: return
            val start = sessionStartTime
            if (endTime > start) {
                recordSession(app, start, endTime)
            }
            currentApp = null
            sessionStartTime = 0L
            pendingPauseTime = null
        }

        for (event in eventsList) {
            when (event.eventType) {
                // Keyguard hidden / device unlocked
                18 -> {
                    val withinUpperBound = endTimeMs == null || event.timeStamp <= endTimeMs
                    if (event.timeStamp >= startTimeMs && withinUpperBound) {
                        unlocks++
                    }
                }

                // Foreground Activity Resumed / Move to Foreground
                1 -> {
                    val pkg = event.packageName
                    if (pkg == currentApp) {
                        val pauseTs = pendingPauseTime
                        if (pauseTs != null && (event.timeStamp - pauseTs) > MAX_MERGEABLE_PAUSE_MS) {
                            closeCurrentSession(pauseTs)
                            currentApp = pkg
                            sessionStartTime = event.timeStamp
                            pendingPauseTime = null
                        } else {
                            // Brief pause within threshold - merge into same session
                            pendingPauseTime = null
                        }
                    } else {
                        // Transitioning to a different app
                        val effectiveEndTime = pendingPauseTime ?: event.timeStamp
                        closeCurrentSession(effectiveEndTime)

                        currentApp = pkg
                        sessionStartTime = event.timeStamp
                        pendingPauseTime = null
                    }
                }

                // Activity Paused / Move to Background
                2 -> {
                    if (event.packageName == currentApp) {
                        pendingPauseTime = event.timeStamp
                    }
                }

                // Screen turned off, device locked, or shutdown
                16, 17, 26 -> {
                    val effectiveEndTime = pendingPauseTime ?: event.timeStamp
                    closeCurrentSession(effectiveEndTime)
                }
            }
        }

        // Close any trailing session
        if (currentApp != null) {
            val pauseTs = pendingPauseTime
            if (pauseTs != null) {
                closeCurrentSession(pauseTs)
            } else if (isLiveDay) {
                val currentTime = evalCurrentTime ?: System.currentTimeMillis()
                closeCurrentSession(currentTime)
            } else {
                // Orphaned session in a historical day without closing event: discard instead of inflating to 23:59:59
                currentApp = null
                sessionStartTime = 0L
                pendingPauseTime = null
            }
        }

        val peakHour = hourUsageMap.maxByOrNull { it.value }?.key ?: 0
        val productiveHour = calculateProductiveHour(hourUsageMap, currentHour = currentHour)
        val totalSessions = appSessionCountMap.values.sum()

        return MetricsResult(
            totalUnlocks = unlocks,
            longestSessionMs = longestSessionMs,
            longestSessionAppPackage = longestSessionAppPackage,
            peakHour = peakHour,
            productiveHour = productiveHour,
            totalSessions = totalSessions,
            appUsageMap = appUsageMap,
            appSessionCountMap = appSessionCountMap,
            appLongestSessionMap = appLongestSessionMap,
            longestSessionStartTimeMs = longestSessionStartTimeMs,
            longestSessionEndTimeMs = longestSessionEndTimeMs
        )
    }

    fun calculateAppHourlyUsage(
        eventsList: List<UsageEvents.Event>,
        targetPackage: String
    ): Map<Int, Long> {
        val models = eventsList.map {
            UsageEventModel(
                packageName = it.packageName,
                eventType = it.eventType,
                timeStamp = it.timeStamp
            )
        }
        return calculateAppHourlyUsageFromModels(models, targetPackage)
    }

    fun calculateAppHourlyUsageFromModels(
        eventsList: List<UsageEventModel>,
        targetPackage: String,
        evalCurrentTime: Long? = null,
        startTimeMs: Long = 0L,
        endTimeMs: Long? = null,
        isLiveDay: Boolean = true
    ): Map<Int, Long> {
        val hourlyMap = (0..23).associateWith { 0L }.toMutableMap()
        val sharedCal = Calendar.getInstance()
        val sessions = extractAppSessionsFromModels(
            eventsList = eventsList,
            targetPackage = targetPackage,
            startTimeMs = startTimeMs,
            endTimeMs = endTimeMs,
            evalCurrentTime = evalCurrentTime,
            isLiveDay = isLiveDay
        )
        for (session in sessions) {
            distributeSessionAcrossHours(session.startTimeMs, session.endTimeMs, hourlyMap, sharedCal)
        }
        return hourlyMap
    }

    fun extractAppSessionsFromModels(
        eventsList: List<UsageEventModel>,
        targetPackage: String,
        appName: String = "",
        startTimeMs: Long = 0L,
        endTimeMs: Long? = null,
        evalCurrentTime: Long? = null,
        isLiveDay: Boolean = true
    ): List<Session> {
        val sessions = mutableListOf<Session>()
        var currentApp: String? = null
        var sessionStartTime: Long = 0L
        var pendingPauseTime: Long? = null

        fun closeSession(rawEndTime: Long) {
            if (currentApp == targetPackage) {
                val start = maxOf(sessionStartTime, startTimeMs)
                val end = if (endTimeMs != null) minOf(rawEndTime, endTimeMs) else rawEndTime
                val duration = end - start
                if (duration in 1L..MAX_SESSION_DURATION_MS) {
                    sessions.add(
                        Session(
                            packageName = targetPackage,
                            appName = appName,
                            startTimeMs = start,
                            endTimeMs = end,
                            durationMs = duration
                        )
                    )
                }
            }
            currentApp = null
            sessionStartTime = 0L
            pendingPauseTime = null
        }

        for (event in eventsList) {
            when (event.eventType) {
                1 -> { // Resumed
                    val pkg = event.packageName
                    if (pkg == currentApp) {
                        val pauseTs = pendingPauseTime
                        if (pauseTs != null && (event.timeStamp - pauseTs) > MAX_MERGEABLE_PAUSE_MS) {
                            closeSession(pauseTs)
                            currentApp = pkg
                            sessionStartTime = event.timeStamp
                            pendingPauseTime = null
                        } else {
                            pendingPauseTime = null
                        }
                    } else {
                        val effectiveEndTime = pendingPauseTime ?: event.timeStamp
                        closeSession(effectiveEndTime)

                        currentApp = pkg
                        sessionStartTime = event.timeStamp
                        pendingPauseTime = null
                    }
                }
                2 -> { // Paused
                    if (event.packageName == currentApp) {
                        pendingPauseTime = event.timeStamp
                    }
                }
                16, 17, 26 -> { // Screen off, lock, shutdown
                    val effectiveEndTime = pendingPauseTime ?: event.timeStamp
                    closeSession(effectiveEndTime)
                }
            }
        }

        if (currentApp == targetPackage) {
            val pauseTs = pendingPauseTime
            if (pauseTs != null) {
                closeSession(pauseTs)
            } else if (isLiveDay) {
                val currentTime = evalCurrentTime ?: System.currentTimeMillis()
                closeSession(currentTime)
            }
        }

        return sessions
    }
}
