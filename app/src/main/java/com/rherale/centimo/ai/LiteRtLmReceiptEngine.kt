package com.rherale.centimo.ai

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ResponseFormat
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import com.rherale.centimo.domain.AcceleratorPreference
import com.rherale.centimo.domain.AiModelSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

class LiteRtLmReceiptEngine(private val context: Context) {

    private data class LoadedKey(
        val modelPath: String,
        val accelerator: AcceleratorPreference,
        val withVision: Boolean
    )

    private val mutex = Mutex()
    private var engine: Engine? = null
    private var loadedKey: LoadedKey? = null
    var activeBackendLabel: String = "Sin cargar"
        private set

    suspend fun analyzeTextOnly(
        modelFile: File,
        spec: AiModelSpec,
        accelerator: AcceleratorPreference,
        ocrLayoutText: String
    ): String = withContext(Dispatchers.IO) {
        mutex.withLock {
            val activeEngine = ensureEngine(
                modelFile = modelFile,
                spec = spec,
                accelerator = accelerator,
                requireVision = false
            )
            val prompt = ReceiptPrompts.buildUserPrompt(ocrLayoutText, withVision = false)
            runConversation(activeEngine, Contents.of(prompt))
        }
    }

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
            runConversation(activeEngine, contents)
        }
    }

    suspend fun generateStructuredText(
        modelFile: File,
        spec: AiModelSpec,
        accelerator: AcceleratorPreference,
        systemPrompt: String,
        userPrompt: String,
        jsonSchema: String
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
                jsonSchema = jsonSchema
            )
        }
    }

    suspend fun release() = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching { engine?.close() }
            engine = null
            loadedKey = null
            activeBackendLabel = "Sin cargar"
        }
    }

    private fun runConversation(
        activeEngine: Engine,
        contents: Contents,
        systemPrompt: String = ReceiptPrompts.SYSTEM_PROMPT,
        jsonSchema: String = ReceiptPrompts.RECEIPT_JSON_SCHEMA
    ): String {
        val convConfig = ConversationConfig(
            systemInstruction = Contents.of(systemPrompt),
            samplerConfig = SamplerConfig(topK = 20, topP = 0.9, temperature = 0.1),
            maxOutputToken = 2048,
            thinkingConfig = ThinkingConfig(enableThinking = false),
            enableResponseFormat = true
        )

        return try {
            activeEngine.createConversation(convConfig).use { conversation ->
                val response = conversation.sendMessage(
                    contents = contents,
                    responseFormat = ResponseFormat.json(jsonSchema)
                )
                extractMessageText(response)
            }
        } catch (_: Throwable) {
            // Algunas variantes comunitarias o backends no soportan gramática JSON estricta:
            // reintento con conversación estándar guiada por prompt.
            val fallbackConfig = ConversationConfig(
                systemInstruction = Contents.of(systemPrompt),
                samplerConfig = SamplerConfig(topK = 20, topP = 0.9, temperature = 0.1),
                maxOutputToken = 2048,
                thinkingConfig = ThinkingConfig(enableThinking = false),
                enableResponseFormat = false
            )
            activeEngine.createConversation(fallbackConfig).use { conversation ->
                val response = conversation.sendMessage(contents = contents)
                extractMessageText(response)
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
        requireVision: Boolean
    ): Engine {
        val needVision = requireVision && spec.supportsVision
        val desired = LoadedKey(modelFile.absolutePath, accelerator, needVision)
        val existing = engine
        if (existing != null && loadedKey == desired && existing.isInitialized()) {
            return existing
        }

        runCatching { existing?.close() }
        engine = null
        loadedKey = null

        val attempts: List<Pair<Backend, String>> = when (accelerator) {
            AcceleratorPreference.GPU -> listOf(
                Backend.GPU() to "GPU",
                Backend.CPU(threadCount = 4) to "CPU (fallback)"
            )
            AcceleratorPreference.CPU -> listOf(
                Backend.CPU(threadCount = 4) to "CPU"
            )
            AcceleratorPreference.AUTO -> listOf(
                Backend.GPU() to "GPU",
                Backend.CPU(threadCount = 4) to "CPU"
            )
        }

        var lastError: Throwable? = null
        for ((backend, label) in attempts) {
            try {
                val visionBackend = if (needVision) backend else null
                val config = EngineConfig(
                    modelPath = modelFile.absolutePath,
                    backend = backend,
                    visionBackend = visionBackend,
                    maxNumTokens = 4096,
                    cacheDir = context.cacheDir.path
                )
                val newEngine = Engine(config)
                newEngine.initialize()
                engine = newEngine
                loadedKey = desired
                activeBackendLabel = if (needVision) "$label · Visión" else "$label · Texto"
                return newEngine
            } catch (t: Throwable) {
                lastError = t
            }
        }
        throw IllegalStateException(
            "No se pudo inicializar LiteRT-LM (${spec.displayName}): ${lastError?.message}",
            lastError
        )
    }
}
