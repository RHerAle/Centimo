package com.rherale.centimo

import com.rherale.centimo.analytics.SmartShoppingListEngine
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ReceiptItem
import com.rherale.centimo.domain.ReceiptType
import com.rherale.centimo.domain.ShoppingItemSource
import com.rherale.centimo.domain.ShoppingListItem
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SmartShoppingListEngineTest {

    @Test
    fun predicts_restock_cadence_skips_existing_and_adds_nutrition_gaps() {
        val receipts = listOf(
            Receipt(
                id = 1L,
                merchantName = "Mercadona",
                dateIso = "2026-09-01",
                total = 4.50,
                items = listOf(
                    ReceiptItem(rawName = "LECHE", normalizedName = "Leche entera Hacendado", category = ExpenseCategory.LACTEOS_HUEVOS, totalPrice = 1.00),
                    ReceiptItem(rawName = "PAN", normalizedName = "Pan integral", category = ExpenseCategory.PANADERIA_BOLLERIA, totalPrice = 1.20),
                    ReceiptItem(rawName = "GALLETAS", normalizedName = "Galletas choco", category = ExpenseCategory.SNACKS_DULCES, totalPrice = 2.30)
                )
            ),
            Receipt(
                id = 2L,
                merchantName = "Mercadona",
                dateIso = "2026-09-11",
                total = 2.20,
                items = listOf(
                    ReceiptItem(rawName = "LECHE", normalizedName = "Leche entera Hacendado", category = ExpenseCategory.LACTEOS_HUEVOS, totalPrice = 1.00),
                    ReceiptItem(rawName = "PAN", normalizedName = "Pan integral", category = ExpenseCategory.PANADERIA_BOLLERIA, totalPrice = 1.20)
                )
            ),
            Receipt(
                id = 3L,
                merchantName = "Consum",
                dateIso = "2026-09-21",
                total = 5.20,
                items = listOf(
                    ReceiptItem(rawName = "LECHE", normalizedName = "Leche entera", category = ExpenseCategory.LACTEOS_HUEVOS, totalPrice = 1.05),
                    ReceiptItem(rawName = "PAN", normalizedName = "Pan integral", category = ExpenseCategory.PANADERIA_BOLLERIA, totalPrice = 1.25),
                    ReceiptItem(rawName = "POLLO", normalizedName = "Pechuga pollo", category = ExpenseCategory.CARNICERIA_PESCADERIA, totalPrice = 2.90)
                )
            ),
            Receipt(
                id = 4L,
                merchantName = "Repsol",
                receiptType = ReceiptType.GASOLINERA,
                dateIso = "2026-09-10",
                total = 50.00,
                items = listOf(
                    ReceiptItem(rawName = "GASOLINA", normalizedName = "Gasolina 95", category = ExpenseCategory.COMBUSTIBLE_TRANSPORTE, totalPrice = 50.00)
                )
            ),
            Receipt(
                id = 5L,
                merchantName = "Repsol",
                receiptType = ReceiptType.GASOLINERA,
                dateIso = "2026-09-20",
                total = 50.00,
                items = listOf(
                    ReceiptItem(rawName = "GASOLINA", normalizedName = "Gasolina 95", category = ExpenseCategory.COMBUSTIBLE_TRANSPORTE, totalPrice = 50.00)
                )
            )
        )

        val existing = listOf(
            ShoppingListItem(
                id = 1L,
                name = "Pan integral",
                category = ExpenseCategory.PANADERIA_BOLLERIA
            )
        )

        val suggestions = SmartShoppingListEngine.generateSuggestions(
            receipts = receipts,
            nutritionByKey = emptyMap(),
            existingList = existing,
            excludeSharedHousehold = true,
            referenceDate = LocalDate.of(2026, 9, 30)
        )

        assertTrue(suggestions.any { it.source == ShoppingItemSource.RESTOCK && "Leche" in it.name })
        assertFalse(suggestions.any { "Pan" in it.name })
        assertFalse(suggestions.any { "Gasolina" in it.name })
        assertFalse(suggestions.any { "Pollo" in it.name && it.source == ShoppingItemSource.RESTOCK })
        assertTrue(suggestions.any { it.source == ShoppingItemSource.NUTRITION_GAP })
    }
}
