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
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class DriveUnauthorizedException(message: String) : RuntimeException(message)

class GoogleDriveSyncManager(
    private val repository: ReceiptRepository,
    private val settingsStore: SettingsStore,
    private val exporter: LocalShareExporter,
    private val client: OkHttpClient = defaultHttpClient()
) {

    fun syncAll(accessToken: String, syncPhotos: Boolean = true): Flow<SyncProgress> = flow {
        try {
            emit(SyncProgress(isSyncing = true, stepLabel = "Preparando carpetas en Google Drive..."))
            val settings = settingsStore.settingsFlow.first()

            val appFolderId = ensureFolder(
                token = accessToken,
                folderName = "Centimo",
                parentId = "root",
                cachedId = settings.driveAppFolderId
            )
            val photosFolderId = ensureFolder(
                token = accessToken,
                folderName = "Fotos_Facturas",
                parentId = appFolderId,
                cachedId = settings.drivePhotosFolderId
            )

            // 1) Comprobar snapshot remoto (Centimo_Backup.json) y Excel previo
            val existingBackupId = settings.driveBackupFileId
                ?.takeIf { fileExistsOnDrive(accessToken, it) }
                ?: findFileInFolder(accessToken, BACKUP_FILE_NAME, appFolderId, isFolder = false)

            var existingExcelId = settings.driveExcelFileId
                ?.takeIf { fileExistsOnDrive(accessToken, it) }
                ?: findFileInFolder(accessToken, EXCEL_FILE_NAME, appFolderId, isFolder = false)

            var restoredCount = 0
            var updatedCount = 0
            var deletedCount = 0

            if (existingBackupId != null) {
                emit(SyncProgress(isSyncing = true, stepLabel = "Descargando historial desde Drive..."))
                val rawJson = downloadText(accessToken, existingBackupId)
                val remoteSnapshot = runCatching { BackupMergeEngine.decodeSnapshot(rawJson) }.getOrNull()
                if (remoteSnapshot != null) {
                    val localSnapshot = repository.buildLocalSnapshotForMerge()
                    val merged = BackupMergeEngine.merge(localSnapshot, remoteSnapshot)
                    repository.applyMergedSnapshot(merged)
                    restoredCount = merged.receiptsAdded
                    updatedCount = merged.receiptsUpdated
                    deletedCount = merged.receiptsDeleted
                }
            } else if (repository.receipts.value.isEmpty() && existingExcelId != null) {
                emit(
                    SyncProgress(
                        isSyncing = false,
                        error = "Se detectó un Centimo_Gastos.xlsx antiguo en Drive sin respaldo JSON. Sincroniza una vez desde tu móvil anterior (v1.3.0) para generar Centimo_Backup.json sin sobrescribir tu Excel."
                    )
                )
                return@flow
            }

            // 2) Subir fotos nuevas solo si syncPhotos == true (nunca descarga fotos en masa)
            val pendingPhotos = if (syncPhotos) {
                repository.receipts.value.filter {
                    it.drivePhotoFileId.isNullOrBlank() && it.imagePath.isNotBlank() && File(it.imagePath).exists()
                }
            } else {
                emptyList()
            }

            val totalSteps = pendingPhotos.size + 2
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
                val existingPhoto = findFileWithLinkInFolder(accessToken, driveName, photosFolderId)
                val (fileId, webLink) = existingPhoto ?: uploadMultipartFile(
                    token = accessToken,
                    file = photoFile,
                    fileName = driveName,
                    mimeType = "image/jpeg",
                    parentFolderId = photosFolderId
                ).also { uploadedCount++ }
                repository.updateDrivePhoto(r.id, fileId, webLink)
                if (settings.autoFreeSyncedPhotos) {
                    runCatching { photoFile.delete() }
                    repository.updateReceiptImagePath(r.id, "")
                }
            }

            // 3) Subir Centimo_Backup.json actualizado
            emit(
                SyncProgress(
                    isSyncing = true,
                    stepLabel = "Guardando respaldo en Google Drive...",
                    current = pendingPhotos.size + 1,
                    total = totalSteps
                )
            )
            val snapshotJson = BackupMergeEngine.encodeSnapshot(repository.exportSnapshot())
            val backupTempFile = File(exporter.exportsDirForCache(), BACKUP_FILE_NAME).apply {
                writeText(snapshotJson, Charsets.UTF_8)
            }
            val finalBackupId = if (existingBackupId != null) {
                updateMediaInPlace(accessToken, existingBackupId, backupTempFile, MIME_JSON)
                existingBackupId
            } else {
                uploadMultipartFile(
                    token = accessToken,
                    file = backupTempFile,
                    fileName = BACKUP_FILE_NAME,
                    mimeType = MIME_JSON,
                    parentFolderId = appFolderId
                ).first
            }

            // 4) Regenerar Centimo_Gastos.xlsx con los enlaces e información fusionada
            emit(
                SyncProgress(
                    isSyncing = true,
                    stepLabel = "Actualizando Centimo_Gastos.xlsx en Drive...",
                    current = totalSteps,
                    total = totalSteps
                )
            )
            val updatedReceipts: List<Receipt> = repository.receipts.value
            val excelFile = exporter.generateExcelFile(updatedReceipts, repository.nutritionByKey.value)
            existingExcelId = existingExcelId ?: findFileInFolder(accessToken, EXCEL_FILE_NAME, appFolderId, isFolder = false)
            val finalExcelId = if (existingExcelId != null) {
                updateMediaInPlace(accessToken, existingExcelId, excelFile, LocalShareExporter.MIME_XLSX)
                existingExcelId
            } else {
                uploadMultipartFile(
                    token = accessToken,
                    file = excelFile,
                    fileName = EXCEL_FILE_NAME,
                    mimeType = LocalShareExporter.MIME_XLSX,
                    parentFolderId = appFolderId
                ).first
            }

            settingsStore.setDriveSyncMetadata(
                connected = true,
                appFolderId = appFolderId,
                photosFolderId = photosFolderId,
                excelFileId = finalExcelId,
                backupFileId = finalBackupId,
                syncedAt = System.currentTimeMillis()
            )

            val parts = mutableListOf<String>()
            if (restoredCount > 0) parts += "+$restoredCount restauradas"
            if (updatedCount > 0) parts += "$updatedCount actualizadas"
            if (deletedCount > 0) parts += "$deletedCount eliminadas"
            if (uploadedCount > 0) parts += "$uploadedCount fotos subidas"
            if (!syncPhotos) parts += "solo datos"
            val summary = if (parts.isEmpty()) "todo al día" else parts.joinToString(", ")

            emit(
                SyncProgress(
                    isSyncing = false,
                    stepLabel = "Sincronización completada",
                    current = totalSteps,
                    total = totalSteps,
                    completedMessage = "Drive sincronizado ($summary · Backup y Excel actualizados)."
                )
            )
        } catch (e: DriveUnauthorizedException) {
            emit(
                SyncProgress(
                    isSyncing = false,
                    error = e.message ?: "Sesión de Google Drive caducada (HTTP 401).",
                    authExpired = true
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
        accessToken: String,
        fileId: String,
        destFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files/$fileId?alt=media")
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.code == 401) throw DriveUnauthorizedException("Sesión de Google Drive caducada (HTTP 401).")
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Error descargando foto de Drive (${resp.code})")
                }
                destFile.parentFile?.mkdirs()
                resp.body.byteStream().use { input ->
                    destFile.outputStream().use { output -> input.copyTo(output) }
                }
            }
            destFile
        }
    }

    private fun downloadText(token: String, fileId: String): String {
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/$fileId?alt=media")
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (resp.code == 401) throw DriveUnauthorizedException("Sesión de Google Drive caducada (HTTP 401).")
            if (!resp.isSuccessful) {
                throw IllegalStateException("Error descargando respaldo Drive (${resp.code})")
            }
            return resp.body.string()
        }
    }

    private fun ensureFolder(
        token: String,
        folderName: String,
        parentId: String,
        cachedId: String?
    ): String {
        if (!cachedId.isNullOrBlank() && fileExistsOnDrive(token, cachedId)) {
            return cachedId
        }
        findFileInFolder(token, folderName, parentId, isFolder = true)?.let { return it }

        val meta = JSONObject().apply {
            put("name", folderName)
            put("mimeType", "application/vnd.google-apps.folder")
            put("parents", org.json.JSONArray(listOf(parentId)))
        }
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files?fields=id")
            .header("Authorization", "Bearer $token")
            .post(meta.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        client.newCall(req).execute().use { resp ->
            if (resp.code == 401) throw DriveUnauthorizedException("Sesión de Google Drive caducada (HTTP 401).")
            val bodyStr = resp.body.string()
            if (!resp.isSuccessful) {
                throw IllegalStateException("Drive API (${resp.code}) creando carpeta $folderName: $bodyStr")
            }
            return JSONObject(bodyStr).getString("id")
        }
    }

    private fun fileExistsOnDrive(token: String, fileId: String): Boolean {
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/$fileId?fields=id,trashed")
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        return client.newCall(req).execute().use { resp ->
            if (resp.code == 401) throw DriveUnauthorizedException("Sesión de Google Drive caducada (HTTP 401).")
            if (!resp.isSuccessful) return false
            val obj = JSONObject(resp.body.string())
            !obj.optBoolean("trashed", false)
        }
    }

    private fun findFileInFolder(
        token: String,
        name: String,
        parentId: String,
        isFolder: Boolean = false
    ): String? = findFileWithLinkInFolder(token, name, parentId, isFolder)?.first

    private fun findFileWithLinkInFolder(
        token: String,
        name: String,
        parentId: String,
        isFolder: Boolean = false
    ): Pair<String, String?>? {
        val q = buildString {
            append("name = '").append(name.replace("'", "\\'")).append("' ")
            append("and '").append(parentId).append("' in parents and trashed = false ")
            if (isFolder) append("and mimeType = 'application/vnd.google-apps.folder'")
            else append("and mimeType != 'application/vnd.google-apps.folder'")
        }
        val encoded = URLEncoder.encode(q, "UTF-8")
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files?q=$encoded&fields=files(id,name,webViewLink)")
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (resp.code == 401) throw DriveUnauthorizedException("Sesión de Google Drive caducada (HTTP 401).")
            if (!resp.isSuccessful) return null
            val files = JSONObject(resp.body.string()).optJSONArray("files") ?: return null
            if (files.length() == 0) return null
            val first = files.getJSONObject(0)
            return first.getString("id") to first.optString("webViewLink", "").takeIf { it.isNotBlank() }
        }
    }

    private fun uploadMultipartFile(
        token: String,
        file: File,
        fileName: String,
        mimeType: String,
        parentFolderId: String
    ): Pair<String, String?> {
        val metadataJson = JSONObject().apply {
            put("name", fileName)
            put("parents", org.json.JSONArray(listOf(parentFolderId)))
        }.toString()

        val body = MultipartBody.Builder()
            .setType("multipart/related".toMediaType())
            .addPart(metadataJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .addPart(file.asRequestBody(mimeType.toMediaType()))
            .build()

        val req = Request.Builder()
            .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,webViewLink")
            .header("Authorization", "Bearer $token")
            .post(body)
            .build()

        client.newCall(req).execute().use { resp ->
            if (resp.code == 401) throw DriveUnauthorizedException("Sesión de Google Drive caducada (HTTP 401).")
            val respText = resp.body.string()
            if (!resp.isSuccessful) {
                throw IllegalStateException("Error subiendo $fileName (${resp.code}): $respText")
            }
            val obj = JSONObject(respText)
            return obj.getString("id") to obj.optString("webViewLink", "").takeIf { it.isNotBlank() }
        }
    }

    private fun updateMediaInPlace(token: String, fileId: String, file: File, mimeType: String) {
        val req = Request.Builder()
            .url("https://www.googleapis.com/upload/drive/v3/files/$fileId?uploadType=media")
            .header("Authorization", "Bearer $token")
            .patch(file.asRequestBody(mimeType.toMediaType()))
            .build()
        client.newCall(req).execute().use { resp ->
            if (resp.code == 401) throw DriveUnauthorizedException("Sesión de Google Drive caducada (HTTP 401).")
            if (!resp.isSuccessful) {
                throw IllegalStateException("Error actualizando Excel en Drive (${resp.code}): ${resp.body.string()}")
            }
        }
    }

    companion object {
        const val BACKUP_FILE_NAME = "Centimo_Backup.json"
        const val EXCEL_FILE_NAME = "Centimo_Gastos.xlsx"
        private const val MIME_JSON = "application/json"

        private fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(90, TimeUnit.SECONDS)
            .build()
    }
}
