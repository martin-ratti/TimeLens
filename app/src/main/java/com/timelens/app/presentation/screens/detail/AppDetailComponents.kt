package com.timelens.app.presentation.screens.detail

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.timelens.app.domain.model.AppCategory
import com.timelens.app.domain.model.AppDetailInfo
import com.timelens.app.domain.model.Session
import com.timelens.app.presentation.theme.*
import com.timelens.app.util.TimeFormatter
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun AppLimitCard(
    detail: AppDetailInfo,
    appLimitMinutes: Int?,
    onOpenLimitDialog: () -> Unit
) {
    val usedMinutes = (detail.totalTimeMs / (60 * 1000L)).toInt()
    val hasLimit = appLimitMinutes != null && appLimitMinutes > 0
    val isExceeded = hasLimit && usedMinutes >= appLimitMinutes!!
    val isNearLimit = hasLimit && !isExceeded && usedMinutes >= (appLimitMinutes!! * 0.8)

    val accentColor = when {
        isExceeded -> NeonRed
        isNearLimit -> NeonOrange
        hasLimit -> NeonCyan
        else -> NeonBlue
    }

    val progress = if (hasLimit) {
        (usedMinutes.toFloat() / appLimitMinutes!!).coerceIn(0f, 1f)
    } else {
        0f
    }

    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(durationMillis = 600),
        label = "appLimitProgress"
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.3f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .background(accentColor.copy(alpha = 0.15f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = when {
                                isExceeded -> Icons.Outlined.WarningAmber
                                isNearLimit -> Icons.Outlined.HourglassTop
                                else -> Icons.Outlined.Timer
                            },
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Column {
                        Text(
                            text = "Límite Diario",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val remainingMins = if (hasLimit) appLimitMinutes!! - usedMinutes else 0
                        Text(
                            text = when {
                                !hasLimit -> "Sin límite configurado"
                                isExceeded -> "Superado por ${usedMinutes - appLimitMinutes!!} min"
                                isNearLimit -> "Te quedan solo $remainingMins min (80% alcanzado)"
                                else -> "Te quedan $remainingMins min para hoy"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isExceeded) NeonRed else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                TextButton(
                    onClick = onOpenLimitDialog,
                    colors = ButtonDefaults.textButtonColors(contentColor = accentColor)
                ) {
                    Text(
                        text = if (hasLimit) "Modificar" else "Definir",
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (hasLimit) {
                val percentage = (usedMinutes.toFloat() / appLimitMinutes!! * 100).toInt()

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${usedMinutes}m de ${appLimitMinutes}m",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "$percentage%",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = accentColor
                        )
                    }

                    LinearProgressIndicator(
                        progress = { animatedProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = accentColor,
                        trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)
                    )
                }
            }
        }
    }
}

@Composable
fun AppWellnessInsightCard(detail: AppDetailInfo) {
    val orangeColor = NeonOrange
    val purpleColor = NeonPurple
    val blueColor = NeonBlue
    val greenColor = NeonGreen
    val insight = remember(detail, orangeColor, purpleColor, blueColor, greenColor) {
        when {
            detail.totalTimeMs == 0L -> {
                Triple(
                    Icons.Outlined.CheckCircle,
                    greenColor,
                    "Sin actividad registrada hoy en esta aplicación."
                )
            }
            detail.totalTimeMs > 2 * 60 * 60 * 1000L -> {
                Triple(
                    Icons.Outlined.Lightbulb,
                    orangeColor,
                    "Uso elevado hoy (${TimeFormatter.formatMillisToShort(detail.totalTimeMs)}). Establecer un límite diario te ayudará a liberar tiempo para otras actividades."
                )
            }
            detail.longestSessionMs > 45 * 60 * 1000L -> {
                Triple(
                    Icons.Outlined.Visibility,
                    purpleColor,
                    "Sesión continua prolongada de ${TimeFormatter.formatMillisToShort(detail.longestSessionMs)}. Aplicá la regla 20-20-20: cada 20 minutos mirá a lo lejos 20 segundos para relajar la vista."
                )
            }
            detail.totalTimeMs > 0L && (detail.peakHour >= 22 || detail.peakHour < 5) -> {
                Triple(
                    Icons.Outlined.Bedtime,
                    purpleColor,
                    "Tu mayor actividad en esta app ocurre de noche (${String.format(Locale.getDefault(), "%02d:00", detail.peakHour)} hs). Reducir el uso antes de dormir mejora el descanso profundo."
                )
            }
            detail.sessionCount >= 15 -> {
                Triple(
                    Icons.Outlined.NotificationsPaused,
                    blueColor,
                    "Aperturas muy frecuentes (${detail.sessionCount} veces). Si entrás por impulso, silenciar sus notificaciones puede reducir las interrupciones."
                )
            }
            detail.category == AppCategory.PRODUCTIVITY -> {
                Triple(
                    Icons.Outlined.CenterFocusStrong,
                    greenColor,
                    "Herramienta clave de productividad. Mantenés un ritmo de trabajo enfocado y eficiente."
                )
            }
            else -> {
                Triple(
                    Icons.Outlined.CheckCircle,
                    greenColor,
                    "Patrón de uso equilibrado y bajo control en esta aplicación."
                )
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, insight.second.copy(alpha = 0.25f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(insight.second.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = insight.first,
                    contentDescription = null,
                    tint = insight.second,
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Consejo de Bienestar",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = insight.second
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = insight.third,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
fun AppSessionsTimelineCard(sessions: List<Session>) {
    var showAll by remember { mutableStateOf(false) }
    val timeFormatter = remember { DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()) }
    val zoneId = remember { ZoneId.systemDefault() }
    val displayed = remember(sessions, showAll) {
        if (showAll) sessions else sessions.take(6)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Timeline,
                        contentDescription = null,
                        tint = NeonCyan,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Línea de tiempo de hoy",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = "${sessions.size} ${if (sessions.size == 1) "sesión" else "sesiones"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (sessions.isEmpty()) {
                Text(
                    text = "No se registraron sesiones individuales hoy.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                displayed.forEachIndexed { index, session ->
                    val startLabel = remember(session.startTimeMs) {
                        Instant.ofEpochMilli(session.startTimeMs).atZone(zoneId).toLocalTime().format(timeFormatter)
                    }
                    val endLabel = remember(session.endTimeMs) {
                        Instant.ofEpochMilli(session.endTimeMs).atZone(zoneId).toLocalTime().format(timeFormatter)
                    }
                    val isLong = session.durationMs >= 30 * 60 * 1000L
                    val dotColor = if (isLong) NeonOrange else NeonCyan

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            Text(
                                text = "$startLabel – $endLabel",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = dotColor.copy(alpha = 0.12f)
                        ) {
                            Text(
                                text = TimeFormatter.formatMillisToReadable(session.durationMs),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = dotColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    if (index < displayed.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                    }
                }

                if (sessions.size > 6) {
                    TextButton(
                        onClick = { showAll = !showAll },
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text(
                            text = if (showAll) "Ver menos" else "Ver las ${sessions.size} sesiones",
                            color = NeonCyan
                        )
                    }
                }
            }
        }
    }
}
