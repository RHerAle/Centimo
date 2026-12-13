package com.rherale.centimo

import com.rherale.centimo.ai.ReceiptJsonParser
import com.rherale.centimo.ai.SpanishDeterministicParser
import com.rherale.centimo.domain.CategoryRule
import com.rherale.centimo.domain.ExpenseCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SpanishReceiptParsingTest {

    @Test
    fun `parses real Consum 30_17 receipt accurately`() {
        val ocr = """
            consum
            Juntos es cooperativa
            447 - V.Serpis
            Tlf.963890600
            C:0447 03/000001 12.12.2026 15:16 100001
            CANT ARTICULO PVP TOTAL EUROS
            1 PIÑA NAT. RODAJAS 3,33
            1 SALTEAR Y LISTO 2,99
            1 ALCACHOFA TROZ.CON 2,65
            1 PRE SIN CAS.PIEL 5,50
            1 ARROZ PRECOC.CONS 2,00
            2 SALT.CAMPESTRE CON 1,95 3,90
            1 PAN DE QUESO 253G M 3,29
            1 PIZZA BARBACOA CONS 2,50
            1 SALSA SOJA CONSUM 1,20
            6 AGUA CONSUM 1,5L 0,27 1,62
            1 SAL LAVAV.DELTASAL.2 1,19
            NIE Socio-Cliente X0000****
            Total factura: 30,17
            IMPORTE A ABONAR 30,17
            Tarj. Crédito 30,17
            CONSUM, S.COOP.V.
            Avd. Alginet, nº 1
            Silla
        """.trimIndent()

        val receipt = SpanishDeterministicParser.parse(ocr)
        assertEquals("Consum", receipt.merchantName)
        assertEquals("447 - V.Serpis", receipt.storeBranch)
        assertEquals("Valencia", receipt.city)
        assertEquals("2026-12-12", receipt.dateIso)
        assertEquals("15:16", receipt.timeStr)
        assertEquals(30.17, receipt.total, 0.001)
        assertEquals(11, receipt.items.size)
        assertFalse(receipt.needsReview)
        assertEquals(0.0, abs(receipt.discrepancyAmount), 0.02)

        val water = receipt.items.first { "AGUA" in it.rawName }
        assertEquals(6.0, water.quantity, 0.001)
        assertEquals(ExpenseCategory.BEBIDAS, water.category)

        val salt = receipt.items.first { "DELTASAL" in it.rawName }
        assertEquals(ExpenseCategory.LIMPIEZA_HOGAR, salt.category)
    }

    @Test
    fun `parses real Consum 45_25 weighted meat receipt accurately`() {
        val ocr = """
            consum
            447 - V.Serpis
            C:0447 03/000002 07.11.2026 20:18 100002
            CANT ARTICULO PVP TOTAL EUROS
            1 UVA BLANCA S/SEMILL 2,39
            1 CORAZONES ALCACHOFA 3,99
            0,370 OSSO-BUCO DE AÑOJO 6,01
            0,465 SECRETO IB PAPADA 8,83
            1 TAQUITOS ADOBADOS 3,68
            1 PICADA DE VACUNO 4,39
            2 Q.TIERNO PRECO.CONS 3,09 6,18
            1 ARROZ PRECOC.CONS 2,00
            1 SALT.TRAD.CONSUM 1,19
            1 ALCACHOF.TEMPU 250G 1,89
            1 VINAG.BCO CONSUM1L 0,65
            1 T.FRIT.OLIV.CONS.P3 1,33
            6 AGUA CONSUM 1,5L 0,27 1,62
            1 BICARBONATO VE.300G 1,10
            NIE Socio-Cliente X0000****
            Total factura: 45,25
        """.trimIndent()

        val receipt = SpanishDeterministicParser.parse(ocr)
        assertEquals("2026-11-07", receipt.dateIso)
        assertEquals(14, receipt.items.size)
        assertEquals(45.25, receipt.total, 0.001)
        assertFalse(receipt.needsReview)

        val ossobuco = receipt.items.first { "OSSO-BUCO" in it.rawName }
        assertEquals(0.37, ossobuco.quantity, 0.001)
        assertEquals("kg", ossobuco.unit)
        assertEquals(ExpenseCategory.CARNICERIA_PESCADERIA, ossobuco.category)
    }

    @Test
    fun `parses real Mercadona receipt accurately`() {
        val ocr = """
            MERCADONA, S.A.
            A-46103834
            AV BLASCO IBAÑEZ, 81
            46021 VALÈNCIA
            13/11/2026 21:00 OP:0000001
            Descripción P. Unit Imp.(€)
            1 PAPEL HIGIÉNICO 4 CA 3,70
            1 ROLLO COCINA GIGANTE 2,95
            TOTAL (€) 6,65
            TARJETA BANCARIA 6,65
        """.trimIndent()

        val receipt = SpanishDeterministicParser.parse(ocr)
        assertEquals("Mercadona", receipt.merchantName)
        assertEquals("Valencia", receipt.city)
        assertEquals("2026-11-13", receipt.dateIso)
        assertEquals(2, receipt.items.size)
        assertEquals(6.65, receipt.total, 0.001)
        assertFalse(receipt.needsReview)
    }

    @Test
    fun `parses real Carrefour Express multi-line quantity receipt`() {
        val ocr = """
            * CARREFOUR EXPRESS *
            C/ RAMON LLULL, 19 - VALENCIA
            * * * * * PVP IVA INCLUIDO * * * * *
            AGUA 1,5L
            2 x ( 0,48 ) 0,96
            BOREK QUESO
            2 x ( 0,99 ) 1,98
            BOLSA 48X60CM 0,15
            =======================================
            5 ART. TOTAL A PAGAR : 3,09
            06/09/2026 20:53:23
            VERODA EXPRESS S.L.
        """.trimIndent()

        val receipt = SpanishDeterministicParser.parse(ocr)
        assertEquals("Carrefour Express", receipt.merchantName)
        assertEquals("2026-09-06", receipt.dateIso)
        assertEquals(3, receipt.items.size)
        assertEquals(3.09, receipt.total, 0.001)
        assertFalse(receipt.needsReview)
        assertEquals(2.0, receipt.items[0].quantity, 0.001)
        assertEquals(0.48, receipt.items[0].unitPrice ?: 0.0, 0.001)
    }

    @Test
    fun `parses real Lidl receipt with weighted items and Lidl Plus promos`() {
        val ocr = """
            LIDL SUPERMERCADOS S.A.U.
            Avd. Puerto, 189
            46022 Valencia
            NIF A60195278
            EUR
            ALMENDRA NATURAL 2,25 A
            PROMO LIDL PLUS -0,40
            MIX DE FRUTOS SECOS 4,99 B
            CACAHUETE FRITO SAL 0,85 B
            AGUA MINERAL NATURAL 1,56x 2 3,12 B
            PAN BOCADILLO 0,29 A
            CR.BRIOCHE PISTACHO 0,89 B
            EMPANADAS 2,19 B
            PECHUGA ENTERA FAMI. 5,61 B
            0,906 kg x 6,19 EUR/kg
            FILETE LOMO MUY JUG. 4,92 B
            0,660 kg x 7,46 EUR/kg
            PROMO LIDL PLUS -0,77
            TOTAL 23,94
            13/09/2026 14:28:24
        """.trimIndent()

        val receipt = SpanishDeterministicParser.parse(ocr)
        assertEquals("Lidl", receipt.merchantName)
        assertEquals("Valencia", receipt.city)
        assertEquals("2026-09-13", receipt.dateIso)
        assertEquals(23.94, receipt.total, 0.001)
        assertFalse(receipt.needsReview)

        val pechuga = receipt.items.first { "PECHUGA" in it.rawName }
        assertEquals(0.906, pechuga.quantity, 0.001)
        assertEquals("kg", pechuga.unit)
        assertEquals(6.19, pechuga.unitPrice ?: 0.0, 0.001)

        val promos = receipt.items.filter { it.category == ExpenseCategory.DESCUENTOS_PROMOS }
        assertEquals(2, promos.size)
        assertEquals(1.17, receipt.discountTotal, 0.001)
    }

    @Test
    fun `parses real Carnes Varea, El Corte Ingles, and Alcampo receipts`() {
        val carnesOcr = """
            CARNES VAREA, S.L.
            C/EXPLORADOR ANDRES, 39 -VALENCIA
            Simpl.:TE1T/000.001 12/11/2026 20:12:54
            CANT DESCRIPCION PRECIO IMPORTE
            0,3 ENTRECOT VACA MADU 47,85 14,36
            0,45 CACHOPO 26,85 12,22
            0,12 BURGER M. LA PICAN 18,35 2,22
            SUBTOTAL : 28,79€
            NO DE PRODUCTOS:3 TOTAL : 28,80€
            BONO COMERCIO 28,80€
        """.trimIndent()

        val carnes = SpanishDeterministicParser.parse(carnesOcr)
        assertEquals("Carnes Varea", carnes.merchantName)
        assertEquals(3, carnes.items.size)
        assertEquals(28.80, carnes.total, 0.001)
        assertFalse(carnes.needsReview)

        val eciOcr = """
            El Corte Inglés
            Dom. Soc.: Hermosilla, 112, 28009 - Madrid
            PINTOR SOROLLA - VALENCIA
            C/ PINTOR SOROLLA 26
            Fecha Hora
            23/sep/26 20:30
            Descripción Cantidad Importe
            SOUQUETS HILO ESCOCI 1 C 14,95
            Dpto:0409 Codigo: 8413731103742-115
            SUBTOTAL 14,95
            TOTAL COMPRA € 14,95
        """.trimIndent()

        val eci = SpanishDeterministicParser.parse(eciOcr)
        assertEquals("El Corte Inglés", eci.merchantName)
        assertEquals("2026-09-23", eci.dateIso)
        assertEquals(1, eci.items.size)
        assertEquals(14.95, eci.total, 0.001)
        assertFalse(eci.needsReview)

        val alcampoOcr = """
            ALCAMPO ALBORAYA
            FACTURA SIMPLIFICADA
            CERVEZA AMSTEL 1,00 A
            CUBITOS HIELO ,89 B
            20 VASOS CARTON 1,50 A
            CERVEZA AMSTEL 1,00 A
            CERVEZA AMSTEL 1,00 A
            CERVEZA AMSTEL 1,00 A
            €* TOT 6,39
            ESTABLECIMIENTO: ALCAMPO ALBORAYA
            LOCALIDAD: 46128 ALBORAYA
            FECHA - HORA: 12/09/26 - 13:02
            C/SANTIAGO DE COMPOSTELA SUR S/N 28029
        """.trimIndent()

        val alcampo = SpanishDeterministicParser.parse(alcampoOcr)
        assertEquals("Alcampo", alcampo.merchantName)
        assertEquals("Alboraya", alcampo.city)
        assertEquals("2026-09-12", alcampo.dateIso)
        assertEquals(6, alcampo.items.size)
        assertEquals(6.39, alcampo.total, 0.001)
        assertFalse(alcampo.needsReview)
    }

    @Test
    fun `json parser strips markdown fences, applies user category rules, and detects discrepancy`() {
        val llmOutput = """
            ```json
            {
              "merchantName": "Consum",
              "storeBranch": "447 - V.Serpis",
              "storeAddress": "Avd. Alginet, 1",
              "city": "Silla",
              "receiptType": "SUPERMERCADO",
              "dateIso": "12/12/2026",
              "timeStr": "15:16",
              "paymentMethod": "Tarjeta",
              "total": 10.00,
              "items": [
                {
                  "rawName": "PIZZA BARBACOA CONS",
                  "normalizedName": "Pizza barbacoa Consum",
                  "category": "DESPENSA_PASTA",
                  "quantity": 1,
                  "unit": "ud",
                  "totalPrice": 2.50
                }
              ]
            }
            ```
        """.trimIndent()

        val rules = listOf(
            CategoryRule(
                normalizedPattern = "PIZZA BARBACOA",
                category = ExpenseCategory.PLATOS_PREPARADOS
            )
        )

        val receipt = ReceiptJsonParser.parse(
            jsonText = llmOutput,
            rawOcrText = "447 - V.Serpis\nCONSUM",
            imagePath = "/tmp/test.jpg",
            imageSha256 = "abc123",
            analysisEngine = "gemma-4-e4b-texto",
            categoryRules = rules
        )

        assertEquals("Consum", receipt.merchantName)
        assertEquals("Valencia", receipt.city)
        assertEquals("2026-12-12", receipt.dateIso)
        assertEquals(ExpenseCategory.PLATOS_PREPARADOS, receipt.items.first().category)
        assertTrue(receipt.needsReview)
        assertEquals(7.50, receipt.discrepancyAmount, 0.01)
    }
}
