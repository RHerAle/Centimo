package com.rherale.centimo.drive

import com.rherale.centimo.data.BackupMergeEngine
import com.rherale.centimo.data.ReceiptRepository
import com.rherale.centimo.data.SettingsStore
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.SyncProgress
import com.rherale.centimo.export.LocalShareExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.Base64
import java.util.concurrent.TimeUnit

data class BridgeResponse(
    val ok: Boolean,
    val fileId: String? = null,
    val webViewLink: String? = null,
    val error: String? = null,
    val found: Boolean = false,
    val hasLegacyExcel: Boolean = false,
    val backupJson: String? = null,
    val base64: String? = null
)

class AppsScriptDriveSyncManager(
    private val repository: ReceiptRepository,
    private val settingsStore: SettingsStore,
    private val exporter: LocalShareExporter
) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun syncAll(webAppUrl: String, secretToken: String, syncPhotos: Boolean = true): Flow<SyncProgress> = flow {
        val cleanUrl = webAppUrl.trim()
        val cleanToken = secretToken.trim()

        if (!isValidAppsScriptUrl(cleanUrl)) {
            emit(
                SyncProgress(
                    isSyncing = false,
                    error = "La URL debe empezar por https://script.google.com/macros/s/..."
                )
            )
            return@flow
        }
        if (cleanToken.isBlank()) {
            emit(SyncProgress(isSyncing = false, error = "Introduce la clave personal del puente."))
            return@flow
        }

        try {
            emit(SyncProgress(isSyncing = true, stepLabel = "Conectando con tu Google Drive..."))
            val pingPayload = JSONObject().apply {
                put("token", cleanToken)
                put("action", "ping")
            }
            val pingResp = postJson(cleanUrl, pingPayload)
            if (!pingResp.ok) {
                emit(SyncProgress(isSyncing = false, error = pingResp.error ?: "No se pudo conectar al puente."))
                return@flow
            }

            val settings = settingsStore.settingsFlow.first()
            var restoredCount = 0
            var updatedCount = 0
            var deletedCount = 0
            var legacyBridgeOnly = false

            emit(SyncProgress(isSyncing = true, stepLabel = "Comprobando respaldo en Drive..."))
            val pullResp = postJson(
                cleanUrl,
                JSONObject().apply {
                    put("token", cleanToken)
                    put("action", "download_backup")
                }
            )
            if (pullResp.ok) {
                val rawJson = pullResp.backupJson
                if (pullResp.found && !rawJson.isNullOrBlank()) {
                    val remoteSnapshot = runCatching { BackupMergeEngine.decodeSnapshot(rawJson) }.getOrNull()
                    if (remoteSnapshot != null) {
                        val merged = BackupMergeEngine.merge(repository.buildLocalSnapshotForMerge(), remoteSnapshot)
                        repository.applyMergedSnapshot(merged)
                        restoredCount = merged.receiptsAdded
                        updatedCount = merged.receiptsUpdated
                        deletedCount = merged.receiptsDeleted
                    }
                } else if (!pullResp.found && pullResp.hasLegacyExcel && repository.receipts.value.isEmpty()) {
                    emit(
                        SyncProgress(
                            isSyncing = false,
                            error = "Existe un Centimo_Gastos.xlsx previo en Drive sin Centimo_Backup.json. Sincroniza primero desde el móvil anterior con la versión nueva del script."
                        )
                    )
                    return@flow
                }
            } else if (pullResp.error?.contains("Accion no soportada", ignoreCase = true) == true) {
                legacyBridgeOnly = true
                if (repository.receipts.value.isEmpty()) {
                    emit(
                        SyncProgress(
                            isSyncing = false,
                            error = "Tu Puente Apps Script usa una versión antigua y este móvil está vacío. Actualiza el script desde «Copiar script» para restaurar datos sin sobrescribir Excel."
                        )
                    )
                    return@flow
                }
            }

            val pendingPhotos = if (syncPhotos) {
                repository.receipts.value.filter {
                    it.drivePhotoFileId.isNullOrBlank() && it.imagePath.isNotBlank() && File(it.imagePath).exists()
                }
            } else {
                emptyList()
            }
            val totalSteps = pendingPhotos.size + if (legacyBridgeOnly) 1 else 2
            var uploadedCount = 0

            pendingPhotos.forEachIndexed { idx, r ->
                emit(
                    SyncProgress(
                        isSyncing = true,
                        stepLabel = "Subiendo foto ${idx + 1}/${pendingPhotos.size} (${r.merchantName})",
                        current = idx + 1,
                        total = totalSteps
                    )
                )
                val photoFile = File(r.imagePath)
                val safeMerchant = r.merchantName.replace(Regex("""[^A-Za-z0-9_-]"""), "_")
                val uidSuffix = r.resolvedSyncUid.replace(Regex("""[^A-Za-z0-9_-]"""), "_").takeLast(12)
                val driveName = "${r.dateIso.ifBlank { "ticket" }}_${safeMerchant}_$uidSuffix.jpg"
                val base64 = Base64.getEncoder().encodeToString(photoFile.readBytes())

                val payload = JSONObject().apply {
                    put("token", cleanToken)
                    put("action", "upload_photo")
                    put("fileName", driveName)
                    put("base64", base64)
                }
                val res = postJson(cleanUrl, payload)
                if (!res.ok || res.fileId.isNullOrBlank()) {
                    emit(
                        SyncProgress(
                            isSyncing = false,
                            error = res.error ?: "Error subiendo $driveName a Drive"
                        )
                    )
                    return@flow
                }
                uploadedCount++
                repository.updateDrivePhoto(r.id, res.fileId, res.webViewLink)
                if (settings.autoFreeSyncedPhotos) {
                    runCatching { photoFile.delete() }
                    repository.updateReceiptImagePath(r.id, "")
                }
            }

            if (!legacyBridgeOnly) {
                emit(
                    SyncProgress(
                        isSyncing = true,
                        stepLabel = "Subiendo Centimo_Backup.json a Drive...",
                        current = pendingPhotos.size + 1,
                        total = totalSteps
                    )
                )
                val backupJson = BackupMergeEngine.encodeSnapshot(repository.exportSnapshot())
                val backupRes = postJson(
                    cleanUrl,
                    JSONObject().apply {
                        put("token", cleanToken)
                        put("action", "upload_backup")
                        put("fileName", GoogleDriveSyncManager.BACKUP_FILE_NAME)
                        put("backupJson", backupJson)
                    }
                )
                if (!backupRes.ok) {
                    emit(SyncProgress(isSyncing = false, error = backupRes.error ?: "Error subiendo Centimo_Backup.json"))
                    return@flow
                }
            }

            emit(
                SyncProgress(
                    isSyncing = true,
                    stepLabel = "Subiendo Centimo_Gastos.xlsx actualizado...",
                    current = totalSteps,
                    total = totalSteps
                )
            )
            val updatedReceipts: List<Receipt> = repository.receipts.value
            val excelFile = exporter.generateExcelFile(updatedReceipts, repository.nutritionByKey.value)
            val excelBase64 = Base64.getEncoder().encodeToString(excelFile.readBytes())

            val excelPayload = JSONObject().apply {
                put("token", cleanToken)
                put("action", "upload_excel")
                put("fileName", GoogleDriveSyncManager.EXCEL_FILE_NAME)
                put("base64", excelBase64)
            }
            val excelRes = postJson(cleanUrl, excelPayload)
            if (!excelRes.ok) {
                emit(
                    SyncProgress(
                        isSyncing = false,
                        error = excelRes.error ?: "Error subiendo Centimo_Gastos.xlsx"
                    )
                )
                return@flow
            }

            settingsStore.setDriveBridgeConfig(cleanUrl, cleanToken)
            settingsStore.setDriveSyncMetadata(
                connected = true,
                syncedAt = System.currentTimeMillis()
            )

            val parts = mutableListOf<String>()
            if (restoredCount > 0) parts += "+$restoredCount restauradas"
            if (updatedCount > 0) parts += "$updatedCount actualizadas"
            if (deletedCount > 0) parts += "$deletedCount eliminadas"
            if (uploadedCount > 0) parts += "$uploadedCount fotos subidas"
            if (!syncPhotos) parts += "solo datos"
            if (legacyBridgeOnly) parts += "actualiza el script para sincronización bidireccional"
            val summary = if (parts.isEmpty()) "todo al día" else parts.joinToString(", ")

            emit(
                SyncProgress(
                    isSyncing = false,
                    stepLabel = "Sincronización completada",
                    current = totalSteps,
                    total = totalSteps,
                    completedMessage = "Drive actualizado ($summary)."
                )
            )
        } catch (t: Throwable) {
            emit(
                SyncProgress(
                    isSyncing = false,
                    error = t.message ?: "Error al sincronizar con Google Drive"
                )
            )
        }
    }.flowOn(Dispatchers.IO)

    suspend fun downloadPhotoToFile(
        webAppUrl: String,
        secretToken: String,
        fileId: String,
        destFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val res = postJson(
                webAppUrl.trim(),
                JSONObject().apply {
                    put("token", secretToken.trim())
                    put("action", "download_photo")
                    put("fileId", fileId)
                }
            )
            if (!res.ok || res.base64.isNullOrBlank()) {
                throw IllegalStateException(res.error ?: "No se pudo descargar la foto desde el puente")
            }
            val bytes = Base64.getDecoder().decode(res.base64)
            destFile.parentFile?.mkdirs()
            destFile.writeBytes(bytes)
            destFile
        }
    }

    private fun postJson(url: String, payload: JSONObject): BridgeResponse {
        val body = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Centimo-Android/1.0")
            .post(body)
            .build()

        client.newCall(req).execute().use { resp ->
            val rawBody = resp.body.string()
            return parseBridgeResponse(resp.code, rawBody)
        }
    }

    companion object {
        const val APPS_SCRIPT_HOME_URL = "https://script.google.com/home/start"

        fun isValidAppsScriptUrl(url: String): Boolean {
            val u = url.trim()
            return u.startsWith("https://script.google.com/", ignoreCase = true) ||
                u.startsWith("https://script.googleusercontent.com/", ignoreCase = true)
        }

        fun parseBridgeResponse(statusCode: Int, rawBody: String): BridgeResponse {
            val trimmed = rawBody.trim()
            if (trimmed.startsWith("<") || "accounts.google.com" in trimmed) {
                return BridgeResponse(
                    ok = false,
                    error = "Google Apps Script devolvió una página de inicio de sesión. En «Implementar → Nueva implementación → Aplicación web», asegúrate de elegir «Quién tiene acceso: Cualquier usuario»."
                )
            }
            if (statusCode !in 200..299) {
                return BridgeResponse(ok = false, error = "HTTP $statusCode del puente Apps Script")
            }
            return try {
                val obj = JSONObject(trimmed)
                val ok = obj.optBoolean("ok", false)
                BridgeResponse(
                    ok = ok,
                    fileId = obj.optString("fileId", "").takeIf { it.isNotBlank() },
                    webViewLink = obj.optString("webViewLink", "").takeIf { it.isNotBlank() },
                    error = obj.optString("error", "").takeIf { it.isNotBlank() },
                    found = obj.optBoolean("found", false),
                    hasLegacyExcel = obj.optBoolean("hasLegacyExcel", false),
                    backupJson = obj.optString("backupJson", "").takeIf { it.isNotBlank() },
                    base64 = obj.optString("base64", "").takeIf { it.isNotBlank() }
                )
            } catch (t: Throwable) {
                BridgeResponse(ok = false, error = "Respuesta no válida del puente: ${t.message}")
            }
        }

        fun generateAppsScriptCode(secretToken: String): String {
            val safeToken = secretToken
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
            return """
const SECRET_TOKEN = "$safeToken";

function doPost(e) {
  try {
    const payload = JSON.parse(e.postData.contents);
    if (payload.token !== SECRET_TOKEN) {
      return jsonOut({ ok: false, error: "Clave incorrecta" });
    }

    const rootFolder = getOrCreateFolder(DriveApp.getRootFolder(), "Centimo");
    const photosFolder = getOrCreateFolder(rootFolder, "Fotos_Facturas");

    if (payload.action === "ping") {
      return jsonOut({ ok: true, folderName: rootFolder.getName() });
    }

    if (payload.action === "download_backup") {
      const backupIt = rootFolder.getFilesByName("Centimo_Backup.json");
      const excelIt = rootFolder.getFilesByName("Centimo_Gastos.xlsx");
      if (backupIt.hasNext()) {
        const f = backupIt.next();
        return jsonOut({ ok: true, found: true, hasLegacyExcel: excelIt.hasNext(), backupJson: f.getBlob().getDataAsString("UTF-8") });
      }
      return jsonOut({ ok: true, found: false, hasLegacyExcel: excelIt.hasNext() });
    }

    if (payload.action === "upload_backup") {
      const name = payload.fileName || "Centimo_Backup.json";
      const oldFiles = rootFolder.getFilesByName(name);
      while (oldFiles.hasNext()) {
        oldFiles.next().setTrashed(true);
      }
      const blob = Utilities.newBlob(payload.backupJson || "{}", "application/json", name);
      const created = rootFolder.createFile(blob);
      return jsonOut({ ok: true, fileId: created.getId() });
    }

    if (payload.action === "download_photo") {
      const f = DriveApp.getFileById(payload.fileId);
      const bytes = f.getBlob().getBytes();
      return jsonOut({ ok: true, base64: Utilities.base64Encode(bytes) });
    }

    if (payload.action === "upload_photo") {
      const existing = photosFolder.getFilesByName(payload.fileName);
      if (existing.hasNext()) {
        const f = existing.next();
        return jsonOut({ ok: true, fileId: f.getId(), webViewLink: f.getUrl() });
      }
      const bytes = Utilities.base64Decode(payload.base64);
      const blob = Utilities.newBlob(bytes, "image/jpeg", payload.fileName);
      const created = photosFolder.createFile(blob);
      return jsonOut({ ok: true, fileId: created.getId(), webViewLink: created.getUrl() });
    }

    if (payload.action === "upload_excel") {
      const oldFiles = rootFolder.getFilesByName(payload.fileName);
      while (oldFiles.hasNext()) {
        oldFiles.next().setTrashed(true);
      }
      const bytes = Utilities.base64Decode(payload.base64);
      const mime = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
      const blob = Utilities.newBlob(bytes, mime, payload.fileName);
      const created = rootFolder.createFile(blob);
      return jsonOut({ ok: true, fileId: created.getId(), webViewLink: created.getUrl() });
    }

    return jsonOut({ ok: false, error: "Accion no soportada" });
  } catch (err) {
    return jsonOut({ ok: false, error: String(err) });
  }
}

function getOrCreateFolder(parent, name) {
  const it = parent.getFoldersByName(name);
  return it.hasNext() ? it.next() : parent.createFolder(name);
}

function jsonOut(obj) {
  return ContentService
    .createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}
            """.trimIndent()
        }
    }
}
