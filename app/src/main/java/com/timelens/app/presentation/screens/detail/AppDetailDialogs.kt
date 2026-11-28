package com.timelens.app.presentation.screens.detail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.timelens.app.domain.model.AppCategory
import com.timelens.app.presentation.theme.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppLimitDialog(
    appName: String,
    currentLimitMinutes: Int?,
    onSaveLimit: (Int) -> Unit,
    onRemoveLimit: () -> Unit,
    onDismiss: () -> Unit
) {
    val options = listOf(15, 30, 45, 60, 90, 120, 180)
    var selectedMinutes by rememberSaveable { mutableStateOf(currentLimitMinutes ?: 45) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Outlined.Timer, contentDescription = null, tint = NeonCyan)
                Text("Límite diario: $appName", style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    text = "Te avisaremos cuando alcances el 80% y cuando superes tu tiempo límite establecido.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(
                    text = "Duración máxima por día:",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    options.forEach { minutes ->
                        val isSelected = selectedMinutes == minutes
                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedMinutes = minutes },
                            label = {
                                Text(
                                    text = if (minutes >= 60) {
                                        val h = minutes / 60
                                        val m = minutes % 60
                                        if (m == 0) "${h}h" else "${h}h ${m}m"
                                    } else {
                                        "${minutes}m"
                                    }
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NeonCyan.copy(alpha = 0.2f),
                                selectedLabelColor = NeonCyan
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                selectedBorderColor = NeonCyan,
                                borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                            )
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSaveLimit(selectedMinutes)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = NeonCyan)
            ) {
                Text("Guardar", color = DarkBackground, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (currentLimitMinutes != null) {
                    TextButton(
                        onClick = {
                            onRemoveLimit()
                            onDismiss()
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = NeonRed)
                    ) {
                        Text("Quitar límite")
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancelar")
                }
            }
        }
    )
}

@Composable
fun AppCategoryPickerDialog(
    appName: String,
    currentCategory: AppCategory,
    hasCustomOverride: Boolean,
    onSelectCategory: (AppCategory) -> Unit,
    onResetCategory: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Outlined.Category, contentDescription = null, tint = NeonPurple)
                Text("Categoría de $appName", style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AppCategory.entries.forEach { category ->
                    val isSelected = category == currentCategory
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) NeonPurple.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelectCategory(category)
                                onDismiss()
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = category.displayName,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) NeonPurple else MaterialTheme.colorScheme.onSurface
                            )
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = null,
                                    tint = NeonPurple,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Cerrar", color = NeonBlue)
            }
        },
        dismissButton = {
            if (hasCustomOverride) {
                TextButton(
                    onClick = {
                        onResetCategory()
                        onDismiss()
                    }
                ) {
                    Text("Restaurar auto", color = NeonOrange)
                }
            }
        }
    )
}

@Composable
fun IgnoreAppConfirmDialog(
    appName: String,
    isIgnored: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Outlined.VisibilityOff, contentDescription = null, tint = NeonOrange)
                Text(if (isIgnored) "Incluir en estadísticas" else "Ignorar aplicación")
            }
        },
        text = {
            Text(
                text = if (isIgnored) {
                    "$appName volverá a contarse en tu tiempo de pantalla diario y en tus reportes de bienestar."
                } else {
                    "$appName dejará de sumarse al tiempo total de pantalla y no aparecerá en el ranking ni en las alertas. Podés revertirlo en Ajustes."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm()
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = if (isIgnored) NeonGreen else NeonOrange)
            ) {
                Text(
                    text = if (isIgnored) "Incluir" else "Ignorar",
                    color = DarkBackground,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}
