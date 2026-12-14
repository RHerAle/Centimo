package com.rherale.centimo.ai

import android.content.Context
import com.google.ai.edge.litertlm.ActivationDataType
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ExperimentalApi
import com.google.ai.edge.litertlm.ExperimentalFlags
import com.google.ai.edge.litertlm.Modality
import com.google.ai.edge.litertlm.ModelInfo
import com.google.ai.edge.litertlm.NpuBrand
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.SpeculativeDecodingConfig
import com.google.ai.edge.litertlm.SpeculativeDecodingMode
import com.google.ai.edge.litertlm.ThinkingConfig
import com.rherale.centimo.domain.AcceleratorPreference
import com.rherale.centimo.domain.AiModelSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

data class LlmRunMetrics(
    val text: String,
    val backendLabel: String,
    val initTimeSec: Double = 0.0,
    val ttftSec: Double = 0.0,
    val prefillTokens: Int = 0,
    val decodeTokens: Int = 0,
    val prefillTokPerSec: Double = 0.0,
    val decodeTokPerSec: Double = 0.0,
    val wallMs: Long = 0L,
    val specAccepted: Int = 0,
    val kvReused: Boolean = false
)

@OptIn(ExperimentalApi::class)
class LiteRtLmReceiptEngine(private val context: Context) {

    private data class LoadedKey(
        val modelPath: String,
        val accelerator: AcceleratorPreference,
        val withVision: Boolean,
        val allowSpeculative: Boolean = true
    )

    private val mutex = Mutex()
    private var engine: Engine? = null
    private var loadedKey: LoadedKey? = null

    @Volatile
    private var activeConversation: Conversation? = null

    @Volatile
    private var speculativeDisabledForSession: Boolean = false

    var activeBackendLabel: String = "OCR espacial (IA en espera)"
        private set
    var isSpeculativeActive: Boolean = false
        private set
    var lastError: String? = null
        private set
    var lastMetrics: LlmRunMetrics? = null
        private set

    private val persistentCacheDir: File by lazy {
        File(context.filesDir, "litert_cache").apply { mkdirs() }
    }

    private val gpuGuardPrefs by lazy {
        runCatching { context.getSharedPreferences(GPU_GUARD_PREFS, Context.MODE_PRIVATE) }.getOrNull()
    }

    private fun modelCacheDir(modelFile: File): File =
        File(persistentCacheDir, modelFile.nameWithoutExtension).apply { mkdirs() }

    /**
     * Cortacircuitos persistente contra crashes nativos (`SIGABRT`/`SIGSEGV`) en
     * `libLiteRtClGlAccelerator.so` durante `LiteRtCreateCompiledModel`:
     * - Bloquea directamente archivos pre-0.20 incompatibles con GPU en LiteRT-LM 0.20.x.
     * - Si el proceso murió nativamente durante una inicialización GPU previa para este archivo,
     *   lo detecta al arrancar, purga su caché OpenCL y lo fija a CPU automáticamente.
     */
    fun shouldSkipGpu(modelFile: File, @Suppress("UNUSED_PARAMETER") spec: AiModelSpec): Boolean {
        val name = modelFile.name
        if (isKnownGpuIncompatibleFile(name)) return true
        val prefs = gpuGuardPrefs ?: return false
        val pendingKey = "gpu_pending_$name"
        val blacklistKey = "gpu_blacklist_$name"
        if (prefs.getBoolean(pendingKey, false)) {
            prefs.edit()
                .putBoolean(pendingKey, false)
                .putBoolean(blacklistKey, true)
                .commit()
            runCatching { File(persistentCacheDir, modelFile.nameWithoutExtension).deleteRecursively() }
            return true
        }
        return prefs.getBoolean(blacklistKey, false)
    }

    private fun markGpuInitPending(modelFile: File, pending: Boolean) {
        runCatching {
            gpuGuardPrefs?.edit()?.putBoolean("gpu_pending_${modelFile.name}", pending)?.commit()
        }
    }

    init {
        configureExperimentalFlagsOnce()
    }

    /**
     * Cancela al instante en C++ cualquier inferencia en curso sin esperar al fin del token actual.
     */
    fun cancelActiveInference() {
        runCatching { activeConversation?.cancelProcess() }
    }

    /**
     * Desactiva SpeculativeDecodingMode.ADAPTIVE durante la sesión si se detecta truncado de JSON.
     */
    fun disableSpeculativeForSession() {
        speculativeDisabledForSession = true
    }

