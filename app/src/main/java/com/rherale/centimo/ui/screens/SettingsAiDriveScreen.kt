package com.rherale.centimo.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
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
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.OpenInBrowser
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File
import com.rherale.centimo.BuildConfig
import com.rherale.centimo.data.AppSettings
import com.rherale.centimo.data.DriveSyncMode
import com.rherale.centimo.domain.AcceleratorPreference
import com.rherale.centimo.domain.AiModelCatalog
import com.rherale.centimo.domain.AiModelSpec
import com.rherale.centimo.domain.AnalysisMode
import com.rherale.centimo.domain.CategoryRule
import com.rherale.centimo.domain.DownloadState
import com.rherale.centimo.domain.NutritionSyncProgress
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.drive.AppsScriptDriveSyncManager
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
    installedSha1: String,
    nutritionCacheCount: Int = 0,
    nutritionSyncProgress: NutritionSyncProgress = NutritionSyncProgress(),
    onDownloadModel: (AiModelSpec) -> Unit,
    onCancelDownload: () -> Unit,
    onDeleteModel: (AiModelSpec) -> Unit,
    onActivateModel: (String) -> Unit,
    onImportLocalModel: (AiModelSpec) -> Unit,
    onSetAnalysisMode: (AnalysisMode) -> Unit,
    onSetAccelerator: (AcceleratorPreference) -> Unit,
    onReanalyzeAllWithAi: () -> Unit,
    onSetNutritionLookupEnabled: (Boolean) -> Unit = {},
    onEnrichAllNutrition: () -> Unit = {},
    onClearNutritionCache: () -> Unit = {},
    onSaveExcelDocument: () -> Unit,
    onShareExcel: () -> Unit,
    onShareBackupZip: () -> Unit,
    onRestoreBackupZip: () -> Unit = {},
    onSetDriveSyncMode: (DriveSyncMode) -> Unit,
    onSyncViaBridge: (String, String) -> Unit,
    onSyncViaBridgeDataOnly: (String, String) -> Unit = { _, _ -> },
    onOpenAppsScriptPortal: () -> Unit,
    onConnectAndSyncDrive: () -> Unit,
    onConnectAndSyncDriveDataOnly: () -> Unit = {},
    onSetAutoFreeSyncedPhotos: (Boolean) -> Unit = {},
    onFreeSyncedLocalPhotos: () -> Unit = {},
    onChooseGoogleAccount: () -> Unit,
    onDisconnectDrive: () -> Unit,
    onShowMessage: (String) -> Unit,
    onCheckUpdates: () -> Unit,
    onOpenGitHubReleases: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showDriveHelp by remember { mutableStateOf(false) }
    var bridgeUrlInput by remember(settings.driveBridgeUrl) { mutableStateOf(settings.driveBridgeUrl) }
    var bridgeTokenInput by remember(settings.driveBridgeToken) { mutableStateOf(settings.driveBridgeToken) }

    LaunchedEffect(settings.driveBridgeToken) {
        if (bridgeTokenInput.isBlank() && settings.driveBridgeToken.isNotBlank()) {
            bridgeTokenInput = settings.driveBridgeToken
        }
    }

    fun copyToClipboard(label: String, text: String, toast: String) {
        val cm = context.getSystemService(ClipboardManager::class.java)
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        onShowMessage(toast)
    }

    val unsyncedCount = remember(receipts) {
        receipts.count { it.drivePhotoFileId.isNullOrBlank() && it.imagePath.isNotBlank() && File(it.imagePath).exists() }
    }
    val syncedLocalStats = remember(receipts) {
        var count = 0
        var bytes = 0L
        receipts.forEach { r ->
            if (!r.drivePhotoFileId.isNullOrBlank() && r.imagePath.isNotBlank()) {
                val f = File(r.imagePath)
                if (f.exists()) {
                    count++
                    bytes += f.length()
                }
            }
        }
        count to (bytes / (1024.0 * 1024.0))
    }
    val syncedLocalCount = syncedLocalStats.first
    val syncedLocalMb = syncedLocalStats.second
    val heuristicCount = remember(receipts) { receipts.count { it.analysisEngine == "ocr-heuristico" } }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Motor IA y Google Drive", style = MaterialTheme.typography.headlineMedium)
            Text(
                "Modelos de IA 100% en tu móvil (Hugging Face) y copia en tu Google Drive.",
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
                            "Sincronización bidireccional (Centimo/ + Centimo_Backup.json) · Última: ${Formatters.timestamp(settings.lastDriveSyncAt)} · Fotos por subir: $unsyncedCount"
                        } else {
                            "Restaura historial al cambiar de móvil o sincroniza datos, Excel Pro y fotos en tu Google Drive (las fotos en la nube no ocupan memoria local)."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = settings.driveSyncMode == DriveSyncMode.OAUTH,
                            onClick = { onSetDriveSyncMode(DriveSyncMode.OAUTH) },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                        ) { Text("Cuenta Google") }
                        SegmentedButton(
                            selected = settings.driveSyncMode == DriveSyncMode.BRIDGE,
                            onClick = { onSetDriveSyncMode(DriveSyncMode.BRIDGE) },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                        ) { Text("Puente personal") }
                    }

                    if (settings.driveSyncMode == DriveSyncMode.OAUTH) {
                        if (settings.driveAccountEmail.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                            ) {
                                Text(
                                    text = "Cuenta seleccionada: ${settings.driveAccountEmail}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }

                        Button(
                            onClick = onConnectAndSyncDrive,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.CloudSync, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (settings.driveConnected) "Sincronizar todo ($unsyncedCount fotos nuevas)"
                                else "Conectar y sincronizar con Drive",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = onConnectAndSyncDriveDataOnly,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Sincronizar solo datos (sin fotos)", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        OutlinedButton(
                            onClick = onChooseGoogleAccount,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Elegir / cambiar cuenta Google")
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "Conexión personal en 60s (sin Google Cloud Console):",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "1. Pulsa «Copiar script» y ábrelo en script.google.com.\n" +
                                        "2. Pulsa Implementar → Nueva implementación → Aplicación web → Quién tiene acceso: Cualquier usuario.\n" +
                                        "3. Pega aquí la URL (/exec) y pulsa Sincronizar.",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    "Solo uso personal: no compartas tu URL ni tu clave con otras personas.",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            val token = bridgeTokenInput.ifBlank { "centimo_personal" }
                                            val code = AppsScriptDriveSyncManager.generateAppsScriptCode(token)
                                            copyToClipboard("CentimoDriveBridge.gs", code, "Script copiado al portapapeles")
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Copiar script", maxLines = 1)
                                    }
                                    OutlinedButton(
                                        onClick = onOpenAppsScriptPortal,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Outlined.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Apps Script", maxLines = 1)
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = bridgeUrlInput,
                            onValueChange = { bridgeUrlInput = it },
                            label = { Text("URL de aplicación web (/exec)") },
                            placeholder = { Text("https://script.google.com/macros/s/.../exec") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = bridgeTokenInput,
                            onValueChange = { bridgeTokenInput = it },
                            label = { Text("Clave personal (SECRET_TOKEN)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { onSyncViaBridge(bridgeUrlInput, bridgeTokenInput) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.CloudSync, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (settings.driveConnected) "Sincronizar todo ($unsyncedCount fotos nuevas)"
                                else "Probar y sincronizar con Drive",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = { onSyncViaBridgeDataOnly(bridgeUrlInput, bridgeTokenInput) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Sincronizar solo datos (sin fotos)", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Borrar foto local tras subir a Drive", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "Conserva tus tickets en la nube y libéralos del móvil al instante.",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.autoFreeSyncedPhotos,
                            onCheckedChange = onSetAutoFreeSyncedPhotos
                        )
                    }

                    if (syncedLocalCount > 0) {
                        OutlinedButton(
                            onClick = onFreeSyncedLocalPhotos,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                String.format(
                                    Locale.forLanguageTag("es-ES"),
                                    "Liberar %d fotos ya en Drive (%.1f MB)",
                                    syncedLocalCount,
                                    syncedLocalMb
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onShareBackupZip,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.FolderZip, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Backup (.zip)", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onRestoreBackupZip,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Restaurar (.zip)", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { showDriveHelp = !showDriveHelp }) {
                            Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (showDriveHelp) "Ocultar ayuda" else "Ayuda OAuth / SHA-1")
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
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "• Céntimo usa el permiso no sensible drive.file: cada usuario guarda fotos y Excel solo en su propia carpeta Centimo/.\n" +
                                        "• Datos para Google Cloud Console del desarrollador:\n" +
                                        "  Paquete: ${context.packageName}",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    "SHA-1: $installedSha1",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace)
                                )
                                OutlinedButton(
                                    onClick = { copyToClipboard("Centimo SHA-1", installedSha1, "SHA-1 copiado al portapapeles") }
                                ) {
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Copiar SHA-1")
                                }
                                Text(
                                    text = "• Para uso individual rápido sin Google Cloud Console también tienes la pestaña «Puente personal».",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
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

        // Open Food Facts & Nutrition Card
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
                        Icon(Icons.Outlined.Eco, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Text("Nutrición y Open Food Facts", style = MaterialTheme.typography.titleMedium)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Consultar Open Food Facts", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text(
                                "Envía solo el nombre genérico o código EAN para obtener Nutri-Score, NOVA y aditivos. Frescos se resuelven sin conexión.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = settings.nutritionLookupEnabled,
                            onCheckedChange = onSetNutritionLookupEnabled
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onEnrichAllNutrition,
                            enabled = !nutritionSyncProgress.isRunning,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Evaluar cesta ($nutritionCacheCount en caché)", maxLines = 1)
                        }
                        if (nutritionCacheCount > 0) {
                            TextButton(onClick = onClearNutritionCache) {
                                Text("Limpiar caché", color = MaterialTheme.colorScheme.error)
                            }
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
                    TextButton(onClick = onOpenPrivacyPolicy) {
                        Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Política de privacidad")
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
