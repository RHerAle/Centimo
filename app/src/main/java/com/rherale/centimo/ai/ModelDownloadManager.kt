package com.rherale.centimo.ai

import android.content.Context
import android.net.Uri
import com.rherale.centimo.domain.AiModelCatalog
import com.rherale.centimo.domain.AiModelSpec
import com.rherale.centimo.domain.DownloadState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

class ModelDownloadManager(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val modelsDir = File(context.filesDir, "models").apply { mkdirs() }

    private val _downloadState = MutableStateFlow(DownloadState())
    val downloadState: StateFlow<DownloadState> = _downloadState.asStateFlow()

    private var activeJob: Job? = null

    fun modelFile(spec: AiModelSpec): File = File(modelsDir, spec.fileName)

    private fun existingFileFor(spec: AiModelSpec): File? {
        val primary = modelFile(spec)
        if (primary.exists() && primary.length() > 100_000_000L) return primary
        for (legacyName in spec.legacyFileNames) {
            val legacy = File(modelsDir, legacyName)
            if (legacy.exists() && legacy.length() > 100_000_000L) return legacy
        }
        return null
    }

    fun isModelDownloaded(spec: AiModelSpec): Boolean = existingFileFor(spec) != null

    fun downloadedFileFor(modelId: String): File? {
        val spec = AiModelCatalog.byId(modelId)
        return existingFileFor(spec)
    }

    fun deleteModel(spec: AiModelSpec) {
        modelFile(spec).delete()
        File(modelsDir, "${spec.fileName}.part").delete()
        for (legacyName in spec.legacyFileNames) {
            File(modelsDir, legacyName).delete()
            File(modelsDir, "$legacyName.part").delete()
        }
    }

    fun cancelDownload() {
        activeJob?.cancel()
        activeJob = null
        _downloadState.value = DownloadState()
    }

    suspend fun downloadModel(spec: AiModelSpec): Result<File> = withContext(Dispatchers.IO) {
        coroutineScope {
            activeJob = coroutineContext[Job]
            val target = modelFile(spec)
            val part = File(modelsDir, "${spec.fileName}.part")

            try {
                val existingBytes = if (part.exists()) part.length() else 0L
                val requestBuilder = Request.Builder()
                    .url(spec.downloadUrl)
                    .header("User-Agent", "Centimo-Android/1.0")
                if (existingBytes > 0L) {
                    requestBuilder.header("Range", "bytes=$existingBytes-")
                }

                _downloadState.value = DownloadState(
                    modelId = spec.id,
                    isDownloading = true,
                    downloadedBytes = existingBytes,
                    totalBytes = spec.expectedSizeBytes
                )

                client.newCall(requestBuilder.build()).execute().use { response ->
                    if (!response.isSuccessful && response.code != 206) {
                        if (response.code == 416 && part.exists()) {
                            part.delete()
                        }
                        throw IllegalStateException("Error HTTP ${response.code} al descargar ${spec.fileName}")
                    }

                    val append = response.code == 206
                    val startOffset = if (append) existingBytes else 0L
                    val body = response.body
                    val contentLength = body.contentLength()
                    val totalSize = if (contentLength > 0) startOffset + contentLength else spec.expectedSizeBytes

                    val buffer = ByteArray(128 * 1024)
                    var downloaded = startOffset
                    var lastReportTime = System.nanoTime()
                    var lastReportBytes = downloaded

                    FileOutputStream(part, append).use { fos ->
                        body.byteStream().use { input ->
                            while (isActive) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                fos.write(buffer, 0, read)
                                downloaded += read

                                val now = System.nanoTime()
                                val elapsedNs = now - lastReportTime
                                if (elapsedNs >= 250_000_000L) {
                                    val bytesDelta = downloaded - lastReportBytes
                                    val speedMbps = (bytesDelta / (1024.0 * 1024.0)) / (elapsedNs / 1_000_000_000.0)
                                    _downloadState.value = DownloadState(
                                        modelId = spec.id,
                                        isDownloading = true,
                                        downloadedBytes = downloaded,
                                        totalBytes = totalSize,
                                        speedMbps = speedMbps
                                    )
                                    lastReportTime = now
                                    lastReportBytes = downloaded
                                }
                            }
                        }
                    }

                    if (!isActive) {
                        throw CancellationException("Descarga cancelada")
                    }

                    if (target.exists()) target.delete()
                    if (!part.renameTo(target)) {
                        part.copyTo(target, overwrite = true)
                        part.delete()
                    }
                    for (legacyName in spec.legacyFileNames) {
                        File(modelsDir, legacyName).delete()
                        File(modelsDir, "$legacyName.part").delete()
                    }

                    _downloadState.value = DownloadState()
                    Result.success(target)
                }
            } catch (ce: CancellationException) {
                _downloadState.value = DownloadState()
                throw ce
            } catch (t: Throwable) {
                _downloadState.value = DownloadState(
                    modelId = spec.id,
                    isDownloading = false,
                    error = t.message ?: "Error de descarga"
                )
                Result.failure(t)
            } finally {
                activeJob = null
            }
        }
    }

    suspend fun importLocalModel(uri: Uri, targetSpec: AiModelSpec): Result<File> =
        withContext(Dispatchers.IO) {
            try {
                val target = modelFile(targetSpec)
                val temp = File(modelsDir, "${targetSpec.fileName}.import")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(temp).use { output ->
                        input.copyTo(output, bufferSize = 128 * 1024)
                    }
                } ?: throw IllegalStateException("No se pudo abrir el archivo seleccionado")

                if (temp.length() < 50_000_000L) {
                    temp.delete()
                    throw IllegalStateException("El archivo no parece un modelo .litertlm válido")
                }
                if (target.exists()) target.delete()
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
                Result.success(target)
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }
}
