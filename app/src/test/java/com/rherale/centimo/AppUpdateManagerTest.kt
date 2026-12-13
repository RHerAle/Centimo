package com.rherale.centimo

import com.rherale.centimo.update.AppUpdateManager
import com.rherale.centimo.update.ReleaseInfo
import com.rherale.centimo.update.UpdateCheckResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

class AppUpdateManagerTest {

    @Test
    fun `semantic version comparison handles tags, patches, and multi-digit segments`() {
        assertTrue(AppUpdateManager.isNewerVersion("1.0.0", "v1.0.1"))
        assertTrue(AppUpdateManager.isNewerVersion("1.0.0", "v1.1.0"))
        assertTrue(AppUpdateManager.isNewerVersion("1.9.0", "v1.10.0"))
        assertTrue(AppUpdateManager.isNewerVersion("1.0", "v1.0.1"))

        assertFalse(AppUpdateManager.isNewerVersion("1.0.0", "v1.0.0"))
        assertFalse(AppUpdateManager.isNewerVersion("1.2.0", "v1.1.9"))
        assertFalse(AppUpdateManager.isNewerVersion("1.0.0", ""))
    }

    @Test
    fun `parseReleaseJson extracts apk asset and ignores non-apk assets`() {
        val json = """
            {
              "tag_name": "v1.1.0",
              "name": "Céntimo v1.1.0",
              "body": "## Novedades\n- Mejor OCR en Mercadona",
              "published_at": "2026-12-20T10:00:00Z",
              "assets": [
                {
                  "name": "checksums.txt",
                  "content_type": "text/plain",
                  "size": 128,
                  "browser_download_url": "https://github.com/RHerAle/Centimo/releases/download/v1.1.0/checksums.txt"
                },
                {
                  "name": "Centimo-v1.1.0.apk",
                  "content_type": "application/vnd.android.package-archive",
                  "size": 52428800,
                  "browser_download_url": "https://github.com/RHerAle/Centimo/releases/download/v1.1.0/Centimo-v1.1.0.apk"
                }
              ]
            }
        """.trimIndent()

        val release = AppUpdateManager.parseReleaseJson(json)
        assertNotNull(release)
        assertEquals("v1.1.0", release!!.tagName)
        assertEquals("1.1.0", release.versionName)
        assertEquals("Centimo-v1.1.0.apk", release.apkFileName)
        assertEquals(52_428_800L, release.apkSizeBytes)

        val check = AppUpdateManager.evaluateUpdate("1.0.0", json)
        assertTrue(check is UpdateCheckResult.UpdateAvailable)

        val same = AppUpdateManager.evaluateUpdate("1.1.0", json)
        assertTrue(same is UpdateCheckResult.UpToDate)
    }

    @Test
    fun `parseReleaseJson returns null when no apk asset exists`() {
        val json = """
            {
              "tag_name": "v1.1.0",
              "assets": [
                {"name": "source.zip", "content_type": "application/zip", "browser_download_url": "https://example.com/s.zip"}
              ]
            }
        """.trimIndent()
        assertNull(AppUpdateManager.parseReleaseJson(json))
        assertTrue(AppUpdateManager.evaluateUpdate("1.0.0", json) is UpdateCheckResult.Error)
    }

    @Test
    fun `cleanMarkdownNotes strips headings and sha tables cleanly`() {
        val notes = """
            ## Novedades
            - Soporte para **Lidl Plus**
            | Archivo | SHA |
            | --- | --- |
            | Centimo.apk | abc |
        """.trimIndent()
        val cleaned = AppUpdateManager.cleanMarkdownNotes(notes)
        assertTrue("Novedades" in cleaned)
        assertTrue("• Soporte para Lidl Plus" in cleaned)
        assertFalse("| Archivo" in cleaned)
    }

    @Test
    fun `downloadApk rejects non-https URLs and traversal filenames`() = runTest {
        val mgr = AppUpdateManager(context = null)

        val badFilename = ReleaseInfo(
            tagName = "v1.1.0",
            versionName = "1.1.0",
            title = "Test",
            releaseNotes = "",
            apkDownloadUrl = "https://github.com/RHerAle/Centimo/releases/download/v1.1.0/Centimo.apk",
            apkFileName = "../evil.apk",
            apkSizeBytes = 100L,
            publishedAt = ""
        )
        var threwIllegal = false
        try {
            mgr.downloadApk(badFilename)
        } catch (_: IllegalArgumentException) {
            threwIllegal = true
        }
        assertTrue(threwIllegal)

        val insecureUrl = badFilename.copy(
            apkFileName = "Centimo-v1.1.0.apk",
            apkDownloadUrl = "http://github.com/RHerAle/Centimo/releases/download/v1.1.0/Centimo.apk"
        )
        var threwIo = false
        try {
            mgr.downloadApk(insecureUrl)
        } catch (_: IOException) {
            threwIo = true
        }
        assertTrue(threwIo)
    }

    @Test
    fun `downloadApk follows https redirects and writes file with progress`() = runTest {
        val fakeBytes = ByteArray(1024) { 42 }
        val mgr = AppUpdateManager(context = null) { url ->
            object : HttpURLConnection(url) {
                override fun connect() = Unit
                override fun disconnect() = Unit
                override fun usingProxy(): Boolean = false
                override fun getResponseCode(): Int =
                    if (url.host == "github.com") 302 else 200
                override fun getHeaderField(name: String?): String? =
                    if (url.host == "github.com" && name.equals("Location", true)) {
                        "https://objects.githubusercontent.com/centimo.apk"
                    } else null
                override fun getContentLengthLong(): Long = fakeBytes.size.toLong()
                override fun getInputStream(): InputStream = ByteArrayInputStream(fakeBytes)
            }
        }

        val release = ReleaseInfo(
            tagName = "v1.1.0",
            versionName = "1.1.0",
            title = "Test",
            releaseNotes = "",
            apkDownloadUrl = "https://github.com/RHerAle/Centimo/releases/download/v1.1.0/Centimo-v1.1.0.apk",
            apkFileName = "Centimo-v1.1.0.apk",
            apkSizeBytes = fakeBytes.size.toLong(),
            publishedAt = ""
        )

        val percentages = mutableListOf<Int>()
        val downloaded = mgr.downloadApk(release) { percentages.add(it) }
        try {
            assertTrue(downloaded.exists())
            assertEquals(fakeBytes.size.toLong(), downloaded.length())
            assertTrue(100 in percentages)
        } finally {
            downloaded.delete()
        }
    }
}
