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

    @Test
    fun `buildIndexAnchoredEnrichGrammar anchors exact indices and allows -1 to 14`() {
        assertEquals("", ReceiptPrompts.buildIndexAnchoredEnrichGrammar(emptyList()))
        val g = ReceiptPrompts.buildIndexAnchoredEnrichGrammar(listOf(2, 5))
        assertTrue(g.contains("""root ::= "[" "[2,\"" name "\"," cat "]" "," "[5,\"" name "\"," cat "]" "]""""))
        assertTrue(g.contains("""cat ::= "-1" | "10" | "11" | "12" | "13" | "14" | [0-9]"""))
    }

    @Test
    fun `reconciliation-gated -1 discard keeps items when ticket already sums to total`() {
        val base = com.rherale.centimo.domain.Receipt(
            merchantName = "Mercadona",
            total = 5.50,
            items = listOf(
                com.rherale.centimo.domain.ReceiptItem(
                    rawName = "1 LECHE ENTERA",
                    normalizedName = "Leche entera",
                    category = com.rherale.centimo.domain.ExpenseCategory.LACTEOS_HUEVOS,
                    totalPrice = 2.00
                ),
                com.rherale.centimo.domain.ReceiptItem(
                    rawName = "1 PAN PUEBLO",
                    normalizedName = "Pan de pueblo",
                    category = com.rherale.centimo.domain.ExpenseCategory.PANADERIA_BOLLERIA,
                    totalPrice = 3.50
                )
            )
        )
        // Reconciled (2.00 + 3.50 == 5.50): -1 discard on idx 1 must be ignored
        val kept = ReceiptJsonParser.applyEnrichmentJson(
            baseReceipt = base,
            jsonText = """[[0,"Leche entera 1L",2],[1,"DESCARTAR",-1]]""",
            analysisEngine = "centimo-bitnet-2b-gguf-turbo-texto"
        )
        assertEquals(2, kept.items.size)
        assertEquals("Pan de pueblo", kept.items[1].normalizedName)
        assertEquals(com.rherale.centimo.domain.ExpenseCategory.PANADERIA_BOLLERIA, kept.items[1].category)
        assertFalse(kept.needsReview)
        assertEquals(0.0, kept.discrepancyAmount, 0.001)

        // Unreconciled (2.00 + 3.50 + 5.50 != 5.50): -1 discard on footer idx 2 must apply
        val withFooter = base.copy(
            items = base.items + com.rherale.centimo.domain.ReceiptItem(
                rawName = "VISA CONTACT",
                normalizedName = "Visa contact",
                category = com.rherale.centimo.domain.ExpenseCategory.DESPENSA_PASTA,
                totalPrice = 5.50
            )
        )
        val dropped = ReceiptJsonParser.applyEnrichmentJson(
            baseReceipt = withFooter,
            jsonText = """[[2,"Visa",-1]]""",
            analysisEngine = "centimo-bitnet-2b-gguf-turbo-texto"
        )
        assertEquals(2, dropped.items.size)
        assertFalse(dropped.needsReview)
        assertEquals(0.0, dropped.discrepancyAmount, 0.001)

        // Multi-ticket reconciliation guard
        val keptMulti = ReceiptJsonParser.applyMultiTicketEnrichmentJson(
            baseReceipts = listOf(base),
            jsonText = """[[0,1,"DESCARTAR",-1]]""",
            analysisEngine = "centimo-bitnet-2b-gguf-turbo-texto"
        ).single()
        assertEquals(2, keptMulti.items.size)
        assertFalse(keptMulti.needsReview)
    }

    @Test
    fun `catalog registers Centimo-BitNet-2B v2_0 Hugging Face release and preserves display names when requested`() {
        val bitnet = AiModelCatalog.byId("centimo-bitnet-2b-gguf")
        assertEquals(AiEngineRuntime.LLAMA_CPP, bitnet.runtime)
        assertEquals("Centimo-BitNet-1.58b-2B-ES-Receipts-v2.0-TQ2_0.gguf", bitnet.fileName)
        assertTrue(bitnet.downloadUrl.contains("RHerAle/Centimo-BitNet-1.58b-2B-ES-Receipts-v2.0"))
        assertEquals(816_236_992L, bitnet.expectedSizeBytes)
        assertFalse(bitnet.supportsVision)

        val base = com.rherale.centimo.domain.Receipt(
            merchantName = "Mercadona",
            total = 2.00,
            items = listOf(
                com.rherale.centimo.domain.ReceiptItem(
                    rawName = "PAN BARRA RUSTICO",
                    normalizedName = "Pan barra rústico",
                    category = com.rherale.centimo.domain.ExpenseCategory.DESPENSA_PASTA,
                    totalPrice = 2.00
                )
            )
        )
        val preserved = ReceiptJsonParser.applyEnrichmentJson(
            baseReceipt = base,
            jsonText = """[[0,"Pan de barra rustic",3]]""",
            analysisEngine = "centimo-bitnet-2b-gguf-turbo-texto",
            preserveDisplayNames = true
        )
        assertEquals("Pan barra rústico", preserved.items[0].normalizedName)
        assertEquals(com.rherale.centimo.domain.ExpenseCategory.PANADERIA_BOLLERIA, preserved.items[0].category)
    }

    @Test
    fun `BitNet v2_0 always routes through turbo IA-GBNF enricher even with large discrepancy or vision mode`() {
        val bitnet = AiModelCatalog.byId("centimo-bitnet-2b-gguf")
        val qwen = AiModelCatalog.byId("qwen-3.5-4b")
        val unreconciled = com.rherale.centimo.domain.Receipt(
            merchantName = "Consum",
            total = 20.67,
            needsReview = true,
            discrepancyAmount = 3.15,
            items = listOf(
                com.rherale.centimo.domain.ReceiptItem(
                    rawName = "YOGUR NAT.P8 DANONE",
                    normalizedName = "Yogur nat.p8 danone",
                    category = com.rherale.centimo.domain.ExpenseCategory.LACTEOS_HUEVOS,
                    totalPrice = 1.99
                )
            )
        )
        assertTrue(ReceiptAnalysisCoordinator.isEnrichOnlyModel(bitnet))
        assertFalse(ReceiptAnalysisCoordinator.isEnrichOnlyModel(qwen))

        assertTrue(ReceiptAnalysisCoordinator.canUseTurboEnricher(unreconciled, com.rherale.centimo.domain.AnalysisMode.OCR_PLUS_LLM_TEXT, bitnet))
        assertTrue(ReceiptAnalysisCoordinator.canUseTurboEnricher(unreconciled, com.rherale.centimo.domain.AnalysisMode.HYBRID_SMART, bitnet))
        assertTrue(ReceiptAnalysisCoordinator.canUseTurboEnricher(unreconciled, com.rherale.centimo.domain.AnalysisMode.VISION_PLUS_OCR, bitnet))

        assertFalse(ReceiptAnalysisCoordinator.canUseTurboEnricher(unreconciled, com.rherale.centimo.domain.AnalysisMode.OCR_PLUS_LLM_TEXT, qwen))
        assertFalse(ReceiptAnalysisCoordinator.canUseTurboEnricher(unreconciled, com.rherale.centimo.domain.AnalysisMode.VISION_PLUS_OCR, qwen))
        assertFalse(ReceiptAnalysisCoordinator.canUseTurboEnricher(unreconciled.copy(items = emptyList()), com.rherale.centimo.domain.AnalysisMode.OCR_PLUS_LLM_TEXT, bitnet))
    }
}
