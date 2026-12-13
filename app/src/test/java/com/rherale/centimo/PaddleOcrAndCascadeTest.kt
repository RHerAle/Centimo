package com.rherale.centimo

import com.rherale.centimo.ai.PaddleOcrEngine
import com.rherale.centimo.ai.ReceiptAnalysisCoordinator
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ReceiptItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PaddleOcrAndCascadeTest {

    @Test
    fun `bundled latin_dict matches rec_latin onnx 504 output classes`() {
        val dictFile = File("src/main/assets/paddleocr/latin_dict.txt")
        assertTrue("latin_dict.txt debe existir en assets/paddleocr", dictFile.exists())
        val lines = dictFile.readLines(Charsets.UTF_8)
        val table = PaddleOcrEngine.loadLatinCharTable(lines)
        assertEquals(504, table.size)
        assertEquals("", table[0]) // CTC blank
        assertEquals(" ", table.last()) // trailing space char
        assertTrue("€" in table)
        assertTrue("ñ" in table)
        assertTrue("á" in table)
    }

    @Test
    fun `ctcDecode collapses duplicates skips blanks and preserves spaces`() {
        val table = PaddleOcrEngine.loadLatinCharTable(listOf("F", "U", "E", "T", "2", ",", "5", "0", "€"))
        val numClasses = table.size // 0=blank, 1=F, 2=U, 3=E, 4=T, 5=2, 6=,, 7=5, 8=0, 9=€, 10=' '
        fun stepFor(idx: Int): FloatArray = FloatArray(numClasses) { if (it == idx) 0.96f else 0.004f }

        // "F F blank U E E T ' ' 2 , 5 0 €" -> "FUET 2,50€"
        val sequence = arrayOf(
            stepFor(1), stepFor(1), stepFor(0), stepFor(2),
            stepFor(3), stepFor(3), stepFor(4), stepFor(10),
            stepFor(5), stepFor(6), stepFor(7), stepFor(8), stepFor(9)
        )
        val decoded = PaddleOcrEngine.ctcDecode(sequence, table)
        assertEquals("FUET 2,50€", decoded.text)
        assertTrue("Confidence should be high: ${decoded.confidence}", decoded.confidence > 0.90f)
    }

    @Test
    fun `extractBoxesFromProbMap detects text rows and filters tiny noise`() {
        val w = 64
        val h = 64
        val prob = FloatArray(w * h)

        // Row 1: x in 6..40, y in 10..15 (high probability)
        for (y in 10..15) for (x in 6..40) prob[y * w + x] = 0.85f
        // Row 2: x in 8..36, y in 34..39
        for (y in 34..39) for (x in 8..36) prob[y * w + x] = 0.82f
        // Tiny 2x2 noise speck (should be filtered out)
        prob[55 * w + 55] = 0.9f
        prob[55 * w + 56] = 0.9f

        val boxes = PaddleOcrEngine.extractBoxesFromProbMap(
            probMap = prob,
            mapW = w,
            mapH = h,
            origW = 640,
            origH = 640
        )
        assertEquals(2, boxes.size)
        assertTrue("Row 1 should come before Row 2", boxes[0].top < boxes[1].top)
        assertTrue("Unclip expansion should cover full scaled row width", boxes[0].right - boxes[0].left > 340)
    }

    @Test
    fun `cascade selects PaddleOCR when it resolves ML Kit discrepancy`() {
        val sampleItem = ReceiptItem(
            rawName = "1 FUET ESPETEC",
            normalizedName = "Fuet espetec extra",
            category = ExpenseCategory.CARNICERIA_PESCADERIA,
            totalPrice = 2.50
        )
        val mlKitBad = Receipt(
            merchantName = "Mercadona",
            total = 10.00,
            needsReview = true,
            discrepancyAmount = 7.50,
            items = listOf(sampleItem)
        )
        val paddleGood = Receipt(
            merchantName = "Mercadona",
            total = 10.00,
            needsReview = false,
            discrepancyAmount = 0.0,
            items = listOf(sampleItem, sampleItem.copy(totalPrice = 7.50))
        )
        assertTrue(ReceiptAnalysisCoordinator.isSecondaryOcrBetter(mlKitBad, paddleGood))
        assertFalse(ReceiptAnalysisCoordinator.isSecondaryOcrBetter(paddleGood, mlKitBad))
    }

    @Test
    fun `cascade rejects garbled PaddleOCR text even if it reconciles total`() {
        val cleanMlKit = Receipt(
            merchantName = "Consum",
            total = 12.13,
            needsReview = true,
            discrepancyAmount = 1.50,
            items = listOf(
                ReceiptItem(
                    rawName = "1 PIZZA BARBACOA CONS",
                    normalizedName = "Pizza barbacoa",
                    category = ExpenseCategory.PLATOS_PREPARADOS,
                    totalPrice = 3.99
                ),
                ReceiptItem(
                    rawName = "1 OREJA PRECOCINADA",
                    normalizedName = "Oreja precocinada",
                    category = ExpenseCategory.PLATOS_PREPARADOS,
                    totalPrice = 4.60
                )
            )
        )
        val garbledPaddle = Receipt(
            merchantName = "Consum",
            total = 12.13,
            needsReview = false,
            discrepancyAmount = 0.0,
            items = listOf(
                ReceiptItem(
                    rawName = "1 PTZEABARBACOAONS",
                    normalizedName = "Ptzeabarbacoaons",
                    category = ExpenseCategory.DESPENSA_PASTA,
                    totalPrice = 3.99
                ),
                ReceiptItem(
                    rawName = "1 OREJA PRECCCINADA",
                    normalizedName = "Oreja precccinada",
                    category = ExpenseCategory.DESPENSA_PASTA,
                    totalPrice = 4.60
                )
            )
        )
        assertTrue(ReceiptAnalysisCoordinator.hasSuspiciousOcrGibberish(garbledPaddle))
        assertFalse(ReceiptAnalysisCoordinator.isSecondaryOcrBetter(cleanMlKit, garbledPaddle))
    }
}
