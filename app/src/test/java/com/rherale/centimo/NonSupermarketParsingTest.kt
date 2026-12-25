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

    @Test
    fun parses_hospitality_cant_desc_pvp_importe_and_ignores_service_noise() {
        val ocr = """
            CERVECERIA LA PLAZA
            C/ Mayor, 12
            46001 Valencia
            CUENTA PROFORMA
            CAMARERO: JUAN
            MESA: 7
            COMENSALES: 2
            COMANDA: 1042
            SERVICIO: TERRAZA
            18/10/2026 13:45
            CANT DESC PVP IMPORTE
            2 CAÑA 2,50 5,00
            1 VINO DE MESA 3,00 3,00
            1 SERVICIO PAN 1,50 1,50
            1 BRAVAS 5,50 5,50
            TOTAL 15,00
            TARJETA
        """.trimIndent()

        val receipt = SpanishDeterministicParser.parse(ocr)

        assertEquals(ReceiptType.RESTAURANTE_BAR, receipt.receiptType)
        assertEquals("Cerveceria la Plaza", receipt.merchantName)
        assertEquals(15.00, receipt.total, 0.01)
        assertFalse(receipt.needsReview)
        assertEquals(4, receipt.items.size)
        assertEquals(2.0, receipt.items[0].quantity, 0.01)
        assertEquals(2.50, receipt.items[0].unitPrice!!, 0.01)
        assertEquals(5.00, receipt.items[0].totalPrice, 0.01)
        assertTrue(receipt.items.all { it.category == ExpenseCategory.RESTAURACION_BARES })
    }

    @Test
    fun detects_extended_spanish_hospitality_keywords_accent_insensitively() {
        val keywords = listOf(
            "BAR EL RINCON",
            "CAFETERÍA CENTRAL",
            "MESÓN DEL SUR",
            "ASADOR CASTELLANO",
            "PIZZERÍA NAPOLI",
            "HAMBURGUESERÍA PRIME",
            "GASTROBAR NORTE",
            "DONER KEBAB EXPRESS",
            "SUSHI BAR TOKYO",
            "HELADERÍA ARTESANAL",
            "CHURRERÍA SANTA ANA",
            "TABERNA DEL PUERTO",
            "TAPAS DEL CARMEN"
        )
        for (name in keywords) {
            val ocr = "$name\n20/10/2026 20:00\n1 CONSUMICION 4,00\nTOTAL 4,00"
            val r = SpanishDeterministicParser.parse(ocr)
            assertEquals("Expected RESTAURANTE_BAR for '$name'", ReceiptType.RESTAURANTE_BAR, r.receiptType)
            assertEquals("Expected RESTAURACION_BARES for '$name'", ExpenseCategory.RESTAURACION_BARES, r.items.single().category)
        }
    }
}
