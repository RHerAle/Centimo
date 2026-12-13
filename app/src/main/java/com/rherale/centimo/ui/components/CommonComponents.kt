package com.rherale.centimo.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.rherale.centimo.domain.BatchProgress
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.SyncProgress
import com.rherale.centimo.update.AppUpdateManager
import com.rherale.centimo.update.ReleaseInfo
import com.rherale.centimo.update.UpdateUiState
import java.util.Locale
import com.rherale.centimo.ui.theme.OliveGreen
import com.rherale.centimo.ui.theme.OliveGreenContainer
import com.rherale.centimo.ui.theme.SaffronAmber
import com.rherale.centimo.ui.theme.SaffronContainer

@Composable
fun CategoryPill(
    category: ExpenseCategory,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val bg = Color(category.colorHex).copy(alpha = 0.14f)
    val fg = Color(category.colorHex)
    Surface(
        modifier = modifier.then(
            if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
        ),
        shape = RoundedCornerShape(999.dp),
        color = bg,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.30f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(text = category.emoji, style = MaterialTheme.typography.labelMedium)
            Text(
                text = category.displayName,
                color = fg,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun ReconciliationBadge(needsReview: Boolean, modifier: Modifier = Modifier) {
    val bg = if (needsReview) SaffronContainer else OliveGreenContainer
    val fg = if (needsReview) Color(0xFF7A5200) else OliveGreen
    val icon = if (needsReview) Icons.Outlined.WarningAmber else Icons.Outlined.CheckCircle
    val label = if (needsReview) "Revisar" else "Cuadrado"

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = bg
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
            Text(label, color = fg, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
fun MerchantAvatar(merchantName: String, modifier: Modifier = Modifier) {
    val (bg, letter) = when {
        "CONSUM" in merchantName.uppercase() -> Color(0xFFE86A2A) to "C"
        "MERCADONA" in merchantName.uppercase() -> Color(0xFF1A7F4B) to "M"
        "LIDL" in merchantName.uppercase() -> Color(0xFF1D4E9E) to "L"
        "CARREFOUR" in merchantName.uppercase() -> Color(0xFF1967D2) to "CF"
        "ALCAMPO" in merchantName.uppercase() -> Color(0xFFD62828) to "A"
        "CORTE" in merchantName.uppercase() -> Color(0xFF2D6A4F) to "CI"
        "CARNES" in merchantName.uppercase() -> Color(0xFF9E2A2B) to "CV"
        else -> Color(0xFFD95D39) to merchantName.take(1).uppercase().ifEmpty { "F" }
    }
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(bg.copy(alpha = 0.15f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = letter,
            color = bg,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanSourceBottomSheet(
    onDismiss: () -> Unit,
    onScanCamera: () -> Unit,
    onPickGallery: () -> Unit,
    onImportPdf: () -> Unit = {},
    onImportZip: () -> Unit,
    onCreateManual: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Añadir facturas",
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                text = "Escanea con la cámara, selecciona fotos, un PDF digital o un .zip completo.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))

            ScanOptionRow(
                icon = Icons.Outlined.CameraAlt,
                title = "Escanear factura con cámara",
                subtitle = "Recorte automático de ticket + OCR + IA local",
                highlight = true,
                onClick = { onDismiss(); onScanCamera() }
            )
            ScanOptionRow(
                icon = Icons.Outlined.PhotoLibrary,
                title = "Importar fotos de galería",
                subtitle = "Elige una o varias fotos de tickets",
                onClick = { onDismiss(); onPickGallery() }
            )
            ScanOptionRow(
                icon = Icons.Outlined.PictureAsPdf,
                title = "Importar ticket PDF digital",
                subtitle = "Compatible con Mercadona, Lidl Plus, Consum, ECI o correo",
                onClick = { onDismiss(); onImportPdf() }
            )
            ScanOptionRow(
                icon = Icons.Outlined.FolderZip,
                title = "Importar lote desde .zip",
                subtitle = "Importa lotes completos saltando duplicados",
                onClick = { onDismiss(); onImportZip() }
            )
            ScanOptionRow(
                icon = Icons.Outlined.EditNote,
                title = "Registrar compra manual",
                subtitle = "Añade un ticket o gasto sin foto",
                onClick = { onDismiss(); onCreateManual() }
            )
        }
    }
}

@Composable
private fun ScanOptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    highlight: Boolean = false,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (highlight) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            }
        ),
        border = BorderStroke(
            1.dp,
            if (highlight) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.outline
        )
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (highlight) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surface
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (highlight) Color.White else MaterialTheme.colorScheme.primary
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun CategoryPickerDialog(
    currentCategory: ExpenseCategory,
    productName: String,
    onDismiss: () -> Unit,
    onSelect: (ExpenseCategory, Boolean) -> Unit
) {
    var rememberRule by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Categoría de producto", style = MaterialTheme.typography.titleLarge)
                Text(
                    productName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column {
                LazyColumn(
                    modifier = Modifier.height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(ExpenseCategory.entries) { cat ->
                        val selected = cat == currentCategory
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(cat, rememberRule) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) Color(cat.colorHex).copy(alpha = 0.16f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            border = if (selected) BorderStroke(1.5.dp, Color(cat.colorHex)) else null
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(cat.emoji, style = MaterialTheme.typography.titleMedium)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(cat.displayName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { rememberRule = !rememberRule },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = rememberRule, onCheckedChange = { rememberRule = it })
                    Text(
                        "Recordar para futuras facturas",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cerrar") }
        }
    )
}

@Composable
fun BatchProgressDialog(
    progress: BatchProgress,
    onDismiss: () -> Unit,
    onCancel: () -> Unit = {},
    onSwitchToFastOcr: () -> Unit = {}
) {
    if (!progress.isRunning && progress.completedMessage == null) return
    AlertDialog(
        onDismissRequest = { if (!progress.isRunning) onDismiss() },
        title = { Text(progress.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (progress.isRunning) {
                    if (progress.total > 0) {
                        LinearProgressIndicator(
                            progress = { (progress.current.toFloat() / progress.total).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            "${progress.current} de ${progress.total} · ${progress.currentLabel}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                            Text(progress.currentLabel, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                progress.completedMessage?.let { msg ->
                    Text(msg, style = MaterialTheme.typography.bodyLarge)
                }
                if (progress.engineStatusLabel.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                    ) {
                        Text(
                            text = progress.engineStatusLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
                if (progress.importedCount > 0 || progress.skippedDuplicates > 0) {
                    Text(
                        "Procesadas: ${progress.importedCount} · Duplicadas: ${progress.skippedDuplicates} · Revisar: ${progress.reviewNeededCount}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            if (!progress.isRunning) {
                Button(onClick = onDismiss) { Text("Aceptar") }
            } else {
                OutlinedButton(onClick = onSwitchToFastOcr) { Text("Solo OCR rápido") }
            }
        },
        dismissButton = {
            if (progress.isRunning) {
                TextButton(onClick = onCancel) { Text("Cancelar") }
            }
        }
    )
}

@Composable
fun SyncProgressDialog(
    progress: SyncProgress,
    onDismiss: () -> Unit
) {
    if (!progress.isSyncing && progress.completedMessage == null && progress.error == null) return
    AlertDialog(
        onDismissRequest = { if (!progress.isSyncing) onDismiss() },
        title = {
            Text(
                when {
                    progress.isSyncing -> "Sincronizando con Google Drive"
                    progress.error != null -> "Error de Google Drive"
                    else -> "Sincronización completada"
                }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (progress.isSyncing) {
                    if (progress.total > 0) {
                        LinearProgressIndicator(
                            progress = { (progress.current.toFloat() / progress.total).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    Text(progress.stepLabel, style = MaterialTheme.typography.bodyMedium)
                }
                progress.completedMessage?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
                progress.error?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            if (!progress.isSyncing) {
                Button(onClick = onDismiss) { Text("Cerrar") }
            }
        }
    )
}

@Composable
fun OtaUpdateDialog(
    state: UpdateUiState,
    currentVersion: String,
    onConfirmDownload: (ReleaseInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onDismiss: () -> Unit,
    onOpenInstallSettings: () -> Unit,
    onRetryInstall: () -> Unit,
    onDismissPermission: () -> Unit
) {
    val release = state.availableRelease
    if (release != null) {
        val sizeMb = if (release.apkSizeBytes > 0L) {
            String.format(Locale.US, "%.1f MB", release.apkSizeBytes / (1024.0 * 1024.0))
        } else {
            "tamaño desconocido"
        }
        val cleanNotes = remember(release.releaseNotes) {
            AppUpdateManager.cleanMarkdownNotes(release.releaseNotes)
        }

        AlertDialog(
            onDismissRequest = { if (!state.isDownloading) onDismiss() },
            title = {
                Text(
                    if (state.isDownloading) "Descargando Céntimo ${release.tagName}"
                    else "Nueva versión ${release.tagName}"
                )
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (state.isDownloading) {
                        LinearProgressIndicator(
                            progress = { (state.downloadPercent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            "${state.downloadPercent}% descargado ($sizeMb)",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    } else {
                        Text(
                            "Tu versión actual es v$currentVersion. Hay un paquete oficial listo ($sizeMb).",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (cleanNotes.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            ) {
                                Text(
                                    text = cleanNotes,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (!state.isDownloading) {
                    Button(onClick = { onConfirmDownload(release) }) {
                        Text("Actualizar ahora")
                    }
                }
            },
            dismissButton = {
                if (state.isDownloading) {
                    TextButton(onClick = onCancelDownload) { Text("Cancelar") }
                } else {
                    TextButton(onClick = onDismiss) { Text("Más tarde") }
                }
            }
        )
    }

    if (state.needsInstallPermission) {
        AlertDialog(
            onDismissRequest = onDismissPermission,
            title = { Text("Permiso para instalar") },
            text = {
                Text(
                    "Activa «Permitir desde esta fuente» para Céntimo en los ajustes de Android y luego pulsa «Instalar APK».",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(onClick = onOpenInstallSettings) {
                    Text("Abrir ajustes")
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = onDismissPermission) { Text("Cerrar") }
                    TextButton(onClick = onRetryInstall) { Text("Instalar APK") }
                }
            }
        )
    }
}
