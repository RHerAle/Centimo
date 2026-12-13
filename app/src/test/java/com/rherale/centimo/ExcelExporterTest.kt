package com.rherale.centimo

import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ReceiptItem
import com.rherale.centimo.domain.ReceiptType
import com.rherale.centimo.export.ExcelExporter
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipFile

class ExcelExporterTest {

    @Test
    fun `exports valid multi-sheet xlsx workbook with xml escaping and formulas`() {
        val receipts = listOf(
            Receipt(
                id = 1L,
                merchantName = "Consum",
                storeBranch = "447 - V.Serpis",
                storeAddress = "C/ Serpis (Tienda 447)",
                city = "Valencia",
                receiptType = ReceiptType.SUPERMERCADO,
                dateIso = "2026-12-12",
                timeStr = "15:16",
                paymentMethod = "Tarjeta (Mastercard)",
                subtotal = 27.92,
                taxTotal = 2.25,
                discountTotal = 0.0,
                total = 30.17,
                analysisEngine = "gemma-4-e4b-texto",
                drivePhotoLink = "https://drive.google.com/file/d/example1/view",
                items = listOf(
                    ReceiptItem(
                        rawName = "UVA BLANCA S/SEMILL",
                        normalizedName = "Uva blanca sin semillas",
                        category = ExpenseCategory.FRUTAS_VERDURAS,
                        quantity = 1.0,
                        unit = "ud",
                        unitPrice = 2.39,
                        totalPrice = 2.39,
                        ivaPercent = 4.0
                    ),
                    ReceiptItem(
                        rawName = "RAVI.COST/BARB RANA & QUESO",
                        normalizedName = "Ravioli costilla/barbacoa & queso",
                        category = ExpenseCategory.PLATOS_PREPARADOS,
                        quantity = 1.0,
                        unit = "ud",
                        unitPrice = 2.99,
                        totalPrice = 2.99,
                        ivaPercent = 10.0
                    ),
                    ReceiptItem(
                        rawName = "AGUA CONSUM 1,5L",
                        normalizedName = "Agua mineral Consum 1,5L",
                        category = ExpenseCategory.BEBIDAS,
                        quantity = 6.0,
                        unit = "ud",
                        unitPrice = 0.27,
                        totalPrice = 1.62,
                        ivaPercent = 10.0
                    ),
                    ReceiptItem(
                        rawName = "RESTO COMPRA",
                        normalizedName = "Resto compra <test>",
                        category = ExpenseCategory.DESPENSA_PASTA,
                        quantity = 1.0,
                        unit = "ud",
                        unitPrice = 23.17,
                        totalPrice = 23.17,
                        ivaPercent = 10.0
                    )
                )
            ),
            Receipt(
                id = 2L,
                merchantName = "Lidl",
                storeBranch = "Avd. Puerto, 189",
                storeAddress = "Avd. Puerto, 189, 46022",
                city = "Valencia",
                receiptType = ReceiptType.SUPERMERCADO,
                dateIso = "2026-09-13",
                timeStr = "14:28",
                paymentMethod = "Tarjeta (Mastercard)",
                subtotal = 21.88,
                taxTotal = 2.06,
                discountTotal = 1.17,
                total = 23.94,
                analysisEngine = "gemma-4-e4b-vision",
                items = listOf(
                    ReceiptItem(
                        rawName = "PECHUGA ENTERA FAMI.",
                        normalizedName = "Pechuga de pollo entera familiar",
                        category = ExpenseCategory.CARNICERIA_PESCADERIA,
                        quantity = 0.906,
                        unit = "kg",
                        unitPrice = 6.19,
                        totalPrice = 5.61,
                        ivaPercent = 10.0
                    ),
                    ReceiptItem(
                        rawName = "AGUA MINERAL 1,5L",
                        normalizedName = "Agua mineral 1,5L",
                        category = ExpenseCategory.BEBIDAS,
                        quantity = 6.0,
                        unit = "ud",
                        unitPrice = 0.22,
                        totalPrice = 1.32,
                        ivaPercent = 10.0
                    ),
                    ReceiptItem(
                        rawName = "PROMO LIDL PLUS",
                        normalizedName = "Descuento Lidl Plus",
                        category = ExpenseCategory.DESCUENTOS_PROMOS,
                        quantity = 1.0,
                        unit = "ud",
                        unitPrice = -1.17,
                        discount = 1.17,
                        totalPrice = -1.17
                    )
                )
            )
        )

        val outDir = File("build/test-outputs").apply { mkdirs() }
        val outFile = File(outDir, "test_gastos.xlsx")
        FileOutputStream(outFile).use { fos ->
            ExcelExporter.writeWorkbook(receipts, fos)
        }

        assertTrue(outFile.exists() && outFile.length() > 3000)

        ZipFile(outFile).use { zip ->
            val names = zip.entries().asSequence().map { it.name }.toSet()
            assertTrue("[Content_Types].xml" in names)
            assertTrue("xl/workbook.xml" in names)
            assertTrue("xl/styles.xml" in names)
            assertTrue("xl/worksheets/sheet1.xml" in names)
            assertTrue("xl/worksheets/sheet2.xml" in names)
            assertTrue("xl/worksheets/sheet3.xml" in names)
            assertTrue("xl/worksheets/sheet4.xml" in names)
            assertTrue("xl/worksheets/sheet5.xml" in names)
            assertTrue("xl/worksheets/sheet6.xml" in names)

            val workbookXml = zip.getInputStream(zip.getEntry("xl/workbook.xml")).bufferedReader().readText()
            assertTrue("Resumen" in workbookXml)
            assertTrue("Facturas" in workbookXml)
            assertTrue("Detalle_Productos" in workbookXml)
            assertTrue("Ubicaciones" in workbookXml)
            assertTrue("Nutricion_Cesta" in workbookXml)
            assertTrue("Comparador_Precios" in workbookXml)

            val sheet1 = zip.getInputStream(zip.getEntry("xl/worksheets/sheet1.xml")).bufferedReader().readText()
            assertTrue("SUMIF(Facturas!\$C\$2:\$C\$" in sheet1)
            assertTrue("SUMIF(Facturas!\$E\$2:\$E\$" in sheet1)
            assertTrue("COUNTIF(Facturas!\$C\$2:\$C\$" in sheet1)
            assertTrue("Nota Media (0-100)" in sheet1)

            val sheet2 = zip.getInputStream(zip.getEntry("xl/worksheets/sheet2.xml")).bufferedReader().readText()
            assertTrue("Mes (YYYY-MM)" in sheet2)
            assertTrue("""t="str"""" in sheet2)
            assertTrue("""HYPERLINK(&quot;https://drive.google.com/file/d/example1/view&quot;,&quot;Ver foto&quot;)""" in sheet2)

            val sheet3 = zip.getInputStream(zip.getEntry("xl/worksheets/sheet3.xml")).bufferedReader().readText()
            assertTrue("&amp;" in sheet3)
            assertTrue("&lt;test&gt;" in sheet3)

            val sheet5 = zip.getInputStream(zip.getEntry("xl/worksheets/sheet5.xml")).bufferedReader().readText()
            assertTrue("AVERAGE(E2:E" in sheet5)

            val sheet6 = zip.getInputStream(zip.getEntry("xl/worksheets/sheet6.xml")).bufferedReader().readText()
            assertTrue("Súper Más Barato" in sheet6)
            assertTrue("Lidl" in sheet6)
            assertTrue("SUM(J2:J" in sheet6)
        }
    }
}
