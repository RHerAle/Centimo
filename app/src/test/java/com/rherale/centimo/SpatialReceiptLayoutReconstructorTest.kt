package com.rherale.centimo

import com.rherale.centimo.ai.OcrBox
import com.rherale.centimo.ai.SpatialReceiptLayoutReconstructor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpatialReceiptLayoutReconstructorTest {

    @Test
    fun `clusters slightly tilted row boxes and separates columns`() {
        val boxes = listOf(
            OcrBox("1 PIÑA NAT. RODAJAS", left = 40, top = 200, right = 420, bottom = 232),
            OcrBox("3,33", left = 780, top = 206, right = 860, bottom = 238),
            OcrBox("2 SALT.CAMPESTRE CON", left = 42, top = 250, right = 450, bottom = 282),
            OcrBox("1,95", left = 620, top = 253, right = 695, bottom = 285),
            OcrBox("3,90", left = 780, top = 255, right = 860, bottom = 287)
        )

        val result = SpatialReceiptLayoutReconstructor.reconstruct(boxes)
        val lines = result.lines()

        assertEquals(2, lines.size)
        assertTrue(lines[0].startsWith("1 PIÑA NAT. RODAJAS"))
        assertTrue(lines[0].endsWith("3,33"))
        assertTrue(lines[0].contains("   "))
        assertEquals("2 SALT.CAMPESTRE CON", lines[1].substringBefore("   ").trim())
        assertTrue(lines[1].contains("1,95"))
        assertTrue(lines[1].endsWith("3,90"))
    }

    @Test
    fun `empty boxes returns empty string`() {
        assertEquals("", SpatialReceiptLayoutReconstructor.reconstruct(emptyList()))
    }
}
