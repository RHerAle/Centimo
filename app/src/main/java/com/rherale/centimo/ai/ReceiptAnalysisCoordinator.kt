package com.rherale.centimo.ai

import android.content.Context
import android.net.Uri
import com.rherale.centimo.domain.AcceleratorPreference
import com.rherale.centimo.domain.AiModelCatalog
import com.rherale.centimo.domain.AiModelSpec
import com.rherale.centimo.domain.AnalysisMode
import com.rherale.centimo.domain.CategoryRule
import com.rherale.centimo.domain.Receipt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID

class ReceiptAnalysisCoordinator(
    private val context: Context,
    private val ocrEngine: MlKitOcrEngine,
    private val aiEngine: LiteRtLmReceiptEngine,
    private val modelManager: ModelDownloadManager
) {

    private val receiptsDir = File(context.filesDir, "receipts").apply { mkdirs() }

    @Volatile
    var lastRunEngineLabel: String = "OCR espacial (IA en espera)"
        private set

    @Volatile
    var lastAiFailureReason: String? = null
        private set

    fun currentBackendLabel(): String = aiEngine.activeBackendLabel

    suspend fun copyUriToManagedFile(uri: Uri): Pair<File, String> = withContext(Dispatchers.IO) {
        val outFile = File(receiptsDir, "ticket_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg")
        context.contentResolver.openInputStream(uri)?.use { input ->
            outFile.outputStream().use { output ->
                input.copyTo(output, bufferSize = 64 * 1024)
            }
        } ?: throw IllegalStateException("No se pudo leer la imagen seleccionada")
        val sha256 = computeSha256(outFile)
        outFile to sha256
    }

    suspend fun copyStreamToManagedFile(input: InputStream, preferredExt: String = "jpg"): Pair<File, String> =
        withContext(Dispatchers.IO) {
            val ext = preferredExt.ifBlank { "jpg" }.lowercase()
            val outFile = File(receiptsDir, "ticket_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.$ext")
            outFile.outputStream().use { output ->
                input.copyTo(output, bufferSize = 64 * 1024)
            }
            val sha256 = computeSha256(outFile)
            outFile to sha256
        }

    suspend fun analyzeImageFile(
        imageFile: File,
        imageSha256: String,
        activeModelId: String,
        analysisMode: AnalysisMode,
        accelerator: AcceleratorPreference,
        categoryRules: List<CategoryRule>,
        forceMode: AnalysisMode? = null,
        cachedOcrText: String? = null,
        bypassFastPath: Boolean = false,
        allowVisionEscalation: Boolean = true,
        skipLlm: Boolean = false
    ): Receipt {
        lastAiFailureReason = null
        val ocrText = cachedOcrText?.takeIf { it.isNotBlank() }
            ?: ocrEngine.recognizeFile(imageFile)

        val deterministic = SpanishDeterministicParser.parse(
            rawOcrText = ocrText,
            imagePath = imageFile.absolutePath,
            imageSha256 = imageSha256,
            categoryRules = categoryRules
        )

        if (skipLlm) {
            lastRunEngineLabel = if (!deterministic.needsReview) "OCR rápido verificado" else "OCR rápido"
            return deterministic.copy(
                analysisEngine = if (!deterministic.needsReview) "ocr-verificado" else "ocr-heuristico"
            )
        }

        val effectiveMode = forceMode ?: analysisMode
        if (shouldUseDeterministicFastPath(deterministic, effectiveMode, forceMode, bypassFastPath)) {
            lastRunEngineLabel = "OCR rápido verificado"
            return deterministic.copy(analysisEngine = "ocr-verificado")
        }

        val spec: AiModelSpec = AiModelCatalog.byId(activeModelId)
        val modelFile = modelManager.downloadedFileFor(spec.id)

        if (modelFile != null && ocrText.isNotBlank()) {
            try {
                val aiReceipt = runOnDeviceModel(
                    imageFile = imageFile,
                    imageSha256 = imageSha256,
                    ocrText = ocrText,
                    modelFile = modelFile,
                    spec = spec,
                    mode = effectiveMode,
                    accelerator = accelerator,
                    categoryRules = categoryRules,
                    allowVisionEscalation = allowVisionEscalation
                )
                lastRunEngineLabel = aiEngine.activeBackendLabel
                if (aiReceipt != null) {
                    if (aiReceipt.needsReview && !deterministic.needsReview && !bypassFastPath && forceMode == null) {
                        return deterministic.copy(analysisEngine = "ocr-verificado")
                    }
                    return aiReceipt
                } else {
                    lastAiFailureReason = "JSON IA inválido"
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                lastAiFailureReason = t.message?.take(60) ?: t.javaClass.simpleName
            }
        }

        val failReason = lastAiFailureReason
        lastRunEngineLabel = if (failReason != null) {
            "OCR (IA falló: ${failReason.take(36)})"
        } else {
            "OCR heurístico"
        }
        return deterministic
    }

    private suspend fun runOnDeviceModel(
        imageFile: File,
        imageSha256: String,
        ocrText: String,
        modelFile: File,
        spec: AiModelSpec,
        mode: AnalysisMode,
        accelerator: AcceleratorPreference,
        categoryRules: List<CategoryRule>,
        allowVisionEscalation: Boolean = true
    ): Receipt? {
        val shouldUseVisionDirectly = mode == AnalysisMode.VISION_PLUS_OCR && spec.supportsVision
        if (shouldUseVisionDirectly) {
            val jpegBytes = ocrEngine.prepareVisionJpeg(imageFile)
            val json = aiEngine.analyzeWithVision(modelFile, spec, accelerator, jpegBytes, ocrText)
            return ReceiptJsonParser.parse(
                jsonText = json,
                rawOcrText = ocrText,
                imagePath = imageFile.absolutePath,
                imageSha256 = imageSha256,
                analysisEngine = "${spec.id}-vision",
                categoryRules = categoryRules
            )
        }

        // Paso 1: OCR espacial + IA de texto (muy rápido)
        val textJson = aiEngine.analyzeTextOnly(modelFile, spec, accelerator, ocrText)
        val firstPass = ReceiptJsonParser.parse(
            jsonText = textJson,
            rawOcrText = ocrText,
            imagePath = imageFile.absolutePath,
            imageSha256 = imageSha256,
            analysisEngine = "${spec.id}-texto",
            categoryRules = categoryRules
        )

        // Paso 2 (Híbrido): si hay discrepancia aritmética o faltan artículos y el modelo soporta visión,
        // escalar automáticamente a visión multimodal + OCR (desactivado en lotes grandes para no bloquear)
        if (allowVisionEscalation && mode == AnalysisMode.HYBRID_SMART && spec.supportsVision && firstPass.needsReview) {
            return runCatching {
                val jpegBytes = ocrEngine.prepareVisionJpeg(imageFile)
                val visionJson = aiEngine.analyzeWithVision(modelFile, spec, accelerator, jpegBytes, ocrText)
                val secondPass = ReceiptJsonParser.parse(
                    jsonText = visionJson,
                    rawOcrText = ocrText,
                    imagePath = imageFile.absolutePath,
                    imageSha256 = imageSha256,
                    analysisEngine = "${spec.id}-vision",
                    categoryRules = categoryRules
                )
                if (!secondPass.needsReview ||
                    kotlin.math.abs(secondPass.discrepancyAmount) < kotlin.math.abs(firstPass.discrepancyAmount)
                ) {
                    secondPass
                } else {
                    firstPass
                }
            }.getOrDefault(firstPass)
        }

        return firstPass
    }

    companion object {
        /**
         * En modo Híbrido Inteligente (por defecto), si el parser español sobre el OCR espacial
         * ya cuadra aritméticamente el ticket al céntimo, reconoce el comercio/fecha y clasifica
         * prácticamente todos los artículos, evita la inferencia LLM (~15-60 s/ticket).
         */
        fun shouldUseDeterministicFastPath(
            deterministic: Receipt,
            effectiveMode: AnalysisMode,
            forceMode: AnalysisMode?,
            bypassFastPath: Boolean = false
        ): Boolean {
            if (bypassFastPath || forceMode != null || effectiveMode != AnalysisMode.HYBRID_SMART) {
                return false
            }
            if (deterministic.needsReview || deterministic.items.isEmpty() || deterministic.total <= 0.0) {
                return false
            }
            if (deterministic.dateIso.isBlank() || deterministic.merchantName.equals("Comercio", ignoreCase = true)) {
                return false
            }
            val positiveItems = deterministic.items.filter { it.totalPrice > 0.0 }
            if (positiveItems.isEmpty()) return false
            val genericCount = positiveItems.count { it.subcategory == "General" }
            val genericRatio = genericCount.toDouble() / positiveItems.size
            return genericCount <= 1 && genericRatio < 0.25
        }

        fun computeSha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read == -1) break
                    digest.update(buf, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
