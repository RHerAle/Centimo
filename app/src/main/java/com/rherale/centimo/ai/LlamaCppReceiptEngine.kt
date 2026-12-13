package com.rherale.centimo.ai

import android.content.Context
import com.rherale.centimo.domain.AcceleratorPreference
import com.rherale.centimo.domain.AiModelSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * Motor nativo de inferencia C++ basado en llama.cpp con doble backend (Vulkan GPU + ARM KleidiAI i8mm CPU):
 * - Zero-Prefill KV-Cache / Recurrent-State Prefix Retention del system prompt entre tickets.
 * - Prompt-Lookup Self-Speculative Decoding (verificación greedy exacta = 0 % pérdida de precisión).
 * - Cancelación atómica instantánea en C++ y boost ADPF de hilos big-core.
 */
class LlamaCppReceiptEngine(private val context: Context) {

    private val mutex = Mutex()

    @Volatile
    private var handlePtr: Long = 0L

    private var loadedModelPath: String? = null
    private var loadedGpuLayers: Int = -1
    private var lastLoadTimeSec: Double = 0.0
    @Volatile
    private var vulkanDisabledForSession: Boolean = false

    var activeBackendLabel: String = "llama.cpp KleidiAI (en espera)"
        private set
    var lastError: String? = null
        private set
    var lastMetrics: LlmRunMetrics? = null
        private set

    fun cpuFeaturesLabel(): String = LlamaCppNative.safeCpuFeatures()
    fun gpuBackendInfo(): String = LlamaCppNative.safeGpuBackendInfo()

    fun cancelActiveInference() {
        val ptr = handlePtr
        if (ptr != 0L && LlamaCppNative.isAvailable) {
            runCatching { LlamaCppNative.nativeCancel(ptr) }
        }
    }

    suspend fun analyzeTextOnly(
        modelFile: File,
        spec: AiModelSpec,
        rawOcrText: String,
        accelerator: AcceleratorPreference = AcceleratorPreference.AUTO
    ): String = runInternal(
        modelFile = modelFile,
        spec = spec,
        accelerator = accelerator,
        systemPrompt = ReceiptPrompts.SYSTEM_PROMPT,
        userPrompt = ReceiptPrompts.buildUserPrompt(rawOcrText, withVision = false),
        maxTokens = 1536,
        useSpeculativeLookup = true
    ).text

    suspend fun enrichItemsFast(
        modelFile: File,
        spec: AiModelSpec,
        userPrompt: String,
        accelerator: AcceleratorPreference = AcceleratorPreference.AUTO,
        useSpeculativeLookup: Boolean = true
    ): LlmRunMetrics = runInternal(
        modelFile = modelFile,
        spec = spec,
        accelerator = accelerator,
        systemPrompt = ReceiptPrompts.ENRICH_SYSTEM_PROMPT,
        userPrompt = userPrompt,
        maxTokens = 448,
        useSpeculativeLookup = useSpeculativeLookup
    )

    suspend fun enrichMultiTicketBatch(
        modelFile: File,
        spec: AiModelSpec,
        userPrompt: String,
        accelerator: AcceleratorPreference = AcceleratorPreference.AUTO
    ): LlmRunMetrics = runInternal(
        modelFile = modelFile,
        spec = spec,
        accelerator = accelerator,
        systemPrompt = ReceiptPrompts.MULTI_ENRICH_SYSTEM_PROMPT,
        userPrompt = userPrompt,
        maxTokens = 768,
        useSpeculativeLookup = true
    )

    suspend fun generateStructuredText(
        modelFile: File,
        spec: AiModelSpec,
        systemInstruction: String,
        userPrompt: String,
        accelerator: AcceleratorPreference = AcceleratorPreference.AUTO
    ): String = runInternal(
        modelFile = modelFile,
        spec = spec,
        accelerator = accelerator,
        systemPrompt = systemInstruction,
        userPrompt = userPrompt,
        maxTokens = 1024,
        useSpeculativeLookup = true
    ).text

    private suspend fun runInternal(
        modelFile: File,
        spec: AiModelSpec,
        accelerator: AcceleratorPreference,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
        useSpeculativeLookup: Boolean
    ): LlmRunMetrics = withContext(Dispatchers.Default) {
        if (!LlamaCppNative.isAvailable) {
            val msg = "Motor nativo llama.cpp no disponible en esta arquitectura"
            lastError = msg
            throw IllegalStateException(msg)
        }
        mutex.withLock {
            HardwareBoostController.withHighPerformanceBoost(context) {
                val ptr = ensureLoadedLocked(modelFile, spec, accelerator)
                val rawJson = LlamaCppNative.nativeGenerate(
                    handlePtr = ptr,
                    systemPrompt = systemPrompt,
                    userPrompt = userPrompt,
                    maxTokens = maxTokens,
                    useSpeculativeLookup = useSpeculativeLookup
                )
                val parsed = try {
                    parseNativeResultJson(
                        rawJson = rawJson,
                        backendLabel = activeBackendLabel,
                        initTimeSec = lastLoadTimeSec
                    )
                } catch (e: IllegalStateException) {
                    val isVulkanCrash = loadedGpuLayers > 0 && (
                        e.message?.contains("DeviceLost", ignoreCase = true) == true ||
                            e.message?.contains("vk::", ignoreCase = true) == true ||
                            e.message?.contains("Vulkan", ignoreCase = true) == true
                        )
                    if (isVulkanCrash && accelerator == AcceleratorPreference.AUTO) {
                        vulkanDisabledForSession = true
                        releaseLocked()
                        val cpuPtr = ensureLoadedLocked(modelFile, spec, AcceleratorPreference.CPU)
                        val retryJson = LlamaCppNative.nativeGenerate(
                            handlePtr = cpuPtr,
                            systemPrompt = systemPrompt,
                            userPrompt = userPrompt,
                            maxTokens = maxTokens,
                            useSpeculativeLookup = useSpeculativeLookup
                        )
                        parseNativeResultJson(
                            rawJson = retryJson,
                            backendLabel = activeBackendLabel,
                            initTimeSec = lastLoadTimeSec
                        )
                    } else {
                        if (isVulkanCrash) {
                            releaseLocked()
                        }
                        throw e
                    }
                }
                lastLoadTimeSec = 0.0
                lastMetrics = parsed
                lastError = null
                parsed
            }
        }
    }