    fun inspectModelNpuBrand(modelFile: File): String {
        return runCatching {
            ModelInfo.from(modelFile.absolutePath).use { info ->
                val brand = info.npuBrand(Modality.TEXT)
                if (brand == NpuBrand.UNKNOWN) "Sin pesos NPU" else brand.name
            }
        }.getOrDefault("No detectado")
    }

    suspend fun analyzeTextOnly(
        modelFile: File,
        spec: AiModelSpec,
        accelerator: AcceleratorPreference,
        ocrLayoutText: String
    ): String = analyzeTextOnlyWithMetrics(modelFile, spec, accelerator, ocrLayoutText).text

    suspend fun analyzeTextOnlyWithMetrics(
        modelFile: File,
        spec: AiModelSpec,
        accelerator: AcceleratorPreference,
        ocrLayoutText: String,
        systemPrompt: String = ReceiptPrompts.SYSTEM_PROMPT,
        userPrompt: String = ReceiptPrompts.buildUserPrompt(ocrLayoutText, withVision = false),
        maxOutputTokens: Int = 1536
    ): LlmRunMetrics = withContext(Dispatchers.IO) {
        mutex.withLock {
            val activeEngine = ensureEngine(
                modelFile = modelFile,
                spec = spec,
                accelerator = accelerator,
                requireVision = false
            )
            runConversation(
                activeEngine = activeEngine,
                contents = Contents.of(userPrompt),
                systemPrompt = systemPrompt,
                maxOutputTokens = maxOutputTokens
            )
        }
    }

    /**
     * Modo Enriquecedor Turbo (4–5× más rápido):
     * recibe solo la lista numerada de productos ya cuadrados por OCR y devuelve un array compacto
     * con nombres limpios y categorías (~60–120 tokens de salida en lugar de ~600–800).
     */
    suspend fun enrichItemsFast(
        modelFile: File,
        spec: AiModelSpec,
        accelerator: AcceleratorPreference,
        userPrompt: String,
        systemPrompt: String = ReceiptPrompts.ENRICH_SYSTEM_PROMPT,
        maxOutputTokens: Int = 512,
        allowSpeculative: Boolean = true
    ): LlmRunMetrics = withContext(Dispatchers.IO) {
        mutex.withLock {
            val activeEngine = ensureEngine(
                modelFile = modelFile,
                spec = spec,
                accelerator = accelerator,
                requireVision = false,
                allowSpeculative = allowSpeculative
            )
            runConversation(
                activeEngine = activeEngine,
                contents = Contents.of(userPrompt),
                systemPrompt = systemPrompt,
                maxOutputTokens = maxOutputTokens
            )
        }
    }

    /**
     * Batching Multi-Ticket (hasta 4 tickets en una sola llamada GPU/CPU):
     * amortiza el TTFT y el prefill del sistema entre varios tickets consecutivos.
     */
    suspend fun enrichMultiTicketBatch(
        modelFile: File,
        spec: AiModelSpec,
        accelerator: AcceleratorPreference,
        multiPrompt: String
    ): LlmRunMetrics = enrichItemsFast(
        modelFile = modelFile,
        spec = spec,
        accelerator = accelerator,
        userPrompt = multiPrompt,
        systemPrompt = ReceiptPrompts.MULTI_ENRICH_SYSTEM_PROMPT,
        maxOutputTokens = 768
    )

    suspend fun analyzeWithVision(
        modelFile: File,
        spec: AiModelSpec,
        accelerator: AcceleratorPreference,
        imageBytes: ByteArray,
        ocrLayoutText: String
    ): String = withContext(Dispatchers.IO) {
        mutex.withLock {
            val activeEngine = ensureEngine(
                modelFile = modelFile,
                spec = spec,
                accelerator = accelerator,
                requireVision = true
            )
            val prompt = ReceiptPrompts.buildUserPrompt(ocrLayoutText, withVision = true)
            val contents = Contents.of(
                Content.ImageBytes(imageBytes),
                Content.Text(prompt)
            )
            runConversation(
                activeEngine = activeEngine,
                contents = contents,
                systemPrompt = ReceiptPrompts.SYSTEM_PROMPT,
                maxOutputTokens = 1536
            ).text
        }
    }

