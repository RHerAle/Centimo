package com.rherale.centimo.ai

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.StatFs
import com.rherale.centimo.domain.AcceleratorPreference
import com.rherale.centimo.domain.AiEngineRuntime
import com.rherale.centimo.domain.AiModelCatalog
import com.rherale.centimo.domain.AnalysisMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

data class DeviceHardwareProfile(
    val deviceModel: String,
    val socModel: String,
    val totalRamGb: Double,
    val availRamGb: Double,
    val cpuCores: Int,
    val freeStorageGb: Double,
    val hasVulkanGpu: Boolean,
    val primaryAbi: String
)

data class BackendBenchmarkResult(
    val accelerator: AcceleratorPreference,
    val backendLabel: String,
    val wallMs: Long,
    val initSec: Double = 0.0,
    val ttftSec: Double = 0.0,
    val prefillTokens: Int = 0,
    val decodeTokens: Int = 0,
    val prefillTokPerSec: Double = 0.0,
    val decodeTokPerSec: Double = 0.0,
    val specAccepted: Int = 0,
    val kvReused: Boolean = false,
    val validItemsCount: Int = -1,
    val expectedItemsCount: Int = 0,
    val ramRssMb: Double = 0.0,
    val error: String? = null
) {
    val isSuccess: Boolean get() = error == null
    val isCompleteOutput: Boolean
        get() = isSuccess && (expectedItemsCount <= 0 || validItemsCount >= expectedItemsCount)
}

data class ModelRecommendation(
    val recommendedModelId: String?,
    val recommendedLabel: String,
    val tierBadge: String,
    val reasoning: String,
    val suggestedMode: AnalysisMode,
    val suggestedAccelerator: AcceleratorPreference,
    val estimatedSecondsByModelId: Map<String, Double>
)

data class BenchmarkReport(
    val hardware: DeviceHardwareProfile,
    val recommendation: ModelRecommendation,
    val mlKitOcrMs: Long? = null,
    val mlKitCharsRead: Int = 0,
    val paddleOcrMs: Long? = null,
    val paddleCharsRead: Int = 0,
    val paddleExecutionProvider: String = "",
    val cpuScore: Int = 0,
    val activeLlmModelName: String? = null,
    val activeLlmNpuStatus: String? = null,
    val activeLlmBackend: String? = null,
    val activeLlmMs: Long? = null,
    val activeLlmError: String? = null,
    val thermalStart: String = "",
    val thermalEnd: String = "",
    val speculativeActive: Boolean = false,
    val nativeCpuFeatures: String = "",
    val backendResults: List<BackendBenchmarkResult> = emptyList(),
    val completedAt: Long = System.currentTimeMillis()
)

data class BenchmarkUiState(
    val isRunning: Boolean = false,
    val stepLabel: String = "",
    val hardware: DeviceHardwareProfile? = null,
    val quickRecommendation: ModelRecommendation? = null,
    val report: BenchmarkReport? = null
)

/**
 * Perfilador de hardware y benchmark Pro de Céntimo:
 * mide ML Kit (Capa 1), PaddleOCR v5 XNNPACK (Capa 2), CPU, y compara en vivo
 * GPU FP16 vs CPU (4 núcleos big) usando `BenchmarkInfo` nativo de LiteRT-LM
 * (`prefill tok/s`, `decode tok/s`, `TTFT`, `init s`) en el Modo Enriquecedor Turbo.
 */
object DeviceAiBenchmark {

