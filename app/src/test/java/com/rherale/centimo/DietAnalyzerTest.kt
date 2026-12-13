package com.rherale.centimo

import com.rherale.centimo.domain.DietWindow
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ReceiptItem
import com.rherale.centimo.nutrition.DietAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DietAnalyzerTest {

    @Test
    fun `detects missing legumes and oily fish, ignores non-food items and respects shared filter`() {
        val refDate = LocalDate.of(2026, 12, 13)
        val personalReceipt = Receipt(
            id = 1L,
            merchantName = "Consum",
            dateIso = "2026-12-10",
            total = 25.0,
            isSharedHousehold = false,
            items = listOf(
                ReceiptItem(rawName = "PIÑA NAT.", normalizedName = "Piña natural", category = ExpenseCategory.FRUTAS_VERDURAS, totalPrice = 3.33),
                ReceiptItem(rawName = "PECHUGA POLLO", normalizedName = "Pechuga de pollo", category = ExpenseCategory.CARNICERIA_PESCADERIA, totalPrice = 5.50),
                ReceiptItem(rawName = "SAL LAVAV.", normalizedName = "Sal lavavajillas", category = ExpenseCategory.LIMPIEZA_HOGAR, totalPrice = 1.20),
                ReceiptItem(rawName = "PROMO", normalizedName = "Descuento", category = ExpenseCategory.DESCUENTOS_PROMOS, totalPrice = -0.50)
            )
        )
        val sharedPartyReceipt = Receipt(
            id = 2L,
            merchantName = "Mercadona",
            dateIso = "2026-12-11",
            total = 18.0,
            isSharedHousehold = true,
            items = listOf(
                ReceiptItem(rawName = "SALMON FRESCO", normalizedName = "Salmón fresco", category = ExpenseCategory.CARNICERIA_PESCADERIA, totalPrice = 9.0),
                ReceiptItem(rawName = "LENTEJAS PARDINAS", normalizedName = "Lentejas pardinas", category = ExpenseCategory.DESPENSA_PASTA, totalPrice = 2.0)
            )
        )

        val personalOnly = DietAnalyzer.analyze(
            receipts = listOf(personalReceipt, sharedPartyReceipt),
            nutritionByKey = emptyMap(),
            window = DietWindow.DAYS_30,
            excludeSharedHousehold = true,
            referenceDate = refDate
        )
        assertEquals(1, personalOnly.receiptsAnalyzed)
        // Solo fruta + pechuga (excluye limpieza y promo)
        assertEquals(2, personalOnly.foodItemsCount)
        assertTrue(personalOnly.detectedGaps.any { g -> g.missingNutrients.any { "Omega-3" in it } })
        assertTrue(personalOnly.detectedGaps.any { g -> g.missingNutrients.any { "Folatos" in it || "Fibra" in it } })

        val includingShared = DietAnalyzer.analyze(
            receipts = listOf(personalReceipt, sharedPartyReceipt),
            nutritionByKey = emptyMap(),
            window = DietWindow.DAYS_30,
            excludeSharedHousehold = false,
            referenceDate = refDate
        )
        assertEquals(2, includingShared.receiptsAnalyzed)
        assertEquals(4, includingShared.foodItemsCount)
        assertFalse(includingShared.detectedGaps.any { g -> g.missingNutrients.any { "Omega-3" in it } })
        assertFalse(includingShared.detectedGaps.any { g -> g.missingNutrients.any { "Folatos" in it } })
    }
}
