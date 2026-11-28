package com.timelens.app.presentation.screens.detail

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingFlat
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.timelens.app.domain.model.AppCategory
import com.timelens.app.domain.model.AppDetailInfo
import com.timelens.app.presentation.components.HourlyBarChart
import com.timelens.app.presentation.components.StatCard
import com.timelens.app.presentation.components.WeeklyBarChart
import com.timelens.app.presentation.theme.*
import com.timelens.app.util.TimeFormatter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDetailScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AppDetailViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val appLimitMinutes by viewModel.appLimitMinutes.collectAsStateWithLifecycle()
    val customCategory by viewModel.customCategory.collectAsStateWithLifecycle()
    val isIgnored by viewModel.isIgnored.collectAsStateWithLifecycle()

    var showLimitDialog by rememberSaveable { mutableStateOf(false) }
    var showCategoryDialog by rememberSaveable { mutableStateOf(false) }
    var showIgnoreDialog by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Detalle de la aplicación", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Volver",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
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
                is AppDetailUiState.Loading -> {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = NeonBlue
                    )
                }
                is AppDetailUiState.Error -> {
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
                            text = state.message,
                            color = NeonRed,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        OutlinedButton(
                            onClick = { viewModel.loadAppDetail() },
                            border = BorderStroke(1.dp, NeonBlue.copy(alpha = 0.5f))
                        ) {
                            Text("Reintentar", color = NeonBlue)
                        }
                    }
                }
                is AppDetailUiState.Success -> {
                    AppDetailContent(
                        detail = state.appDetail,
                        appLimitMinutes = appLimitMinutes,
                        isIgnored = isIgnored,
                        onOpenLimitDialog = { showLimitDialog = true },
                        onOpenCategoryDialog = { showCategoryDialog = true },
                        onOpenIgnoreDialog = { showIgnoreDialog = true }
                    )

                    if (showLimitDialog) {
                        AppLimitDialog(
                            appName = state.appDetail.appName,
                            currentLimitMinutes = appLimitMinutes,
                            onSaveLimit = { viewModel.setAppLimit(it) },
                            onRemoveLimit = { viewModel.removeAppLimit() },
                            onDismiss = { showLimitDialog = false }
                        )
                    }

                    if (showCategoryDialog) {
                        AppCategoryPickerDialog(
                            appName = state.appDetail.appName,
                            currentCategory = state.appDetail.category,
                            hasCustomOverride = customCategory != null,
                            onSelectCategory = { viewModel.setCustomCategory(it) },
                            onResetCategory = { viewModel.resetCustomCategory() },
                            onDismiss = { showCategoryDialog = false }
                        )
                    }

                    if (showIgnoreDialog) {
                        IgnoreAppConfirmDialog(
                            appName = state.appDetail.appName,
                            isIgnored = isIgnored,
                            onConfirm = {
                                val nextIgnored = !isIgnored
                                viewModel.toggleIgnored(nextIgnored)
                                val msg = if (nextIgnored) {
                                    "${state.appDetail.appName} se excluyó del conteo"
                                } else {
                                    "${state.appDetail.appName} volvió al conteo"
                                }
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                if (nextIgnored) {
                                    onNavigateBack()
                                }
                            },
                            onDismiss = { showIgnoreDialog = false }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AppDetailContent(
    detail: AppDetailInfo,
    appLimitMinutes: Int? = null,
    isIgnored: Boolean = false,
    onOpenLimitDialog: () -> Unit = {},
    onOpenCategoryDialog: () -> Unit = {},
    onOpenIgnoreDialog: () -> Unit = {}
) {
    val context = LocalContext.current

    val categoryColor = when (detail.category) {
        AppCategory.PRODUCTIVITY -> NeonGreen
        AppCategory.SOCIAL -> NeonPurple
        AppCategory.ENTERTAINMENT -> NeonOrange
        AppCategory.COMMUNICATION -> NeonCyan
        AppCategory.GAMING -> NeonRed
        AppCategory.EDUCATION -> NeonBlue
        else -> NeonBlue
    }

    val sharePercent = if (detail.totalDailyScreenTimeMs > 0L) {
        ((detail.totalTimeMs.toFloat() / detail.totalDailyScreenTimeMs) * 100).toInt()
    } else {
        0
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(bottom = 32.dp)
    ) {
        // App Header Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                border = BorderStroke(1.dp, categoryColor.copy(alpha = 0.25f))
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            modifier = Modifier.size(62.dp),
                            shape = RoundedCornerShape(16.dp),
                            color = categoryColor.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, categoryColor.copy(alpha = 0.35f))
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                val icon: ImageBitmap? = detail.icon
                                if (icon != null) {
                                    Image(
                                        bitmap = icon,
                                        contentDescription = "Logo de ${detail.appName}",
                                        modifier = Modifier.size(38.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.Apps,
                                        contentDescription = null,
                                        tint = categoryColor,
                                        modifier = Modifier.size(34.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(16.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = detail.appName,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = categoryColor.copy(alpha = 0.15f),
                                    modifier = Modifier.clickable(onClick = onOpenCategoryDialog)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = detail.category.displayName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = categoryColor,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Icon(
                                            imageVector = Icons.Outlined.Edit,
                                            contentDescription = "Cambiar categoría",
                                            tint = categoryColor,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }

                                if (sharePercent > 0) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = NeonCyan.copy(alpha = 0.12f)
                                    ) {
                                        Text(
                                            text = "$sharePercent% del día",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = NeonCyan,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                    Spacer(modifier = Modifier.height(10.dp))

                    // Botones de acción rápida: Abrir app, Ajustes del sistema e Ignorar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val launchIntent = context.packageManager.getLaunchIntentForPackage(detail.packageName)
                                if (launchIntent != null) {
                                    context.startActivity(launchIntent)
                                } else {
                                    Toast.makeText(context, "No se puede abrir directamente", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, categoryColor.copy(alpha = 0.45f)),
                            contentPadding = PaddingValues(vertical = 8.dp, horizontal = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                                tint = categoryColor
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Abrir",
                                color = categoryColor,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                try {
                                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = Uri.fromParts("package", detail.packageName, null)
                                    }
                                    context.startActivity(intent)
                                } catch (e: android.content.ActivityNotFoundException) {
                                    runCatching {
                                        context.startActivity(Intent(Settings.ACTION_SETTINGS))
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                            contentPadding = PaddingValues(vertical = 8.dp, horizontal = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Sistema",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                        }

                        OutlinedButton(
                            onClick = onOpenIgnoreDialog,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, (if (isIgnored) NeonGreen else NeonOrange).copy(alpha = 0.4f)),
                            contentPadding = PaddingValues(vertical = 8.dp, horizontal = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.VisibilityOff,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                                tint = if (isIgnored) NeonGreen else NeonOrange
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isIgnored) "Incluir" else "Ignorar",
                                color = if (isIgnored) NeonGreen else NeonOrange,
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Límite Diario por App
        item {
            AppLimitCard(
                detail = detail,
                appLimitMinutes = appLimitMinutes,
                onOpenLimitDialog = onOpenLimitDialog
            )
        }

        // Grid de 6 KPIs Enriquecidos
        item {
            val frequencyText = remember(detail.sessionCount, detail.hourlyUsageMs, detail.lastUsedTimestampMs) {
                val activeHours = detail.hourlyUsageMs.filter { it.value > 0L }.keys
                when {
                    detail.sessionCount > 1 && activeHours.isNotEmpty() -> {
                        val firstHour = activeHours.minOrNull() ?: 8
                        val lastHour = (activeHours.maxOrNull() ?: firstHour) + 1
                        val windowMinutes = ((lastHour - firstHour).coerceAtLeast(1)) * 60
                        val intervalMins = (windowMinutes / detail.sessionCount).coerceAtLeast(1)
                        if (intervalMins >= 60) {
                            val h = intervalMins / 60
                            val m = intervalMins % 60
                            if (m > 0) "Cada ~${h}h ${m}m" else "Cada ~${h}h"
                        } else {
                            "Cada ~$intervalMins min"
                        }
                    }
                    detail.lastUsedTimestampMs > 0L -> {
                        val lastTime = Instant.ofEpochMilli(detail.lastUsedTimestampMs)
                            .atZone(ZoneId.systemDefault())
                            .toLocalTime()
                        String.format(Locale.getDefault(), "Últ. vez %02d:%02d hs", lastTime.hour, lastTime.minute)
                    }
                    detail.sessionCount == 1 -> "1 apertura hoy"
                    else -> "Sin aperturas hoy"
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StatCard(
                    icon = Icons.Outlined.AccessTime,
                    title = "Tiempo hoy",
                    value = TimeFormatter.formatMillisToShort(detail.totalTimeMs),
                    subtitle = if (sharePercent > 0) "$sharePercent% del tiempo total" else "Consumo de hoy",
                    accentColor = NeonBlue,
                    horizontalAlignment = Alignment.Start,
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    icon = Icons.Outlined.TouchApp,
                    title = "Aperturas",
                    value = "${detail.sessionCount}",
                    subtitle = frequencyText,
                    accentColor = NeonOrange,
                    horizontalAlignment = Alignment.Start,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StatCard(
                    icon = Icons.Outlined.Timer,
                    title = "Sesión máx.",
                    value = TimeFormatter.formatMillisToShort(detail.longestSessionMs),
                    subtitle = "Récord continuo hoy",
                    accentColor = NeonPurple,
                    horizontalAlignment = Alignment.Start,
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    icon = Icons.Outlined.Equalizer,
                    title = "Promedio/sesión",
                    value = TimeFormatter.formatMillisToShort(detail.avgSessionMs),
                    subtitle = "Por cada ingreso",
                    accentColor = NeonGreen,
                    horizontalAlignment = Alignment.Start,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            val diffPercent = if (detail.weeklyAverageMs > 0L) {
                (((detail.totalTimeMs - detail.weeklyAverageMs).toFloat() / detail.weeklyAverageMs) * 100).toInt()
            } else {
                0
            }

            val trendText = when {
                detail.weeklyAverageMs == 0L -> "Sin histórico"
                diffPercent > 0 -> "+$diffPercent% vs prom."
                diffPercent < 0 -> "$diffPercent% vs prom."
                else -> "Igual al prom."
            }

            val trendColor = when {
                detail.weeklyAverageMs == 0L -> MaterialTheme.colorScheme.onSurfaceVariant
                diffPercent > 10 -> NeonOrange
                diffPercent < -10 -> NeonGreen
                else -> NeonBlue
            }

            val trendIcon = when {
                diffPercent > 0 -> Icons.AutoMirrored.Outlined.TrendingUp
                diffPercent < 0 -> Icons.AutoMirrored.Outlined.TrendingDown
                else -> Icons.AutoMirrored.Outlined.TrendingFlat
            }

            val hasUsageToday = detail.totalTimeMs > 0L
            val peakHourFormatted = if (hasUsageToday) {
                String.format(Locale.getDefault(), "%02d:00 hs", detail.peakHour)
            } else {
                "Sin datos"
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StatCard(
                    icon = Icons.Outlined.Schedule,
                    title = "Horario pico",
                    value = peakHourFormatted,
                    subtitle = if (hasUsageToday) "Mayor concentración" else "Sin actividad hoy",
                    accentColor = NeonCyan,
                    horizontalAlignment = Alignment.Start,
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    icon = trendIcon,
                    title = "Tendencia semanal",
                    value = trendText,
                    subtitle = if (detail.weeklyAverageMs > 0L) "Prom: ${TimeFormatter.formatMillisToShort(detail.weeklyAverageMs)}" else "Primeros registros",
                    accentColor = trendColor,
                    horizontalAlignment = Alignment.Start,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Consejo de Bienestar Contextual
        item {
            AppWellnessInsightCard(detail = detail)
        }

        // Línea de tiempo real de sesiones del día
        item {
            AppSessionsTimelineCard(sessions = detail.sessions)
        }

        // Hourly Usage Breakdown
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Schedule,
                                contentDescription = null,
                                tint = NeonBlue,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Actividad por hora (Hoy)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        if (detail.totalTimeMs > 0L && detail.hourlyUsageMs.any { it.value > 0 }) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = NeonCyan.copy(alpha = 0.15f)
                            ) {
                                Text(
                                    text = "Pico: ${String.format(Locale.getDefault(), "%02d:00", detail.peakHour)} hs",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NeonCyan,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    HourlyBarChart(
                        hourlyUsageMs = detail.hourlyUsageMs,
                        barColor = NeonBlue,
                        peakHour = if (detail.totalTimeMs > 0L) detail.peakHour else null,
                        peakColor = NeonCyan
                    )
                }
            }
        }

        // 7-day Historical Trend
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.BarChart,
                                contentDescription = null,
                                tint = NeonPurple,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Historial reciente",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        if (detail.weeklyAverageMs > 0L) {
                            Text(
                                text = "Prom: ${TimeFormatter.formatMillisToShort(detail.weeklyAverageMs)}/día",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    if (detail.weeklyHistory.isNotEmpty()) {
                        val fullDateFormatter = remember {
                            DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", Locale("es", "ES"))
                        }
                        val shortDateFormatter = remember {
                            DateTimeFormatter.ofPattern("d/M", Locale("es", "ES"))
                        }
                        val dayNames = remember(detail.weeklyHistory) {
                            detail.weeklyHistory.map { (dateStr, _) ->
                                runCatching {
                                    LocalDate.parse(dateStr)
                                        .format(fullDateFormatter)
                                        .replaceFirstChar { it.uppercase() }
                                }.getOrDefault(dateStr)
                            }
                        }
                        val xAxisLabels = remember(detail.weeklyHistory) {
                            detail.weeklyHistory.map { (dateStr, _) ->
                                runCatching {
                                    LocalDate.parse(dateStr).format(shortDateFormatter)
                                }.getOrDefault(dateStr.takeLast(5))
                            }
                        }
                        WeeklyBarChart(
                            days = dayNames,
                            valuesMs = detail.weeklyHistory.map { it.second },
                            barColor = NeonPurple,
                            xLabels = xAxisLabels
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Aún no hay días previos guardados para esta app",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                            )
                        }
                    }
                }
            }
        }
    }
}
