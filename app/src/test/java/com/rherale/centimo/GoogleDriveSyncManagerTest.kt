package com.rherale.centimo

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.rherale.centimo.data.AppSettings
import com.rherale.centimo.data.BackupMergeEngine
import com.rherale.centimo.data.DriveSyncMode
import com.rherale.centimo.data.ReceiptDatabase
import com.rherale.centimo.data.ReceiptRepository
import com.rherale.centimo.data.SettingsStore
import com.rherale.centimo.domain.BackupReceiptEntry
import com.rherale.centimo.domain.BudgetEntry
import com.rherale.centimo.domain.BudgetKeys
import com.rherale.centimo.domain.CentimoBackupSnapshot
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ReceiptItem
import com.rherale.centimo.drive.GoogleDriveSyncManager
import com.rherale.centimo.export.LocalShareExporter
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.URLDecoder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GoogleDriveSyncManagerTest {

    @Test
    fun `default drive mode is OAuth and HTTP 401 triggers authExpired on lookup or upload`() = runBlocking {
        assertEquals(DriveSyncMode.OAUTH, AppSettings().driveSyncMode)

        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val db = ReceiptDatabase(ctx)
        val repo = ReceiptRepository(db)
        val settings = SettingsStore(ctx)
        val exporter = LocalShareExporter(ctx)

        // Caso 1: 401 al consultar o crear carpetas en Drive
        val folder401Client = mockHttpClient { _, _ ->
            jsonResponse(401, """{"error":{"code":401,"message":"Invalid Credentials"}}""")
        }
        val syncFolder401 = GoogleDriveSyncManager(repo, settings, exporter, folder401Client)
        val folderEvents = syncFolder401.syncAll("expired-token").toList()
        assertTrue(folderEvents.any { it.authExpired && !it.isSyncing })

        // Caso 2: 200 OK en consulta de carpetas y 401 al subir el backup/Excel multipart
        val upload401Client = mockHttpClient { url, _ ->
            val decoded = URLDecoder.decode(url, "UTF-8")
            when {
                url.contains("/upload/drive/v3/files") ->
                    jsonResponse(401, """{"error":{"code":401,"message":"Token expired during upload"}}""")
                decoded.contains("mimeType = 'application/vnd.google-apps.folder'") ->
                    jsonResponse(200, """{"files":[{"id":"folder_123","name":"Centimo"}]}""")
                else ->
                    jsonResponse(200, """{"files":[]}""")
            }
        }
        val syncUpload401 = GoogleDriveSyncManager(repo, settings, exporter, upload401Client)
        val uploadEvents = syncUpload401.syncAll("expired-token-2").toList()
        assertTrue(uploadEvents.any { it.authExpired && !it.isSyncing })
    }

    @Test
    fun `empty new phone restores backup snapshot without downloading photos in bulk`() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        ctx.deleteDatabase("centimo.db")
        val db = ReceiptDatabase(ctx)
        val repo = ReceiptRepository(db)
        repo.loadAll()
        val settings = SettingsStore(ctx)
        settings.clearDriveConnection(true)
        val exporter = LocalShareExporter(ctx)

        val remoteReceipt = Receipt(
            id = 0L,
            imageSha256 = "sha_cloud_1",
            merchantName = "Consum",
            dateIso = "2026-10-11",
            total = 19.40,
            drivePhotoFileId = "drv_photo_99",
            drivePhotoLink = "https://drive.google.com/file/d/drv_photo_99/view",
            createdAt = 1000L,
            syncUid = "sha256:sha_cloud_1",
            updatedAt = 2000L,
            items = listOf(
                ReceiptItem(
                    rawName = "ARROZ",
                    normalizedName = "Arroz redondo",
                    category = ExpenseCategory.DESPENSA_PASTA,
                    totalPrice = 19.40
                )
            )
        )
        val remoteJson = BackupMergeEngine.encodeSnapshot(
            CentimoBackupSnapshot(
                appVersion = "1.3.0",
                receipts = listOf(BackupReceiptEntry(remoteReceipt)),
                budgets = listOf(BudgetEntry(BudgetKeys.GLOBAL, 500.0, updatedAt = 2000L))
            )
        )

        var photoDownloadAttempted = false
        val client = mockHttpClient { url, _ ->
            val decoded = URLDecoder.decode(url, "UTF-8")
            when {
                url.contains("/drive/v3/files/drv_photo_99") -> {
                    photoDownloadAttempted = true
                    jsonResponse(500, "{}")
                }
                url.contains("/drive/v3/files/bkp_id?alt=media") ->
                    jsonResponse(200, remoteJson)
                decoded.contains("Centimo_Backup.json") ->
                    jsonResponse(200, """{"files":[{"id":"bkp_id","name":"Centimo_Backup.json"}]}""")
                decoded.contains("Centimo_Gastos.xlsx") ->
                    jsonResponse(200, """{"files":[{"id":"xls_id","name":"Centimo_Gastos.xlsx"}]}""")
                decoded.contains("mimeType = 'application/vnd.google-apps.folder'") ->
                    jsonResponse(200, """{"files":[{"id":"folder_123","name":"Centimo"}]}""")
                url.contains("/upload/drive/v3/files/") ->
                    jsonResponse(200, """{"id":"updated"}""")
                else ->
                    jsonResponse(200, """{"files":[]}""")
            }
        }

        val sync = GoogleDriveSyncManager(repo, settings, exporter, client)
        val events = sync.syncAll("valid-token").toList()

        assertFalse(photoDownloadAttempted)
        assertTrue(events.last().error == null)
        assertEquals(1, repo.receipts.value.size)
        val restored = repo.receipts.value.single()
        assertEquals("Consum", restored.merchantName)
        assertEquals("", restored.imagePath) // Sin gastar memoria local en fotos
        assertEquals("drv_photo_99", restored.drivePhotoFileId)
        assertEquals(500.0, repo.budgets.value.single().monthlyLimitEur, 0.01)
        db.close()
    }

    @Test
    fun `legacy empty phone guard prevents overwriting old Excel when backup json missing`() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        ctx.deleteDatabase("centimo.db")
        val db = ReceiptDatabase(ctx)
        val repo = ReceiptRepository(db)
        repo.loadAll()
        val settings = SettingsStore(ctx)
        settings.clearDriveConnection(true)
        val exporter = LocalShareExporter(ctx)

        var excelPatchCalled = false
        val client = mockHttpClient { url, _ ->
            val decoded = URLDecoder.decode(url, "UTF-8")
            when {
                url.contains("/upload/drive/v3/files") -> {
                    excelPatchCalled = true
                    jsonResponse(200, """{"id":"oops"}""")
                }
                decoded.contains("Centimo_Backup.json") ->
                    jsonResponse(200, """{"files":[]}""")
                decoded.contains("Centimo_Gastos.xlsx") ->
                    jsonResponse(200, """{"files":[{"id":"legacy_xlsx","name":"Centimo_Gastos.xlsx"}]}""")
                decoded.contains("mimeType = 'application/vnd.google-apps.folder'") ->
                    jsonResponse(200, """{"files":[{"id":"folder_123","name":"Centimo"}]}""")
                else ->
                    jsonResponse(200, """{"files":[]}""")
            }
        }

        val sync = GoogleDriveSyncManager(repo, settings, exporter, client)
        val events = sync.syncAll("valid-token").toList()

        assertFalse(excelPatchCalled)
        assertTrue(events.last().error?.contains("Centimo_Gastos.xlsx") == true)
        db.close()
    }

    @Test
    fun `syncPhotos false skips local uploads and downloadPhotoToFile fetches on demand`() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        ctx.deleteDatabase("centimo.db")
        val db = ReceiptDatabase(ctx)
        val repo = ReceiptRepository(db)
        repo.loadAll()
        val settings = SettingsStore(ctx)
        settings.clearDriveConnection(true)
        val exporter = LocalShareExporter(ctx)

        val localPhoto = File(ctx.filesDir, "unsynced.jpg").apply {
            writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte()))
        }
        repo.insertReceipt(
            Receipt(
                imagePath = localPhoto.absolutePath,
                imageSha256 = "sha_local_up",
                merchantName = "Lidl",
                dateIso = "2026-10-12",
                total = 12.00
            )
        )

        val uploadedNames = mutableListOf<String>()
        val client = mockHttpClient { url, bodyStr ->
            val decoded = URLDecoder.decode(url, "UTF-8")
            when {
                url.contains("/drive/v3/files/drv_on_demand?alt=media") ->
                    jsonResponse(200, "JPEGDATA")
                url.contains("/upload/drive/v3/files?uploadType=multipart") -> {
                    uploadedNames += bodyStr
                    jsonResponse(200, """{"id":"created_id","webViewLink":"https://drive.google.com/view"}""")
                }
                decoded.contains("mimeType = 'application/vnd.google-apps.folder'") ->
                    jsonResponse(200, """{"files":[{"id":"folder_123","name":"Centimo"}]}""")
                else ->
                    jsonResponse(200, """{"files":[]}""")
            }
        }

        val sync = GoogleDriveSyncManager(repo, settings, exporter, client)
        val dataOnlyEvents = sync.syncAll("valid-token", syncPhotos = false).toList()
        assertTrue(dataOnlyEvents.last().error == null)
        // Ninguna foto subida a Fotos_Facturas (solo JSON + XLSX)
        assertFalse(uploadedNames.any { "image/jpeg" in it })
        assertTrue(repo.receipts.value.single().drivePhotoFileId.isNullOrBlank())

        // Descarga bajo demanda de una foto de Drive
        val cacheDest = File(ctx.cacheDir, "drive_photos/drv_on_demand.jpg")
        val dl = sync.downloadPhotoToFile("valid-token", "drv_on_demand", cacheDest)
        assertTrue(dl.isSuccess && cacheDest.exists() && cacheDest.length() > 0L)
        db.close()
    }

    private fun mockHttpClient(handler: (String, String) -> Pair<Int, String>): OkHttpClient {
        val interceptor = Interceptor { chain ->
            val req = chain.request()
            val bodyText = req.body?.let {
                val buf = okio.Buffer()
                it.writeTo(buf)
                buf.readUtf8()
            } ?: ""
            val (code, body) = handler(req.url.toString(), bodyText)
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(if (code == 200) "OK" else "Error")
                .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
                .build()
        }
        return OkHttpClient.Builder().addInterceptor(interceptor).build()
    }

    private fun jsonResponse(code: Int, json: String): Pair<Int, String> = code to json
}
