package com.timelens.app.presentation.screens.home

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.timelens.app.domain.model.AppCategory
import com.timelens.app.domain.model.DaySummary
import com.timelens.app.domain.model.WellnessReport
import com.timelens.app.presentation.components.*
import com.timelens.app.presentation.navigation.DebriefOpenMode
import com.timelens.app.presentation.theme.*
import com.timelens.app.util.TimeFormatter
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    onAppClick: (String) -> Unit = {},
    onNavigateToSettings: () -> Unit = {},
    debriefOpenMode: DebriefOpenMode = DebriefOpenMode.NONE,
    onDismissDebrief: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current

    var resumeTick by remember { mutableIntStateOf(0) }
    val currentHour = remember(resumeTick) { LocalTime.now().hour }
    val isNightHour = currentHour >= 21 || currentHour < 5

    var showDebriefSheet by rememberSaveable { mutableStateOf(false) }
    var isNightDebrief by rememberSaveable { mutableStateOf(false) }
    var showLimitsSheet by rememberSaveable { mutableStateOf(false) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        resumeTick++
        when (uiState) {
            is HomeUiState.Success -> viewModel.refresh(showIndicator = false)
            is HomeUiState.MissingPermission -> viewModel.loadData()
            else -> {}
        }
    }

    LaunchedEffect(debriefOpenMode) {
        when (debriefOpenMode) {
            DebriefOpenMode.NIGHT -> {
                viewModel.refresh(showIndicator = false)
                isNightDebrief = true
                showDebriefSheet = true
            }
            DebriefOpenMode.AUTO -> {
                viewModel.refresh(showIndicator = false)
                isNightDebrief = isNightHour
                showDebriefSheet = true
            }
            DebriefOpenMode.NONE -> Unit
        }
    }

    val onShareReport: () -> Unit = {
        val state = uiState as? HomeUiState.Success
        val activeReport = if (isNightDebrief) (state?.nightWellnessReport ?: state?.wellnessReport) else state?.wellnessReport
        if (state != null && activeReport != null) {
            val dateFormatted = state.summary.date.format(
                DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", Locale("es", "ES"))
            ).replaceFirstChar { it.uppercase() }
            val shareHeader = if (isNightDebrief) "🌙 Cierre de Bienestar TimeLens" else "📊 Diagnóstico de Hábitos TimeLens"
            val shareText = buildString {
                append("$shareHeader — $dateFormatted\n\n")
                append("⏱️ Tiempo de pantalla: ${TimeFormatter.formatMillisToShort(state.summary.totalScreenTimeMs)} / Límite: ${state.dailyGoalHours}h (${state.comparisonText})\n")
                append("🌱 Score de Bienestar: ${activeReport.overallScore}/100 (${activeReport.overallStatus})\n")
                append("🔓 Desbloqueos: ${state.summary.totalUnlocks} veces\n")
                append("💡 Consejo destacado: ${activeReport.primaryInsight.title}: ${activeReport.primaryInsight.actionTip}\n\n")
                append("Seguimiento consciente con #TimeLens")
            }
            val sendIntent = Intent().apply {
                action = Intent.ACTION_SEND
                putExtra(Intent.EXTRA_TEXT, shareText)
                type = "text/plain"
            }
            context.startActivity(Intent.createChooser(sendIntent, "Compartir reporte"))
        }
    }

    val todaySubtitle = remember(resumeTick) {
        LocalDate.now().format(
            DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", Locale("es", "ES"))
        ).replaceFirstChar { it.uppercase() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(NeonBlue.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.RemoveRedEye,
                                contentDescription = null,
                                tint = NeonBlue,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "TimeLens",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = todaySubtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = {
                        isNightDebrief = isNightHour
                        showDebriefSheet = true
                    }) {
                        Icon(
                            imageVector = if (isNightHour) Icons.Outlined.Bedtime else Icons.Outlined.Insights,
                            contentDescription = if (isNightHour) "Cierre del Día" else "Diagnóstico del Día",
                            tint = if (isNightHour) NeonPurple else NeonCyan
                        )
                    }
                    IconButton(onClick = onNavigateToSettings) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "Ajustes"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.primary
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (val state = uiState) {
                is HomeUiState.Loading -> {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = NeonBlue
                    )
                }
                is HomeUiState.MissingPermission -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(NeonRed.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = null,
                                tint = NeonRed,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(20.dp))
                        Text(
                            text = "Permiso de acceso a uso requerido",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Se necesita permiso de acceso a uso para analizar tus sesiones y mostrar tus métricas locales.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(24.dp))
                        Button(
                            onClick = {
                                try {
                                    context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                                } catch (e: android.content.ActivityNotFoundException) {
                                    runCatching {
                                        context.startActivity(Intent(Settings.ACTION_SETTINGS))
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NeonBlue,
                                contentColor = DarkBackground
                            ),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Conceder permiso en Ajustes", fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        TextButton(onClick = { viewModel.loadData() }) {
                            Text("Ya lo activé • Actualizar", color = NeonBlue)
                        }
                    }
                }
                is HomeUiState.Error -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = null,
                            tint = NeonRed,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Error: ${state.message}",
                            color = NeonRed,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        OutlinedButton(
                            onClick = { viewModel.loadData() },
                            border = BorderStroke(1.dp, NeonBlue.copy(alpha = 0.5f))
                        ) {
                            Text("Reintentar", color = NeonBlue)
                        }
                    }
                }
                is HomeUiState.Success -> {
                    val pullRefreshState = rememberPullToRefreshState()
                    PullToRefreshBox(
                        isRefreshing = isRefreshing,
                        onRefresh = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            viewModel.refresh(showIndicator = true)
                        },
                        state = pullRefreshState,
                        modifier = Modifier.fillMaxSize(),
                        indicator = {
                            PullToRefreshDefaults.Indicator(
                                state = pullRefreshState,
                                isRefreshing = isRefreshing,
                                modifier = Modifier.align(Alignment.TopCenter),
                                color = NeonBlue
                            )
                        }
                    ) {
                        HomeContent(
                            summary = state.summary,
                            comparisonText = state.comparisonText,
                            dailyGoalHours = state.dailyGoalHours,
                            wellnessReport = state.wellnessReport,
                            appLimits = state.appLimits,
                            isNightHour = isNightHour,
                            onAppClick = onAppClick,
                            onOpenLimitsPanel = { showLimitsSheet = true },
                            onNavigateToSummary = {
                                isNightDebrief = isNightHour
                                showDebriefSheet = true
                            }
                        )
                    }
                }
            }
        }

        if (showDebriefSheet && uiState is HomeUiState.Success) {
            val success = uiState as HomeUiState.Success
            val activeReport = if (isNightDebrief) (success.nightWellnessReport ?: success.wellnessReport) else success.wellnessReport
            if (activeReport != null) {
                DailyDebriefBottomSheet(
                    report = activeReport,
                    summary = success.summary,
                    comparisonText = success.comparisonText,
                    dailyGoalHours = success.dailyGoalHours,
                    isNightReview = isNightDebrief,
                    onDismiss = {
                        showDebriefSheet = false
                        onDismissDebrief()
                    },
                    onShare = onShareReport
                )
            }
        }

        if (showLimitsSheet && uiState is HomeUiState.Success) {
            val success = uiState as HomeUiState.Success
            ActiveLimitsBottomSheet(
                appLimits = success.appLimits,
                todayApps = success.summary.topApps,
                onAppClick = { pkg ->
                    showLimitsSheet = false
                    onAppClick(pkg)
                },
                onRemoveLimit = { pkg -> viewModel.removeAppLimit(pkg) },
                onDismiss = { showLimitsSheet = false }
            )
        }
    }
}

