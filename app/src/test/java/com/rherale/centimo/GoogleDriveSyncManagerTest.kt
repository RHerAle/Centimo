package com.rherale.centimo

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.rherale.centimo.data.AppSettings
import com.rherale.centimo.data.DriveSyncMode
import com.rherale.centimo.data.ReceiptDatabase
import com.rherale.centimo.data.ReceiptRepository
import com.rherale.centimo.data.SettingsStore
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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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
        val folder401Client = mockHttpClient { _ ->
            jsonResponse(401, """{"error":{"code":401,"message":"Invalid Credentials"}}""")
        }
        val syncFolder401 = GoogleDriveSyncManager(repo, settings, exporter, folder401Client)
        val folderEvents = syncFolder401.syncAll("expired-token").toList()
        assertTrue(folderEvents.any { it.authExpired && !it.isSyncing })

        // Caso 2: 200 OK en consulta de carpetas y 401 al subir el Excel multipart
        val upload401Client = mockHttpClient { url ->
            when {
                url.contains("/upload/drive/v3/files") ->
                    jsonResponse(401, """{"error":{"code":401,"message":"Token expired during upload"}}""")
                url.contains("/drive/v3/files?q=") ->
                    jsonResponse(200, """{"files":[{"id":"folder_123","name":"Centimo"}]}""")
                else ->
                    jsonResponse(200, """{"files":[]}""")
            }
        }
        val syncUpload401 = GoogleDriveSyncManager(repo, settings, exporter, upload401Client)
        val uploadEvents = syncUpload401.syncAll("expired-token-2").toList()
        assertTrue(uploadEvents.any { it.authExpired && !it.isSyncing })
    }

    private fun mockHttpClient(handler: (String) -> Pair<Int, String>): OkHttpClient {
        val interceptor = Interceptor { chain ->
            val req = chain.request()
            val (code, body) = handler(req.url.toString())
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(if (code == 200) "OK" else "Unauthorized")
                .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
                .build()
        }
        return OkHttpClient.Builder().addInterceptor(interceptor).build()
    }

    private fun jsonResponse(code: Int, json: String): Pair<Int, String> = code to json
}
