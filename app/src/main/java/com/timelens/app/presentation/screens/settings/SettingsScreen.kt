package com.timelens.app.presentation.screens.settings

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.timelens.app.BuildConfig
import com.timelens.app.presentation.theme.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    onNavigateToSummary: (() -> Unit)? = null,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val dailyGoal by viewModel.dailyGoalHours.collectAsStateWithLifecycle()
    val notificationsEnabled by viewModel.notificationsEnabled.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val summaryHour by viewModel.summaryHour.collectAsStateWithLifecycle()
    val summaryMinute by viewModel.summaryMinute.collectAsStateWithLifecycle()
    val quietHoursEnabled by viewModel.quietHoursEnabled.collectAsStateWithLifecycle()
    val quietStartHour by viewModel.quietStartHour.collectAsStateWithLifecycle()
    val quietEndHour by viewModel.quietEndHour.collectAsStateWithLifecycle()
    val appLimits by viewModel.appLimits.collectAsStateWithLifecycle()
    val ignoredPackages by viewModel.ignoredPackages.collectAsStateWithLifecycle()
    val todayApps by viewModel.todayApps.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var showGoalDialog by rememberSaveable { mutableStateOf(false) }
    var showAboutDialog by rememberSaveable { mutableStateOf(false) }
    var showSummaryTimeDialog by rememberSaveable { mutableStateOf(false) }
    var showQuietHoursDialog by rememberSaveable { mutableStateOf(false) }
    var showLimitsDialog by rememberSaveable { mutableStateOf(false) }
    var showIgnoredDialog by rememberSaveable { mutableStateOf(false) }

    var resumeTick by remember { mutableIntStateOf(0) }
    var denialCount by rememberSaveable { mutableIntStateOf(0) }

    val checkNotificationPermission: () -> Boolean = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    var hasPermission by remember { mutableStateOf(checkNotificationPermission()) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        resumeTick++
        hasPermission = checkNotificationPermission()
    }

    val openSystemNotificationSettings: () -> Unit = {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = android.net.Uri.fromParts("package", context.packageName, null)
            }
        }
        runCatching { context.startActivity(intent) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasPermission = isGranted
        if (isGranted) {
            denialCount = 0
            viewModel.toggleNotifications(true)
            val sent = viewModel.sendTestNotification()
            if (sent) {
                Toast.makeText(context, "¡Permiso concedido! Alerta enviada", Toast.LENGTH_SHORT).show()
            }
        } else {
            denialCount++
            val activity = context as? Activity
            val permanentlyDenied = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                activity != null &&
                !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS) &&
                denialCount >= 2
            if (permanentlyDenied) {
                Toast.makeText(context, "Habilitá las notificaciones desde Ajustes del sistema", Toast.LENGTH_LONG).show()
                openSystemNotificationSettings()
            } else {
                Toast.makeText(context, "Se necesita permiso para mostrar notificaciones", Toast.LENGTH_LONG).show()
            }
        }
    }

    val requestNotificationPermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val activity = context as? Activity
            val shouldOpenSettings = denialCount >= 2 &&
                activity != null &&
                !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
            if (shouldOpenSettings) {
                openSystemNotificationSettings()
            } else {
                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val onToggleNotifications: (Boolean) -> Unit = { enable ->
        if (enable) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasPermission) {
                requestNotificationPermission()
            } else {
                viewModel.toggleNotifications(true)
            }
        } else {
            viewModel.toggleNotifications(false)
        }
    }

    val createBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                runCatching {
                    val json = viewModel.createBackupJson()
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(json.toByteArray(Charsets.UTF_8))
                    } ?: error("No se pudo abrir el archivo destino")
                }.onSuccess {
                    Toast.makeText(context, "Respaldo JSON guardado correctamente", Toast.LENGTH_SHORT).show()
                }.onFailure {
                    Toast.makeText(context, "Error al guardar respaldo: ${it.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val restoreBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                runCatching {
                    val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                        stream.bufferedReader(Charsets.UTF_8).readText()
                    } ?: error("No se pudo leer el archivo")
                    viewModel.restoreBackupJson(raw).getOrThrow()
                }.onSuccess { summary ->
                    Toast.makeText(
                        context,
                        "Restaurado: ${summary.restoredDays} días y ${summary.restoredLimits} límites",
                        Toast.LENGTH_LONG
                    ).show()
                }.onFailure {
                    Toast.makeText(context, "No se pudo restaurar: ${it.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    BackHandler(
        enabled = showGoalDialog || showAboutDialog || showSummaryTimeDialog ||
            showQuietHoursDialog || showLimitsDialog || showIgnoredDialog
    ) {
        showGoalDialog = false
        showAboutDialog = false
        showSummaryTimeDialog = false
        showQuietHoursDialog = false
        showLimitsDialog = false
        showIgnoredDialog = false
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopAppBar(
            title = {
                Text(
                    text = "Ajustes",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background
            )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Límite diario de uso
            SettingItem(
                icon = Icons.Outlined.Flag,
                title = "Límite diario de uso",
                subtitle = "Máximo permitido: $dailyGoal horas al día",
                iconTint = NeonOrange,
                onClick = { showGoalDialog = true },
                action = {
                    Text(
                        text = "Máx ${dailyGoal}h",
                        color = NeonOrange,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            )

            // Límites por aplicación (panel centralizado)
            SettingItem(
                icon = Icons.Outlined.Timer,
                title = "Límites por aplicación",
                subtitle = if (appLimits.isEmpty()) "Sin límites individuales activos" else "${appLimits.size} ${if (appLimits.size == 1) "app limitada" else "apps limitadas"}",
                iconTint = NeonCyan,
                onClick = {
                    viewModel.refreshTodayApps()
                    showLimitsDialog = true
                },
                action = {
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            )

            // Apps ignoradas
            SettingItem(
                icon = Icons.Outlined.VisibilityOff,
                title = "Apps ignoradas",
                subtitle = if (ignoredPackages.isEmpty()) "Todas las apps elegibles se contabilizan" else "${ignoredPackages.size} ${if (ignoredPackages.size == 1) "app excluida" else "apps excluidas"}",
                iconTint = NeonOrange,
                onClick = {
                    viewModel.refreshTodayApps()
                    showIgnoredDialog = true
                },
                action = {
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            )

            // Notificaciones
            SettingItem(
                icon = Icons.Outlined.Notifications,
                title = "Notificaciones",
                subtitle = if (notificationsEnabled) "Alertas de bienestar activadas" else "Alertas desactivadas",
                iconTint = NeonBlue,
                onClick = { onToggleNotifications(!notificationsEnabled) },
                action = {
                    Switch(
                        checked = notificationsEnabled,
                        onCheckedChange = { onToggleNotifications(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = NeonBlue,
                            checkedTrackColor = NeonBlue.copy(alpha = 0.5f)
                        )
                    )
                }
            )

            if (notificationsEnabled) {
                val summaryTimeText = String.format(Locale.getDefault(), "%02d:%02d hs", summaryHour, summaryMinute)
                SettingItem(
                    icon = Icons.Outlined.Bedtime,
                    title = "Horario de resumen nocturno",
                    subtitle = "Cierre diario programado a las $summaryTimeText",
                    iconTint = NeonPurple,
                    onClick = { showSummaryTimeDialog = true },
                    action = {
                        Text(
                            text = summaryTimeText,
                            color = NeonPurple,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                )

                val quietSubtitle = if (quietHoursEnabled) {
                    String.format(Locale.getDefault(), "Sin alertas de %02d:00 a %02d:00 hs", quietStartHour, quietEndHour)
                } else {
                    "Alertas activas las 24 horas"
                }
                SettingItem(
                    icon = Icons.Outlined.DoNotDisturbOn,
                    title = "Horas de silencio",
                    subtitle = quietSubtitle,
                    iconTint = NeonCyan,
                    onClick = { showQuietHoursDialog = true },
                    action = {
                        Text(
                            text = if (quietHoursEnabled) "Activo" else "Inactivo",
                            color = if (quietHoursEnabled) NeonCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                )

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ),
                    border = BorderStroke(1.dp, NeonBlue.copy(alpha = 0.2f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.NotificationsActive,
                                contentDescription = null,
                                tint = NeonBlue,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Probar Notificaciones",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        if (!hasPermission) {
                            Surface(
                                color = NeonRed.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, NeonRed.copy(alpha = 0.35f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.NotificationsOff,
                                        contentDescription = null,
                                        tint = NeonRed,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Permiso de Android requerido. Tocá 'Permitir' para activar las alertas.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = NeonRed,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Button(
                                        onClick = requestNotificationPermission,
                                        colors = ButtonDefaults.buttonColors(containerColor = NeonRed),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text("Permitir", color = Color.White, fontSize = 11.sp)
                                    }
                                }
                            }
                        } else {
                            Text(
                                text = "Presioná para recibir una alerta inmediata o simular el resumen de las $summaryTimeText.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (!hasPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        requestNotificationPermission()
                                    } else {
                                        val sent = viewModel.sendTestNotification()
                                        if (sent) {
                                            Toast.makeText(context, "¡Notificación de alerta enviada!", Toast.LENGTH_SHORT).show()
                                        } else {
                                            Toast.makeText(context, "No se pudo mostrar. Verificá los permisos del sistema.", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, NeonBlue.copy(alpha = 0.5f)),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Text("Probar alerta", color = NeonBlue, fontSize = 12.sp, maxLines = 1)
                            }

                            OutlinedButton(
                                onClick = {
                                    if (!hasPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        requestNotificationPermission()
                                    } else {
                                        viewModel.triggerDailySummaryTest()
                                        Toast.makeText(context, "Generando resumen diario...", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, NeonPurple.copy(alpha = 0.5f)),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Text("Probar resumen", color = NeonPurple, fontSize = 12.sp, maxLines = 1)
                            }
                        }

                        if (onNavigateToSummary != null) {
                            val isNight = remember(resumeTick) {
                                val h = LocalTime.now().hour
                                h >= 21 || h < 5
                            }
                            TextButton(
                                onClick = onNavigateToSummary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 2.dp),
                                contentPadding = PaddingValues(vertical = 4.dp)
                            ) {
                                Icon(
                                    imageVector = if (isNight) Icons.Outlined.Bedtime else Icons.Outlined.Insights,
                                    contentDescription = null,
                                    tint = if (isNight) NeonPurple else NeonCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    if (isNight) "Ver cierre del día de hoy" else "Ver diagnóstico del día de hoy",
                                    color = if (isNight) NeonPurple else NeonCyan,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }

            ThemeSelectorCard(
                themeMode = themeMode,
                onSelectTheme = { viewModel.setThemeMode(it) }
            )

            // Exportar datos CSV
            SettingItem(
                icon = Icons.Outlined.FileDownload,
                title = "Exportar datos (CSV)",
                subtitle = "Descargar o compartir tu historial de uso",
                iconTint = NeonPurple,
                onClick = {
                    viewModel.exportDataCsv(
                        onSuccess = { chooserIntent -> context.startActivity(chooserIntent) },
                        onEmpty = { Toast.makeText(context, "Aún no hay historial guardado para exportar", Toast.LENGTH_SHORT).show() }
                    )
                },
                action = {
                    Icon(
                        imageVector = Icons.Outlined.ArrowOutward,
                        contentDescription = "Exportar CSV",
                        tint = NeonPurple
                    )
                }
            )

            // Backup local JSON
            SettingItem(
                icon = Icons.Outlined.SaveAlt,
                title = "Crear respaldo local (JSON)",
                subtitle = "Guardar historial, límites y preferencias en un archivo",
                iconTint = NeonGreen,
                onClick = { createBackupLauncher.launch("timelens_backup_${LocalDate.now()}.json") },
                action = {
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = NeonGreen
                    )
                }
            )

            // Restaurar desde JSON
            SettingItem(
                icon = Icons.Outlined.Restore,
                title = "Restaurar respaldo (JSON)",
                subtitle = "Importar un archivo de respaldo guardado previamente",
                iconTint = NeonBlue,
                onClick = { restoreBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                action = {
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = NeonBlue
                    )
                }
            )

            // Compartir TimeLens
            SettingItem(
                icon = Icons.Outlined.Share,
                title = "Compartir TimeLens",
                subtitle = "Recomendar la app a un amigo",
                iconTint = NeonCyan,
                onClick = {
                    viewModel.shareApp { chooserIntent -> context.startActivity(chooserIntent) }
                },
                action = {
                    Icon(
                        imageVector = Icons.Outlined.ArrowOutward,
                        contentDescription = "Compartir",
                        tint = NeonCyan
                    )
                }
            )

            // Acerca de
            SettingItem(
                icon = Icons.Outlined.Info,
                title = "Acerca de TimeLens",
                subtitle = "Misión, privacidad y desarrollador",
                iconTint = MaterialTheme.colorScheme.onSurface,
                onClick = { showAboutDialog = true },
                action = {
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            )

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "TimeLens v${BuildConfig.VERSION_NAME} • 100% Local & Privado",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
    }

    if (showGoalDialog) {
        DailyGoalDialog(
            dailyGoal = dailyGoal,
            onSelectGoal = { hours ->
                viewModel.setDailyGoal(hours)
                Toast.makeText(context, "Límite diario fijado en máx. ${hours}h", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showGoalDialog = false }
        )
    }

    if (showSummaryTimeDialog) {
        SummaryTimeDialog(
            currentHour = summaryHour,
            currentMinute = summaryMinute,
            onSave = { h, m ->
                viewModel.setDailySummaryTime(h, m)
                Toast.makeText(
                    context,
                    String.format(Locale.getDefault(), "Resumen programado a las %02d:%02d hs", h, m),
                    Toast.LENGTH_SHORT
                ).show()
            },
            onDismiss = { showSummaryTimeDialog = false }
        )
    }

    if (showQuietHoursDialog) {
        QuietHoursDialog(
            enabled = quietHoursEnabled,
            startHour = quietStartHour,
            endHour = quietEndHour,
            onSave = { enabled, start, end ->
                viewModel.setQuietHoursEnabled(enabled)
                viewModel.setQuietHours(start, end)
                Toast.makeText(context, "Horas de silencio actualizadas", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showQuietHoursDialog = false }
        )
    }

    if (showLimitsDialog) {
        ManageAppLimitsDialog(
            appLimits = appLimits,
            todayApps = todayApps,
            resolveAppName = viewModel::resolveAppName,
            onSetLimit = viewModel::setAppLimit,
            onRemoveLimit = viewModel::removeAppLimit,
            onDismiss = { showLimitsDialog = false }
        )
    }

    if (showIgnoredDialog) {
        IgnoredAppsDialog(
            ignoredPackages = ignoredPackages,
            todayApps = todayApps,
            resolveAppName = viewModel::resolveAppName,
            onAddIgnored = viewModel::addIgnoredPackage,
            onRemoveIgnored = viewModel::removeIgnoredPackage,
            onDismiss = { showIgnoredDialog = false }
        )
    }

    if (showAboutDialog) {
        AboutTimeLensDialog(onDismiss = { showAboutDialog = false })
    }
}
