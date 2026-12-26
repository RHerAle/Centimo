package com.rherale.centimo.ai

import android.content.Context
import android.net.Uri
import com.rherale.centimo.domain.AcceleratorPreference
import com.rherale.centimo.domain.AiEngineRuntime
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
    private val modelManager: ModelDownloadManager,
    private val paddleOcrEngine: PaddleOcrEngine? = null,
    private val llamaEngine: LlamaCppReceiptEngine? = null
) {

    private val receiptsDir = File(context.filesDir, "receipts").apply { mkdirs() }

    @Volatile
    var lastRunEngineLabel: String = "OCR espacial (IA en espera)"
        private set

    @Volatile
    var lastAiFailureReason: String? = null
        private set

    fun currentBackendLabel(activeModelId: String? = null): String {
        val spec = activeModelId?.let { AiModelCatalog.byId(it) }
        return if (spec?.runtime == AiEngineRuntime.LLAMA_CPP && llamaEngine != null) {
            llamaEngine.activeBackendLabel
        } else {
            aiEngine.activeBackendLabel
        }
    }

    fun cancelActiveAiInference() {
        aiEngine.cancelActiveInference()
        llamaEngine?.cancelActiveInference()
    }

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
        skipLlm: Boolean = false,
        enablePaddleOcrFallback: Boolean = true
    ): Receipt {
        lastAiFailureReason = null
        // Capa 1: ML Kit OCR espacial (~0,2 s)
        val mlKitText = cachedOcrText?.takeIf { it.isNotBlank() }
            ?: ocrEngine.recognizeFile(imageFile)

        val mlKitDeterministic = SpanishDeterministicParser.parse(
            rawOcrText = mlKitText,
            imagePath = imageFile.absolutePath,
            imageSha256 = imageSha256,
            categoryRules = categoryRules
        )

        // Capa 2: PaddleOCR (PP-OCRv4 Det + PP-OCRv5 Latin Rec) integrado en el APK.
        // Solo se dispara si Capa 1 deja descuadre, pocos artículos o texto vacío.
        var bestOcrText = mlKitText
        var deterministic = mlKitDeterministic
        var usedPaddleOcr = false

        val paddle = paddleOcrEngine
        if (enablePaddleOcrFallback &&
            cachedOcrText.isNullOrBlank() &&
            paddle != null &&
            paddle.isBundledAvailable &&
            (mlKitDeterministic.needsReview || mlKitText.isBlank())
        ) {
            val paddleText = try {
                paddle.recognizeFile(imageFile)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                ""
            }
            if (paddleText.isNotBlank()) {
                val paddleDeterministic = SpanishDeterministicParser.parse(
                    rawOcrText = paddleText,
                    imagePath = imageFile.absolutePath,
                    imageSha256 = imageSha256,
                    categoryRules = categoryRules
                )
                if (isSecondaryOcrBetter(mlKitDeterministic, paddleDeterministic)) {
                    bestOcrText = paddleText
                    deterministic = paddleDeterministic
                    usedPaddleOcr = true
                }
            }
        }

        val ocrText = bestOcrText

        if (skipLlm) {
            lastRunEngineLabel = when {
                usedPaddleOcr && !deterministic.needsReview -> "PaddleOCR v5 verificado"
                usedPaddleOcr -> "PaddleOCR v5"
                !deterministic.needsReview -> "OCR rápido verificado"
                else -> "OCR rápido"
            }
            return deterministic.copy(
                analysisEngine = when {
                    usedPaddleOcr && !deterministic.needsReview -> "paddleocr-verificado"
                    usedPaddleOcr -> "paddleocr-heuristico"
                    !deterministic.needsReview -> "ocr-verificado"
                    else -> "ocr-heuristico"
                }
            )
        }

        val effectiveMode = forceMode ?: analysisMode
        if (shouldUseDeterministicFastPath(deterministic, effectiveMode, forceMode, bypassFastPath)) {
            lastRunEngineLabel = if (usedPaddleOcr) "PaddleOCR v5 verificado" else "OCR rápido verificado"
            return deterministic.copy(
                analysisEngine = if (usedPaddleOcr) "paddleocr-verificado" else "ocr-verificado"
            )
        }

        val spec: AiModelSpec = AiModelCatalog.byId(activeModelId)
        val modelFile = modelManager.downloadedFileFor(spec.id)

        // Capa 3 (Texto) y Capa 4 (Visión si allowVisionEscalation = true): IA local LiteRT-LM
        if (modelFile != null && ocrText.isNotBlank()) {
            try {
                val aiReceipt = runOnDeviceModel(
                    imageFile = imageFile,
                    imageSha256 = imageSha256,
                    ocrText = ocrText,
                    deterministic = deterministic,
                    modelFile = modelFile,
                    spec = spec,
                    mode = effectiveMode,
                    accelerator = accelerator,
                    categoryRules = categoryRules,
                    allowVisionEscalation = allowVisionEscalation
                )
                val activeMetrics = if (spec.runtime == AiEngineRuntime.LLAMA_CPP && llamaEngine != null) {
                    llamaEngine.lastMetrics
                } else {
                    aiEngine.lastMetrics
                }
                val backendName = if (spec.runtime == AiEngineRuntime.LLAMA_CPP && llamaEngine != null) {
                    llamaEngine.activeBackendLabel
                } else {
                    aiEngine.activeBackendLabel
                }
                val tokSec = activeMetrics?.decodeTokPerSec ?: 0.0
                val kvTag = if (activeMetrics?.kvReused == true) " · 0-Prefill" else ""
                lastRunEngineLabel = if (tokSec > 0.5) {
                    String.format(java.util.Locale.forLanguageTag("es-ES"), "%s%s (%.1f tok/s)", backendName, kvTag, tokSec)
                } else {
                    "$backendName$kvTag"
                }
                if (aiReceipt != null) {
                    if (aiReceipt.needsReview && !deterministic.needsReview && !bypassFastPath && forceMode == null) {
                        return deterministic.copy(
                            analysisEngine = if (usedPaddleOcr) "paddleocr-verificado" else "ocr-verificado"
                        )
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
        val baseOcrTag = if (usedPaddleOcr) "PaddleOCR v5" else "OCR heurístico"
        lastRunEngineLabel = if (failReason != null) {
            "$baseOcrTag (IA falló: ${failReason.take(36)})"
        } else {
            baseOcrTag
        }
        return if (usedPaddleOcr) {
            deterministic.copy(analysisEngine = "paddleocr-heuristico")
        } else {
            deterministic
        }
    }

    private suspend fun runOnDeviceModel(
        imageFile: File,
        imageSha256: String,
        ocrText: String,
        deterministic: Receipt,
        modelFile: File,
        spec: AiModelSpec,
        mode: AnalysisMode,
        accelerator: AcceleratorPreference,
        categoryRules: List<CategoryRule>,
        allowVisionEscalation: Boolean = true
    ): Receipt? {
        val useLlamaCpp = spec.runtime == AiEngineRuntime.LLAMA_CPP && llamaEngine != null
        val visionRescue = if (mode == AnalysisMode.VISION_PLUS_OCR) {
            if (!useLlamaCpp && spec.supportsVision) spec to modelFile else modelManager.findDownloadedVisionModel(spec.id)
        } else {
            null
        }
        if (visionRescue != null) {
            val (visionSpec, visionFile) = visionRescue
            val jpegBytes = ocrEngine.prepareVisionJpeg(imageFile)
            val json = aiEngine.analyzeWithVision(visionFile, visionSpec, accelerator, jpegBytes, ocrText)
            return ReceiptJsonParser.parse(
                jsonText = json,
                rawOcrText = ocrText,
                imagePath = imageFile.absolutePath,
                imageSha256 = imageSha256,
                analysisEngine = "${visionSpec.id}-vision",
                categoryRules = categoryRules
            )
        }

        // Vía Delta-Only Sparse Enrichment (hasta 5×–8× más rápido):
        // si OCR ya clavó precios y cantidades (o el modelo es un enricher dedicado como BitNet v2.0),
        // enviamos al LLM el formato compacto `[[i,"Nombre",c],...]` con IA-GBNF.
        val isEnrichOnly = isEnrichOnlyModel(spec)
        if (canUseTurboEnricher(deterministic, mode, spec)) {
            val targetIndices = if (isEnrichOnly && deterministic.needsReview) {
                deterministic.items.indices.toList()
            } else {
                SpanishDeterministicParser.selectAmbiguousItemIndices(
                    deterministic.items,
                    categoryRules
                )
            }
            if (targetIndices.isEmpty()) {
                return deterministic.copy(analysisEngine = "${spec.id}-turbo-texto")
            }
            val indexedItems = targetIndices.map { idx ->
                val it = deterministic.items[idx]
                idx to it.rawName.ifBlank { it.normalizedName }
            }
            val enrichPrompt = ReceiptPrompts.buildSparseEnrichPrompt(
                merchantName = deterministic.merchantName,
                indexedItems = indexedItems
            )
            val enrichGrammar = if (useLlamaCpp) ReceiptPrompts.buildIndexAnchoredEnrichGrammar(targetIndices) else ""
            var enrichError: Throwable? = null
            val enrichRun = runCatching {
                val res = if (useLlamaCpp) {
                    llamaEngine!!.enrichItemsFast(modelFile, spec, enrichPrompt, accelerator, grammar = enrichGrammar)
                } else {
                    aiEngine.enrichItemsFast(modelFile, spec, accelerator, enrichPrompt)
                }
                val preserveNames = isEnrichOnly
                ReceiptJsonParser.applyEnrichmentJson(
                    baseReceipt = deterministic,
                    jsonText = res.text,
                    analysisEngine = "${spec.id}-turbo-texto",
                    categoryRules = categoryRules,
                    preserveDisplayNames = preserveNames
                )
            }.onFailure { err ->
                if (err is CancellationException) throw err
                enrichError = err
            }.getOrNull() ?: if (!useLlamaCpp && aiEngine.isSpeculativeActive) {
                // Protección automática: si SpeculativeDecodingMode.ADAPTIVE truncó el JSON,
                // desactivamos Speculative durante la sesión y reintentamos en FP16 estándar.
                aiEngine.disableSpeculativeForSession()
                runCatching {
                    val res = aiEngine.enrichItemsFast(modelFile, spec, accelerator, enrichPrompt, allowSpeculative = false)
                    ReceiptJsonParser.applyEnrichmentJson(
                        baseReceipt = deterministic,
                        jsonText = res.text,
                        analysisEngine = "${spec.id}-turbo-texto",
                        categoryRules = categoryRules
                    )
                }.getOrNull()
            } else {
                null
            }
            if (enrichRun != null) {
                if (isEnrichOnly && enrichRun.needsReview && allowVisionEscalation && mode == AnalysisMode.HYBRID_SMART) {
                    val visionFallback = modelManager.findDownloadedVisionModel(spec.id)
                    if (visionFallback != null) {
                        val (visionSpec, visionFile) = visionFallback
                        return runCatching {
                            val jpegBytes = ocrEngine.prepareVisionJpeg(imageFile)
                            val visionJson = aiEngine.analyzeWithVision(visionFile, visionSpec, accelerator, jpegBytes, ocrText)
                            val secondPass = ReceiptJsonParser.parse(
                                jsonText = visionJson,
                                rawOcrText = ocrText,
                                imagePath = imageFile.absolutePath,
                                imageSha256 = imageSha256,
                                analysisEngine = "${visionSpec.id}-vision",
                                categoryRules = categoryRules
                            )
                            if (!secondPass.needsReview ||
                                kotlin.math.abs(secondPass.discrepancyAmount) < kotlin.math.abs(enrichRun.discrepancyAmount)
                            ) {
                                secondPass
                            } else {
                                enrichRun
                            }
                        }.getOrDefault(enrichRun)
                    }
                }
                return enrichRun
            }
            if (isEnrichOnly) {
                if (enrichError != null) throw enrichError!!
                return null
            }
        }
        if (isEnrichOnly) {
            throw IllegalStateException("OCR sin artículos detectados para clasificar")
        }

        // Paso 1 completo: OCR espacial + IA de texto (cuando hay descuadre real o faltan artículos)
        val textJson = if (useLlamaCpp) {
            llamaEngine.analyzeTextOnly(modelFile, spec, ocrText, accelerator)
        } else {
            aiEngine.analyzeTextOnly(modelFile, spec, accelerator, ocrText)
        }
        val firstPass = ReceiptJsonParser.parse(
            jsonText = textJson,
            rawOcrText = ocrText,
            imagePath = imageFile.absolutePath,
            imageSha256 = imageSha256,
            analysisEngine = "${spec.id}-texto",
            categoryRules = categoryRules
        )

        // Paso 2 (Híbrido): si hay discrepancia aritmética o faltan artículos y hay un modelo multimodal
        // descargado (activo o de rescate), escalar automáticamente a visión + OCR.
        val hybridVisionRescue = if (allowVisionEscalation && mode == AnalysisMode.HYBRID_SMART && firstPass.needsReview) {
            if (!useLlamaCpp && spec.supportsVision) spec to modelFile else modelManager.findDownloadedVisionModel(spec.id)
        } else {
            null
        }
        if (hybridVisionRescue != null) {
            val (visionSpec, visionFile) = hybridVisionRescue
            return runCatching {
                val jpegBytes = ocrEngine.prepareVisionJpeg(imageFile)
                val visionJson = aiEngine.analyzeWithVision(visionFile, visionSpec, accelerator, jpegBytes, ocrText)
                val secondPass = ReceiptJsonParser.parse(
                    jsonText = visionJson,
                    rawOcrText = ocrText,
                    imagePath = imageFile.absolutePath,
                    imageSha256 = imageSha256,
                    analysisEngine = "${visionSpec.id}-vision",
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

    /**
     * Procesa hasta 4 facturas elegibles en UNA sola llamada GPU/CPU (Multi-Ticket Batching + Delta Sparse),
     * amortizando el TTFT entre tickets. Devuelve `null` si el lote falla para caer a proceso individual.
     */
    suspend fun enrichReceiptBatchWithAi(
        receipts: List<Receipt>,
        activeModelId: String,
        accelerator: AcceleratorPreference,
        categoryRules: List<CategoryRule>
    ): List<Receipt>? {
        if (receipts.isEmpty()) return emptyList()
        val spec = AiModelCatalog.byId(activeModelId)
        val modelFile = modelManager.downloadedFileFor(spec.id) ?: return null

        val sparsePerTicket = receipts.map { r ->
            val indices = SpanishDeterministicParser.selectAmbiguousItemIndices(r.items, categoryRules)
            r.merchantName to indices.map { idx ->
                val it = r.items[idx]
                idx to it.rawName.ifBlank { it.normalizedName }
            }
        }
        val totalAmbiguous = sparsePerTicket.sumOf { it.second.size }
        if (totalAmbiguous == 0) {
            lastRunEngineLabel = "Delta Sparse (0 ambiguos · 0 ms)"
            return receipts.map { it.copy(analysisEngine = "${spec.id}-turbo-texto") }
        }

        val multiPrompt = ReceiptPrompts.buildMultiTicketEnrichPrompt(sparsePerTicket)
        val useLlamaCpp = spec.runtime == AiEngineRuntime.LLAMA_CPP && llamaEngine != null
        return try {
            val res = if (useLlamaCpp) {
                llamaEngine.enrichMultiTicketBatch(modelFile, spec, multiPrompt, accelerator)
            } else {
                aiEngine.enrichMultiTicketBatch(modelFile, spec, accelerator, multiPrompt)
            }
            val tokSec = res.decodeTokPerSec
            val kvTag = if (res.kvReused) " · 0-Prefill" else ""
            lastRunEngineLabel = if (tokSec > 0.5) {
                String.format(
                    java.util.Locale.forLanguageTag("es-ES"),
                    "%s%s · Lote %d× (%.1f tok/s)",
                    res.backendLabel,
                    kvTag,
                    receipts.size,
                    tokSec
                )
            } else {
                "${res.backendLabel}$kvTag · Lote ${receipts.size}×"
            }
            ReceiptJsonParser.applyMultiTicketEnrichmentJson(
                baseReceipts = receipts,
                jsonText = res.text,
                analysisEngine = "${spec.id}-turbo-texto",
                categoryRules = categoryRules,
                preserveDisplayNames = spec.id == "centimo-bitnet-2b-gguf"
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            lastAiFailureReason = t.message?.take(60) ?: t.javaClass.simpleName
            null
        }
    }

    companion object {
        /**
         * En modo Híbrido Inteligente (por defecto), si el parser español sobre el OCR espacial
         * ya cuadra aritméticamente el ticket al céntimo, reconoce el comercio/fecha y clasifica
         * prácticamente todos los artículos, evita la inferencia LLM (~15-60 s/ticket).
         */
        fun isEnrichOnlyModel(spec: AiModelSpec): Boolean =
            spec.id == "centimo-bitnet-2b-gguf"

        /**
         * Determina si un ticket puede usar el Modo Enriquecedor Turbo (~5× más rápido):
         * precios/cantidades ya extraídos limpiamente por OCR; la IA solo refina nombres y categorías.
         * Para modelos entrenados exclusivamente como enricher (`centimo-bitnet-2b-gguf`),
         * siempre se enruta por esta vía mientras haya artículos detectados por OCR.
         */
        fun canUseTurboEnricher(
            deterministic: Receipt,
            mode: AnalysisMode,
            spec: AiModelSpec? = null
        ): Boolean {
            if (deterministic.items.isEmpty()) return false
            if (spec != null && isEnrichOnlyModel(spec)) return true
            if (mode == AnalysisMode.VISION_PLUS_OCR) return false
            if (deterministic.total <= 0.0) return false
            if (!deterministic.needsReview) return true
            return deterministic.items.size >= 2 && kotlin.math.abs(deterministic.discrepancyAmount) <= 0.15
        }

        /**
         * Decide si el resultado de Capa 2 (PaddleOCR v5) mejora realmente al de Capa 1 (ML Kit).
         * Política conservadora de calidad: ML Kit tiene mejor ortografía española en tickets nítidos,
         * así que solo aceptamos PaddleOCR si ML Kit no extrajo artículos o si PaddleOCR cuadra
         * exactamente el ticket al céntimo sin texto corrupto ni líneas de pago coladas.
         */
        fun isSecondaryOcrBetter(primary: Receipt, secondary: Receipt): Boolean {
            if (secondary.items.isEmpty()) return false
            if (hasSuspiciousOcrGibberish(secondary) && primary.items.isNotEmpty()) return false
            if (primary.items.isEmpty()) return true
            if (primary.total <= 0.0 && secondary.total > 0.0) return true
            return !secondary.needsReview && primary.needsReview && secondary.items.size >= primary.items.size
        }

        /**
         * Detecta señales típicas de transcripción corrupta por OCR multilingüe:
         * diacríticos no españoles, palabras pegadas >15 letras sin espacio o triples consonantes.
         */
        fun hasSuspiciousOcrGibberish(receipt: Receipt): Boolean {
            if (receipt.items.isEmpty()) return false
            val badItems = receipt.items.count { item ->
                val name = item.normalizedName.trim()
                val hasNonSpanishDiacritic = name.any { ch ->
                    ch.code > 127 && ch !in "áéíóúüñÁÉÍÓÚÜÑ€ºª¡¿·–—"
                }
                val hasMergedGiantWord = name.split(' ').any { w ->
                    w.length >= 16 && w.count { it.isLetter() } >= 15 && !w.contains('.') && !w.contains('-')
                }
                val hasTripleConsonant = Regex("""([bcdfghjklmnpqrstvwxyz])\1\1""", RegexOption.IGNORE_CASE)
                    .containsMatchIn(name)
                hasNonSpanishDiacritic || hasMergedGiantWord || hasTripleConsonant
            }
            return badItems >= maxOf(1, (receipt.items.size + 3) / 4)
        }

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
