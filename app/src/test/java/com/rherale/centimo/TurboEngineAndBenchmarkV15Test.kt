package com.rherale.centimo

import com.rherale.centimo.ai.BackendBenchmarkResult
import com.rherale.centimo.ai.DeviceAiBenchmark
import com.rherale.centimo.ai.DeviceHardwareProfile
import com.rherale.centimo.ai.LiteRtLmReceiptEngine
import com.rherale.centimo.ai.ReceiptAnalysisCoordinator
import com.rherale.centimo.ai.ReceiptJsonParser
import com.rherale.centimo.domain.AcceleratorPreference
import com.rherale.centimo.domain.AnalysisMode
import com.rherale.centimo.domain.CategoryRule
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ReceiptItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TurboEngineAndBenchmarkV15Test {

    @Test
    fun `optimalBigCoreThreads pins 8-core ARMv9 phones like Dimensity 9200+ to 4 performance cores`() {
        assertEquals(4, LiteRtLmReceiptEngine.optimalBigCoreThreads(8))
        assertEquals(4, LiteRtLmReceiptEngine.optimalBigCoreThreads(6))
        assertEquals(3, LiteRtLmReceiptEngine.optimalBigCoreThreads(4))
        assertEquals(2, LiteRtLmReceiptEngine.optimalBigCoreThreads(2))
    }

    @Test
    fun `canUseTurboEnricher enables fast diff mode only when OCR prices are trustworthy`() {
        val item1 = ReceiptItem(rawName = "1 PLUMA", normalizedName = "Pluma", category = ExpenseCategory.DESPENSA_PASTA, totalPrice = 4.40)
        val item2 = ReceiptItem(rawName = "1 FUET", normalizedName = "Fuet", category = ExpenseCategory.DESPENSA_PASTA, totalPrice = 2.50)

        val exact = Receipt(merchantName = "Consum", total = 6.90, needsReview = false, discrepancyAmount = 0.0, items = listOf(item1, item2))
        assertTrue(ReceiptAnalysisCoordinator.canUseTurboEnricher(exact, AnalysisMode.HYBRID_SMART))
        assertTrue(ReceiptAnalysisCoordinator.canUseTurboEnricher(exact, AnalysisMode.OCR_PLUS_LLM_TEXT))
        assertFalse(ReceiptAnalysisCoordinator.canUseTurboEnricher(exact, AnalysisMode.VISION_PLUS_OCR))

        val hugeDiscrepancy = exact.copy(total = 19.90, needsReview = true, discrepancyAmount = 13.0)
        assertFalse(ReceiptAnalysisCoordinator.canUseTurboEnricher(hugeDiscrepancy, AnalysisMode.HYBRID_SMART))
    }

    @Test
    fun `applyEnrichmentJson preserves exact prices discards footers and handles truncation`() {
        val base = Receipt(
            merchantName = "Consum",
            total = 8.75,
            items = listOf(
                ReceiptItem(rawName = "1 PLUMA", normalizedName = "Pluma", category = ExpenseCategory.BAZAR_ROPA_OTROS, quantity = 1.0, unitPrice = 4.40, totalPrice = 4.40),
                ReceiptItem(rawName = "1 AC.OL.VG.EX.1L", normalizedName = "Ac.ol.vg.ex.1l", category = ExpenseCategory.DESPENSA_PASTA, quantity = 1.0, unitPrice = 4.35, totalPrice = 4.35),
                ReceiptItem(rawName = "TARJETA BANCARIA", normalizedName = "Tarjeta bancaria", category = ExpenseCategory.DESPENSA_PASTA, quantity = 1.0, unitPrice = 8.75, totalPrice = 8.75)
            )
        )
        val rules = listOf(
            CategoryRule(
                normalizedPattern = "PLUMA",
                category = ExpenseCategory.CARNICERIA_PESCADERIA,
                subcategory = "Carne ibérica",
                displayName = "Pluma ibérica de bellota"
            )
        )

        val compactOutput = """[[0,"Pluma de cerdo","CARNICERIA_PESCADERIA"],[1,"Aceite de oliva virgen extra 1L","DESPENSA_PASTA"],[2,"","DESCARTAR"]]"""
        val enriched = ReceiptJsonParser.applyEnrichmentJson(base, compactOutput, "gemma-4-e4b-turbo-texto", rules)

        assertEquals("gemma-4-e4b-turbo-texto", enriched.analysisEngine)
        assertTrue(enriched.isAnalyzedByAi)
        assertEquals(2, enriched.items.size)
        // Regla personal prevalece sobre el nombre del LLM
        assertEquals("Pluma ibérica de bellota", enriched.items[0].normalizedName)
        assertEquals(4.40, enriched.items[0].totalPrice, 0.001)
        assertEquals("Aceite de oliva virgen extra 1L", enriched.items[1].normalizedName)
        assertEquals(4.35, enriched.items[1].totalPrice, 0.001)
        assertFalse(enriched.needsReview)

        // También recupera si Gemma trunca el último elemento del array
        val truncated = """[[0,"Pluma ibérica","CARNICERIA_PESCADERIA"],[1,"Aceite de oli"""
        val recovered = ReceiptJsonParser.applyEnrichmentJson(base.copy(items = base.items.take(2)), truncated, "gemma-4-e4b-turbo-texto")
        assertEquals(2, recovered.items.size)
        assertEquals("Pluma ibérica", recovered.items[0].normalizedName)
        assertEquals(4.35, recovered.items[1].totalPrice, 0.001)

        // Formato v1.5.1 ultracompacto con códigos de categoría numéricos (0..14, -1 = descartar)
        val numericCompact = """[[0,"Pluma ibérica de cerdo",1],[1,"Aceite de oliva virgen extra 1L",4],[2,"",-1]]"""
        val fromNumeric = ReceiptJsonParser.applyEnrichmentJson(base, numericCompact, "gemma-4-e4b-turbo-texto")
        assertEquals(2, fromNumeric.items.size)
        assertEquals(ExpenseCategory.CARNICERIA_PESCADERIA, fromNumeric.items[0].category)
        assertEquals(ExpenseCategory.DESPENSA_PASTA, fromNumeric.items[1].category)
    }

    @Test
    fun `benchmark recommender picks CPU on Dimensity 9200+ when CPU decode beats GPU even at cpuScore 408`() {
        val xiaomi13TPro = DeviceHardwareProfile(
            deviceModel = "Xiaomi 23078PND5G",
            socModel = "MT6985",
            totalRamGb = 16.0,
            availRamGb = 9.2,
            cpuCores = 8,
            freeStorageGb = 700.0,
            hasVulkanGpu = true,
            primaryAbi = "arm64-v8a"
        )
        val realMeasured = listOf(
            BackendBenchmarkResult(
                accelerator = AcceleratorPreference.GPU,
                backendLabel = "GPU FP16 · Texto",
                wallMs = 14_500L,
                ttftSec = 2.76,
                prefillTokPerSec = 113.1,
                decodeTokPerSec = 7.7
            ),
            BackendBenchmarkResult(
                accelerator = AcceleratorPreference.CPU,
                backendLabel = "CPU FP16 (4h) · Texto",
                wallMs = 11_800L,
                ttftSec = 4.10,
                prefillTokPerSec = 74.0,
                decodeTokPerSec = 11.8
            )
        )
        val rec = DeviceAiBenchmark.recommendModel(
            hardware = xiaomi13TPro,
            cpuScore = 408,
            measuredLlmMs = 11_800L,
            measuredLlmModelId = "gemma-4-e4b",
            backendResults = realMeasured
        )
        assertEquals("gemma-4-e4b", rec.recommendedModelId)
        assertEquals(AcceleratorPreference.CPU, rec.suggestedAccelerator)
    }

    @Test
    fun `benchmark recommender picks fastest measured backend between GPU FP16 and CPU big cores`() {
        val xiaomi13TPro = DeviceHardwareProfile(
            deviceModel = "Xiaomi 23078PND5G",
            socModel = "MT6985",
            totalRamGb = 16.0,
            availRamGb = 9.2,
            cpuCores = 8,
            freeStorageGb = 700.0,
            hasVulkanGpu = true,
            primaryAbi = "arm64-v8a"
        )
        val results = listOf(
            BackendBenchmarkResult(
                accelerator = AcceleratorPreference.GPU,
                backendLabel = "GPU FP16 · Texto",
                wallMs = 4800L,
                ttftSec = 0.65,
                prefillTokPerSec = 210.0,
                decodeTokPerSec = 22.4
            ),
            BackendBenchmarkResult(
                accelerator = AcceleratorPreference.CPU,
                backendLabel = "CPU FP16 (4h) · Texto",
                wallMs = 9200L,
                ttftSec = 1.40,
                prefillTokPerSec = 95.0,
                decodeTokPerSec = 10.8
            )
        )
        val rec = DeviceAiBenchmark.recommendModel(
            hardware = xiaomi13TPro,
            cpuScore = 820,
            measuredLlmMs = 4800L,
            measuredLlmModelId = "gemma-4-e4b",
            backendResults = results
        )
        assertEquals("gemma-4-e4b", rec.recommendedModelId)
        assertEquals(AcceleratorPreference.GPU, rec.suggestedAccelerator)
        assertTrue((rec.estimatedSecondsByModelId["gemma-4-e4b"] ?: 99.0) < 6.0)
    }
}
