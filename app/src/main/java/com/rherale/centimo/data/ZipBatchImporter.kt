package com.rherale.centimo.data

import android.content.Context
import android.net.Uri
import com.rherale.centimo.ai.ReceiptAnalysisCoordinator
import com.rherale.centimo.domain.AcceleratorPreference
import com.rherale.centimo.domain.AnalysisMode
import com.rherale.centimo.domain.BatchProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.File
import java.util.zip.ZipInputStream

class ZipBatchImporter(
    private val context: Context,
    private val coordinator: ReceiptAnalysisCoordinator,
    private val repository: ReceiptRepository
) {

    private data class StagedImage(
        val file: File,
        val sha256: String,
        val displayName: String
    )

    private val allowedExt = setOf("jpg", "jpeg", "png", "webp")

    fun importZip(
        zipUri: Uri,
        activeModelId: String,
        analysisMode: AnalysisMode,
        accelerator: AcceleratorPreference
    ): Flow<BatchProgress> = flow {
        emit(
            BatchProgress(
                isRunning = true,
                title = "Importando facturas desde .zip",
                currentLabel = "Extrayendo imágenes del archivo..."
            )
        )

        val staged = mutableListOf<StagedImage>()
        var skippedDuplicates = 0
        val seenInBatch = mutableSetOf<String>()

        context.contentResolver.openInputStream(zipUri)?.use { rawStream ->
            ZipInputStream(rawStream).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val entryName = entry.name
                    val baseName = entryName.substringAfterLast('/')
                    val ext = baseName.substringAfterLast('.', "").lowercase()
                    val shouldSkip = entry.isDirectory ||
                        entryName.startsWith("__MACOSX") ||
                        baseName.startsWith(".") ||
                        ext !in allowedExt

                    if (!shouldSkip) {
                        val (file, sha256) = coordinator.copyStreamToManagedFile(zis, ext)
                        if (sha256 in seenInBatch || repository.hasSha256(sha256)) {
                            file.delete()
                            skippedDuplicates++
                        } else {
                            seenInBatch.add(sha256)
                            staged.add(StagedImage(file, sha256, baseName))
                        }
                    }
                    zis.closeEntry()
                }
            }
        } ?: throw IllegalStateException("No se pudo abrir el archivo .zip seleccionado")

        val total = staged.size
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

        staged.forEachIndexed { idx, item ->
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
                    currentLabel = item.displayName
                )
            )

            try {
                val rules = repository.categoryRules.value
                val receipt = coordinator.analyzeImageFile(
                    imageFile = item.file,
                    imageSha256 = item.sha256,
                    activeModelId = activeModelId,
                    analysisMode = analysisMode,
                    accelerator = accelerator,
                    categoryRules = rules
                )
                repository.insertReceipt(receipt)
                imported++
                if (receipt.needsReview) reviewNeeded++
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
}
