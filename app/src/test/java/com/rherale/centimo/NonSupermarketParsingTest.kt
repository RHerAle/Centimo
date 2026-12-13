package com.rherale.centimo

import com.rherale.centimo.ai.SpanishDeterministicParser
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.ReceiptType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NonSupermarketParsingTest {

    @Test
    fun parses_single_line_gas_station_receipt_with_liters_and_non_food_category() {
        val ocr = """
            REPSOL ESTACION DE SERVICIO
            C/ Serrería, 42
            46022 Valencia
            12/10/2026 18:15
            GASOLINA 95 E5 38,45 L x 1,549 EUR/L 59,56
            TOTAL 59,56
            TARJETA
        """.trimIndent()

        val receipt = SpanishDeterministicParser.parse(ocr)

        assertEquals("Repsol", receipt.merchantName)
        assertEquals(ReceiptType.GASOLINERA, receipt.receiptType)
        assertEquals("2026-10-12", receipt.dateIso)
        assertEquals(59.56, receipt.total, 0.01)
        assertEquals(1, receipt.items.size)
        val fuel = receipt.items.single()
        assertEquals("L", fuel.unit)
        assertEquals(38.45, fuel.quantity, 0.01)
        assertEquals(1.549, fuel.unitPrice!!, 0.001)
        assertEquals(ExpenseCategory.COMBUSTIBLE_TRANSPORTE, fuel.category)
        assertFalse(fuel.category.isFoodCategory)
    }

    @Test
    fun parses_two_line_fuel_detail_in_gas_station() {
        val ocr = """
            PLENOIL
            AV. DEL PUERTO, 10
            46021 VALENCIA
            14/10/2026 09:05
            UNID DESCRIPCION PRECIO IMPORTE
            DIESEL B
            40,00 L x 1,399 EUR/L 55,96
            TOTAL 55,96
        """.trimIndent()

        val receipt = SpanishDeterministicParser.parse(ocr)

        assertEquals("Plenoil", receipt.merchantName)
        assertEquals(ReceiptType.GASOLINERA, receipt.receiptType)
        assertEquals(55.96, receipt.total, 0.01)
        assertEquals(1, receipt.items.size)
        val item = receipt.items.single()
        assertEquals("L", item.unit)
        assertEquals(40.00, item.quantity, 0.01)
        assertEquals(1.399, item.unitPrice!!, 0.001)
        assertEquals(ExpenseCategory.COMBUSTIBLE_TRANSPORTE, item.category)
    }

    @Test
    fun parses_pharmacy_receipt_as_non_food_health_category() {
        val ocr = """
            FARMACIA LCDA. MARTINEZ
            C/ Colón, 25
            46004 Valencia
            15/10/2026 11:20
            PARACETAMOL 1G 3,45
            2 MASCARILLA FFP2 1,50 3,00
            TOTAL 6,45
        """.trimIndent()

        val receipt = SpanishDeterministicParser.parse(ocr)

        assertEquals(ReceiptType.FARMACIA, receipt.receiptType)
        assertTrue(receipt.merchantName.contains("Farmacia", ignoreCase = true))
        assertEquals(6.45, receipt.total, 0.01)
        assertEquals(2, receipt.items.size)
        assertTrue(receipt.items.all { it.category == ExpenseCategory.FARMACIA_SALUD })
        assertTrue(receipt.items.none { it.category.isFoodCategory })
    }

    @Test
    fun parses_bar_and_restaurant_receipt_with_restoration_category() {
        val ocr = """
            RESTAURANTE EL TURIA
            Mesa: 4
            Plaza del Ayuntamiento, 8
            16/10/2026 21:40
            2 CAÑA CERVEZA 6,00
            1 PATATAS BRAVAS 6,50
            1 PAELLA VALENCIANA 16,00
            TOTAL 28,50
        """.trimIndent()

        val receipt = SpanishDeterministicParser.parse(ocr)

        assertEquals(ReceiptType.RESTAURANTE_BAR, receipt.receiptType)
        assertEquals(28.50, receipt.total, 0.01)
        assertEquals(3, receipt.items.size)
        assertTrue(receipt.items.all { it.category == ExpenseCategory.RESTAURACION_BARES })
        assertTrue(receipt.items.none { it.category.isFoodCategory })
    }
}
