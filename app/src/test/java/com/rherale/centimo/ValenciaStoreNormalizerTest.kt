package com.rherale.centimo

import com.rherale.centimo.domain.ReceiptType
import com.rherale.centimo.domain.ValenciaStoreNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ValenciaStoreNormalizerTest {

    @Test
    fun `consum ignores Silla corporate HQ and preserves Serpis branch`() {
        val ocr = """
            consum
            Juntos es cooperativa
            447 - V.Serpis
            Tlf.963890600
            CONSUM, S.COOP.V.
            Avd. Alginet, nº 1
            Silla
            N.I.F.F46078986
        """.trimIndent()

        val info = ValenciaStoreNormalizer.normalize("CONSUM", "447 - V.Serpis", "Avd. Alginet, nº 1", "Silla", ocr)
        assertEquals("Consum", info.merchantName)
        assertEquals("447 - V.Serpis", info.storeBranch)
        assertFalse(info.storeAddress.contains("Alginet", ignoreCase = true))
        assertFalse(info.city.contains("Silla", ignoreCase = true))
        assertEquals("Valencia", info.city)
    }

    @Test
    fun `el corte ingles ignores Madrid HQ and keeps Pintor Sorolla Valencia`() {
        val ocr = """
            El Corte Inglés
            EL CORTE INGLES, S. A.
            N.I.F. A-28017895 / Dom. Soc.: Hermosilla, 112, 28009 - Madrid
            PINTOR SOROLLA - VALENCIA
            C/ PINTOR SOROLLA 26
            SOUQUETS HILO ESCOCI 1 C 14,95
        """.trimIndent()

        val info = ValenciaStoreNormalizer.normalize(null, null, "Hermosilla, 112", "Madrid", ocr)
        assertEquals("El Corte Inglés", info.merchantName)
        assertFalse(info.storeAddress.contains("Hermosilla", ignoreCase = true))
        assertFalse(info.city.contains("Madrid", ignoreCase = true))
        assertEquals("Valencia", info.city)
        assertEquals(ReceiptType.TIENDA_ROPA, info.receiptType)
    }

    @Test
    fun `alcampo ignores Madrid HQ and extracts Alboraya`() {
        val ocr = """
            ALCAMPO ALBORAYA
            FACTURA SIMPLIFICADA
            ESTABLECIMIENTO: ALCAMPO ALBORAYA
            LOCALIDAD: 46128 ALBORAYA
            ALCAMPO SA CIF A28581882 TLF 963556666
            C/SANTIAGO DE COMPOSTELA SUR S/N 28029
        """.trimIndent()

        val info = ValenciaStoreNormalizer.normalize(
            "ALCAMPO",
            null,
            "C/SANTIAGO DE COMPOSTELA SUR S/N 28029",
            "Madrid",
            ocr
        )
        assertEquals("Alcampo", info.merchantName)
        assertEquals("Alboraya", info.city)
        assertFalse(info.storeAddress.contains("Santiago", ignoreCase = true))
    }

    @Test
    fun `carrefour express uses Carrefour Express instead of Veroda franchisee`() {
        val ocr = """
            * CARREFOUR EXPRESS *
            C/ RAMON LLULL, 19 - VALENCIA
            VERODA EXPRESS S.L.
            NIF B21985361
        """.trimIndent()

        val info = ValenciaStoreNormalizer.normalize("VERODA EXPRESS S.L.", null, null, null, ocr)
        assertEquals("Carrefour Express", info.merchantName)
        assertEquals("Valencia", info.city)
        assertFalse(info.storeAddress.contains("Veroda", ignoreCase = true))
    }

    @Test
    fun `mercadona normalizes Blasco Ibanez and Valencia spelling`() {
        val ocr = """
            MERCADONA, S.A.
            A-46103834
            AV BLASCO IBAÑEZ, 81
            46021 VALÈNCIA
        """.trimIndent()

        val info = ValenciaStoreNormalizer.normalize(null, null, null, null, ocr)
        assertEquals("Mercadona", info.merchantName)
        assertEquals("Valencia", info.city)
    }

    @Test
    fun `carnes varea classifies as carniceria mercado`() {
        val ocr = """
            CARNES VAREA, S.L.
            C/EXPLORADOR ANDRES, 39 -VALENCIA
            TELF.: 963724406
        """.trimIndent()

        val info = ValenciaStoreNormalizer.normalize(null, null, null, null, ocr)
        assertEquals("Carnes Varea", info.merchantName)
        assertEquals(ReceiptType.CARNICERIA_MERCADO, info.receiptType)
        assertEquals("Valencia", info.city)
    }
}
