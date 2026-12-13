package com.rherale.centimo

import com.rherale.centimo.ai.LiteRtLmReceiptEngine
import com.rherale.centimo.ai.ReceiptAnalysisCoordinator
import com.rherale.centimo.domain.AcceleratorPreference
import com.rherale.centimo.domain.AnalysisMode
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ReceiptItem
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HybridFastPathTest {

    private val cleanReceipt = Receipt(
        merchantName = "Consum",
        dateIso = "2026-10-12",
        total = 10.00,
        needsReview = false,
        items = listOf(
            ReceiptItem(rawName = "TOMATE", normalizedName = "Tomate pera", category = ExpenseCategory.FRUTAS_VERDURAS, subcategory = "Fruta y verdura fresca", totalPrice = 2.00),
            ReceiptItem(rawName = "POLLO", normalizedName = "Pechuga pollo", category = ExpenseCategory.CARNICERIA_PESCADERIA, subcategory = "Carne y pescado", totalPrice = 5.00),
            ReceiptItem(rawName = "LECHE", normalizedName = "Leche entera", category = ExpenseCategory.LACTEOS_HUEVOS, subcategory = "Lácteos y huevos", totalPrice = 1.50),
            ReceiptItem(rawName = "PAN", normalizedName = "Pan barra", category = ExpenseCategory.PANADERIA_BOLLERIA, subcategory = "Panadería y horno", totalPrice = 1.50)
        )
    )

    @Test
    fun hybrid_smart_fast_path_accepts_reconciled_known_receipt() {
        assertTrue(
            ReceiptAnalysisCoordinator.shouldUseDeterministicFastPath(
                deterministic = cleanReceipt,
                effectiveMode = AnalysisMode.HYBRID_SMART,
                forceMode = null
            )
        )
    }

    @Test
    fun hybrid_smart_escalates_to_llm_on_discrepancy_unknown_merchant_or_generic_items() {
        assertFalse(
            ReceiptAnalysisCoordinator.shouldUseDeterministicFastPath(
                deterministic = cleanReceipt.copy(needsReview = true),
                effectiveMode = AnalysisMode.HYBRID_SMART,
                forceMode = null
            )
        )
        assertFalse(
            ReceiptAnalysisCoordinator.shouldUseDeterministicFastPath(
                deterministic = cleanReceipt.copy(merchantName = "Comercio"),
                effectiveMode = AnalysisMode.HYBRID_SMART,
                forceMode = null
            )
        )
        assertFalse(
            ReceiptAnalysisCoordinator.shouldUseDeterministicFastPath(
                deterministic = cleanReceipt.copy(
                    items = listOf(
                        ReceiptItem(rawName = "X1", normalizedName = "X1", category = ExpenseCategory.DESPENSA_PASTA, subcategory = "General", totalPrice = 5.00),
                        ReceiptItem(rawName = "X2", normalizedName = "X2", category = ExpenseCategory.DESPENSA_PASTA, subcategory = "General", totalPrice = 5.00)
                    )
                ),
                effectiveMode = AnalysisMode.HYBRID_SMART,
                forceMode = null
            )
        )
        assertFalse(
            ReceiptAnalysisCoordinator.shouldUseDeterministicFastPath(
                deterministic = cleanReceipt,
                effectiveMode = AnalysisMode.OCR_PLUS_LLM_TEXT,
                forceMode = null
            )
        )
        assertFalse(
            ReceiptAnalysisCoordinator.shouldUseDeterministicFastPath(
                deterministic = cleanReceipt,
                effectiveMode = AnalysisMode.HYBRID_SMART,
                forceMode = AnalysisMode.VISION_PLUS_OCR
            )
        )
        assertFalse(
            ReceiptAnalysisCoordinator.shouldUseDeterministicFastPath(
                deterministic = cleanReceipt,
                effectiveMode = AnalysisMode.HYBRID_SMART,
                forceMode = null,
                bypassFastPath = true
            )
        )
    }

    @Test
    fun engine_reuses_loaded_vision_model_for_text_prompts_without_reloading() {
        // Visión cargada -> texto: reutilizar sin recargar los 3,6 GB
        assertTrue(
            LiteRtLmReceiptEngine.canReuseLoadedEngine(
                loadedPath = "/models/gemma4.litertlm",
                loadedAccelerator = AcceleratorPreference.AUTO,
                loadedWithVision = true,
                desiredPath = "/models/gemma4.litertlm",
                desiredAccelerator = AcceleratorPreference.AUTO,
                needVision = false
            )
        )
        // Solo texto cargado -> se necesita Visión: debe recargar con visionBackend
        assertFalse(
            LiteRtLmReceiptEngine.canReuseLoadedEngine(
                loadedPath = "/models/gemma4.litertlm",
                loadedAccelerator = AcceleratorPreference.AUTO,
                loadedWithVision = false,
                desiredPath = "/models/gemma4.litertlm",
                desiredAccelerator = AcceleratorPreference.AUTO,
                needVision = true
            )
        )
        // Cambio de acelerador -> debe recargar
        assertFalse(
            LiteRtLmReceiptEngine.canReuseLoadedEngine(
                loadedPath = "/models/gemma4.litertlm",
                loadedAccelerator = AcceleratorPreference.GPU,
                loadedWithVision = true,
                desiredPath = "/models/gemma4.litertlm",
                desiredAccelerator = AcceleratorPreference.CPU,
                needVision = false
            )
        )
    }
}
