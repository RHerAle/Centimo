package com.rherale.centimo.ai

import com.rherale.centimo.domain.AcceleratorPreference
import com.rherale.centimo.domain.AiEngineRuntime
import com.rherale.centimo.domain.AiModelCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LlamaCppDualEngineTest {

    @Test
    fun `catalog includes verified Q4_0 GGUF KleidiAI models alongside LiteRT-LM`() {
        val qwenGguf = AiModelCatalog.byId("qwen-3.5-4b-gguf")
        val gemmaGguf = AiModelCatalog.byId("gemma-4-e4b-gguf")
        val gemmaLitert = AiModelCatalog.byId("gemma-4-e4b")

        assertEquals(AiEngineRuntime.LLAMA_CPP, qwenGguf.runtime)
        assertTrue(qwenGguf.fileName.endsWith(".gguf"))
        assertTrue(qwenGguf.downloadUrl.contains("Qwen3.5-4B-Q4_0.gguf"))
        assertTrue(qwenGguf.expectedSizeBytes > 2_000_000_000L)

        assertEquals(AiEngineRuntime.LLAMA_CPP, gemmaGguf.runtime)
        assertTrue(gemmaGguf.fileName.endsWith(".gguf"))
        assertTrue(gemmaGguf.downloadUrl.contains("gemma-4-E4B-it-Q4_0.gguf"))
        assertTrue(gemmaGguf.expectedSizeBytes > 4_000_000_000L)

        assertEquals(AiEngineRuntime.LITERT_LM, gemmaLitert.runtime)
        assertTrue(gemmaLitert.fileName.endsWith(".litertlm"))
    }

    @Test
    fun `parseNativeResultJson extracts metrics including specAccepted and kvReused`() {
        val raw = """
            {
              "text": "{\"items\":[{\"i\":0,\"n\":\"Fuet espetec\",\"c\":2}]}",
              "ttftSec": 0.184,
              "prefillTokens": 54,
              "decodeTokens": 28,
              "prefillTokPerSec": 293.48,
              "decodeTokPerSec": 24.75,
              "specAccepted": 11,
              "kvReused": true,
              "wallMs": 1275
            }
        """.trimIndent()

        val parsed = LlamaCppReceiptEngine.parseNativeResultJson(
            rawJson = raw,
            backendLabel = "llama.cpp KleidiAI i8mm (4h)",
            initTimeSec = 0.0
        )

        assertEquals("""{"items":[{"i":0,"n":"Fuet espetec","c":2}]}""", parsed.text)
        assertEquals("llama.cpp KleidiAI i8mm (4h)", parsed.backendLabel)
        assertEquals(0.184, parsed.ttftSec, 0.001)
        assertEquals(54, parsed.prefillTokens)
        assertEquals(28, parsed.decodeTokens)
        assertEquals(293.48, parsed.prefillTokPerSec, 0.01)
        assertEquals(24.75, parsed.decodeTokPerSec, 0.01)
        assertEquals(11, parsed.specAccepted)
        assertTrue(parsed.kvReused)
        assertEquals(1275L, parsed.wallMs)
    }

    @Test(expected = IllegalStateException::class)
    fun `parseNativeResultJson throws on native error field`() {
        LlamaCppReceiptEngine.parseNativeResultJson(
            rawJson = """{"error":"Prefill del ticket cancelado o fallido"}""",
            backendLabel = "llama.cpp KleidiAI (4h)"
        )
    }

    @Test
    fun `native bridge degrades gracefully on JVM host without arm64 so`() {
        assertFalse(LlamaCppNative.isAvailable)
        assertFalse(PaddleOcrNative.isAvailable)
        assertEquals("Nativo no cargado", LlamaCppNative.safeCpuFeatures())
        assertEquals("", LlamaCppNative.safeGpuBackendInfo())
    }

    @Test
    fun `countValidEnrichmentItems detects complete vs truncated JSON output`() {
        val complete = """[[0,"Fuet espetec",1],[1,"Pluma ibérica",1],[2,"Aceite oliva virgen extra",4],[3,"Abrillantador lavavajillas",9],[4,"Champú Pantene",8]]"""
        val truncated = """[[0,"Fuet espetec",1],[1,"Plu"""

        assertEquals(5, ReceiptJsonParser.countValidEnrichmentItems(complete, 5))
        assertTrue(ReceiptJsonParser.countValidEnrichmentItems(truncated, 5) < 5)
        assertEquals(0, ReceiptJsonParser.countValidEnrichmentItems("", 5))
    }

    @Test
    fun `pickFastestBackend prefers complete 5 of 5 JSON over faster truncated speculative run`() {
        val fastTruncated = BackendBenchmarkResult(
            accelerator = AcceleratorPreference.GPU,
            backendLabel = "GPU FP16 + Spec",
            wallMs = 2300L,
            decodeTokens = 10,
            validItemsCount = 1,
            expectedItemsCount = 5
        )
        val completeVerified = BackendBenchmarkResult(
            accelerator = AcceleratorPreference.GPU,
            backendLabel = "GPU FP16 (sin Spec)",
            wallMs = 8400L,
            decodeTokens = 58,
            validItemsCount = 5,
            expectedItemsCount = 5
        )

        val winner = DeviceAiBenchmark.pickFastestBackend(listOf(fastTruncated, completeVerified))
        assertEquals("GPU FP16 (sin Spec)", winner?.backendLabel)
    }
}
