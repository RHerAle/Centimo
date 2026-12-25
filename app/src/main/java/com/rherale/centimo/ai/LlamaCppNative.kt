package com.rherale.centimo.ai

/**
 * Puente JNI directo hacia `libcentimo_native.so` (llama.cpp + ARM KleidiAI i8mm/dotprod +
 * Zero-Prefill KV-Cache Prefix Retention + Prompt-Lookup Self-Speculative Decoding).
 */
object LlamaCppNative {
    val isAvailable: Boolean = runCatching {
        System.loadLibrary("centimo_native")
        true
    }.getOrDefault(false)

    fun safeCpuFeatures(): String {
        if (!isAvailable) return "Nativo no cargado"
        return runCatching { nativeGetCpuFeatures() }.getOrDefault("ARM64")
    }

    @JvmStatic
    external fun nativeGetCpuFeatures(): String

    @JvmStatic
    external fun nativeLoadModel(modelPath: String, nCtx: Int, nThreads: Int): Long

    @JvmStatic
    external fun nativeGenerate(
        handlePtr: Long,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
        useSpeculativeLookup: Boolean,
        grammar: String = ""
    ): String

    @JvmStatic
    external fun nativeCancel(handlePtr: Long)

    @JvmStatic
    external fun nativeFree(handlePtr: Long)
}
