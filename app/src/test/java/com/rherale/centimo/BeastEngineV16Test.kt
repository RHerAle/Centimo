package com.rherale.centimo

import android.os.PowerManager
import com.rherale.centimo.ai.HardwareBoostController
import com.rherale.centimo.ai.ReceiptJsonParser
import com.rherale.centimo.ai.ReceiptPrompts
import com.rherale.centimo.ai.SpanishDeterministicParser
import com.rherale.centimo.domain.CategoryRule
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ReceiptItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BeastEngineV16Test {

    @Test
    fun `selectAmbiguousItemIndices skips crystal-clear items and keeps cryptic or General items`() {
        val items = listOf(
            // Cristalino: categoría específica, nombre limpio
            ReceiptItem(rawName = "1 LECHE ENTERA 1L", normalizedName = "Leche entera 1l", category = ExpenseCategory.LACTEOS_HUEVOS, subcategory = "Lácteos y huevos", totalPrice = 0.95),
            // Cristalino: fruta conocida
            ReceiptItem(rawName = "1 TOMATE PERA", normalizedName = "Tomate pera", category = ExpenseCategory.FRUTAS_VERDURAS, subcategory = "Fruta y verdura fresca", totalPrice = 2.10),
            // Ambiguo: categoría General
            ReceiptItem(rawName = "1 XTR-99 ESPECIAL", normalizedName = "Xtr-99 especial", category = ExpenseCategory.DESPENSA_PASTA, subcategory = "General", totalPrice = 3.50),
            // Ambiguo: abreviatura con punto
            ReceiptItem(rawName = "1 CH.HYDRA PANTENE", normalizedName = "Ch.hydra pantene", category = ExpenseCategory.HIGIENE_PERSONAL, subcategory = "Cuidado personal", totalPrice = 3.89),
            // Regla personal: siempre se respeta y NO se envía al LLM
            ReceiptItem(rawName = "1 PLUMA", normalizedName = "Pluma ibérica de bellota", category = ExpenseCategory.CARNICERIA_PESCADERIA, subcategory = "Carne ibérica", totalPrice = 4.40)
        )
        val rules = listOf(
            CategoryRule(
                normalizedPattern = "PLUMA",
                category = ExpenseCategory.CARNICERIA_PESCADERIA,
                subcategory = "Carne ibérica",
                displayName = "Pluma ibérica de bellota"
            )
        )

        val ambiguous = SpanishDeterministicParser.selectAmbiguousItemIndices(items, rules)
        assertEquals(listOf(2, 3), ambiguous)
    }

    @Test
    fun `applyMultiTicketEnrichmentJson updates 3 tickets in one single LLM response`() {
        val t0 = Receipt(
            merchantName = "Consum",
            total = 5.30,
            items = listOf(
                ReceiptItem(rawName = "1 LECHE ENTERA", normalizedName = "Leche entera", category = ExpenseCategory.LACTEOS_HUEVOS, subcategory = "Lácteos y huevos", totalPrice = 0.95),
                ReceiptItem(rawName = "1 AC.OL.VG.EX.1L", normalizedName = "Ac.ol.vg.ex.1l", category = ExpenseCategory.DESPENSA_PASTA, subcategory = "General", totalPrice = 4.35)
            )
        )
        val t1 = Receipt(
            merchantName = "Mercadona",
            total = 3.89,
            items = listOf(
                ReceiptItem(rawName = "1 CH.HYDRA PANTENE", normalizedName = "Ch.hydra pantene", category = ExpenseCategory.DESPENSA_PASTA, subcategory = "General", totalPrice = 3.89),
                ReceiptItem(rawName = "TSJETA BANZARTA", normalizedName = "Tsjeta banzarta", category = ExpenseCategory.DESPENSA_PASTA, subcategory = "General", totalPrice = 3.89)
            )
        )
        val t2 = Receipt(
            merchantName = "Lidl",
            total = 2.50,
            items = listOf(
                ReceiptItem(rawName = "1 FUET ESPETEC", normalizedName = "Fuet espetec", category = ExpenseCategory.BAZAR_ROPA_OTROS, subcategory = "General", totalPrice = 2.50)
            )
        )

        val prompt = ReceiptPrompts.buildMultiTicketEnrichPrompt(
            listOf(
                "Consum" to listOf(1 to "1 AC.OL.VG.EX.1L"),
                "Mercadona" to listOf(0 to "1 CH.HYDRA PANTENE", 1 to "TSJETA BANZARTA"),
                "Lidl" to listOf(0 to "1 FUET ESPETEC")
            )
        )
        assertTrue("0:1:1 AC.OL.VG.EX.1L" in prompt)
        assertTrue("1:0:1 CH.HYDRA PANTENE" in prompt)
        assertTrue("2:0:1 FUET ESPETEC" in prompt)

        // Una única respuesta compacta actualiza los 3 tickets y descarta el pie de pago (-1)
        val llmOut = """[[0,1,"Aceite de oliva virgen extra 1L",4],[1,0,"Champú Hydra Pantene",8],[1,1,"",-1],[2,0,"Fuet espetec extra",1]]"""
        val updated = ReceiptJsonParser.applyMultiTicketEnrichmentJson(
            baseReceipts = listOf(t0, t1, t2),
            jsonText = llmOut,
            analysisEngine = "gemma-4-e4b-turbo-texto"
        )

        assertEquals(3, updated.size)
        // Ticket 0: ítem 0 intacto, ítem 1 enriquecido
        assertEquals("Leche entera", updated[0].items[0].normalizedName)
        assertEquals("Aceite de oliva virgen extra 1L", updated[0].items[1].normalizedName)
        assertEquals(ExpenseCategory.DESPENSA_PASTA, updated[0].items[1].category)
        assertFalse(updated[0].needsReview)

        // Ticket 1: pie de pago descartado (-1), Champú en Higiene (8), total cuadrado
        assertEquals(1, updated[1].items.size)
        assertEquals("Champú Hydra Pantene", updated[1].items[0].normalizedName)
        assertEquals(ExpenseCategory.HIGIENE_PERSONAL, updated[1].items[0].category)
        assertFalse(updated[1].needsReview)

        // Ticket 2: Fuet en Carnicería (1)
        assertEquals("Fuet espetec extra", updated[2].items[0].normalizedName)
        assertEquals(ExpenseCategory.CARNICERIA_PESCADERIA, updated[2].items[0].category)
        assertTrue(updated.all { it.isAnalyzedByAi })
    }

    @Test
    fun `thermalStatusToLabel maps Android thermal levels cleanly`() {
        assertEquals("Frío (sin límite)", HardwareBoostController.thermalStatusToLabel(PowerManager.THERMAL_STATUS_NONE))
        assertEquals("Templado", HardwareBoostController.thermalStatusToLabel(PowerManager.THERMAL_STATUS_LIGHT))
        assertEquals("Caliente (throttling ligero)", HardwareBoostController.thermalStatusToLabel(PowerManager.THERMAL_STATUS_MODERATE))
        assertEquals("Muy caliente (throttling alto)", HardwareBoostController.thermalStatusToLabel(PowerManager.THERMAL_STATUS_SEVERE))
    }
}