    private fun ensureLoadedLocked(
        modelFile: File,
        spec: AiModelSpec,
        accelerator: AcceleratorPreference
    ): Long {
        val path = modelFile.absolutePath
        val gpuInfo = LlamaCppNative.safeGpuBackendInfo()
        val wantGpu = accelerator != AcceleratorPreference.CPU &&
            gpuInfo.isNotBlank() &&
            !(accelerator == AcceleratorPreference.AUTO && vulkanDisabledForSession)
        val desiredGpuLayers = if (wantGpu) 99 else 0

        if (handlePtr != 0L && loadedModelPath == path && loadedGpuLayers == desiredGpuLayers) {
            return handlePtr
        }
        releaseLocked()

        val threads = LiteRtLmReceiptEngine.optimalBigCoreThreads(Runtime.getRuntime().availableProcessors())
        val t0 = System.nanoTime()
        var actualGpuLayers = desiredGpuLayers
        var ptr = LlamaCppNative.nativeLoadModel(
            modelPath = path,
            nCtx = 3072,
            nThreads = threads,
            nGpuLayers = desiredGpuLayers
        )
        if (ptr == 0L && desiredGpuLayers > 0) {
            // Fallback seguro a ARM KleidiAI CPU si Vulkan no acepta el modelo en este dispositivo
            actualGpuLayers = 0
            ptr = LlamaCppNative.nativeLoadModel(
                modelPath = path,
                nCtx = 3072,
                nThreads = threads,
                nGpuLayers = 0
            )
        }
        if (ptr == 0L) {
            val msg = "No se pudo cargar modelo GGUF (${spec.displayName})"
            lastError = msg
            throw IllegalStateException(msg)
        }
        lastLoadTimeSec = (System.nanoTime() - t0) / 1_000_000_000.0
        handlePtr = ptr
        loadedModelPath = path
        loadedGpuLayers = actualGpuLayers

        activeBackendLabel = if (actualGpuLayers > 0) {
            val shortGpu = gpuInfo.replace("Vulkan", "", ignoreCase = true).trim().take(20)
            if (shortGpu.isNotBlank()) "llama.cpp Vulkan ($shortGpu)" else "llama.cpp Vulkan GPU"
        } else {
            val feat = LlamaCppNative.safeCpuFeatures()
            val tag = when {
                feat.contains("I8MM") && feat.contains("KleidiAI") -> "KleidiAI i8mm"
                feat.contains("KleidiAI") -> "KleidiAI"
                else -> "ARM64"
            }
            "llama.cpp $tag (${threads}h)"
        }
        lastError = null
        return ptr
    }

    suspend fun release() = withContext(Dispatchers.Default) {
        mutex.withLock {
            releaseLocked()
        }
    }

    private fun releaseLocked() {
        val ptr = handlePtr
        if (ptr != 0L && LlamaCppNative.isAvailable) {
            runCatching { LlamaCppNative.nativeFree(ptr) }
        }
        handlePtr = 0L
        loadedModelPath = null
        loadedGpuLayers = -1
        activeBackendLabel = "llama.cpp KleidiAI (en espera)"
    }

    companion object {
        fun parseNativeResultJson(
            rawJson: String,
            backendLabel: String,
            initTimeSec: Double = 0.0
        ): LlmRunMetrics {
            val obj = JSONObject(rawJson)
            val err = obj.optString("error", "")
            if (err.isNotBlank()) {
                throw IllegalStateException(err)
            }
            return LlmRunMetrics(
                text = obj.optString("text", "").trim(),
                backendLabel = backendLabel,
                initTimeSec = initTimeSec,
                ttftSec = obj.optDouble("ttftSec", 0.0),
                prefillTokens = obj.optInt("prefillTokens", 0),
                decodeTokens = obj.optInt("decodeTokens", 0),
                prefillTokPerSec = obj.optDouble("prefillTokPerSec", 0.0),
                decodeTokPerSec = obj.optDouble("decodeTokPerSec", 0.0),
                wallMs = obj.optLong("wallMs", 1L).coerceAtLeast(1L),
                specAccepted = obj.optInt("specAccepted", 0),
                kvReused = obj.optBoolean("kvReused", false)
            )
        }
    }
}
