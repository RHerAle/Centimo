package com.rherale.centimo.data

import android.content.Context
import android.net.Uri
import com.rherale.centimo.ai.ReceiptAnalysisCoordinator
import com.rherale.centimo.analytics.DuplicateReceiptDetector
import com.rherale.centimo.domain.AcceleratorPreference
import com.rherale.centimo.domain.AnalysisMode
import com.rherale.centimo.domain.BatchProgress
import com.rherale.centimo.export.LocalShareExporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipInputStream

class ZipBatchImporter(
    private val context: Context,
    private val coordinator: ReceiptAnalysisCoordinator,
    private val repository: ReceiptRepository
) {

    private data class StagedImage(
        val entryName: String,
        val file: File,
        val sha256: String,
        val displayName: String
    )

    private val allowedExt = setOf("jpg", "jpeg", "png", "webp")

    fun importZip(
        zipUri: Uri,
        activeModelId: String,
        analysisMode: AnalysisMode,
        accelerator: AcceleratorPreference,
        skipLlmFlag: AtomicBoolean = AtomicBoolean(false),
        enablePaddleOcrFallback: Boolean = true
    ): Flow<BatchProgress> = flow {
        emit(
            BatchProgress(
                isRunning = true,
                title = "Importando facturas desde .zip",
                currentLabel = "Extrayendo imágenes del archivo..."
            )
        )

        val staged = mutableListOf<StagedImage>()
        var backupJsonText: String? = null
        var skippedDuplicates = 0
        val seenInBatch = mutableSetOf<String>()

        context.contentResolver.openInputStream(zipUri)?.use { rawStream ->
            ZipInputStream(rawStream).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val entryName = entry.name
                    val baseName = entryName.substringAfterLast('/')
                    val ext = baseName.substringAfterLast('.', "").lowercase()
                    if (!entry.isDirectory && entryName == LocalShareExporter.BACKUP_JSON_ENTRY) {
                        backupJsonText = zis.readBytes().toString(Charsets.UTF_8)
                    } else {
                        val shouldSkip = entry.isDirectory ||
                            entryName.startsWith("__MACOSX") ||
                            baseName.startsWith(".") ||
                            ext !in allowedExt

                        if (!shouldSkip) {
                            val (file, sha256) = coordinator.copyStreamToManagedFile(zis, ext)
                            if (sha256 in seenInBatch) {
                                file.delete()
                                skippedDuplicates++
                            } else {
                                seenInBatch.add(sha256)
                                staged.add(StagedImage(entryName, file, sha256, baseName))
                            }
                        }
                    }
                    zis.closeEntry()
                }
            }
        } ?: throw IllegalStateException("No se pudo abrir el archivo .zip seleccionado")

        // Modo Restauración 1:1 si el .zip incluye Centimo_Backup.json
        val rawBackup = backupJsonText
        if (!rawBackup.isNullOrBlank()) {
            val remote = runCatching { BackupMergeEngine.decodeSnapshot(rawBackup) }.getOrNull()
            if (remote != null) {
                emit(
                    BatchProgress(
                        isRunning = true,
                        title = "Restaurando copia de Céntimo",
                        current = 1,
                        total = 2,
                        currentLabel = "${remote.receipts.size} facturas · reglas y presupuestos..."
                    )
                )
                val local = repository.buildLocalSnapshotForMerge()
                val merged = BackupMergeEngine.merge(local, remote)
                repository.applyMergedSnapshot(merged)

                val stagedByEntry = staged.associateBy { it.entryName }
                val stagedBySha = staged.associateBy { it.sha256 }
                val usedPaths = mutableSetOf<String>()

                for (r in repository.receipts.value) {
                    val hasLocal = r.imagePath.isNotBlank() && File(r.imagePath).exists()
                    if (hasLocal) continue
                    val targetEntryName = merged.backupPhotoByUid[r.resolvedSyncUid]
                    val matched = targetEntryName?.let { stagedByEntry[it] }
                        ?: r.imageSha256.takeIf { it.isNotBlank() }?.let { stagedBySha[it] }
                    if (matched != null && matched.file.exists()) {
                        repository.updateReceiptImagePath(r.id, matched.file.absolutePath)
                        usedPaths += matched.file.absolutePath
                    }
                }
                staged.forEach { img ->
                    if (img.file.absolutePath !in usedPaths) {
                        img.file.delete()
                    }
                }

                val total = merged.receipts.size
                emit(
                    BatchProgress(
                        isRunning = false,
                        title = "Copia restaurada",
                        current = 2,
                        total = 2,
                        importedCount = merged.receiptsAdded,
                        completedMessage = buildString {
                            append("Copia .zip restaurada ($total facturas en total): ")
                            append("+${merged.receiptsAdded} nuevas, ")
                            append("${merged.receiptsUpdated} actualizadas")
                            if (merged.receiptsDeleted > 0) append(", ${merged.receiptsDeleted} eliminadas")
                            append(".")
                        }
                    )
                )
                return@flow
            }
        }

        // Modo importación masiva de fotos nuevas (OMITIR duplicados por hash exacto o contenido lógico)
        val filteredStaged = mutableListOf<StagedImage>()
        for (img in staged) {
            if (repository.hasSha256(img.sha256)) {
                img.file.delete()
                skippedDuplicates++
            } else {
                filteredStaged += img
            }
        }

        val total = filteredStaged.size
        if (total == 0) {
            emit(
                BatchProgress(
                    isRunning = false,
                    title = "Importación completada",
                    skippedDuplicates = skippedDuplicates,
                    completedMessage = if (skippedDuplicates > 0) {
                        "Todas las imágenes ($skippedDuplicates) ya estaban importadas."
                    } else {
                        "No se encontraron imágenes válidas (.jpg/.png) dentro del .zip."
                    }
                )
            )
            return@flow
        }

        var imported = 0
        var reviewNeeded = 0
        var failed = 0
        var lastEngineStatus = if (skipLlmFlag.get()) {
            "Motor: OCR rápido"
        } else {
            "Motor: ${coordinator.currentBackendLabel()}"
        }

        filteredStaged.forEachIndexed { idx, item ->
            emit(
                BatchProgress(
                    isRunning = true,
                    title = "Analizando facturas (${idx + 1}/$total)",
                    current = idx + 1,
                    total = total,
                    importedCount = imported,
                    skippedDuplicates = skippedDuplicates,
                    reviewNeededCount = reviewNeeded,
                    failedCount = failed,
                    currentLabel = item.displayName,
                    engineStatusLabel = lastEngineStatus
                )
            )

            try {
                val t0 = System.currentTimeMillis()
                val rules = repository.categoryRules.value
                val receipt = coordinator.analyzeImageFile(
                    imageFile = item.file,
                    imageSha256 = item.sha256,
                    activeModelId = activeModelId,
                    analysisMode = analysisMode,
                    accelerator = accelerator,
                    categoryRules = rules,
                    allowVisionEscalation = false,
                    skipLlm = skipLlmFlag.get(),
                    enablePaddleOcrFallback = enablePaddleOcrFallback
                )
                val sec = (System.currentTimeMillis() - t0) / 1000.0
                val aiFailure = coordinator.lastAiFailureReason
                val llmTooSlow = !skipLlmFlag.get() && sec > BATCH_LLM_MAX_SECONDS &&
                    !coordinator.lastRunEngineLabel.startsWith("OCR") &&
                    !coordinator.lastRunEngineLabel.startsWith("PaddleOCR")
                lastEngineStatus = if (!skipLlmFlag.get() && (aiFailure != null || llmTooSlow)) {
                    skipLlmFlag.set(true)
                    val pauseReason = aiFailure?.take(32)
                        ?: String.format(Locale.forLanguageTag("es-ES"), "IA lenta (%.0fs)", sec)
                    "Motor: OCR rápido (IA pausada: $pauseReason)"
                } else {
                    String.format(
                        Locale.forLanguageTag("es-ES"),
                        "Motor: %s (%.1f s/ticket)",
                        coordinator.lastRunEngineLabel,
                        sec
                    )
                }
                val logicalDup = DuplicateReceiptDetector.findPotentialDuplicate(receipt, repository.receipts.value)
                if (logicalDup != null) {
                    item.file.delete()
                    skippedDuplicates++
                } else {
                    repository.insertReceipt(receipt)
                    imported++
                    if (receipt.needsReview) reviewNeeded++
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                failed++
            }
        }

        emit(
            BatchProgress(
                isRunning = false,
                title = "Importación completada",
                current = total,
                total = total,
                importedCount = imported,
                skippedDuplicates = skippedDuplicates,
                reviewNeededCount = reviewNeeded,
                failedCount = failed,
                engineStatusLabel = lastEngineStatus,
                completedMessage = buildString {
                    append("$imported facturas importadas")
                    if (skippedDuplicates > 0) append(", $skippedDuplicates duplicadas omitidas")
                    if (reviewNeeded > 0) append(", $reviewNeeded marcadas para revisar")
                    if (failed > 0) append(", $failed con error")
                    append(".")
                }
            )
        )
    }.flowOn(Dispatchers.IO)

    companion object {
        const val BATCH_LLM_MAX_SECONDS = 45.0
    }
}
