package com.rherale.centimo.drive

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

    fun syncAll(accessToken: String): Flow<SyncProgress> = flow {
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

            val allReceipts = repository.receipts.value
            val pendingPhotos = allReceipts.filter {
                it.drivePhotoFileId.isNullOrBlank() && it.imagePath.isNotBlank() && File(it.imagePath).exists()
            }

            pendingPhotos.forEachIndexed { idx, r ->
                emit(
                    SyncProgress(
                        isSyncing = true,
                        stepLabel = "Subiendo foto ${idx + 1}/${pendingPhotos.size} (${r.merchantName})",
                        current = idx + 1,
                        total = pendingPhotos.size + 1
                    )
                )
                val photoFile = File(r.imagePath)
                val safeMerchant = r.merchantName.replace(Regex("""[^A-Za-z0-9_-]"""), "_")
                val driveName = "${r.dateIso.ifBlank { "ticket" }}_${safeMerchant}_${r.id}.jpg"
                val (fileId, webLink) = uploadMultipartFile(
                    token = accessToken,
                    file = photoFile,
                    fileName = driveName,
                    mimeType = "image/jpeg",
                    parentFolderId = photosFolderId
                )
                repository.updateDrivePhoto(r.id, fileId, webLink)
            }

            // Regenerar Excel con los enlaces de Drive ya actualizados
            emit(
                SyncProgress(
                    isSyncing = true,
                    stepLabel = "Actualizando Centimo_Gastos.xlsx en Drive...",
                    current = pendingPhotos.size + 1,
                    total = pendingPhotos.size + 1
                )
            )
            val updatedReceipts: List<Receipt> = repository.receipts.value
            val excelFile = exporter.generateExcelFile(updatedReceipts, repository.nutritionByKey.value)
            val existingExcelId = settings.driveExcelFileId
                ?.takeIf { fileExistsOnDrive(accessToken, it) }
                ?: findFileInFolder(accessToken, "Centimo_Gastos.xlsx", appFolderId)

            val finalExcelId = if (existingExcelId != null) {
                updateMediaInPlace(accessToken, existingExcelId, excelFile, LocalShareExporter.MIME_XLSX)
                existingExcelId
            } else {
                val (createdId, _) = uploadMultipartFile(
                    token = accessToken,
                    file = excelFile,
                    fileName = "Centimo_Gastos.xlsx",
                    mimeType = LocalShareExporter.MIME_XLSX,
                    parentFolderId = appFolderId
                )
                createdId
            }

            settingsStore.setDriveSyncMetadata(
                connected = true,
                appFolderId = appFolderId,
                photosFolderId = photosFolderId,
                excelFileId = finalExcelId,
                syncedAt = System.currentTimeMillis()
            )

            emit(
                SyncProgress(
                    isSyncing = false,
                    stepLabel = "Sincronización completada",
                    current = pendingPhotos.size + 1,
                    total = pendingPhotos.size + 1,
                    completedMessage = "Sincronizado en Google Drive: ${pendingPhotos.size} fotos nuevas + Excel actualizado."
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
    ): String? {
        val q = buildString {
            append("name = '").append(name.replace("'", "\\'")).append("' ")
            append("and '").append(parentId).append("' in parents and trashed = false ")
            if (isFolder) append("and mimeType = 'application/vnd.google-apps.folder'")
        }
        val encoded = URLEncoder.encode(q, "UTF-8")
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files?q=$encoded&fields=files(id,name)")
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (resp.code == 401) throw DriveUnauthorizedException("Sesión de Google Drive caducada (HTTP 401).")
            if (!resp.isSuccessful) return null
            val files = JSONObject(resp.body.string()).optJSONArray("files") ?: return null
            return if (files.length() > 0) files.getJSONObject(0).getString("id") else null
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
        private fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(90, TimeUnit.SECONDS)
            .build()
    }
}
