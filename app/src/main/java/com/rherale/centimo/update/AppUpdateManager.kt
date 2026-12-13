package com.rherale.centimo.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.rherale.centimo.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class ReleaseInfo(
    val tagName: String,
    val versionName: String,
    val title: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long,
    val publishedAt: String
)

sealed class UpdateCheckResult {
    data object UpToDate : UpdateCheckResult()
    data class UpdateAvailable(val release: ReleaseInfo) : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

data class UpdateUiState(
    val isChecking: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadPercent: Int = 0,
    val availableRelease: ReleaseInfo? = null,
    val needsInstallPermission: Boolean = false,
    val downloadedApkFile: File? = null
)

class AppUpdateManager(
    private val context: Context? = null,
    private val openConnection: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection }
) {

    companion object {
        const val RELEASES_API_URL = "https://api.github.com/repos/RHerAle/Centimo/releases/latest"
        const val REPO_WEB_URL = "https://github.com/RHerAle/Centimo"
        const val RELEASES_WEB_URL = "https://github.com/RHerAle/Centimo/releases"
        private const val MAX_REDIRECTS = 6
        private val REDIRECT_STATUSES = setOf(301, 302, 303, 307, 308)

        fun normalizeVersion(tagOrVersion: String): List<Int> {
            val clean = tagOrVersion.trim().removePrefix("v").removePrefix("V")
            if (clean.isBlank()) return emptyList()
            return clean.split('.', '-').mapNotNull { part ->
                part.takeWhile { it.isDigit() }.toIntOrNull()
            }
        }

        fun isNewerVersion(currentVersion: String, remoteTagOrVersion: String): Boolean {
            val cur = normalizeVersion(currentVersion)
            val rem = normalizeVersion(remoteTagOrVersion)
            if (cur.isEmpty() || rem.isEmpty()) return false
            for (i in 0 until maxOf(cur.size, rem.size)) {
                val c = cur.getOrElse(i) { 0 }
                val r = rem.getOrElse(i) { 0 }
                if (r != c) return r > c
            }
            return false
        }

        fun parseReleaseJson(jsonString: String): ReleaseInfo? {
            return try {
                val root = JSONObject(jsonString)
                val tag = root.optString("tag_name", "").takeIf { it.isNotBlank() } ?: return null
                val assets = root.optJSONArray("assets") ?: return null
                var matchedAsset: JSONObject? = null
                for (i in 0 until assets.length()) {
                    val item = assets.optJSONObject(i) ?: continue
                    val name = item.optString("name", "")
                    val type = item.optString("content_type", "")
                    if (name.endsWith(".apk", ignoreCase = true) ||
                        type.equals("application/vnd.android.package-archive", ignoreCase = true)
                    ) {
                        matchedAsset = item
                        break
                    }
                }
                val asset = matchedAsset ?: return null
                val apkUrl = asset.optString("browser_download_url", "").takeIf { it.isNotBlank() } ?: return null
                val apkName = asset.optString("name", "").takeIf { it.isNotBlank() } ?: return null

                ReleaseInfo(
                    tagName = tag,
                    versionName = tag.removePrefix("v").removePrefix("V"),
                    title = root.optString("name", "").ifBlank { tag },
                    releaseNotes = root.optString("body", ""),
                    apkDownloadUrl = apkUrl,
                    apkFileName = apkName,
                    apkSizeBytes = asset.optLong("size", 0L),
                    publishedAt = root.optString("published_at", "")
                )
            } catch (_: Exception) {
                null
            }
        }

        fun evaluateUpdate(currentVersionName: String, releaseJson: String): UpdateCheckResult {
            val release = parseReleaseJson(releaseJson)
                ?: return UpdateCheckResult.Error("No se encontró ningún archivo APK válido en la release.")
            return if (isNewerVersion(currentVersionName, release.tagName)) {
                UpdateCheckResult.UpdateAvailable(release)
            } else {
                UpdateCheckResult.UpToDate
            }
        }

        fun cleanMarkdownNotes(md: String): String {
            if (md.isBlank()) return ""
            val headingRegex = Regex("""^\s{0,3}#{1,6}\s+""")
            val bulletRegex = Regex("""^\s*[-*+]\s+""")
            val linkRegex = Regex("""\[([^\]]+)]\([^)]*\)""")
            val boldRegex = Regex("""\*\*(.+?)\*\*|__(.+?)__""")

            return md.replace("\r", "")
                .lines()
                .mapNotNull { raw ->
                    val trimmed = raw.trimEnd()
                    if (trimmed.startsWith("|")) return@mapNotNull null // omite tablas SHA de GitHub en diálogo móvil
                    var line = trimmed.replace(headingRegex, "")
                    line = line.replace(bulletRegex, "• ")
                    line = line.replace(linkRegex, "$1").replace("`", "")
                    line = boldRegex.replace(line) { m -> m.groupValues[1].ifEmpty { m.groupValues[2] } }
                    line
                }
                .joinToString("\n")
                .trim()
        }
    }

    fun getCurrentVersionName(): String {
        val ctx = context ?: return BuildConfig.VERSION_NAME
        return try {
            val pInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                ctx.packageManager.getPackageInfo(ctx.packageName, 0)
            }
            pInfo.versionName ?: BuildConfig.VERSION_NAME
        } catch (_: Exception) {
            BuildConfig.VERSION_NAME
        }
    }

    suspend fun checkForUpdate(
        currentVersionName: String = getCurrentVersionName(),
        apiUrl: String = RELEASES_API_URL
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val url = URL(apiUrl)
            if (!url.protocol.equals("https", ignoreCase = true)) {
                return@withContext UpdateCheckResult.Error("Se requiere HTTPS para comprobar actualizaciones")
            }
            conn = openConnection(url).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Centimo-Android/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                val err = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: "HTTP $code"
                return@withContext UpdateCheckResult.Error("HTTP $code: $err")
            }
            val json = conn.inputStream.bufferedReader().use { it.readText() }
            evaluateUpdate(currentVersionName, json)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            UpdateCheckResult.Error(t.localizedMessage ?: t.javaClass.simpleName)
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun downloadApk(
        release: ReleaseInfo,
        onProgress: (Int) -> Unit = {}
    ): File = withContext(Dispatchers.IO) {
        val rawName = release.apkFileName
        if (rawName.contains('/') || rawName.contains('\\') || rawName.contains("..")) {
            throw IllegalArgumentException("Nombre de APK inválido: $rawName")
        }
        val safeName = File(rawName).name
        if (safeName.isBlank() || safeName == "." || safeName == ".." || !safeName.endsWith(".apk", ignoreCase = true)) {
            throw IllegalArgumentException("Nombre de APK inválido: $rawName")
        }

        val baseDir = context?.cacheDir ?: File(System.getProperty("java.io.tmpdir"), "centimo_cache")
        val updateDir = File(baseDir, "updates").apply { if (!exists()) mkdirs() }
        updateDir.listFiles()?.forEach { f ->
            if (f.isFile && f.name.endsWith(".apk", ignoreCase = true)) f.delete()
        }
        val targetFile = File(updateDir, safeName).apply { if (exists()) delete() }
        val baseCanonical = updateDir.canonicalPath + File.separator
        if (!targetFile.canonicalPath.startsWith(baseCanonical)) {
            throw SecurityException("Ruta de APK no permitida: $rawName")
        }

        var currentUrl = URL(release.apkDownloadUrl)
        if (!currentUrl.protocol.equals("https", ignoreCase = true)) {
            throw IOException("URL no segura: se requiere HTTPS")
        }
        var redirects = 0
        var activeConn: HttpURLConnection? = null

        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                if (!currentUrl.protocol.equals("https", ignoreCase = true)) {
                    throw IOException("Redirección no segura: se requiere HTTPS")
                }
                val conn = openConnection(currentUrl).apply {
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", "Centimo-Android/${BuildConfig.VERSION_NAME}")
                    setRequestProperty("Accept", "application/octet-stream")
                }
                activeConn = conn
                val status = conn.responseCode
                if (status in REDIRECT_STATUSES) {
                    if (redirects >= MAX_REDIRECTS) {
                        throw IOException("Demasiadas redirecciones ($MAX_REDIRECTS)")
                    }
                    val loc = conn.getHeaderField("Location")
                        ?: throw IOException("Redirección sin cabecera Location ($status)")
                    val nextUrl = URL(currentUrl, loc)
                    if (!nextUrl.protocol.equals("https", ignoreCase = true)) {
                        throw IOException("Redirección no segura: se requiere HTTPS")
                    }
                    conn.disconnect()
                    activeConn = null
                    currentUrl = nextUrl
                    redirects++
                    continue
                }
                if (status !in 200..299) {
                    throw IOException("Fallo en descarga: HTTP $status")
                }
                break
            }

            val conn = activeConn
            val total = if (conn.contentLengthLong > 0) conn.contentLengthLong else release.apkSizeBytes

            conn.inputStream.use { input ->
                FileOutputStream(targetFile).use { output ->
                    val buf = ByteArray(16 * 1024)
                    var totalRead = 0L
                    var lastPct = -1
                    while (true) {
                        val read = input.read(buf)
                        if (read == -1) break
                        currentCoroutineContext().ensureActive()
                        output.write(buf, 0, read)
                        totalRead += read
                        if (total > 0L) {
                            val pct = ((totalRead * 100L) / total).toInt().coerceIn(0, 100)
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress(pct)
                            }
                        }
                    }
                }
            }
            onProgress(100)
            targetFile
        } catch (t: Throwable) {
            targetFile.delete()
            throw t
        } finally {
            activeConn?.disconnect()
        }
    }

    fun canInstallPackages(ctx: Context): Boolean =
        ctx.packageManager.canRequestPackageInstalls()

    fun buildInstallPermissionIntent(ctx: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = "package:${ctx.packageName}".toUri()
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun buildInstallApkIntent(ctx: Context, apkFile: File): Intent {
        val apkUri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", apkFile)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
