package com.rherale.centimo.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rherale.centimo.BuildConfig
import com.rherale.centimo.data.AppSettings
import com.rherale.centimo.domain.AcceleratorPreference
import com.rherale.centimo.domain.AiModelCatalog
import com.rherale.centimo.domain.AiModelSpec
import com.rherale.centimo.domain.AnalysisMode
import com.rherale.centimo.domain.CategoryRule
import com.rherale.centimo.domain.DownloadState
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.ui.Formatters
import com.rherale.centimo.update.UpdateUiState
import java.util.Locale

@Composable
fun SettingsAiDriveScreen(
    receipts: List<Receipt>,
    categoryRules: List<CategoryRule>,
    settings: AppSettings,
    downloadedModelIds: Set<String>,
    downloadState: DownloadState,
    updateUiState: UpdateUiState,
    onDownloadModel: (AiModelSpec) -> Unit,
    onCancelDownload: () -> Unit,
    onDeleteModel: (AiModelSpec) -> Unit,
    onActivateModel: (String) -> Unit,
    onImportLocalModel: (AiModelSpec) -> Unit,
    onSetAnalysisMode: (AnalysisMode) -> Unit,
    onSetAccelerator: (AcceleratorPreference) -> Unit,
    onReanalyzeAllWithAi: () -> Unit,
    onSaveExcelDocument: () -> Unit,
    onShareExcel: () -> Unit,
    onShareBackupZip: () -> Unit,
    onConnectAndSyncDrive: () -> Unit,
    onDisconnectDrive: () -> Unit,
    onCheckUpdates: () -> Unit,
    onOpenGitHubReleases: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showDriveHelp by remember { mutableStateOf(false) }

    val unsyncedCount = remember(receipts) { receipts.count { it.drivePhotoFileId.isNullOrBlank() } }
    val heuristicCount = remember(receipts) { receipts.count { it.analysisEngine == "ocr-heuristico" } }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Motor IA y Google Drive", style = MaterialTheme.typography.headlineMedium)
            Text(
                "Modelos locales de Hugging Face (16 GB RAM) y copia en tu Google Drive.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Google Drive & Excel Section
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Outlined.CloudSync, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Google Drive y Excel (.xlsx)", style = MaterialTheme.typography.titleMedium)
                    }

                    Text(
                        if (settings.driveConnected) {
                            "Conectado a carpeta Centimo/ · Última sincronización: ${Formatters.timestamp(settings.lastDriveSyncAt)} · Fotos pendientes: $unsyncedCount"
                        } else {
                            "Genera el Excel multi-hoja al instante o conecta Google Drive para subir automáticamente las fotos y actualizar Centimo_Gastos.xlsx."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Button(
                        onClick = onConnectAndSyncDrive,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.CloudSync, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (settings.driveConnected) "Sincronizar ahora con Drive ($unsyncedCount nuevas)"
                            else "Conectar y sincronizar con Google Drive"
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onSaveExcelDocument,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.SaveAlt, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Guardar .xlsx")
                        }
                        OutlinedButton(
                            onClick = onShareExcel,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Compartir .xlsx")
                        }
                    }

                    OutlinedButton(
                        onClick = onShareBackupZip,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Backup completo (.zip fotos + Excel)", maxLines = 1)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { showDriveHelp = !showDriveHelp }) {
                            Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (showDriveHelp) "Ocultar guía OAuth" else "¿Cómo activar OAuth?")
                        }
                        if (settings.driveConnected) {
                            TextButton(onClick = onDisconnectDrive) {
                                Text("Desconectar", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }

                    if (showDriveHelp) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                        ) {
                            Text(
                                text = "1) Guardar/Compartir .xlsx funciona desde el día 1 eligiendo Drive en el menú del sistema.\n" +
                                    "2) Para sincronización automática directa, habilita Google Drive API en Google Cloud Console con paquete com.rherale.centimo y tu huella SHA-1 (instrucciones paso a paso en GOOGLE_DRIVE_SETUP.md).",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        }

        // Batch Re-analyze Card
        if (receipts.isNotEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Re-procesamiento masivo con IA", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Tienes ${receipts.size} facturas guardadas ($heuristicCount con parser básico). Al descargar un modelo de Hugging Face puedes re-analizarlas todas en un toque.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onReanalyzeAllWithAi,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Re-analizar todas las facturas con IA")
                        }
                        if (categoryRules.isNotEmpty()) {
                            Text(
                                "Reglas de categoría aprendidas: ${categoryRules.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
            }
        }

        // Model Catalog Header
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Modelos Hugging Face (LiteRT-LM)", style = MaterialTheme.typography.titleMedium)
            }
        }

        items(AiModelCatalog.models, key = { it.id }) { spec ->
            val isDownloaded = spec.id in downloadedModelIds
            val isActive = settings.activeModelId == spec.id
            val isThisDownloading = downloadState.isDownloading && downloadState.modelId == spec.id

            ModelSpecCard(
                spec = spec,
                isDownloaded = isDownloaded,
                isActive = isActive,
                isDownloading = isThisDownloading,
                downloadState = downloadState,
                anyDownloadActive = downloadState.isDownloading,
                onDownload = { onDownloadModel(spec) },
                onCancelDownload = onCancelDownload,
                onActivate = { onActivateModel(spec.id) },
                onDelete = { onDeleteModel(spec) },
                onImportLocal = { onImportLocalModel(spec) }
            )
        }

        // Analysis Mode & Hardware Accelerator
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Modo de análisis", style = MaterialTheme.typography.titleMedium)
                    AnalysisMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSetAnalysisMode(mode) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.analysisMode == mode,
                                onClick = { onSetAnalysisMode(mode) }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(mode.displayName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                Text(
                                    mode.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text("Aceleración en móvil", style = MaterialTheme.typography.titleMedium)
                    AcceleratorPreference.entries.forEach { acc ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSetAccelerator(acc) }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.accelerator == acc,
                                onClick = { onSetAccelerator(acc) }
                            )
                            Text(acc.displayName, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        }

        // GitHub OTA Updates Card (estilo SkiApp)
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Outlined.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Actualizaciones OTA (GitHub)", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        "Versión instalada: Céntimo v${BuildConfig.VERSION_NAME} · Repositorio oficial RHerAle/Centimo",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onCheckUpdates,
                            enabled = !updateUiState.isChecking && !updateUiState.isDownloading,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (updateUiState.isChecking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(if (updateUiState.isChecking) "Buscando..." else "Buscar actualización")
                        }
                        OutlinedButton(onClick = onOpenGitHubReleases) {
                            Text("Releases")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelSpecCard(
    spec: AiModelSpec,
    isDownloaded: Boolean,
    isActive: Boolean,
    isDownloading: Boolean,
    downloadState: DownloadState,
    anyDownloadActive: Boolean,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onActivate: () -> Unit,
    onDelete: () -> Unit,
    onImportLocal: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isActive && isDownloaded) {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            width = if (isActive && isDownloaded) 1.5.dp else 1.dp,
            color = if (isActive && isDownloaded) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline
        )
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(spec.displayName, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${spec.badge} · ${spec.sizeGbLabel} · ~${spec.ramEstimateGb} GB RAM",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (isDownloaded) {
                    Icon(
                        Icons.Outlined.CheckCircle,
                        contentDescription = "Descargado",
                        tint = MaterialTheme.colorScheme.secondary
                    )
                }
            }

            Text(
                spec.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (isDownloading) {
                val pct = (downloadState.progressFraction * 100).toInt()
                val speed = String.format(Locale.US, "%.1f MB/s", downloadState.speedMbps)
                LinearProgressIndicator(
                    progress = { downloadState.progressFraction },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${Formatters.bytesReadable(downloadState.downloadedBytes)} / ${Formatters.bytesReadable(downloadState.totalBytes)} ($pct% · $speed)",
                        style = MaterialTheme.typography.labelMedium
                    )
                    TextButton(onClick = onCancelDownload) {
                        Text("Cancelar", color = MaterialTheme.colorScheme.error)
                    }
                }
            } else if (isDownloaded) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isActive) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.15f)
                        ) {
                            Text(
                                "Modelo activo",
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                color = MaterialTheme.colorScheme.secondary,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        Button(onClick = onActivate) {
                            Text("Usar este modelo")
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Borrar modelo", tint = Color(0xFFB3261E))
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onDownload,
                        enabled = !anyDownloadActive,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Descargar")
                    }
                    OutlinedButton(
                        onClick = onImportLocal,
                        enabled = !anyDownloadActive
                    ) {
                        Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Archivo local")
                    }
                }
            }
        }
    }
}