    suspend fun generateStructuredText(
        modelFile: File,
        spec: AiModelSpec,
        accelerator: AcceleratorPreference,
        systemPrompt: String,
        userPrompt: String,
        @Suppress("UNUSED_PARAMETER") jsonSchema: String
    ): String = withContext(Dispatchers.IO) {
        mutex.withLock {
            val activeEngine = ensureEngine(
                modelFile = modelFile,
                spec = spec,
                accelerator = accelerator,
                requireVision = false
            )
            runConversation(
                activeEngine = activeEngine,
                contents = Contents.of(userPrompt),
                systemPrompt = systemPrompt,
                maxOutputTokens = 1024
            ).text
        }
    }

    suspend fun release() = withContext(Dispatchers.IO) {
        cancelActiveInference()
        mutex.withLock {
            runCatching { engine?.close() }
            engine = null
            loadedKey = null
            activeBackendLabel = "OCR espacial (IA en espera)"
        }
    }

    private fun runConversation(
        activeEngine: Engine,
        contents: Contents,
        systemPrompt: String = ReceiptPrompts.SYSTEM_PROMPT,
        maxOutputTokens: Int = 1536
    ): LlmRunMetrics {
        // Greedy decoding puro (topK = 1, temp = 0.0): evita ordenar softmax sobre 256k tokens
        // en cada paso y produce JSON más limpio y determinista.
        val convConfig = ConversationConfig(
            systemInstruction = Contents.of(systemPrompt),
            samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0),
            maxOutputToken = maxOutputTokens,
            thinkingConfig = ThinkingConfig(enableThinking = false),
            enableResponseFormat = false
        )
        val t0 = System.currentTimeMillis()
        return HardwareBoostController.withHighPerformanceBoost(context) {
            activeEngine.createConversation(convConfig).use { conversation ->
                activeConversation = conversation
                try {
                    val response = conversation.sendMessage(contents = contents)
                    val text = extractMessageText(response)
                    val wallMs = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
                    val bench = runCatching { conversation.getBenchmarkInfo() }.getOrNull()
                    val metrics = LlmRunMetrics(
                        text = text,
                        backendLabel = activeBackendLabel,
                        initTimeSec = bench?.initTimeInSecond ?: 0.0,
                        ttftSec = bench?.timeToFirstTokenInSecond ?: 0.0,
                        prefillTokens = bench?.lastPrefillTokenCount ?: 0,
                        decodeTokens = bench?.lastDecodeTokenCount ?: 0,
                        prefillTokPerSec = bench?.lastPrefillTokensPerSecond ?: 0.0,
                        decodeTokPerSec = bench?.lastDecodeTokensPerSecond ?: 0.0,
                        wallMs = wallMs
                    )
                    lastMetrics = metrics
                    metrics
                } finally {
                    activeConversation = null
                }
            }
        }
    }

    private fun extractMessageText(message: com.google.ai.edge.litertlm.Message): String {
        val parts = message.contents.contents.mapNotNull { part ->
            (part as? Content.Text)?.text
        }.joinToString("")
        return parts.ifBlank { message.toString() }
    }

    private fun ensureEngine(
        modelFile: File,
        spec: AiModelSpec,
        accelerator: AcceleratorPreference,
        requireVision: Boolean,
        allowSpeculative: Boolean = true
    ): Engine {
        val needVision = requireVision && spec.supportsVision
        val gpuBlocked = shouldSkipGpu(modelFile, spec)
        val effectiveAccelerator = if (gpuBlocked && accelerator != AcceleratorPreference.CPU) {
            AcceleratorPreference.CPU
        } else {
            accelerator
        }
        val effectiveSpec = allowSpeculative &&
            !speculativeDisabledForSession &&
            supportsSpeculativeDecoding(spec)
        val existing = engine
        val currentKey = loadedKey
        if (existing != null && existing.isInitialized() && currentKey != null &&
            currentKey.allowSpeculative == effectiveSpec &&
            canReuseLoadedEngine(
                loadedPath = currentKey.modelPath,
                loadedAccelerator = currentKey.accelerator,
                loadedWithVision = currentKey.withVision,
                desiredPath = modelFile.absolutePath,
                desiredAccelerator = effectiveAccelerator,
                needVision = needVision
            )
        ) {
            return existing
        }

        val desired = LoadedKey(modelFile.absolutePath, effectiveAccelerator, needVision, effectiveSpec)
        runCatching { existing?.close() }
        engine = null
        loadedKey = null

        val bigCoreThreads = optimalBigCoreThreads(Runtime.getRuntime().availableProcessors())
        val hasNpuWeights = runCatching {
            ModelInfo.from(modelFile.absolutePath).use { info ->
                info.npuBrand(Modality.TEXT) != NpuBrand.UNKNOWN
            }
        }.getOrDefault(false)

        data class BackendAttempt(
            val backend: Backend,
            val activationType: ActivationDataType?,
            val speculative: SpeculativeDecodingConfig?,
            val label: String,
            val isGpu: Boolean = false
        )

        // Speculative Decoding ADAPTIVE con lenience=1.0f solo en modelos Gemma (0% pérdida de precisión).
        // En arquitecturas híbridas (Qwen 3.5 GatedDeltaNet) se desactiva para evitar fallos en
        // LiteRtCreateCompiledModel y respetar sus activaciones FP32 declaradas.
        val specAdaptive = if (effectiveSpec) {
            SpeculativeDecodingConfig(
                mode = SpeculativeDecodingMode.ADAPTIVE,
                lenience = 1.0f
            )
        } else {
            null
        }
        val preferredAct = preferredActivationType(spec)
        val actSuffix = if (preferredAct == ActivationDataType.FLOAT16) " FP16" else ""

        val attempts = mutableListOf<BackendAttempt>()
        when (effectiveAccelerator) {
            AcceleratorPreference.AUTO -> {
                if (hasNpuWeights) {
                    if (specAdaptive != null) {
                        attempts += BackendAttempt(
                            Backend.NPU(context.applicationInfo.nativeLibraryDir),
                            preferredAct,
                            specAdaptive,
                            "NPU + Spec"
                        )
                    }
                    attempts += BackendAttempt(
                        Backend.NPU(context.applicationInfo.nativeLibraryDir),
                        preferredAct,
                        null,
                        "NPU"
                    )
                }
                if (!gpuBlocked) {
                    if (specAdaptive != null) {
                        attempts += BackendAttempt(Backend.GPU(), preferredAct, specAdaptive, "GPU$actSuffix + Spec", isGpu = true)
                    }
                    attempts += BackendAttempt(Backend.GPU(), preferredAct, null, "GPU$actSuffix", isGpu = true)
                    if (preferredAct != null) {
                        attempts += BackendAttempt(Backend.GPU(), null, null, "GPU", isGpu = true)
                    }
                }
                if (specAdaptive != null) {
                    attempts += BackendAttempt(Backend.CPU(threadCount = bigCoreThreads), preferredAct, specAdaptive, "CPU$actSuffix (${bigCoreThreads}h) + Spec")
                }
                attempts += BackendAttempt(Backend.CPU(threadCount = bigCoreThreads), preferredAct, null, "CPU$actSuffix (${bigCoreThreads}h)")
                if (preferredAct != null) {
                    attempts += BackendAttempt(Backend.CPU(threadCount = bigCoreThreads), null, null, "CPU (${bigCoreThreads}h)")
                }
            }
            AcceleratorPreference.GPU -> {
                if (!gpuBlocked) {
                    if (specAdaptive != null) {
                        attempts += BackendAttempt(Backend.GPU(), preferredAct, specAdaptive, "GPU$actSuffix + Spec", isGpu = true)
                    }
                    attempts += BackendAttempt(Backend.GPU(), preferredAct, null, "GPU$actSuffix", isGpu = true)
                    if (preferredAct != null) {
                        attempts += BackendAttempt(Backend.GPU(), null, null, "GPU", isGpu = true)
                    }
                }
                attempts += BackendAttempt(Backend.CPU(threadCount = bigCoreThreads), null, null, "CPU fallback (${bigCoreThreads}h)")
            }
            AcceleratorPreference.CPU -> {
                if (specAdaptive != null) {
                    attempts += BackendAttempt(Backend.CPU(threadCount = bigCoreThreads), preferredAct, specAdaptive, "CPU$actSuffix (${bigCoreThreads}h) + Spec")
                }
                attempts += BackendAttempt(Backend.CPU(threadCount = bigCoreThreads), preferredAct, null, "CPU$actSuffix (${bigCoreThreads}h)")
                if (preferredAct != null) {
                    attempts += BackendAttempt(Backend.CPU(threadCount = bigCoreThreads), null, null, "CPU (${bigCoreThreads}h)")
                }
            }
        }

        val cacheDir = modelCacheDir(modelFile)
        var initError: Throwable? = null
        for (attempt in attempts) {
            try {
                val visionBackend = if (needVision) attempt.backend else null
                val config = EngineConfig(
                    modelPath = modelFile.absolutePath,
                    backend = attempt.backend,
                    visionBackend = visionBackend,
                    maxNumTokens = 3072,
                    cacheDir = cacheDir.path,
                    activationDataType = attempt.activationType,
                    speculativeDecodingConfig = attempt.speculative
                )
                if (attempt.isGpu) markGpuInitPending(modelFile, true)
                val newEngine = Engine(config)
                try {
                    newEngine.initialize()
                } finally {
                    if (attempt.isGpu) markGpuInitPending(modelFile, false)
                }
                engine = newEngine
                loadedKey = desired
                lastError = null
                isSpeculativeActive = attempt.speculative != null
                activeBackendLabel = if (needVision) "${attempt.label} · Visión" else "${attempt.label} · Texto"
                return newEngine
            } catch (t: Throwable) {
                initError = t
                lastError = t.message ?: t.javaClass.simpleName
            }
        }
        throw IllegalStateException(
            "No se pudo inicializar LiteRT-LM (${spec.displayName}): ${initError?.message}",
            initError
        )
    }

    companion object {
        private const val GPU_GUARD_PREFS = "centimo_litert_guard"

        @Volatile
        private var flagsConfigured = false

        private fun configureExperimentalFlagsOnce() {
            if (flagsConfigured) return
            flagsConfigured = true
            runCatching {
                ExperimentalFlags.enableBenchmark = true
                ExperimentalFlags.enableConversationConstrainedDecoding = false
                ExperimentalFlags.visualTokenBudget = 256
                ExperimentalFlags.enableNeonForNpuGreedySampling = true
                ExperimentalFlags.useHwCacheUpdateForNpu = true
            }
        }

        /**
         * SpeculativeDecodingMode.ADAPTIVE solo está validado para modelos Gemma en LiteRT-LM 0.20.x.
         * En arquitecturas híbridas (Qwen 3.5 GatedDeltaNet) se mantiene desactivado.
         */
        fun supportsSpeculativeDecoding(spec: AiModelSpec): Boolean =
            spec.id.startsWith("gemma-", ignoreCase = true)

        /**
         * Gemma 4 rinde al máximo con FLOAT16 sin pérdida de precisión; Qwen 3.5 declara
         * activaciones FP32 para sus capas GatedDeltaNet (in_proj_a / in_proj_b), por lo que
         * dejamos `null` para respetar la precisión nativa del grafo.
         */
        fun prefersFloat16Activations(spec: AiModelSpec): Boolean =
            spec.id.startsWith("gemma-", ignoreCase = true)

        fun preferredActivationType(spec: AiModelSpec): ActivationDataType? =
            if (prefersFloat16Activations(spec)) ActivationDataType.FLOAT16 else null

        /**
         * Archivos Qwen 3.5 exportados antes de LiteRT-LM 0.20 (`short_conv_step` channels-first o
         * sin composites GPU) abortan nativamente en `libLiteRtClGlAccelerator.so` al crear el motor
         * GPU en Android LiteRT-LM 0.20.x. Se ejecutan directamente en CPU sin tocar el compilador OpenCL.
         */
        fun isKnownGpuIncompatibleFile(fileName: String): Boolean {
            val lower = fileName.lowercase()
            if (!lower.contains("qwen3.5-4b") || !lower.endsWith(".litertlm")) return false
            return !lower.contains("_v0200")
        }

        /**
         * En SoCs ARMv9 big.LITTLE de 8 núcleos (como Dimensity 9200+ 1×X3 + 3×A715 + 4×A510
         * o Snapdragon 8 Gen 2/3), fijar 4 hilos mantiene la inferencia XNNPACK en los núcleos
         * grandes evitando cuellos de sincronización con los núcleos de eficiencia A510.
         */
        fun optimalBigCoreThreads(totalCores: Int): Int = when {
            totalCores >= 8 -> 4
            totalCores >= 6 -> 4
            totalCores >= 4 -> 3
            else -> totalCores.coerceAtLeast(1)
        }

        /**
         * Permite reutilizar un motor ya cargado con Visión para prompts de solo texto
         * sin descargar ni recargar los pesos (~3,6 GB) entre tickets.
         */
        fun canReuseLoadedEngine(
            loadedPath: String,
            loadedAccelerator: AcceleratorPreference,
            loadedWithVision: Boolean,
            desiredPath: String,
            desiredAccelerator: AcceleratorPreference,
            needVision: Boolean
        ): Boolean =
            loadedPath == desiredPath &&
                loadedAccelerator == desiredAccelerator &&
                (!needVision || loadedWithVision)
    }
}
