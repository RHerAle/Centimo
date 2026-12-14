package com.rherale.centimo.ai

import androidx.compose.material.icons.Icons
import com.rherale.centimo.domain.AcceleratorPreference
import com.rherale.centimo.domain.AiEngineRuntime
import com.rherale.centimo.domain.AiModelCatalog
import com.rherale.centimo.ui.theme.AccountBalanceWallet
import com.rherale.centimo.ui.theme.AutoAwesome
import com.rherale.centimo.ui.theme.Book
import com.rherale.centimo.ui.theme.CameraAlt
import com.rherale.centimo.ui.theme.CloudDone
import com.rherale.centimo.ui.theme.CloudOff
import com.rherale.centimo.ui.theme.CloudSync
import com.rherale.centimo.ui.theme.ContentCopy
import com.rherale.centimo.ui.theme.DeleteOutline
import com.rherale.centimo.ui.theme.DeleteSweep
import com.rherale.centimo.ui.theme.DocumentScanner
import com.rherale.centimo.ui.theme.Download
import com.rherale.centimo.ui.theme.Eco
import com.rherale.centimo.ui.theme.EditNote
import com.rherale.centimo.ui.theme.ExpandLess
import com.rherale.centimo.ui.theme.ExpandMore
import com.rherale.centimo.ui.theme.FolderOpen
import com.rherale.centimo.ui.theme.FolderZip
import com.rherale.centimo.ui.theme.Group
import com.rherale.centimo.ui.theme.ImageSearch
import com.rherale.centimo.ui.theme.Map
import com.rherale.centimo.ui.theme.OpenInBrowser
import com.rherale.centimo.ui.theme.PhotoLibrary
import com.rherale.centimo.ui.theme.PictureAsPdf
import com.rherale.centimo.ui.theme.PieChart
import com.rherale.centimo.ui.theme.QrCodeScanner
import com.rherale.centimo.ui.theme.ReceiptLong
import com.rherale.centimo.ui.theme.SaveAlt
import com.rherale.centimo.ui.theme.Speed
import com.rherale.centimo.ui.theme.SwapHoriz
import com.rherale.centimo.ui.theme.Sync
import com.rherale.centimo.ui.theme.SystemUpdate
import com.rherale.centimo.ui.theme.TableView
import com.rherale.centimo.ui.theme.TrendingDown
import com.rherale.centimo.ui.theme.TrendingUp
import com.rherale.centimo.ui.theme.WarningAmber
import com.rherale.centimo.ui.theme.ZoomIn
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

    @Test
    fun `LiteRtLm GPU safety guards protect legacy Qwen 3_5 4B files and disable Speculative on Qwen`() {
        val gemma = AiModelCatalog.byId("gemma-4-e4b")
        val qwen = AiModelCatalog.byId("qwen-3.5-4b")

        assertTrue(LiteRtLmReceiptEngine.supportsSpeculativeDecoding(gemma))
        assertFalse(LiteRtLmReceiptEngine.supportsSpeculativeDecoding(qwen))

        assertTrue(LiteRtLmReceiptEngine.prefersFloat16Activations(gemma))
        assertFalse(LiteRtLmReceiptEngine.prefersFloat16Activations(qwen))

        // Legacy pre-0.20 Qwen 3.5 4B files abort in libLiteRtClGlAccelerator.so on Android LiteRT-LM 0.20.x
        assertTrue(LiteRtLmReceiptEngine.isKnownGpuIncompatibleFile("Qwen3.5-4B_mixed_int4.litertlm"))
        assertTrue(LiteRtLmReceiptEngine.isKnownGpuIncompatibleFile("Qwen3.5-4B_mixed_int4_gpu_composite_v0190.litertlm"))
        assertFalse(LiteRtLmReceiptEngine.isKnownGpuIncompatibleFile("Qwen3.5-4B_mixed_int4_gpu_composite_v0200.litertlm"))
        assertFalse(LiteRtLmReceiptEngine.isKnownGpuIncompatibleFile("gemma-4-E4B-it.litertlm"))

        // Catalog targets official v0200 export while keeping legacy filename for seamless CPU fallback/cleanup
        assertEquals("Qwen3.5-4B_mixed_int4_gpu_composite_v0200.litertlm", qwen.fileName)
        assertTrue(qwen.legacyFileNames.contains("Qwen3.5-4B_mixed_int4.litertlm"))
    }

    @Test
    fun `all 37 inlined CentimoIcons parse cleanly into non-empty 24x24 ImageVectors`() {
        val allIcons = listOf(
            Icons.Outlined.AccountBalanceWallet,
            Icons.Outlined.AutoAwesome,
            Icons.Outlined.Book,
            Icons.Outlined.CameraAlt,
            Icons.Outlined.CloudDone,
            Icons.Outlined.CloudOff,
            Icons.Outlined.CloudSync,
            Icons.Outlined.ContentCopy,
            Icons.Outlined.DeleteOutline,
            Icons.Outlined.DeleteSweep,
            Icons.Outlined.DocumentScanner,
            Icons.Outlined.Download,
            Icons.Outlined.Eco,
            Icons.Outlined.EditNote,
            Icons.Outlined.ExpandLess,
            Icons.Outlined.ExpandMore,
            Icons.Outlined.FolderOpen,
            Icons.Outlined.FolderZip,
            Icons.Outlined.Group,
            Icons.Outlined.ImageSearch,
            Icons.Outlined.Map,
            Icons.Outlined.OpenInBrowser,
            Icons.Outlined.PhotoLibrary,
            Icons.Outlined.PictureAsPdf,
            Icons.Outlined.PieChart,
            Icons.Outlined.QrCodeScanner,
            Icons.Outlined.SaveAlt,
            Icons.Outlined.Speed,
            Icons.Outlined.SwapHoriz,
            Icons.Outlined.Sync,
            Icons.Outlined.SystemUpdate,
            Icons.Outlined.TableView,
            Icons.Outlined.WarningAmber,
            Icons.Outlined.ZoomIn,
            Icons.AutoMirrored.Outlined.ReceiptLong,
            Icons.AutoMirrored.Outlined.TrendingDown,
            Icons.AutoMirrored.Outlined.TrendingUp
        )
        assertEquals(37, allIcons.size)
        for (icon in allIcons) {
            assertEquals(24f, icon.viewportWidth, 0.001f)
            assertEquals(24f, icon.viewportHeight, 0.001f)
            assertTrue("Icon ${icon.name} should contain vector nodes", icon.root.size > 0)
        }
        assertTrue(Icons.AutoMirrored.Outlined.ReceiptLong.autoMirror)
        assertTrue(Icons.AutoMirrored.Outlined.TrendingUp.autoMirror)
        assertTrue(Icons.AutoMirrored.Outlined.TrendingDown.autoMirror)
    }
}