@Composable
fun HomeContent(
    summary: DaySummary,
    comparisonText: String,
    dailyGoalHours: Int = 6,
    wellnessReport: WellnessReport? = null,
    appLimits: Map<String, Int> = emptyMap(),
    isNightHour: Boolean = false,
    onAppClick: (String) -> Unit = {},
    onOpenLimitsPanel: () -> Unit = {},
    onNavigateToSummary: () -> Unit = {}
) {
    val dailyGoalMs = dailyGoalHours * 60 * 60 * 1000L
    val progress = if (dailyGoalMs > 0L) {
        (summary.totalScreenTimeMs.toFloat() / dailyGoalMs).coerceIn(0f, 1f)
    } else {
        0f
    }

    val categoryUsage = remember(summary.topApps) {
        summary.topApps
            .groupBy { it.category ?: AppCategory.OTHER }
            .mapValues { entry -> entry.value.sumOf { it.totalTimeMs } }
            .toList()
            .sortedByDescending { it.second }
    }

    var selectedCategory by rememberSaveable { mutableStateOf<AppCategory?>(null) }

    val filteredApps = remember(summary.topApps, selectedCategory) {
        if (selectedCategory == null) {
            summary.topApps
        } else {
            summary.topApps.filter { (it.category ?: AppCategory.OTHER) == selectedCategory }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item(key = "hero_progress", contentType = "hero") {
            CircularProgressCard(
                totalTimeText = TimeFormatter.formatMillisToShort(summary.totalScreenTimeMs),
                progress = progress,
                comparisonText = comparisonText,
                goalHours = dailyGoalHours,
                usedMillis = summary.totalScreenTimeMs
            )
        }

        item(key = "stats_row_1", contentType = "stat_row") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatCard(
                    icon = Icons.Outlined.LockOpen,
                    title = "Desbloqueos",
                    value = summary.totalUnlocks.toString(),
                    subtitle = "hoy",
                    accentColor = NeonOrange,
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    icon = Icons.Outlined.Timer,
                    title = "Sesión máx.",
                    value = summary.longestSession?.durationMs?.let { TimeFormatter.formatMillisToShort(it) } ?: "0m",
                    subtitle = summary.longestSession?.appName ?: "Sin uso",
                    accentColor = NeonPurple,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item(key = "stats_row_2", contentType = "stat_row") {
            val hasUsage = summary.totalScreenTimeMs > 0L
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatCard(
                    icon = Icons.Outlined.Schedule,
                    title = "Horario pico",
                    value = if (hasUsage) TimeFormatter.getTimeOfDayLabel(summary.peakHour) else "Sin datos",
                    subtitle = if (hasUsage) String.format(Locale.getDefault(), "%02d:00", summary.peakHour) else "--:--",
                    accentColor = NeonBlue,
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    icon = Icons.Outlined.CenterFocusStrong,
                    title = "Más productivo",
                    value = TimeFormatter.getTimeOfDayLabel(summary.productiveHour),
                    subtitle = String.format(Locale.getDefault(), "%02d:00", summary.productiveHour),
                    accentColor = NeonGreen,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (wellnessReport != null) {
            item(key = "wellness_summary", contentType = "wellness") {
                WellnessSummaryCard(
                    report = wellnessReport,
                    isNightHour = isNightHour,
                    onViewFullSummary = onNavigateToSummary
                )
            }
        }

        if (appLimits.isNotEmpty()) {
            item(key = "active_limits_strip", contentType = "limits_strip") {
                ActiveLimitsSummaryBanner(
                    appLimits = appLimits,
                    todayApps = summary.topApps,
                    onClick = onOpenLimitsPanel
                )
            }
        }

        if (categoryUsage.isNotEmpty()) {
            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Category,
                        contentDescription = null,
                        tint = NeonPurple,
                        modifier = Modifier.size(24.dp)
                    )
                    Text(
                        text = "Categorías",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item(key = "all_categories") {
                        val isSelected = selectedCategory == null
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) NeonBlue.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant,
                            border = if (isSelected) BorderStroke(1.dp, NeonBlue) else null,
                            modifier = Modifier
                                .padding(vertical = 4.dp)
                                .clickable { selectedCategory = null }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Todas",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isSelected) NeonBlue else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${summary.topApps.size}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isSelected) NeonBlue.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                )
                            }
                        }
                    }

                    items(items = categoryUsage, key = { it.first.name }) { (category, timeMs) ->
                        val isSelected = selectedCategory == category
                        val catColor = when (category) {
                            AppCategory.SOCIAL -> NeonPurple
                            AppCategory.ENTERTAINMENT -> NeonOrange
                            AppCategory.PRODUCTIVITY -> NeonBlue
                            AppCategory.GAMING -> NeonGreen
                            AppCategory.COMMUNICATION -> NeonCyan
                            else -> MaterialTheme.colorScheme.primary
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) catColor.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant,
                            border = if (isSelected) BorderStroke(1.dp, catColor) else null,
                            modifier = Modifier
                                .padding(vertical = 4.dp)
                                .clickable {
                                    selectedCategory = if (selectedCategory == category) null else category
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(catColor)
                                )
                                Text(
                                    text = category.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isSelected) catColor else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = TimeFormatter.formatMillisToShort(timeMs),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isSelected) catColor.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.BarChart,
                    contentDescription = null,
                    tint = NeonBlue,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = if (selectedCategory != null) "Apps: ${selectedCategory?.displayName}" else "Apps más usadas",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        if (filteredApps.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No hay aplicaciones en esta categoría hoy.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                }
            }
        } else {
            itemsIndexed(
                items = filteredApps,
                key = { _, app -> app.packageName },
                contentType = { _, _ -> "app_usage_card" }
            ) { index, appInfo ->
                val appProgress = if (summary.totalScreenTimeMs > 0L) {
                    (appInfo.totalTimeMs.toFloat() / summary.totalScreenTimeMs).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val catAccent = when (appInfo.category) {
                    AppCategory.PRODUCTIVITY -> NeonGreen
                    AppCategory.SOCIAL -> NeonPurple
                    AppCategory.ENTERTAINMENT -> NeonOrange
                    AppCategory.COMMUNICATION -> NeonCyan
                    AppCategory.GAMING -> NeonRed
                    AppCategory.EDUCATION -> NeonBlue
                    else -> NeonBlue
                }
                val longestSessionFormatted = if (appInfo.longestSessionMs > 0L) {
                    TimeFormatter.formatMillisToShort(appInfo.longestSessionMs)
                } else {
                    null
                }
                AppUsageCard(
                    iconBitmap = appInfo.icon,
                    fallbackIcon = Icons.Outlined.Apps,
                    appName = appInfo.appName,
                    usageTime = TimeFormatter.formatMillisToShort(appInfo.totalTimeMs),
                    progress = appProgress,
                    accentColor = catAccent,
                    sessionCount = appInfo.sessionCount,
                    category = appInfo.category,
                    rank = if (selectedCategory == null) index + 1 else null,
                    longestSessionText = longestSessionFormatted,
                    limitMinutes = appLimits[appInfo.packageName],
                    usedTimeMs = appInfo.totalTimeMs,
                    onClick = { onAppClick(appInfo.packageName) }
                )
            }
        }
    }
}

@Composable
private fun ActiveLimitsSummaryBanner(
    appLimits: Map<String, Int>,
    todayApps: List<com.timelens.app.domain.model.AppUsageInfo>,
    onClick: () -> Unit
) {
    val usageByPkg = remember(todayApps) { todayApps.associateBy { it.packageName } }
    val exceededCount = appLimits.count { (pkg, limitMin) ->
        val usedMin = ((usageByPkg[pkg]?.totalTimeMs ?: 0L) / 60_000L).toInt()
        usedMin >= limitMin
    }
    val nearCount = appLimits.count { (pkg, limitMin) ->
        val usedMin = ((usageByPkg[pkg]?.totalTimeMs ?: 0L) / 60_000L).toInt()
        usedMin in (limitMin * 0.8).toInt() until limitMin
    }
    val accent = when {
        exceededCount > 0 -> NeonRed
        nearCount > 0 -> NeonOrange
        else -> NeonCyan
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.3f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Timer,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${appLimits.size} ${if (appLimits.size == 1) "límite activo" else "límites activos"}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val statusText = when {
                    exceededCount > 0 -> "$exceededCount superado(s) hoy • Tocá para gestionar"
                    nearCount > 0 -> "$nearCount cerca del límite • Tocá para gestionar"
                    else -> "Todas las apps dentro de su límite"
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (exceededCount > 0) NeonRed else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = "Gestionar límites",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActiveLimitsBottomSheet(
    appLimits: Map<String, Int>,
    todayApps: List<com.timelens.app.domain.model.AppUsageInfo>,
    onAppClick: (String) -> Unit,
    onRemoveLimit: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val usageByPkg = remember(todayApps) { todayApps.associateBy { it.packageName } }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Límites activos por app",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (appLimits.isEmpty()) {
                Text(
                    text = "No tenés límites configurados. Entrá a cualquier app para definir un tope diario.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                appLimits.entries.sortedBy { it.key }.forEach { (pkg, limitMinutes) ->
                    val appInfo = usageByPkg[pkg]
                    val appName = appInfo?.appName ?: pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
                    val usedMinutes = ((appInfo?.totalTimeMs ?: 0L) / 60_000L).toInt()
                    val ratio = (usedMinutes.toFloat() / limitMinutes).coerceIn(0f, 1f)
                    val color = when {
                        usedMinutes >= limitMinutes -> NeonRed
                        usedMinutes >= (limitMinutes * 0.8) -> NeonOrange
                        else -> NeonCyan
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, color.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onAppClick(pkg) }
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = appName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "$usedMinutes min de $limitMinutes min",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = color
                                    )
                                }
                                IconButton(onClick = { onRemoveLimit(pkg) }) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Quitar límite",
                                        tint = NeonRed
                                    )
                                }
                            }
                            LinearProgressIndicator(
                                progress = { ratio },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                                color = color,
                                trackColor = color.copy(alpha = 0.14f)
                            )
                        }
                    }
                }
            }
        }
    }
}
