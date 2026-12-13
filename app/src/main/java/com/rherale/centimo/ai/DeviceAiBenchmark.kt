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
    val cpuScore: Int = 0,
    val activeLlmModelName: String? = null,
    val activeLlmBackend: String? = null,
    val activeLlmMs: Long? = null,
    val activeLlmError: String? = null,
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
 * Perfilador de hardware y benchmark interno de Céntimo:
 * mide la velocidad real de ML Kit (Capa 1), PaddleOCR v5 ONNX (Capa 2), CPU y (si está descargado)
 * el modelo LiteRT-LM activo para recomendar el motor ideal en cada teléfono.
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
        measuredLlmModelId: String? = null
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

        val estimates = linkedMapOf(
            "gemma-4-e2b" to round1(5.5 * speedFactor),
            "qwen-3.5-4b" to round1(8.0 * speedFactor),
            "qwen-3.5-2b-vl" to round1(9.5 * speedFactor),
            "gemma-4-e4b" to round1(11.5 * speedFactor)
        )
        if (measuredLlmMs != null && measuredLlmModelId != null) {
            estimates[measuredLlmModelId] = round1(measuredLlmMs / 1000.0)
        }

        val isArm64 = hardware.primaryAbi.contains("64")
        if (!isArm64 || hardware.totalRamGb < 5.5 || hardware.freeStorageGb < 2.8) {
            val reason = when {
                !isArm64 -> "Tu dispositivo es de 32 bits; los modelos LiteRT-LM requieren ARM64. Usa el Doble OCR integrado (ML Kit + PaddleOCR v5)."
                hardware.totalRamGb < 5.5 -> "Con ${hardware.totalRamGb} GB de RAM un LLM local podría cerrar la app. La doble capa ML Kit + PaddleOCR v5 integrada resuelve tickets en <1 s sin descargar nada."
                else -> "Espacio libre ajustado (${hardware.freeStorageGb} GB). Libera al menos 3 GB para un LLM o usa el Doble OCR integrado."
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

        // Si el usuario tiene >= 11 GB RAM y buena potencia -> Gemma 4 E4B (o Gemma 4 E2B si el benchmark real de E4B fue lento)
        val e4bTooSlow = measuredLlmModelId == "gemma-4-e4b" && (measuredLlmMs ?: 0L) > 35_000L
        return when {
            hardware.totalRamGb >= 11.0 && hardware.freeStorageGb >= 4.5 && !e4bTooSlow && (cpuScore == null || cpuScore >= 420) -> {
                ModelRecommendation(
                    recommendedModelId = "gemma-4-e4b",
                    recommendedLabel = "Gemma 4 E4B (Multimodal)",
                    tierBadge = "Óptimo · ${hardware.totalRamGb} GB RAM",
                    reasoning = "Tu móvil tiene margen de sobra (${hardware.totalRamGb} GB RAM, ${hardware.cpuCores} núcleos). " +
                        "Usa modo Híbrido en Cascada: ML Kit + PaddleOCR v5 resuelven ~90% en <1 s y Gemma 4 E4B entra solo en tickets difíciles.",
                    suggestedMode = AnalysisMode.HYBRID_SMART,
                    suggestedAccelerator = if (hardware.hasVulkanGpu) AcceleratorPreference.AUTO else AcceleratorPreference.CPU,
                    estimatedSecondsByModelId = estimates
                )
            }
            hardware.totalRamGb >= 7.5 && hardware.freeStorageGb >= 3.3 -> {
                val pickId = if (e4bTooSlow || (cpuScore != null && cpuScore < 420)) "gemma-4-e2b" else "gemma-4-e2b"
                val spec = AiModelCatalog.byId(pickId)
                ModelRecommendation(
                    recommendedModelId = spec.id,
                    recommendedLabel = spec.displayName,
                    tierBadge = if (e4bTooSlow) "Más ágil para tu SoC" else "Equilibrado · ${hardware.totalRamGb} GB RAM",
                    reasoning = if (e4bTooSlow) {
                        "Gemma 4 E4B resultó pesado en tu procesador (${round1((measuredLlmMs ?: 0L) / 1000.0)} s). " +
                            "Gemma 4 E2B mantiene visión + texto con la mitad de latencia y menos RAM."
                    } else {
                        "Con ${hardware.totalRamGb} GB de RAM, Gemma 4 E2B es el equilibrio ideal entre velocidad, precisión en español y soporte de visión."
                    },
                    suggestedMode = AnalysisMode.HYBRID_SMART,
                    suggestedAccelerator = if (hardware.hasVulkanGpu) AcceleratorPreference.AUTO else AcceleratorPreference.CPU,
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

    suspend fun runFullBenchmark(
        context: Context,
        mlKitOcr: MlKitOcrEngine,
        paddleOcr: PaddleOcrEngine,
        aiEngine: LiteRtLmReceiptEngine,
        modelManager: ModelDownloadManager,
        activeModelId: String,
        accelerator: AcceleratorPreference,
        onStep: (String) -> Unit
    ): BenchmarkReport = withContext(Dispatchers.Default) {
        onStep("Detectando RAM, núcleos y GPU...")
        val hw = inspectHardware(context)

        val syntheticBitmap = renderSyntheticReceiptBitmap()
        var mlKitMs: Long? = null
        var mlKitChars = 0
        var paddleMs: Long? = null
        var paddleChars = 0

        try {
            onStep("Midiendo Capa 1: ML Kit OCR espacial...")
            val tMl = System.currentTimeMillis()
            val mlText = runCatching { mlKitOcr.recognizeBitmap(syntheticBitmap) }.getOrDefault("")
            mlKitMs = (System.currentTimeMillis() - tMl).coerceAtLeast(1L)
            mlKitChars = mlText.length

            if (paddleOcr.isBundledAvailable) {
                onStep("Midiendo Capa 2: PaddleOCR v5 ONNX integrado...")
                val tPad = System.currentTimeMillis()
                val padText = runCatching { paddleOcr.recognizeBitmap(syntheticBitmap, enhanceContrast = false) }.getOrDefault("")
                paddleMs = (System.currentTimeMillis() - tPad).coerceAtLeast(1L)
                paddleChars = padText.length
            }
        } finally {
            syntheticBitmap.recycle()
        }

        onStep("Midiendo rendimiento CPU de inferencia...")
        val cpuScore = runCpuMicroBenchmark()

        var llmName: String? = null
        var llmBackend: String? = null
        var llmMs: Long? = null
        var llmErr: String? = null
        val activeSpec = AiModelCatalog.byId(activeModelId)
        val modelFile = modelManager.downloadedFileFor(activeSpec.id)
        if (modelFile != null) {
            llmName = activeSpec.displayName
            onStep("Probando modelo IA activo (${activeSpec.displayName})...")
            val tLlm = System.currentTimeMillis()
            val result = withTimeoutOrNull(45_000L) {
                runCatching {
                    aiEngine.analyzeTextOnly(
                        modelFile = modelFile,
                        spec = activeSpec,
                        accelerator = accelerator,
                        ocrLayoutText = SAMPLE_BENCHMARK_OCR
                    )
                }
            }
            val elapsed = System.currentTimeMillis() - tLlm
            when {
                result == null -> {
                    llmMs = elapsed
                    llmErr = "Superó 45 s (demasiado pesado para lotes)"
                }
                result.isSuccess -> {
                    llmMs = elapsed
                    llmBackend = aiEngine.activeBackendLabel
                }
                else -> {
                    llmMs = elapsed
                    llmErr = result.exceptionOrNull()?.message?.take(70) ?: "Error de inicialización"
                }
            }
        }

        val rec = recommendModel(
            hardware = hw,
            cpuScore = cpuScore,
            measuredLlmMs = llmMs,
            measuredLlmModelId = if (modelFile != null) activeSpec.id else null
        )

        BenchmarkReport(
            hardware = hw,
            recommendation = rec,
            mlKitOcrMs = mlKitMs,
            mlKitCharsRead = mlKitChars,
            paddleOcrMs = paddleMs,
            paddleCharsRead = paddleChars,
            cpuScore = cpuScore,
            activeLlmModelName = llmName,
            activeLlmBackend = llmBackend,
            activeLlmMs = llmMs,
            activeLlmError = llmErr
        )
    }

    private fun runCpuMicroBenchmark(): Int {
        // Kernel ligero de producto escalar (~100-200 ms en ARM64 moderno)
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
        // Referencia: ~25 ms en gama alta -> ~800 pts; ~80 ms en gama media -> ~450 pts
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

    private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0

    private const val SAMPLE_BENCHMARK_OCR = """
MERCADONA S.A. VALENCIA
13/12/2026 14:20
1 FUET ESPETEC EXTRA 2,50
1 PLUMA 4,40
TOTAL 6,90
"""
}
