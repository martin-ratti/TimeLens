package com.timelens.app.data.backup

import com.timelens.app.domain.model.AppCategory
import com.timelens.app.domain.model.AppUsageInfo
import com.timelens.app.domain.model.DaySummary
import com.timelens.app.domain.model.Session
import com.timelens.app.domain.model.ThemeMode
import java.time.LocalDate

data class BackupPreferences(
    val dailyGoalHours: Int = 6,
    val notificationsEnabled: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val summaryHour: Int = 22,
    val summaryMinute: Int = 0,
    val quietHoursEnabled: Boolean = true,
    val quietStartHour: Int = 23,
    val quietEndHour: Int = 8,
    val appLimits: Map<String, Int> = emptyMap(),
    val customCategories: Map<String, AppCategory> = emptyMap(),
    val ignoredPackages: Set<String> = emptySet()
)

data class TimeLensBackupPayload(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val exportedAtIso: String,
    val preferences: BackupPreferences,
    val days: List<DaySummary>
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

data class BackupRestoreSummary(
    val restoredDays: Int,
    val restoredLimits: Int,
    val restoredCategories: Int,
    val restoredIgnored: Int
)

/**
 * Serializador y parser JSON estricto en Kotlin puro para evitar dependencias
 * externas y stubs de `org.json` en tests unitarios JVM.
 */
object LocalBackupSerializer {

    fun encode(payload: TimeLensBackupPayload): String {
        val sb = StringBuilder(2048)
        sb.append("{\n")
        sb.append("  \"schemaVersion\": ").append(payload.schemaVersion).append(",\n")
        sb.append("  \"exportedAtIso\": ").append(quote(payload.exportedAtIso)).append(",\n")
        sb.append("  \"preferences\": ")
        appendPreferences(sb, payload.preferences)
        sb.append(",\n")
        sb.append("  \"days\": [")
        if (payload.days.isNotEmpty()) {
            sb.append('\n')
            payload.days.forEachIndexed { index, day ->
                appendDay(sb, day)
                if (index < payload.days.lastIndex) sb.append(',')
                sb.append('\n')
            }
            sb.append("  ")
        }
        sb.append("]\n")
        sb.append("}")
        return sb.toString()
    }

    fun decode(rawJson: String): Result<TimeLensBackupPayload> = runCatching {
        val parsed = JsonParser(rawJson).parseValue() as? Map<*, *>
            ?: error("El archivo de respaldo no es un objeto JSON válido")

        val schemaVersion = (parsed["schemaVersion"] as? Number)?.toInt()
            ?: error("Falta schemaVersion en el respaldo")
        require(schemaVersion == TimeLensBackupPayload.CURRENT_SCHEMA_VERSION) {
            "Versión de respaldo no soportada: $schemaVersion"
        }

        val exportedAtIso = parsed["exportedAtIso"] as? String ?: ""
        val prefsMap = parsed["preferences"] as? Map<*, *>
            ?: error("Falta la sección preferences")

        val themeMode = (prefsMap["themeMode"] as? String)
            ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
            ?: ThemeMode.DARK

        val limitsMap = (prefsMap["appLimits"] as? Map<*, *>).orEmpty()
            .mapNotNull { (k, v) ->
                val pkg = k as? String
                val mins = (v as? Number)?.toInt()
                if (!pkg.isNullOrBlank() && mins != null && mins > 0) pkg to mins else null
            }.toMap()

        val categoriesMap = (prefsMap["customCategories"] as? Map<*, *>).orEmpty()
            .mapNotNull { (k, v) ->
                val pkg = k as? String
                val cat = (v as? String)?.let { runCatching { AppCategory.valueOf(it) }.getOrNull() }
                if (!pkg.isNullOrBlank() && cat != null) pkg to cat else null
            }.toMap()

        val ignoredSet = (prefsMap["ignoredPackages"] as? List<*>).orEmpty()
            .mapNotNull { (it as? String)?.trim()?.takeIf { pkg -> pkg.isNotEmpty() } }
            .toSet()

        val preferences = BackupPreferences(
            dailyGoalHours = ((prefsMap["dailyGoalHours"] as? Number)?.toInt() ?: 6).coerceIn(1, 24),
            notificationsEnabled = prefsMap["notificationsEnabled"] as? Boolean ?: true,
            themeMode = themeMode,
            summaryHour = ((prefsMap["summaryHour"] as? Number)?.toInt() ?: 22).coerceIn(0, 23),
            summaryMinute = ((prefsMap["summaryMinute"] as? Number)?.toInt() ?: 0).coerceIn(0, 59),
            quietHoursEnabled = prefsMap["quietHoursEnabled"] as? Boolean ?: true,
            quietStartHour = ((prefsMap["quietStartHour"] as? Number)?.toInt() ?: 23).coerceIn(0, 23),
            quietEndHour = ((prefsMap["quietEndHour"] as? Number)?.toInt() ?: 8).coerceIn(0, 23),
            appLimits = limitsMap,
            customCategories = categoriesMap,
            ignoredPackages = ignoredSet
        )

        val daysRaw = parsed["days"] as? List<*> ?: emptyList<Any>()
        val days = daysRaw.map { item ->
            val dayObj = item as? Map<*, *> ?: error("Registro diario inválido en el respaldo")
            parseDay(dayObj)
        }

        TimeLensBackupPayload(
            schemaVersion = schemaVersion,
            exportedAtIso = exportedAtIso,
            preferences = preferences,
            days = days
        )
    }

    private fun parseDay(dayObj: Map<*, *>): DaySummary {
        val dateStr = dayObj["date"] as? String ?: error("Falta fecha en registro diario")
        val date = LocalDate.parse(dateStr)
        val totalScreenTimeMs = ((dayObj["totalScreenTimeMs"] as? Number)?.toLong() ?: 0L).coerceAtLeast(0L)
        val totalUnlocks = ((dayObj["totalUnlocks"] as? Number)?.toInt() ?: 0).coerceAtLeast(0)
        val peakHour = ((dayObj["peakHour"] as? Number)?.toInt() ?: 0).coerceIn(0, 23)
        val productiveHour = ((dayObj["productiveHour"] as? Number)?.toInt() ?: 9).coerceIn(0, 23)
        val totalSessions = ((dayObj["totalSessions"] as? Number)?.toInt() ?: 0).coerceAtLeast(0)

        val topAppsRaw = dayObj["topApps"] as? List<*> ?: emptyList<Any>()
        val topApps = topAppsRaw.mapNotNull { entry ->
            val appObj = entry as? Map<*, *> ?: return@mapNotNull null
            val pkg = (appObj["packageName"] as? String)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val appName = (appObj["appName"] as? String)?.takeIf { it.isNotBlank() } ?: pkg
            val timeMs = ((appObj["totalTimeMs"] as? Number)?.toLong() ?: 0L).coerceAtLeast(0L)
            val sessions = ((appObj["sessionCount"] as? Number)?.toInt() ?: 0).coerceAtLeast(0)
            val longestMs = ((appObj["longestSessionMs"] as? Number)?.toLong() ?: 0L).coerceAtLeast(0L)
            val category = (appObj["category"] as? String)?.let {
                runCatching { AppCategory.valueOf(it) }.getOrNull()
            }
            AppUsageInfo(
                packageName = pkg,
                appName = appName,
                icon = null,
                totalTimeMs = timeMs,
                sessionCount = sessions,
                longestSessionMs = longestMs,
                category = category
            )
        }

        val longestObj = dayObj["longestSession"] as? Map<*, *>
        val longestSession = longestObj?.let { obj ->
            val pkg = (obj["packageName"] as? String)?.takeIf { it.isNotBlank() } ?: return@let null
            val appName = obj["appName"] as? String ?: pkg
            val durationMs = ((obj["durationMs"] as? Number)?.toLong() ?: 0L).coerceAtLeast(0L)
            Session(
                packageName = pkg,
                appName = appName,
                startTimeMs = 0L,
                endTimeMs = durationMs,
                durationMs = durationMs
            )
        }

        return DaySummary(
            date = date,
            totalScreenTimeMs = totalScreenTimeMs,
            totalUnlocks = totalUnlocks,
            topApps = topApps,
            longestSession = longestSession,
            peakHour = peakHour,
            productiveHour = productiveHour,
            totalSessions = totalSessions
        )
    }

    private fun appendPreferences(sb: StringBuilder, prefs: BackupPreferences) {
        sb.append("{\n")
        sb.append("    \"dailyGoalHours\": ").append(prefs.dailyGoalHours).append(",\n")
        sb.append("    \"notificationsEnabled\": ").append(prefs.notificationsEnabled).append(",\n")
        sb.append("    \"themeMode\": ").append(quote(prefs.themeMode.name)).append(",\n")
        sb.append("    \"summaryHour\": ").append(prefs.summaryHour).append(",\n")
        sb.append("    \"summaryMinute\": ").append(prefs.summaryMinute).append(",\n")
        sb.append("    \"quietHoursEnabled\": ").append(prefs.quietHoursEnabled).append(",\n")
        sb.append("    \"quietStartHour\": ").append(prefs.quietStartHour).append(",\n")
        sb.append("    \"quietEndHour\": ").append(prefs.quietEndHour).append(",\n")

        sb.append("    \"appLimits\": {")
        if (prefs.appLimits.isNotEmpty()) {
            val entries = prefs.appLimits.entries.sortedBy { it.key }
            entries.forEachIndexed { idx, (pkg, mins) ->
                sb.append(quote(pkg)).append(": ").append(mins)
                if (idx < entries.lastIndex) sb.append(", ")
            }
        }
        sb.append("},\n")

        sb.append("    \"customCategories\": {")
        if (prefs.customCategories.isNotEmpty()) {
            val entries = prefs.customCategories.entries.sortedBy { it.key }
            entries.forEachIndexed { idx, (pkg, cat) ->
                sb.append(quote(pkg)).append(": ").append(quote(cat.name))
                if (idx < entries.lastIndex) sb.append(", ")
            }
        }
        sb.append("},\n")

        sb.append("    \"ignoredPackages\": [")
        if (prefs.ignoredPackages.isNotEmpty()) {
            val list = prefs.ignoredPackages.sorted()
            list.forEachIndexed { idx, pkg ->
                sb.append(quote(pkg))
                if (idx < list.lastIndex) sb.append(", ")
            }
        }
        sb.append("]\n")
        sb.append("  }")
    }

    private fun appendDay(sb: StringBuilder, day: DaySummary) {
        sb.append("    {\n")
        sb.append("      \"date\": ").append(quote(day.date.toString())).append(",\n")
        sb.append("      \"totalScreenTimeMs\": ").append(day.totalScreenTimeMs).append(",\n")
        sb.append("      \"totalUnlocks\": ").append(day.totalUnlocks).append(",\n")
        sb.append("      \"peakHour\": ").append(day.peakHour).append(",\n")
        sb.append("      \"productiveHour\": ").append(day.productiveHour).append(",\n")
        sb.append("      \"totalSessions\": ").append(day.totalSessions).append(",\n")

        val longest = day.longestSession
        if (longest != null && longest.packageName.isNotBlank()) {
            sb.append("      \"longestSession\": {")
                .append("\"packageName\": ").append(quote(longest.packageName)).append(", ")
                .append("\"appName\": ").append(quote(longest.appName)).append(", ")
                .append("\"durationMs\": ").append(longest.durationMs)
                .append("},\n")
        } else {
            sb.append("      \"longestSession\": null,\n")
        }

        sb.append("      \"topApps\": [")
        day.topApps.forEachIndexed { idx, app ->
            sb.append("{")
                .append("\"packageName\": ").append(quote(app.packageName)).append(", ")
                .append("\"appName\": ").append(quote(app.appName)).append(", ")
                .append("\"totalTimeMs\": ").append(app.totalTimeMs).append(", ")
                .append("\"sessionCount\": ").append(app.sessionCount).append(", ")
                .append("\"longestSessionMs\": ").append(app.longestSessionMs).append(", ")
                .append("\"category\": ").append(app.category?.let { quote(it.name) } ?: "null")
                .append("}")
            if (idx < day.topApps.lastIndex) sb.append(", ")
        }
        sb.append("]\n")
        sb.append("    }")
    }

    private fun quote(value: String): String {
        val sb = StringBuilder(value.length + 2)
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> if (ch.code < 0x20) {
                    sb.append("\\u%04x".format(ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }

    private class JsonParser(private val input: String) {
        private var pos = 0

        fun parseValue(): Any? {
            skipWhitespace()
            if (pos >= input.length) error("JSON incompleto en posición $pos")
            return when (val ch = input[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't', 'f' -> parseBoolean()
                'n' -> parseNull()
                '-', in '0'..'9' -> parseNumber()
                else -> error("Carácter inesperado '$ch' en posición $pos")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            pos++ // '{'
            skipWhitespace()
            val map = LinkedHashMap<String, Any?>()
            if (peek('}')) {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                if (!peek('"')) error("Se esperaba clave string en posición $pos")
                val key = parseString()
                skipWhitespace()
                expect(':')
                val value = parseValue()
                map[key] = value
                skipWhitespace()
                when {
                    peek(',') -> pos++
                    peek('}') -> {
                        pos++
                        return map
                    }
                    else -> error("Se esperaba ',' o '}' en posición $pos")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            pos++ // '['
            skipWhitespace()
            val list = ArrayList<Any?>()
            if (peek(']')) {
                pos++
                return list
            }
            while (true) {
                list.add(parseValue())
                skipWhitespace()
                when {
                    peek(',') -> pos++
                    peek(']') -> {
                        pos++
                        return list
                    }
                    else -> error("Se esperaba ',' o ']' en posición $pos")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < input.length) {
                val ch = input[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= input.length) error("Escape incompleto")
                        when (val esc = input[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > input.length) error("Unicode escape incompleto")
                                val hex = input.substring(pos, pos + 4)
                                sb.append(hex.toInt(16).toChar())
                                pos += 4
                            }
                            else -> error("Escape inválido \\$esc")
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            error("String sin cierre")
        }

        private fun parseBoolean(): Boolean {
            return if (input.startsWith("true", pos)) {
                pos += 4
                true
            } else if (input.startsWith("false", pos)) {
                pos += 5
                false
            } else {
                error("Booleano inválido en posición $pos")
            }
        }

        private fun parseNull(): Any? {
            if (input.startsWith("null", pos)) {
                pos += 4
                return null
            }
            error("Literal inválido en posición $pos")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (peek('-')) pos++
            while (pos < input.length && input[pos] in '0'..'9') pos++
            var isDecimal = false
            if (pos < input.length && input[pos] == '.') {
                isDecimal = true
                pos++
                while (pos < input.length && input[pos] in '0'..'9') pos++
            }
            if (pos < input.length && (input[pos] == 'e' || input[pos] == 'E')) {
                isDecimal = true
                pos++
                if (pos < input.length && (input[pos] == '+' || input[pos] == '-')) pos++
                while (pos < input.length && input[pos] in '0'..'9') pos++
            }
            val raw = input.substring(start, pos)
            return if (isDecimal) raw.toDouble() else raw.toLong()
        }

        private fun skipWhitespace() {
            while (pos < input.length && input[pos].isWhitespace()) pos++
        }

        private fun peek(expected: Char): Boolean = pos < input.length && input[pos] == expected

        private fun expect(expected: Char) {
            if (pos >= input.length || input[pos] != expected) {
                error("Se esperaba '$expected' en posición $pos")
            }
            pos++
        }
    }
}
