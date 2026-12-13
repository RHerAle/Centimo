package com.rherale.centimo

import com.rherale.centimo.analytics.BillSplitter
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ReceiptItem
import com.rherale.centimo.domain.ReceiptType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BillSplitterTest {

    private val dinnerReceipt = Receipt(
        id = 1L,
        merchantName = "Taberna El Turia",
        receiptType = ReceiptType.RESTAURANTE_BAR,
        dateIso = "2026-10-12",
        total = 21.60,
        items = listOf(
            ReceiptItem(
                rawName = "2 CAÑAS",
                normalizedName = "Cañas",
                category = ExpenseCategory.RESTAURACION_BARES,
                quantity = 2.0,
                totalPrice = 6.00
            ),
            ReceiptItem(
                rawName = "BURGER",
                normalizedName = "Burger",
                category = ExpenseCategory.RESTAURACION_BARES,
                quantity = 1.0,
                totalPrice = 12.00
            ),
            ReceiptItem(
                rawName = "BRAVAS",
                normalizedName = "Patatas bravas",
                category = ExpenseCategory.RESTAURACION_BARES,
                quantity = 1.0,
                totalPrice = 6.00
            ),
            ReceiptItem(
                rawName = "DTO 10%",
                normalizedName = "Descuento grupo",
                category = ExpenseCategory.DESCUENTOS_PROMOS,
                quantity = 1.0,
                totalPrice = -2.40
            )
        )
    )

    @Test
    fun equal_split_reconciles_to_exact_cent() {
        val tinyBill = dinnerReceipt.copy(total = 10.00, items = emptyList())
        val result = BillSplitter.splitEqually(tinyBill, listOf("Ana", "Beto", "Carlos"))

        assertEquals(10.00, result.totalEur, 0.001)
        assertEquals(3, result.shares.size)
        val sum = result.shares.sumOf { it.amountEur }
        assertEquals(10.00, sum, 0.001)
        assertEquals(3.34, result.shares[0].amountEur, 0.001)
        assertEquals(3.33, result.shares[1].amountEur, 0.001)
        assertEquals(3.33, result.shares[2].amountEur, 0.001)
        assertTrue(result.whatsappText.contains("Bizum"))
    }

    @Test
    fun item_split_handles_shared_dishes_discounts_and_tip() {
        val result = BillSplitter.splitByItems(
            receipt = dinnerReceipt,
            participants = listOf("Ana", "Beto"),
            assignments = mapOf(
                0 to setOf("Ana"),
                1 to setOf("Beto"),
                2 to setOf("Ana", "Beto")
            ),
            extraTipEur = 2.40
        )

        assertEquals(24.00, result.totalEur, 0.001)
        val ana = result.shares.first { it.participantName == "Ana" }
        val beto = result.shares.first { it.participantName == "Beto" }
        assertEquals(9.00, ana.amountEur, 0.001)
        assertEquals(15.00, beto.amountEur, 0.001)
        assertTrue(ana.itemDescriptions.any { "(1/2)" in it })
        assertTrue(result.whatsappText.contains("propina", ignoreCase = true))
        assertTrue(result.whatsappText.contains("Taberna El Turia"))
    }
}
