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
import androidx.compose.material.icons.outlined.Add
import com.rherale.centimo.ui.theme.AutoAwesome
import com.rherale.centimo.ui.theme.Book
import androidx.compose.material.icons.outlined.CheckCircle
import com.rherale.centimo.ui.theme.CloudSync
import com.rherale.centimo.ui.theme.ContentCopy
import com.rherale.centimo.ui.theme.DeleteOutline
import com.rherale.centimo.ui.theme.DocumentScanner
import com.rherale.centimo.ui.theme.Download
import com.rherale.centimo.ui.theme.Eco
import androidx.compose.material.icons.outlined.Edit
import com.rherale.centimo.ui.theme.FolderOpen
import com.rherale.centimo.ui.theme.FolderZip
import androidx.compose.material.icons.outlined.Info
import com.rherale.centimo.ui.theme.OpenInBrowser
import androidx.compose.material.icons.outlined.Refresh
import com.rherale.centimo.ui.theme.SaveAlt
import androidx.compose.material.icons.outlined.Share
import com.rherale.centimo.ui.theme.Speed
import com.rherale.centimo.ui.theme.SystemUpdate
import androidx.compose.material3.AlertDialog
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
import com.rherale.centimo.ai.BenchmarkUiState
import com.rherale.centimo.data.AppSettings
import com.rherale.centimo.data.DriveSyncMode
import com.rherale.centimo.domain.AcceleratorPreference
import com.rherale.centimo.domain.AiModelCatalog
import com.rherale.centimo.domain.AiModelSpec
import com.rherale.centimo.domain.AnalysisMode
import com.rherale.centimo.domain.CategoryRule
import com.rherale.centimo.domain.DownloadState
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.NutritionSyncProgress
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.drive.AppsScriptDriveSyncManager
import com.rherale.centimo.ui.Formatters
import com.rherale.centimo.ui.components.CategoryPickerDialog
import com.rherale.centimo.ui.components.CategoryPill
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
    isPaddleOcrBundled: Boolean = true,
    benchmarkState: BenchmarkUiState = BenchmarkUiState(),
    nutritionCacheCount: Int = 0,
    nutritionSyncProgress: NutritionSyncProgress = NutritionSyncProgress(),
    onSetPaddleOcrEnabled: (Boolean) -> Unit = {},
    onRunBenchmark: () -> Unit = {},
    onApplyRecommendedSettings: () -> Unit = {},
    onSavePersonalRule: (String, String, ExpenseCategory) -> Unit = { _, _, _ -> },
    onDeletePersonalRule: (String) -> Unit = {},
    onApplyAllPersonalRules: () -> Unit = {},
    onDownloadModel: (AiModelSpec) -> Unit,
    onCancelDownload: () -> Unit,
    onDeleteModel: (AiModelSpec) -> Unit,
    onActivateModel: (String) -> Unit,
    onImportLocalModel: (AiModelSpec) -> Unit,
    onSetAnalysisMode: (AnalysisMode) -> Unit,
    onSetAccelerator: (AcceleratorPreference) -> Unit,
    onCleanAndRecategorizeAll: () -> Unit = {},
    onReanalyzePendingWithAi: () -> Unit = {},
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
    var editingRule by remember { mutableStateOf<CategoryRule?>(null) }
    var showNewRuleDialog by remember { mutableStateOf(false) }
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
    val pendingAiCount = remember(receipts) { receipts.count { it.isPendingAiAnalysis } }
    val analyzedByAiCount = remember(receipts) { receipts.count { it.isAnalyzedByAi } }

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
                        Text("Re-procesamiento y limpieza masiva", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Tienes ${receipts.size} facturas ($analyzedByAiCount analizadas con IA · $pendingAiCount pendientes sin IA).",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onReanalyzePendingWithAi,
                            enabled = pendingAiCount > 0,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.AutoAwesome, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (pendingAiCount > 0) "Analizar solo pendientes con IA ($pendingAiCount)"
                                else "Todas las facturas ya tienen IA",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = onCleanAndRecategorizeAll,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Limpiar y re-clasificar todas (rápido)")
                        }
                        TextButton(
                            onClick = onReanalyzeAllWithAi,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Re-analizar todas desde cero con IA (${receipts.size})")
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

        // Double-Layer Built-in OCR Card (ML Kit + PaddleOCR v5 ONNX)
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
                        Icon(Icons.Outlined.DocumentScanner, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Doble capa OCR integrada", style = MaterialTheme.typography.titleMedium)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "PaddleOCR v5 Latin (ONNX en el APK)",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                if (isPaddleOcrBundled) {
                                    "Capa 1 ML Kit (~0,2 s) → si hay descuadre o arrugas entra automáticamente Capa 2 PaddleOCR v5 sin descargar nada."
                                } else {
                                    "Modelos PaddleOCR no detectados en los recursos del paquete."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = settings.paddleOcrEnabled && isPaddleOcrBundled,
                            enabled = isPaddleOcrBundled,
                            onCheckedChange = onSetPaddleOcrEnabled
                        )
                    }
                }
            }
        }

        // Hardware Profiler & On-Device AI Benchmark Card
        item {
            val hw = benchmarkState.hardware
            val rec = benchmarkState.report?.recommendation ?: benchmarkState.quickRecommendation
            val report = benchmarkState.report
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
                        Icon(Icons.Outlined.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Benchmark IA y Recomendador", style = MaterialTheme.typography.titleMedium)
                    }

                    if (hw != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    "${hw.deviceModel} · ${hw.socModel}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    String.format(
                                        Locale.forLanguageTag("es-ES"),
                                        "RAM: %.1f GB (%.1f GB libres) · %d núcleos · Libre: %.1f GB · %s",
                                        hw.totalRamGb,
                                        hw.availRamGb,
                                        hw.cpuCores,
                                        hw.freeStorageGb,
                                        if (hw.hasVulkanGpu) "GPU Vulkan" else "Solo CPU"
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (rec != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    "Recomendado: ${rec.recommendedLabel}",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Text(
                                    rec.tierBadge,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    rec.reasoning,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (benchmarkState.isRunning) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(
                                benchmarkState.stepLabel.ifBlank { "Ejecutando benchmark..." },
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    } else if (report != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    "Resultados reales en este teléfono",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                report.mlKitOcrMs?.let { ms ->
                                    Text(
                                        "• Capa 1 (ML Kit OCR): $ms ms (${report.mlKitCharsRead} caract.)",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                                report.paddleOcrMs?.let { ms ->
                                    val epNote = report.paddleExecutionProvider.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""
                                    Text(
                                        "• Capa 2 (PaddleOCR v5$epNote): $ms ms (${report.paddleCharsRead} caract.)",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                                Text(
                                    "• Índice CPU inferencia: ${report.cpuScore} / 1000",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                if (report.nativeCpuFeatures.isNotBlank()) {
                                    Text(
                                        "• Motor nativo C++: ${report.nativeCpuFeatures}",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                                if (report.thermalStart.isNotBlank()) {
                                    val thermalLine = if (report.thermalEnd.isNotBlank() && report.thermalEnd != report.thermalStart) {
                                        "• Estado térmico: ${report.thermalStart} → ${report.thermalEnd}"
                                    } else {
                                        "• Estado térmico: ${report.thermalStart}"
                                    }
                                    Text(thermalLine, style = MaterialTheme.typography.bodyMedium)
                                }
                                report.activeLlmModelName?.let { name ->
                                    val npuTag = report.activeLlmNpuStatus?.let { " · NPU: $it" } ?: ""
                                    val specTag = if (report.speculativeActive) " · Speculative ON" else ""
                                    Text(
                                        "• IA activa: $name$npuTag$specTag",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (report.backendResults.isNotEmpty()) {
                                        report.backendResults.forEach { b ->
                                            val line = if (b.isSuccess) {
                                                val extras = buildList {
                                                    if (b.decodeTokens > 0) add("${b.decodeTokens} tok")
                                                    if (b.expectedItemsCount > 0 && b.validItemsCount >= 0) {
                                                        if (b.validItemsCount >= b.expectedItemsCount) {
                                                            add("${b.validItemsCount}/${b.expectedItemsCount} OK")
                                                        } else {
                                                            add("⚠ JSON ${b.validItemsCount}/${b.expectedItemsCount}")
                                                        }
                                                    }
                                                    if (b.kvReused) add("0-Prefill")
                                                    if (b.specAccepted > 0) add("+${b.specAccepted} spec")
                                                    if (b.ramRssMb > 0.0) add(String.format(Locale.forLanguageTag("es-ES"), "RSS %.0f MB", b.ramRssMb))
                                                }.joinToString(" · ")
                                                val extraSuffix = if (extras.isNotBlank()) " · $extras" else ""
                                                if (b.decodeTokPerSec > 0.5) {
                                                    String.format(
                                                        Locale.forLanguageTag("es-ES"),
                                                        "   ▸ %s: %.1f s · Decode %.1f tok/s · Prefill %.1f tok/s · TTFT %.2f s%s",
                                                        b.backendLabel,
                                                        b.wallMs / 1000.0,
                                                        b.decodeTokPerSec,
                                                        b.prefillTokPerSec,
                                                        b.ttftSec,
                                                        extraSuffix
                                                    )
                                                } else {
                                                    String.format(
                                                        Locale.forLanguageTag("es-ES"),
                                                        "   ▸ %s: %.1f s (%d tok salida)%s",
                                                        b.backendLabel,
                                                        b.wallMs / 1000.0,
                                                        b.decodeTokens,
                                                        extraSuffix
                                                    )
                                                }
                                            } else {
                                                "   ▸ ${b.backendLabel}: falló (${b.error})"
                                            }
                                            Text(line, style = MaterialTheme.typography.labelMedium)
                                        }
                                    } else {
                                        val llmSummary = when {
                                            report.activeLlmError != null -> "falló (${report.activeLlmError})"
                                            report.activeLlmMs != null -> String.format(
                                                Locale.forLanguageTag("es-ES"),
                                                "%.1f s (%s)",
                                                report.activeLlmMs / 1000.0,
                                                report.activeLlmBackend ?: "local"
                                            )
                                            else -> "sin medir"
                                        }
                                        Text("   ▸ $llmSummary", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onRunBenchmark,
                            enabled = !benchmarkState.isRunning,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (report == null) "Ejecutar benchmark" else "Repetir benchmark",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (rec != null) {
                            OutlinedButton(
                                onClick = onApplyRecommendedSettings,
                                enabled = !benchmarkState.isRunning
                            ) {
                                Text("Aplicar", maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        // Personal Dictionary Card ("Mi diccionario personal")
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.Book, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Mi diccionario personal (${categoryRules.size})", style = MaterialTheme.typography.titleMedium)
                        }
                        TextButton(onClick = { showNewRuleDialog = true }) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Añadir")
                        }
                    }
                    Text(
                        "Enséñale a Céntimo abreviaturas raras de tus tickets (p. ej. «PLUMA» → «Pluma ibérica» en Carnicería). Se aplican automáticamente en futuros escaneos.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (categoryRules.isEmpty()) {
                        Text(
                            "Todavía no tienes reglas personalizadas. También puedes crearlas al editar cualquier producto en un ticket.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            categoryRules.take(25).forEach { rule ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = if (rule.displayName.isNotBlank() &&
                                                    !rule.displayName.equals(rule.normalizedPattern, ignoreCase = true)
                                                ) {
                                                    "${rule.normalizedPattern} → ${rule.displayName}"
                                                } else {
                                                    rule.normalizedPattern
                                                },
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                "${rule.category.emoji} ${rule.category.displayName}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(onClick = { editingRule = rule }) {
                                            Icon(Icons.Outlined.Edit, contentDescription = "Editar regla", modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(onClick = { onDeletePersonalRule(rule.normalizedPattern) }) {
                                            Icon(
                                                Icons.Outlined.DeleteOutline,
                                                contentDescription = "Borrar regla",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (receipts.isNotEmpty()) {
                            OutlinedButton(
                                onClick = onApplyAllPersonalRules,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Aplicar diccionario a facturas existentes")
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
                Text("Modelos Hugging Face (LiteRT-LM & GGUF)", style = MaterialTheme.typography.titleMedium)
            }
        }

        items(AiModelCatalog.models, key = { it.id }) { spec ->
            val isDownloaded = spec.id in downloadedModelIds
            val isActive = settings.activeModelId == spec.id
            val isThisDownloading = downloadState.isDownloading && downloadState.modelId == spec.id
            val activeRec = benchmarkState.report?.recommendation ?: benchmarkState.quickRecommendation
            val isRecommendedForDevice = activeRec?.recommendedModelId == spec.id
            val estSeconds = activeRec?.estimatedSecondsByModelId?.get(spec.id)

            ModelSpecCard(
                spec = spec,
                isDownloaded = isDownloaded,
                isActive = isActive,
                isRecommendedForDevice = isRecommendedForDevice,
                estimatedSeconds = estSeconds,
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

    if (showNewRuleDialog || editingRule != null) {
        PersonalRuleEditorDialog(
            initial = editingRule,
            onDismiss = {
                showNewRuleDialog = false
                editingRule = null
            },
            onSave = { pattern, displayName, category ->
                onSavePersonalRule(pattern, displayName, category)
                showNewRuleDialog = false
                editingRule = null
            }
        )
    }
}

@Composable
private fun PersonalRuleEditorDialog(
    initial: CategoryRule?,
    onDismiss: () -> Unit,
    onSave: (String, String, ExpenseCategory) -> Unit
) {
    var pattern by remember(initial) { mutableStateOf(initial?.normalizedPattern ?: "") }
    var displayName by remember(initial) { mutableStateOf(initial?.displayName ?: "") }
    var category by remember(initial) { mutableStateOf(initial?.category ?: ExpenseCategory.CARNICERIA_PESCADERIA) }
    var showCatPicker by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Nueva regla de diccionario" else "Editar regla") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = pattern,
                    onValueChange = { pattern = it },
                    label = { Text("Texto en el ticket (p. ej. PLUMA)") },
                    singleLine = true,
                    enabled = initial == null,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Nombre claro (opcional, p. ej. Pluma ibérica)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                CategoryPill(category = category, onClick = { showCatPicker = true })
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(pattern.trim(), displayName.trim(), category) },
                enabled = pattern.isNotBlank()
            ) { Text("Guardar") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )

    if (showCatPicker) {
        CategoryPickerDialog(
            currentCategory = category,
            productName = displayName.ifBlank { pattern },
            onDismiss = { showCatPicker = false },
            onSelect = { selected, _ ->
                category = selected
                showCatPicker = false
            }
        )
    }
}

@Composable
private fun ModelSpecCard(
    spec: AiModelSpec,
    isDownloaded: Boolean,
    isActive: Boolean,
    isRecommendedForDevice: Boolean = false,
    estimatedSeconds: Double? = null,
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(spec.displayName, style = MaterialTheme.typography.titleMedium)
                    }
                    if (isRecommendedForDevice) {
                        Spacer(Modifier.height(2.dp))
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "★ Recomendado para tu móvil",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    val estLabel = estimatedSeconds?.let {
                        String.format(Locale.forLanguageTag("es-ES"), " · ~%.0f s/ticket IA", it)
                    } ?: ""
                    Text(
                        "${spec.runtime.label} · ${spec.badge} · ${spec.sizeGbLabel} · ~${spec.ramEstimateGb} GB RAM$estLabel",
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
                    if (spec.downloadUrl.isNotBlank()) {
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
                    } else {
                        OutlinedButton(
                            onClick = onImportLocal,
                            enabled = !anyDownloadActive,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Importar .gguf local")
                        }
                    }
                }
            }
        }
    }
}