    fun inspectHardware(context: Context): DeviceHardwareProfile {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val totalRamGb = memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
        val availRamGb = memInfo.availMem / (1024.0 * 1024.0 * 1024.0)

        val stat = runCatching { StatFs(context.filesDir.absolutePath) }.getOrNull()
        val freeStorageGb = (stat?.availableBytes ?: 0L) / (1024.0 * 1024.0 * 1024.0)

        val hasVulkan = context.packageManager?.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL) == true
        val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MODEL.takeIf { !it.isNullOrBlank() && it != Build.UNKNOWN } ?: Build.HARDWARE
        } else {
            Build.HARDWARE
        }
        val manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        val model = Build.MODEL.orEmpty()
        val deviceLabel = if (model.startsWith(manufacturer, ignoreCase = true)) model else "$manufacturer $model"

        return DeviceHardwareProfile(
            deviceModel = deviceLabel.trim().ifBlank { "Android" },
            socModel = soc.ifBlank { "ARM64" },
            totalRamGb = (totalRamGb * 10.0).roundToInt() / 10.0,
            availRamGb = (availRamGb * 10.0).roundToInt() / 10.0,
            cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1),
            freeStorageGb = (freeStorageGb * 10.0).roundToInt() / 10.0,
            hasVulkanGpu = hasVulkan,
            primaryAbi = Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"
        )
    }

    fun recommendModel(
        hardware: DeviceHardwareProfile,
        cpuScore: Int? = null,
        measuredLlmMs: Long? = null,
        measuredLlmModelId: String? = null,
        backendResults: List<BackendBenchmarkResult> = emptyList()
    ): ModelRecommendation {
        val speedFactor = when {
            cpuScore == null -> when {
                hardware.totalRamGb >= 12.0 && hardware.cpuCores >= 8 -> 1.0
                hardware.totalRamGb >= 8.0 -> 1.35
                else -> 1.9
            }
            cpuScore >= 750 -> 0.85
            cpuScore >= 500 -> 1.1
            cpuScore >= 300 -> 1.5
            else -> 2.1
        }

        // Estimaciones en Modo Enriquecedor Turbo (~40–90 tokens de salida)
        val estimates = linkedMapOf(
            "centimo-bitnet-2b-gguf" to round1(1.4 * speedFactor),
            "gemma-4-e2b" to round1(3.2 * speedFactor),
            "qwen-3.5-4b" to round1(4.5 * speedFactor),
            "qwen-3.5-2b-vl" to round1(5.2 * speedFactor),
            "gemma-4-e4b" to round1(6.5 * speedFactor),
            "qwen-3.5-4b-gguf" to round1(2.2 * speedFactor),
            "gemma-4-e4b-gguf" to round1(3.5 * speedFactor)
        )

        val winningBackend = pickFastestBackend(backendResults)
        if (winningBackend != null && measuredLlmModelId != null) {
            // En Modo Bestia v1.6.0 (Delta-Only Sparse + Lote 4×: ~35–40 tokens/ticket y TTFT amortizado)
            val estTurboSec = if (winningBackend.decodeTokPerSec > 1.0) {
                round1((winningBackend.ttftSec / 3.0) + 40.0 / winningBackend.decodeTokPerSec)
            } else {
                round1(winningBackend.wallMs / 1000.0)
            }
            estimates[measuredLlmModelId] = estTurboSec
        } else if (measuredLlmMs != null && measuredLlmModelId != null) {
            estimates[measuredLlmModelId] = round1(measuredLlmMs / 1000.0)
        }

        val bestAcc = winningBackend?.accelerator
            ?: if (hardware.hasVulkanGpu) AcceleratorPreference.AUTO else AcceleratorPreference.CPU

        val isArm64 = hardware.primaryAbi.contains("64")
        if (!isArm64 || hardware.totalRamGb < 2.5 || hardware.freeStorageGb < 1.2) {
            val reason = when {
                !isArm64 -> "Tu dispositivo es de 32 bits; los modelos locales requieren ARM64. Usa el Doble OCR integrado (ML Kit + PaddleOCR v5)."
                hardware.totalRamGb < 2.5 -> "Con ${hardware.totalRamGb} GB de RAM un LLM local podría cerrar la app. La doble capa ML Kit + PaddleOCR v5 integrada resuelve tickets en <1 s."
                else -> "Espacio libre ajustado (${hardware.freeStorageGb} GB). Libera al menos 1.2 GB para Centimo-BitNet-2B o usa el Doble OCR integrado."
            }
            return ModelRecommendation(
                recommendedModelId = null,
                recommendedLabel = "Solo Doble OCR (ML Kit + PaddleOCR v5)",
                tierBadge = "Ligero · Sin descargas",
                reasoning = reason,
                suggestedMode = AnalysisMode.HYBRID_SMART,
                suggestedAccelerator = AcceleratorPreference.CPU,
                estimatedSecondsByModelId = estimates
            )
        }

        if (hardware.totalRamGb < 5.5 || hardware.freeStorageGb < 2.8) {
            val bitnet = AiModelCatalog.byId("centimo-bitnet-2b-gguf")
            return ModelRecommendation(
                recommendedModelId = bitnet.id,
                recommendedLabel = bitnet.displayName,
                tierBadge = "Ternario 1.58-bit · ${hardware.totalRamGb} GB RAM",
                reasoning = "Con ${hardware.totalRamGb} GB de RAM y ${hardware.freeStorageGb} GB libres, Centimo-BitNet-2B (0.82 GB, ~1 GB pico de RAM) categoriza tickets y filtra pies de pago de forma estable sin colapsar la memoria.",
                suggestedMode = AnalysisMode.HYBRID_SMART,
                suggestedAccelerator = AcceleratorPreference.CPU,
                estimatedSecondsByModelId = estimates
            )
        }

        val effectiveMeasuredMs = winningBackend?.wallMs ?: measuredLlmMs
        val realDecodeFast = (winningBackend?.decodeTokPerSec ?: 0.0) >= 8.0
        val top4bTooSlow = measuredLlmModelId in setOf("qwen-3.5-4b", "gemma-4-e4b") &&
            !realDecodeFast &&
            ((effectiveMeasuredMs ?: 0L) > 35_000L || (winningBackend != null && winningBackend.decodeTokPerSec in 0.1..5.0))

        return when {
            hardware.totalRamGb >= 10.0 && hardware.freeStorageGb >= 3.5 && !top4bTooSlow &&
                (realDecodeFast || cpuScore == null || cpuScore >= 320) -> {
                val spec = AiModelCatalog.byId("qwen-3.5-4b")
                val winNote = winningBackend?.let {
                    if (it.decodeTokPerSec > 0.5) {
                        " Backend ganador en tu móvil: ${it.backendLabel} (${round1(it.decodeTokPerSec)} tok/s)."
                    } else {
                        " Backend ganador: ${it.backendLabel}."
                    }
                } ?: ""
                ModelRecommendation(
                    recommendedModelId = spec.id,
                    recommendedLabel = spec.displayName,
                    tierBadge = "Óptimo · ${hardware.totalRamGb} GB RAM",
                    reasoning = "Tu móvil va sobrado (${hardware.totalRamGb} GB RAM, ${hardware.cpuCores} núcleos). " +
                        "Qwen 3.5 4B ofrece la mejor precisión en tickets españoles y JSON con Doble OCR + Modo Enriquecedor Turbo.$winNote",
                    suggestedMode = AnalysisMode.HYBRID_SMART,
                    suggestedAccelerator = bestAcc,
                    estimatedSecondsByModelId = estimates
                )
            }
            hardware.totalRamGb >= 7.5 && hardware.freeStorageGb >= 3.3 -> {
                val spec = AiModelCatalog.byId("gemma-4-e2b")
                ModelRecommendation(
                    recommendedModelId = spec.id,
                    recommendedLabel = spec.displayName,
                    tierBadge = if (top4bTooSlow) "Más ágil para tu SoC" else "Equilibrado · ${hardware.totalRamGb} GB RAM",
                    reasoning = if (top4bTooSlow) {
                        "El modelo 4B resultó pesado en tu procesador. Gemma 4 E2B mantiene buena comprensión con más tok/s y menos calor."
                    } else {
                        "Con ${hardware.totalRamGb} GB de RAM, Gemma 4 E2B es el equilibrio ideal entre velocidad, español y soporte de visión."
                    },
                    suggestedMode = AnalysisMode.HYBRID_SMART,
                    suggestedAccelerator = bestAcc,
                    estimatedSecondsByModelId = estimates
                )
            }
            else -> {
                val spec = AiModelCatalog.byId("gemma-4-e2b")
                ModelRecommendation(
                    recommendedModelId = spec.id,
                    recommendedLabel = spec.displayName,
                    tierBadge = "Compacto · ${hardware.totalRamGb} GB RAM",
                    reasoning = "Memoria ajustada (${hardware.totalRamGb} GB). Mantén el Doble OCR activo y usa Gemma 4 E2B en CPU solo para tickets puntuales.",
                    suggestedMode = AnalysisMode.HYBRID_SMART,
                    suggestedAccelerator = AcceleratorPreference.CPU,
                    estimatedSecondsByModelId = estimates
                )
            }
        }
    }

    fun pickFastestBackend(results: List<BackendBenchmarkResult>): BackendBenchmarkResult? {
        val complete = results.filter { it.isCompleteOutput }
        if (complete.isNotEmpty()) {
            // Priorizar siempre salidas 100 % válidas (5/5 ítems JSON) con menor tiempo total real
            return complete.minByOrNull { it.wallMs }
        }
        val ok = results.filter { it.isSuccess }
        if (ok.isEmpty()) return null
        return ok.minByOrNull { it.wallMs }
    }

    suspend fun runFullBenchmark(
        context: Context,
        mlKitOcr: MlKitOcrEngine,
        paddleOcr: PaddleOcrEngine,
        aiEngine: LiteRtLmReceiptEngine,
        llamaEngine: LlamaCppReceiptEngine? = null,
        modelManager: ModelDownloadManager,
        activeModelId: String,
        @Suppress("UNUSED_PARAMETER") accelerator: AcceleratorPreference,
        onStep: (String) -> Unit
    ): BenchmarkReport = withContext(Dispatchers.Default) {
        onStep("Detectando RAM, núcleos big, GPU, KleidiAI y estado térmico...")
        val hw = inspectHardware(context)
        val thermalStart = HardwareBoostController.currentThermalStatusLabel(context)
        val nativeFeatures = LlamaCppNative.safeCpuFeatures()

        val syntheticBitmap = renderSyntheticReceiptBitmap()
        var mlKitMs: Long? = null
        var mlKitChars = 0
        var paddleMs: Long? = null
        var paddleChars = 0
        var paddleEp = ""

        try {
            onStep("Midiendo Capa 1: ML Kit OCR espacial...")
            val tMl = System.currentTimeMillis()
            val mlText = runCatching { mlKitOcr.recognizeBitmap(syntheticBitmap) }.getOrDefault("")
            mlKitMs = (System.currentTimeMillis() - tMl).coerceAtLeast(1L)
            mlKitChars = mlText.length

            if (paddleOcr.isBundledAvailable) {
                onStep("Midiendo Capa 2: PaddleOCR v5 XNNPACK (lotes)...")
                val tPad = System.currentTimeMillis()
                val padText = runCatching { paddleOcr.recognizeBitmap(syntheticBitmap, enhanceContrast = false) }.getOrDefault("")
                paddleMs = (System.currentTimeMillis() - tPad).coerceAtLeast(1L)
                paddleChars = padText.length
                paddleEp = paddleOcr.activeExecutionProvider
            }
        } finally {
            syntheticBitmap.recycle()
        }

        onStep("Midiendo índice CPU de inferencia...")
        val cpuScore = runCpuMicroBenchmark()

        var llmName: String? = null
        var llmNpuStatus: String? = null
        val backendResults = mutableListOf<BackendBenchmarkResult>()
        val activeSpec = AiModelCatalog.byId(activeModelId)
        val modelFile = modelManager.downloadedFileFor(activeSpec.id)

        if (modelFile != null) {
            llmName = activeSpec.displayName
            val probePrompt1 = ReceiptPrompts.buildEnrichPrompt(
                merchantName = "Mercadona",
                rawItemNames = listOf(
                    "1 FUET ESPETEC EXTRA",
                    "1 PLUMA",
                    "1 AC.OL.VG.EX.1L",
                    "1 ABRILLANTADOR LAVAV.",
                    "1 CH.HYDRA PANTENE"
                )
            )
            val probePrompt2 = ReceiptPrompts.buildEnrichPrompt(
                merchantName = "Consum",
                rawItemNames = listOf(
                    "1 FUET ESPETEC EXTRA",
                    "1 SOLOMILLO CERDO",
                    "1 LECHE SEMI 1L",
                    "1 YOGUR GRIEGO NAT.",
                    "1 DETERGENTE LIQ."
                )
            )

            val expectedProbeItems = 5
            if (activeSpec.runtime == AiEngineRuntime.LLAMA_CPP && llamaEngine != null) {
                llmNpuStatus = "KleidiAI ($nativeFeatures) · IA-GBNF"
                val probeGrammar = ReceiptPrompts.buildIndexAnchoredEnrichGrammar(List(expectedProbeItems) { it })
                val probes = listOf(
                    "Frío (carga + prefill)" to probePrompt1,
                    "Zero-Prefill KV-Cache" to probePrompt2
                )
                for ((phaseLabel, prompt) in probes) {
                    onStep("Probando ${activeSpec.displayName} · $phaseLabel...")
                    val t0 = System.currentTimeMillis()
                    val res = withTimeoutOrNull(45_000L) {
                        runCatching {
                            llamaEngine.enrichItemsFast(
                                modelFile = modelFile,
                                spec = activeSpec,
                                userPrompt = prompt,
                                useSpeculativeLookup = false,
                                grammar = probeGrammar
                            )
                        }
                    }
                    val elapsed = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
                    val rssMb = readProcessRssMb()
                    when {
                        res == null -> {
                            llamaEngine.cancelActiveInference()
                            backendResults += BackendBenchmarkResult(
                                accelerator = AcceleratorPreference.CPU,
                                backendLabel = phaseLabel,
                                wallMs = elapsed,
                                ramRssMb = rssMb,
                                error = "Timeout >45 s"
                            )
                        }
                        res.isSuccess -> {
                            val m = res.getOrThrow()
                            val validCount = ReceiptJsonParser.countValidEnrichmentItems(m.text, expectedProbeItems)
                            backendResults += BackendBenchmarkResult(
                                accelerator = AcceleratorPreference.CPU,
                                backendLabel = "${m.backendLabel} · $phaseLabel",
                                wallMs = m.wallMs,
                                initSec = m.initTimeSec,
                                ttftSec = m.ttftSec,
                                prefillTokens = m.prefillTokens,
                                decodeTokens = m.decodeTokens,
                                prefillTokPerSec = m.prefillTokPerSec,
                                decodeTokPerSec = m.decodeTokPerSec,
                                specAccepted = m.specAccepted,
                                kvReused = m.kvReused,
                                validItemsCount = validCount,
                                expectedItemsCount = expectedProbeItems,
                                ramRssMb = rssMb
                            )
                        }
                        else -> {
                            backendResults += BackendBenchmarkResult(
                                accelerator = AcceleratorPreference.CPU,
                                backendLabel = phaseLabel,
                                wallMs = elapsed,
                                ramRssMb = rssMb,
                                error = res.exceptionOrNull()?.message?.take(60) ?: "Error"
                            )
                        }
                    }
                }
            } else {
                val npuBrand = aiEngine.inspectModelNpuBrand(modelFile)
                val allowSpecForModel = LiteRtLmReceiptEngine.supportsSpeculativeDecoding(activeSpec)
                val gpuBlocked = aiEngine.shouldSkipGpu(modelFile)
                llmNpuStatus = if (gpuBlocked) {
                    "$npuBrand · GPU omitida (CPU seguro)"
                } else {
                    npuBrand
                }

                // Probamos GPU (si es seguro para este archivo/dispositivo) y CPU (4 núcleos big),
                // auditando además que los 5/5 ítems JSON salgan íntegros.
                val gpuLabel = if (LiteRtLmReceiptEngine.prefersFloat16Activations(activeSpec)) "GPU FP16" else "GPU"
                val backendsToTest = mutableListOf<Triple<AcceleratorPreference, String, Boolean>>()
                if (!gpuBlocked) {
                    backendsToTest += Triple(AcceleratorPreference.GPU, gpuLabel, allowSpecForModel)
                }
                backendsToTest += Triple(
                    AcceleratorPreference.CPU,
                    "CPU (${LiteRtLmReceiptEngine.optimalBigCoreThreads(hw.cpuCores)} núcleos big)",
                    allowSpecForModel
                )

                var idx = 0
                var addedNoSpecControl = false
                while (idx < backendsToTest.size) {
                    val (acc, label, allowSpec) = backendsToTest[idx++]
                    // La primera compilación en frío de shaders OpenCL (p. ej. Qwen 3.5 v0200)
                    // puede tardar >45 s; damos 90 s a GPU para que cachee en litert_cache sin
                    // dejar el mutex bloqueado para la prueba siguiente.
                    val timeoutMs = if (acc == AcceleratorPreference.GPU) 90_000L else 60_000L
                    onStep("Probando ${activeSpec.displayName} en $label...")
                    val t0 = System.currentTimeMillis()
                    val res = withTimeoutOrNull(timeoutMs) {
                        runCatching {
                            aiEngine.enrichItemsFast(
                                modelFile = modelFile,
                                spec = activeSpec,
                                accelerator = acc,
                                userPrompt = probePrompt1,
                                allowSpeculative = allowSpec
                            )
                        }
                    }
                    val elapsed = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
                    when {
                        res == null -> {
                            aiEngine.cancelActiveInference()
                            backendResults += BackendBenchmarkResult(
                                accelerator = acc,
                                backendLabel = label,
                                wallMs = elapsed,
                                error = "Timeout >${timeoutMs / 1000L} s"
                            )
                        }
                        res.isSuccess -> {
                            val m = res.getOrThrow()
                            val validCount = ReceiptJsonParser.countValidEnrichmentItems(m.text, expectedProbeItems)
                            backendResults += BackendBenchmarkResult(
                                accelerator = acc,
                                backendLabel = m.backendLabel,
                                wallMs = m.wallMs,
                                initSec = m.initTimeSec,
                                ttftSec = m.ttftSec,
                                prefillTokens = m.prefillTokens,
                                decodeTokens = m.decodeTokens,
                                prefillTokPerSec = m.prefillTokPerSec,
                                decodeTokPerSec = m.decodeTokPerSec,
                                validItemsCount = validCount,
                                expectedItemsCount = expectedProbeItems
                            )
                            // Si SpeculativeDecodingMode.ADAPTIVE truncó el JSON (< 5/5 ítems),
                            // desactivamos Speculative para la sesión y añadimos control sin Spec.
                            if (allowSpec && aiEngine.isSpeculativeActive && validCount < expectedProbeItems && !addedNoSpecControl) {
                                addedNoSpecControl = true
                                aiEngine.disableSpeculativeForSession()
                                backendsToTest.add(Triple(AcceleratorPreference.GPU, "GPU FP16 (sin Spec · verificado)", false))
                            }
                        }
                        else -> {
                            backendResults += BackendBenchmarkResult(
                                accelerator = acc,
                                backendLabel = label,
                                wallMs = elapsed,
                                error = res.exceptionOrNull()?.message?.take(60) ?: "Error"
                            )
                        }
                    }
                }
            }
        }

        val winner = pickFastestBackend(backendResults)
        val thermalEnd = HardwareBoostController.currentThermalStatusLabel(context)
        val rec = recommendModel(
            hardware = hw,
            cpuScore = cpuScore,
            measuredLlmMs = winner?.wallMs ?: backendResults.firstOrNull()?.wallMs,
            measuredLlmModelId = if (modelFile != null) activeSpec.id else null,
            backendResults = backendResults
        )

        BenchmarkReport(
            hardware = hw,
            recommendation = rec,
            mlKitOcrMs = mlKitMs,
            mlKitCharsRead = mlKitChars,
            paddleOcrMs = paddleMs,
            paddleCharsRead = paddleChars,
            paddleExecutionProvider = paddleEp,
            cpuScore = cpuScore,
            activeLlmModelName = llmName,
            activeLlmNpuStatus = llmNpuStatus,
            activeLlmBackend = winner?.backendLabel,
            activeLlmMs = winner?.wallMs,
            activeLlmError = if (winner == null) backendResults.firstOrNull()?.error else null,
            thermalStart = thermalStart,
            thermalEnd = thermalEnd,
            speculativeActive = if (activeSpec.runtime == AiEngineRuntime.LLAMA_CPP) {
                backendResults.any { it.specAccepted > 0 }
            } else {
                aiEngine.isSpeculativeActive
            },
            nativeCpuFeatures = nativeFeatures,
            backendResults = backendResults
        )
    }

    private fun runCpuMicroBenchmark(): Int {
        val size = 256
        val a = FloatArray(size) { ((it * 31) % 97) / 97f }
        val b = FloatArray(size) { ((it * 17) % 89) / 89f }
        val rounds = 60_000
        val t0 = System.nanoTime()
        var acc = 0f
        for (r in 0 until rounds) {
            var s = 0f
            for (i in 0 until size) {
                s += a[i] * b[i]
            }
            acc += s * 0.0001f
        }
        val elapsedMs = ((System.nanoTime() - t0) / 1_000_000.0).coerceAtLeast(1.0)
        val score = (22_000.0 / elapsedMs).roundToInt().coerceIn(100, 1000)
        return if (acc.isNaN()) 100 else score
    }

    private fun renderSyntheticReceiptBitmap(): Bitmap {
        val w = 720
        val h = 760
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 30f
            typeface = Typeface.MONOSPACE
        }

        val lines = listOf(
            "MERCADONA S.A. VALENCIA",
            "C/ COLON 42  46004 VALENCIA",
            "13/12/2026 14:20  FACTURA",
            "------------------------------",
            "1 FUET ESPETEC EXTRA      2,50",
            "1 PLUMA                   4,40",
            "2 LECHE ENTERA 1L         1,90",
            "1 PAN DE PUEBLO           1,20",
            "1 QUESO TIERNO            3,15",
            "1 TOMATE PERA             2,35",
            "------------------------------",
            "TOTAL (€)                15,50",
            "TARJETA CONTACTLESS      15,50"
        )
        var y = 64f
        for (line in lines) {
            canvas.drawText(line, 36f, y, paint)
            y += 50f
        }
        return bmp
    }

    private fun readProcessRssMb(): Double = runCatching {
        java.io.File("/proc/self/status").useLines { lines ->
            val vmRss = lines.firstOrNull { it.startsWith("VmRSS:") } ?: return 0.0
            val kb = Regex("""(\d+)""").find(vmRss)?.groupValues?.get(1)?.toDoubleOrNull() ?: return 0.0
            round1(kb / 1024.0)
        }
    }.getOrDefault(0.0)

    private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0
}
