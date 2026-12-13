package com.rherale.centimo

import com.rherale.centimo.analytics.DuplicateReceiptDetector
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ReceiptItem
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DuplicateReceiptDetectorTest {

    private val baseReceipt = Receipt(
        id = 1L,
        imageSha256 = "hash_photo_1",
        merchantName = "Mercadona",
        dateIso = "2026-10-12",
        timeStr = "18:45",
        total = 24.50,
        items = listOf(
            ReceiptItem(rawName = "LECHE", normalizedName = "Leche entera", category = ExpenseCategory.LACTEOS_HUEVOS, totalPrice = 1.00),
            ReceiptItem(rawName = "POLLO", normalizedName = "Pechuga de pollo", category = ExpenseCategory.CARNICERIA_PESCADERIA, totalPrice = 5.50),
            ReceiptItem(rawName = "TOMATE", normalizedName = "Tomate pera", category = ExpenseCategory.FRUTAS_VERDURAS, totalPrice = 2.00)
        )
    )

    @Test
    fun detects_exact_sha256_duplicate() {
        val candidate = baseReceipt.copy(id = 0L, merchantName = "Mercadona Edit")
        val match = DuplicateReceiptDetector.findPotentialDuplicate(candidate, listOf(baseReceipt))
        assertNotNull(match)
    }

    @Test
    fun detects_different_photo_of_same_physical_receipt() {
        val secondAnglePhoto = baseReceipt.copy(
            id = 0L,
            imageSha256 = "hash_photo_2_cropped",
            total = 24.51
        )
        val match = DuplicateReceiptDetector.findPotentialDuplicate(secondAnglePhoto, listOf(baseReceipt))
        assertNotNull(match)
    }

    @Test
    fun ignores_same_merchant_day_and_amount_when_time_differs() {
        val morningCoffee = Receipt(
            id = 10L,
            imageSha256 = "hash_am",
            merchantName = "Cafetería Turia",
            dateIso = "2026-10-12",
            timeStr = "09:15",
            total = 3.20
        )
        val afternoonCoffee = morningCoffee.copy(
            id = 0L,
            imageSha256 = "hash_pm",
            timeStr = "17:40"
        )
        assertNull(DuplicateReceiptDetector.findPotentialDuplicate(afternoonCoffee, listOf(morningCoffee)))
    }

    @Test
    fun uses_item_overlap_when_time_is_missing() {
        val existingNoTime = baseReceipt.copy(timeStr = "")
        val sameTicketMissingTime = baseReceipt.copy(
            id = 0L,
            imageSha256 = "hash_other",
            timeStr = "",
            items = listOf(
                ReceiptItem(rawName = "LECHE", normalizedName = "Leche entera", category = ExpenseCategory.LACTEOS_HUEVOS, totalPrice = 1.00),
                ReceiptItem(rawName = "POLLO", normalizedName = "Pechuga de pollo", category = ExpenseCategory.CARNICERIA_PESCADERIA, totalPrice = 5.50)
            )
        )
        assertNotNull(DuplicateReceiptDetector.findPotentialDuplicate(sameTicketMissingTime, listOf(existingNoTime)))

        val unrelatedPurchase = baseReceipt.copy(
            id = 0L,
            imageSha256 = "hash_unrelated",
            timeStr = "",
            items = listOf(
                ReceiptItem(rawName = "DETERGENTE", normalizedName = "Detergente líquido", category = ExpenseCategory.LIMPIEZA_HOGAR, totalPrice = 12.00),
                ReceiptItem(rawName = "CHAMPU", normalizedName = "Champú aloe", category = ExpenseCategory.HIGIENE_PERSONAL, totalPrice = 12.50)
            )
        )
        assertNull(DuplicateReceiptDetector.findPotentialDuplicate(unrelatedPurchase, listOf(existingNoTime)))
    }
}
