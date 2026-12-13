package com.rherale.centimo

import com.rherale.centimo.analytics.PriceIntelligenceEngine
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ReceiptItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PriceIntelligenceEngineTest {

    @Test
    fun tracks_inflation_cheapest_store_and_strips_store_brand_noise() {
        val r1 = Receipt(
            id = 1L,
            merchantName = "Mercadona",
            dateIso = "2026-09-01",
            total = 4.00,
            items = listOf(
                ReceiptItem(
                    rawName = "ACEITE OLIVA HACENDADO",
                    normalizedName = "Hacendado Aceite oliva virgen",
                    category = ExpenseCategory.DESPENSA_PASTA,
                    quantity = 1.0,
                    unit = "L",
                    unitPrice = 4.00,
                    totalPrice = 4.00
                ),
                ReceiptItem(
                    rawName = "DESCUENTO CUPON",
                    normalizedName = "Descuento Cupón",
                    category = ExpenseCategory.DESCUENTOS_PROMOS,
                    quantity = 1.0,
                    unit = "ud",
                    totalPrice = -1.00
                )
            )
        )
        val r2 = Receipt(
            id = 2L,
            merchantName = "Consum",
            dateIso = "2026-10-01",
            total = 5.00,
            items = listOf(
                ReceiptItem(
                    rawName = "ACEITE OLIVA CONSUM",
                    normalizedName = "Consum Aceite oliva virgen",
                    category = ExpenseCategory.DESPENSA_PASTA,
                    quantity = 1.0,
                    unit = "L",
                    unitPrice = 5.00,
                    totalPrice = 5.00
                )
            )
        )

        val report = PriceIntelligenceEngine.analyze(listOf(r2, r1))

        assertEquals(1, report.trackedProductsCount)
        assertNotNull(report.averageInflationPercent)
        assertEquals(25.0, report.averageInflationPercent!!, 0.01)
        assertEquals(0.50, report.estimatedMonthlySavingsEur, 0.01)

        val series = report.series.single()
        assertEquals("L", series.unit)
        assertEquals(2, series.points.size)
        assertEquals(4.00, series.minPrice, 0.01)
        assertEquals(5.00, series.maxPrice, 0.01)
        assertEquals(4.50, series.avgPrice, 0.01)
        assertEquals(5.00, series.latestPrice, 0.01)
        assertEquals(25.0, series.inflationPercent, 0.01)
        assertEquals("Mercadona", series.cheapestMerchant)
        assertEquals(0.50, series.potentialSavingsPerPurchase, 0.01)
    }

    @Test
    fun derives_price_per_kg_from_total_when_unit_price_missing() {
        val r1 = Receipt(
            id = 10L,
            merchantName = "Carnes Varea",
            dateIso = "2026-09-10",
            total = 6.00,
            items = listOf(
                ReceiptItem(
                    rawName = "PECHUGA POLLO",
                    normalizedName = "Pechuga de pollo",
                    category = ExpenseCategory.CARNICERIA_PESCADERIA,
                    quantity = 0.5,
                    unit = "kg",
                    unitPrice = null,
                    totalPrice = 3.00
                )
            )
        )
        val r2 = Receipt(
            id = 11L,
            merchantName = "Mercadona",
            dateIso = "2026-09-20",
            total = 7.00,
            items = listOf(
                ReceiptItem(
                    rawName = "PECHUGA POLLO",
                    normalizedName = "Pechuga de pollo",
                    category = ExpenseCategory.CARNICERIA_PESCADERIA,
                    quantity = 1.0,
                    unit = "kg",
                    unitPrice = 7.00,
                    totalPrice = 7.00
                )
            )
        )

        val report = PriceIntelligenceEngine.analyze(listOf(r1, r2))
        assertEquals(1, report.series.size)
        val pollo = report.series.first()
        assertEquals("kg", pollo.unit)
        assertEquals(6.00, pollo.minPrice, 0.01)
        assertEquals(7.00, pollo.maxPrice, 0.01)
        assertTrue(pollo.inflationPercent > 15.0)
    }
}
