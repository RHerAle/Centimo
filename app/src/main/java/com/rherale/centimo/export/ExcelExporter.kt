package com.rherale.centimo.export

import com.rherale.centimo.analytics.PriceIntelligenceEngine
import com.rherale.centimo.domain.DietWindow
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.NutritionKeys
import com.rherale.centimo.domain.ProductNutrition
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ReceiptItem
import com.rherale.centimo.nutrition.DietAnalyzer
import com.rherale.centimo.nutrition.FreshFoodNutritionCatalog
import java.io.OutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Generador OOXML (.xlsx) Pro puro en Kotlin con 6 hojas:
 *  1. Resumen (KPIs financieros + KPIs nutricionales + tablas dinámicas con fórmulas SUMIF/COUNTIF)
 *  2. Facturas (listado completo con columna Mes y =HYPERLINK(...) a Google Drive)
 *  3. Detalle_Productos (desglose por línea normalizada y categoría con columna Mes)
 *  4. Ubicaciones (agrupación física por tienda y dirección)
 *  5. Nutricion_Cesta (nota tipo Yuka 0-100 con semáforo, Nutri-Score, NOVA y fila PROMEDIO)
 *  6. Comparador_Precios (mínimo, máximo, medio, comercio más barato e inflación personal)
 */
object ExcelExporter {

    private const val STYLE_DEFAULT = 0
    private const val STYLE_HEADER = 1
    private const val STYLE_TITLE = 2
    private const val STYLE_TEXT = 3
    private const val STYLE_EUR = 4
    private const val STYLE_QTY = 5
    private const val STYLE_PCT = 6
    private const val STYLE_ZEBRA_TEXT = 7
    private const val STYLE_ZEBRA_EUR = 8
    private const val STYLE_ZEBRA_QTY = 9
    private const val STYLE_ZEBRA_PCT = 10
    private const val STYLE_TOTAL_TEXT = 11
    private const val STYLE_TOTAL_EUR = 12
    private const val STYLE_SECTION = 13
    private const val STYLE_TOTAL_QTY = 14
    private const val STYLE_SCORE_EXCELLENT = 15
    private const val STYLE_SCORE_GOOD = 16
    private const val STYLE_SCORE_MEDIOCRE = 17
    private const val STYLE_SCORE_BAD = 18
    private const val STYLE_PCT_EXCELLENT = 19
    private const val STYLE_PCT_MEDIOCRE = 20
    private const val STYLE_PCT_BAD = 21

    private sealed interface CellValue {
        data class Text(val v: String, val style: Int) : CellValue
        data class Num(val v: Double, val style: Int) : CellValue
        data class Formula(
            val expr: String,
            val cached: Double = 0.0,
            val style: Int,
            val cachedText: String? = null
        ) : CellValue
    }

    private data class SheetSpec(
        val name: String,
        val rows: List<List<CellValue>>,
        val colWidths: List<Int>,
        val freezeTopRow: Boolean = false,
        val autoFilterRef: String? = null
    )

    fun writeWorkbook(
        receipts: List<Receipt>,
        out: OutputStream,
        nutritionByKey: Map<String, ProductNutrition> = emptyMap()
    ) {
        val sheets = listOf(
            buildSummarySheet(receipts, nutritionByKey),
            buildReceiptsSheet(receipts),
            buildItemsSheet(receipts),
            buildLocationsSheet(receipts),
            buildNutritionSheet(receipts, nutritionByKey),
            buildPriceComparisonSheet(receipts)
        )

        ZipOutputStream(out).use { zip ->
            writeZipEntry(zip, "[Content_Types].xml", contentTypesXml(sheets.size))
            writeZipEntry(zip, "_rels/.rels", rootRelsXml())
            writeZipEntry(zip, "xl/workbook.xml", workbookXml(sheets))
            writeZipEntry(zip, "xl/_rels/workbook.xml.rels", workbookRelsXml(sheets.size))
            writeZipEntry(zip, "xl/styles.xml", stylesXml())
            sheets.forEachIndexed { idx, spec ->
                writeZipEntry(zip, "xl/worksheets/sheet${idx + 1}.xml", sheetXml(spec))
            }
        }
    }

    /**
     * Referencias exactas tras añadir la columna Mes (C) a Facturas y Detalle_Productos:
     *  - Facturas: Mes = $C$, Supermercado = $E$, Descuentos = $M$, Total = $N$
     *  - Detalle_Productos: Categoría = $I$, Total Línea = $O$
     */
    private fun buildSummarySheet(
        receipts: List<Receipt>,
        nutritionByKey: Map<String, ProductNutrition>
    ): SheetSpec {
        val allItems = receipts.flatMap { it.items }
        val totalSpent = round2(receipts.sumOf { it.total })
        val totalDiscounts = round2(receipts.sumOf { it.discountTotal })
        val avgBasket = if (receipts.isNotEmpty()) round2(totalSpent / receipts.size) else 0.0
        val receiptLastRow = max(2, receipts.size + 1)
        val itemLastRow = max(2, allItems.size + 1)
        val hasItems = allItems.isNotEmpty()
        val hasReceipts = receipts.isNotEmpty()
        val dietSummary = DietAnalyzer.analyze(
            receipts = receipts,
            nutritionByKey = nutritionByKey,
            window = DietWindow.DAYS_30,
            excludeSharedHousehold = true
        )

        val rows = mutableListOf<List<CellValue>>()
        rows += listOf(CellValue.Text("Céntimo · Resumen de Gastos y Nutrición", STYLE_TITLE))
        rows.add(emptyList())

        // Bloque 1: KPIs Financieros (filas 3-4)
        rows += listOf(
            CellValue.Text("Total Gastado (€)", STYLE_HEADER),
            CellValue.Text("Total Facturas", STYLE_HEADER),
            CellValue.Text("Ticket Medio (€)", STYLE_HEADER),
            CellValue.Text("Total Productos", STYLE_HEADER),
            CellValue.Text("Descuentos (€)", STYLE_HEADER)
        )
        rows += listOf(
            if (hasReceipts) CellValue.Formula("SUM(Facturas!N2:N$receiptLastRow)", totalSpent, STYLE_TOTAL_EUR)
            else CellValue.Num(0.0, STYLE_TOTAL_EUR),
            if (hasReceipts) CellValue.Formula("COUNTA(Facturas!A2:A$receiptLastRow)", receipts.size.toDouble(), STYLE_TOTAL_QTY)
            else CellValue.Num(0.0, STYLE_TOTAL_QTY),
            if (hasReceipts) CellValue.Formula("IF(B4=0,0,A4/B4)", avgBasket, STYLE_TOTAL_EUR)
            else CellValue.Num(0.0, STYLE_TOTAL_EUR),
            if (hasItems) CellValue.Formula("COUNTA(Detalle_Productos!A2:A$itemLastRow)", allItems.size.toDouble(), STYLE_TOTAL_QTY)
            else CellValue.Num(0.0, STYLE_TOTAL_QTY),
            if (hasReceipts) CellValue.Formula("SUM(Facturas!M2:M$receiptLastRow)", totalDiscounts, STYLE_TOTAL_EUR)
            else CellValue.Num(0.0, STYLE_TOTAL_EUR)
        )
        rows.add(emptyList())

        // Bloque 2: KPIs Nutricionales (filas 6-8)
        rows += listOf(
            CellValue.Text("Salud de la Cesta (30 días)", STYLE_SECTION),
            CellValue.Text("", STYLE_SECTION),
            CellValue.Text("", STYLE_SECTION),
            CellValue.Text("", STYLE_SECTION)
        )
        rows += listOf(
            CellValue.Text("Nota Media (0-100)", STYLE_HEADER),
            CellValue.Text("Alimentos Evaluados", STYLE_HEADER),
            CellValue.Text("% Frescos (NOVA 1)", STYLE_HEADER),
            CellValue.Text("% Ultraprocesados (NOVA 4)", STYLE_HEADER)
        )
        val avgNut = dietSummary.averageScore
        rows += listOf(
            if (avgNut != null) CellValue.Num(avgNut.toDouble(), scoreStyle(avgNut)) else CellValue.Text("N/D", STYLE_TEXT),
            CellValue.Num(dietSummary.evaluatedItemsCount.toDouble(), STYLE_QTY),
            CellValue.Num(dietSummary.nova1Pct / 100.0, STYLE_PCT),
            CellValue.Num(dietSummary.nova4Pct / 100.0, STYLE_PCT)
        )
        rows.add(emptyList())

        // Bloque 3: Gasto por Categoría
        rows += listOf(
            CellValue.Text("Gasto por Categoría", STYLE_SECTION),
            CellValue.Text("", STYLE_SECTION),
            CellValue.Text("", STYLE_SECTION),
            CellValue.Text("", STYLE_SECTION)
        )
        rows += listOf(
            CellValue.Text("Categoría", STYLE_HEADER),
            CellValue.Text("Nº Líneas", STYLE_HEADER),
            CellValue.Text("Total (€)", STYLE_HEADER),
            CellValue.Text("% del Gasto", STYLE_HEADER)
        )
        val catStartRow = rows.size + 1
        val catEndRow = catStartRow + ExpenseCategory.entries.size - 1
        val catTotalRow = catEndRow + 1
        val itemsCatSum = allItems.sumOf { it.totalPrice }.takeIf { it > 0.0 } ?: 1.0

        ExpenseCategory.entries.forEachIndexed { idx, cat ->
            val rNum = catStartRow + idx
            val catItems = allItems.filter { it.category == cat }
            val catSum = round2(catItems.sumOf { it.totalPrice })
            val zebra = idx % 2 == 1
            val sTxt = if (zebra) STYLE_ZEBRA_TEXT else STYLE_TEXT
            val sQty = if (zebra) STYLE_ZEBRA_QTY else STYLE_QTY
            val sEur = if (zebra) STYLE_ZEBRA_EUR else STYLE_EUR
            val sPct = if (zebra) STYLE_ZEBRA_PCT else STYLE_PCT

            rows += listOf(
                CellValue.Text(cat.displayName, sTxt),
                if (hasItems) CellValue.Formula("COUNTIF(Detalle_Productos!\$I\$2:\$I\$$itemLastRow,A$rNum)", catItems.size.toDouble(), sQty)
                else CellValue.Num(0.0, sQty),
                if (hasItems) CellValue.Formula("SUMIF(Detalle_Productos!\$I\$2:\$I\$$itemLastRow,A$rNum,Detalle_Productos!\$O\$2:\$O\$$itemLastRow)", catSum, sEur)
                else CellValue.Num(0.0, sEur),
                if (hasItems) CellValue.Formula("IF(\$C\$$catTotalRow=0,0,C$rNum/\$C\$$catTotalRow)", catSum / itemsCatSum, sPct)
                else CellValue.Num(0.0, sPct)
            )
        }
        rows += listOf(
            CellValue.Text("TOTAL CATEGORÍAS", STYLE_TOTAL_TEXT),
            CellValue.Formula("SUM(B$catStartRow:B$catEndRow)", allItems.size.toDouble(), STYLE_TOTAL_QTY),
            CellValue.Formula("SUM(C$catStartRow:C$catEndRow)", round2(allItems.sumOf { it.totalPrice }), STYLE_TOTAL_EUR),
            CellValue.Formula("SUM(D$catStartRow:D$catEndRow)", if (allItems.isNotEmpty()) 1.0 else 0.0, STYLE_PCT)
        )
        rows.add(emptyList())

        // Bloque 4: Gasto por Mes (Fórmulas vivas COUNTIF/SUMIF)
        rows += listOf(
            CellValue.Text("Gasto por Mes", STYLE_SECTION),
            CellValue.Text("", STYLE_SECTION),
            CellValue.Text("", STYLE_SECTION),
            CellValue.Text("", STYLE_SECTION)
        )
        rows += listOf(
            CellValue.Text("Mes (YYYY-MM)", STYLE_HEADER),
            CellValue.Text("Tickets", STYLE_HEADER),
            CellValue.Text("Total (€)", STYLE_HEADER),
            CellValue.Text("Ticket Medio (€)", STYLE_HEADER)
        )
        val byMonth = receipts.groupBy { it.monthKey }.toSortedMap(compareByDescending { it })
        if (byMonth.isEmpty()) {
            rows += listOf(
                CellValue.Text("Sin datos", STYLE_TEXT),
                CellValue.Num(0.0, STYLE_QTY),
                CellValue.Num(0.0, STYLE_EUR),
                CellValue.Num(0.0, STYLE_EUR)
            )
        } else {
            val monthStartRow = rows.size + 1
            byMonth.entries.forEachIndexed { idx, (month, list) ->
                val rNum = monthStartRow + idx
                val sum = round2(list.sumOf { it.total })
                val avg = round2(sum / list.size)
                val zebra = idx % 2 == 1
                val sTxt = if (zebra) STYLE_ZEBRA_TEXT else STYLE_TEXT
                val sQty = if (zebra) STYLE_ZEBRA_QTY else STYLE_QTY
                val sEur = if (zebra) STYLE_ZEBRA_EUR else STYLE_EUR
                rows += listOf(
                    CellValue.Text(month, sTxt),
                    CellValue.Formula("COUNTIF(Facturas!\$C\$2:\$C\$$receiptLastRow,A$rNum)", list.size.toDouble(), sQty),
                    CellValue.Formula("SUMIF(Facturas!\$C\$2:\$C\$$receiptLastRow,A$rNum,Facturas!\$N\$2:\$N\$$receiptLastRow)", sum, sEur),
                    CellValue.Formula("IF(B$rNum=0,0,C$rNum/B$rNum)", avg, sEur)
                )
            }
        }
        rows.add(emptyList())

        // Bloque 5: Gasto por Comercio (Fórmulas vivas COUNTIF/SUMIF)
        rows += listOf(
            CellValue.Text("Gasto por Comercio", STYLE_SECTION),
            CellValue.Text("", STYLE_SECTION),
            CellValue.Text("", STYLE_SECTION),
            CellValue.Text("", STYLE_SECTION)
        )
        rows += listOf(
            CellValue.Text("Supermercado / Comercio", STYLE_HEADER),
            CellValue.Text("Visitas", STYLE_HEADER),
            CellValue.Text("Total (€)", STYLE_HEADER),
            CellValue.Text("% del Gasto", STYLE_HEADER)
        )
        val byMerchant = receipts.groupBy { it.merchantName }
            .entries.sortedByDescending { e -> e.value.sumOf { it.total } }
        val denom = totalSpent.takeIf { it > 0.0 } ?: 1.0
        val merchStartRow = rows.size + 1
        byMerchant.forEachIndexed { idx, (merchant, list) ->
            val rNum = merchStartRow + idx
            val sum = round2(list.sumOf { it.total })
            val zebra = idx % 2 == 1
            val sTxt = if (zebra) STYLE_ZEBRA_TEXT else STYLE_TEXT
            val sQty = if (zebra) STYLE_ZEBRA_QTY else STYLE_QTY
            val sEur = if (zebra) STYLE_ZEBRA_EUR else STYLE_EUR
            val sPct = if (zebra) STYLE_ZEBRA_PCT else STYLE_PCT
            rows += listOf(
                CellValue.Text(merchant, sTxt),
                CellValue.Formula("COUNTIF(Facturas!\$E\$2:\$E\$$receiptLastRow,A$rNum)", list.size.toDouble(), sQty),
                CellValue.Formula("SUMIF(Facturas!\$E\$2:\$E\$$receiptLastRow,A$rNum,Facturas!\$N\$2:\$N\$$receiptLastRow)", sum, sEur),
                CellValue.Formula("IF(\$A\$4=0,0,C$rNum/\$A\$4)", sum / denom, sPct)
            )
        }

        return SheetSpec(
            name = "Resumen",
            rows = rows,
            colWidths = listOf(36, 18, 20, 22, 18)
        )
    }

    private fun buildReceiptsSheet(receipts: List<Receipt>): SheetSpec {
        val rows = mutableListOf<List<CellValue>>()
        rows += listOf(
            CellValue.Text("ID", STYLE_HEADER),                  // A
            CellValue.Text("Fecha", STYLE_HEADER),               // B
            CellValue.Text("Mes (YYYY-MM)", STYLE_HEADER),       // C
            CellValue.Text("Hora", STYLE_HEADER),                // D
            CellValue.Text("Supermercado", STYLE_HEADER),        // E
            CellValue.Text("Tienda / Sucursal", STYLE_HEADER),   // F
            CellValue.Text("Dirección", STYLE_HEADER),           // G
            CellValue.Text("Ciudad", STYLE_HEADER),              // H
            CellValue.Text("Tipo", STYLE_HEADER),                // I
            CellValue.Text("Método Pago", STYLE_HEADER),         // J
            CellValue.Text("Subtotal (€)", STYLE_HEADER),        // K
            CellValue.Text("IVA (€)", STYLE_HEADER),             // L
            CellValue.Text("Descuentos (€)", STYLE_HEADER),      // M
            CellValue.Text("Total (€)", STYLE_HEADER),           // N
            CellValue.Text("Motor IA", STYLE_HEADER),            // O
            CellValue.Text("Estado", STYLE_HEADER),              // P
            CellValue.Text("Foto Drive", STYLE_HEADER)           // Q
        )

        receipts.forEachIndexed { idx, r ->
            val zebra = idx % 2 == 1
            val sTxt = if (zebra) STYLE_ZEBRA_TEXT else STYLE_TEXT
            val sEur = if (zebra) STYLE_ZEBRA_EUR else STYLE_EUR
            val sQty = if (zebra) STYLE_ZEBRA_QTY else STYLE_QTY
            val linkCell: CellValue = if (!r.drivePhotoLink.isNullOrBlank()) {
                val safeUrl = r.drivePhotoLink.replace("\"", "\"\"")
                CellValue.Formula(
                    expr = """HYPERLINK("$safeUrl","Ver foto")""",
                    style = sTxt,
                    cachedText = "Ver foto"
                )
            } else {
                CellValue.Text("", sTxt)
            }
            rows += listOf(
                CellValue.Num(r.id.toDouble(), sQty),
                CellValue.Text(r.dateIso, sTxt),
                CellValue.Text(r.monthKey, sTxt),
                CellValue.Text(r.timeStr, sTxt),
                CellValue.Text(r.merchantName, sTxt),
                CellValue.Text(r.storeBranch, sTxt),
                CellValue.Text(r.storeAddress, sTxt),
                CellValue.Text(r.city, sTxt),
                CellValue.Text(r.receiptType.displayName, sTxt),
                CellValue.Text(r.paymentMethod, sTxt),
                CellValue.Num(r.subtotal ?: 0.0, sEur),
                CellValue.Num(r.taxTotal ?: 0.0, sEur),
                CellValue.Num(r.discountTotal, sEur),
                CellValue.Num(r.total, sEur),
                CellValue.Text(r.analysisEngine, sTxt),
                CellValue.Text(if (r.needsReview) "Revisar" else "Cuadrado", sTxt),
                linkCell
            )
        }

        if (receipts.isNotEmpty()) {
            val lastRow = receipts.size + 1
            rows += listOf(
                CellValue.Text("TOTAL", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("${receipts.size} facturas", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Formula("SUM(K2:K$lastRow)", round2(receipts.sumOf { it.subtotal ?: 0.0 }), STYLE_TOTAL_EUR),
                CellValue.Formula("SUM(L2:L$lastRow)", round2(receipts.sumOf { it.taxTotal ?: 0.0 }), STYLE_TOTAL_EUR),
                CellValue.Formula("SUM(M2:M$lastRow)", round2(receipts.sumOf { it.discountTotal }), STYLE_TOTAL_EUR),
                CellValue.Formula("SUM(N2:N$lastRow)", round2(receipts.sumOf { it.total }), STYLE_TOTAL_EUR),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT)
            )
        }

        return SheetSpec(
            name = "Facturas",
            rows = rows,
            colWidths = listOf(8, 13, 13, 8, 18, 22, 28, 14, 18, 18, 14, 12, 15, 14, 18, 12, 16),
            freezeTopRow = true,
            autoFilterRef = "A1:Q${max(1, receipts.size + 1)}"
        )
    }

    /**
     * Columna I = Categoría, Columna O = Total Línea (€).
     */
    private fun buildItemsSheet(receipts: List<Receipt>): SheetSpec {
        val rows = mutableListOf<List<CellValue>>()
        rows += listOf(
            CellValue.Text("ID Factura", STYLE_HEADER),           // A
            CellValue.Text("Fecha", STYLE_HEADER),                // B
            CellValue.Text("Mes (YYYY-MM)", STYLE_HEADER),        // C
            CellValue.Text("Supermercado", STYLE_HEADER),         // D
            CellValue.Text("Tienda", STYLE_HEADER),               // E
            CellValue.Text("Ciudad", STYLE_HEADER),               // F
            CellValue.Text("Producto (Ticket)", STYLE_HEADER),    // G
            CellValue.Text("Producto (Normalizado)", STYLE_HEADER), // H
            CellValue.Text("Categoría", STYLE_HEADER),            // I
            CellValue.Text("Subcategoría", STYLE_HEADER),         // J
            CellValue.Text("Cantidad", STYLE_HEADER),             // K
            CellValue.Text("Unidad", STYLE_HEADER),               // L
            CellValue.Text("Precio Unit. (€)", STYLE_HEADER),     // M
            CellValue.Text("Descuento (€)", STYLE_HEADER),        // N
            CellValue.Text("Total Línea (€)", STYLE_HEADER),      // O
            CellValue.Text("IVA (%)", STYLE_HEADER)               // P
        )

        var rowIdx = 0
        var totalAmount = 0.0
        var totalDiscounts = 0.0
        for (r in receipts) {
            for (item in r.items) {
                val zebra = rowIdx % 2 == 1
                val sTxt = if (zebra) STYLE_ZEBRA_TEXT else STYLE_TEXT
                val sEur = if (zebra) STYLE_ZEBRA_EUR else STYLE_EUR
                val sQty = if (zebra) STYLE_ZEBRA_QTY else STYLE_QTY
                rows += listOf(
                    CellValue.Num(r.id.toDouble(), sQty),
                    CellValue.Text(r.dateIso, sTxt),
                    CellValue.Text(r.monthKey, sTxt),
                    CellValue.Text(r.merchantName, sTxt),
                    CellValue.Text(r.storeBranch, sTxt),
                    CellValue.Text(r.city, sTxt),
                    CellValue.Text(item.rawName, sTxt),
                    CellValue.Text(item.normalizedName, sTxt),
                    CellValue.Text(item.category.displayName, sTxt),
                    CellValue.Text(item.subcategory, sTxt),
                    CellValue.Num(item.quantity, sQty),
                    CellValue.Text(item.unit, sTxt),
                    CellValue.Num(item.unitPrice ?: item.totalPrice, sEur),
                    CellValue.Num(item.discount, sEur),
                    CellValue.Num(item.totalPrice, sEur),
                    CellValue.Num(item.ivaPercent ?: 0.0, sQty)
                )
                totalAmount += item.totalPrice
                totalDiscounts += item.discount
                rowIdx++
            }
        }

        if (rowIdx > 0) {
            val lastRow = rowIdx + 1
            rows += listOf(
                CellValue.Text("TOTAL", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("$rowIdx artículos", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Formula("SUM(N2:N$lastRow)", round2(totalDiscounts), STYLE_TOTAL_EUR),
                CellValue.Formula("SUM(O2:O$lastRow)", round2(totalAmount), STYLE_TOTAL_EUR),
                CellValue.Text("", STYLE_TOTAL_TEXT)
            )
        }

        return SheetSpec(
            name = "Detalle_Productos",
            rows = rows,
            colWidths = listOf(11, 13, 13, 18, 22, 13, 28, 32, 28, 22, 11, 9, 15, 14, 15, 10),
            freezeTopRow = true,
            autoFilterRef = "A1:P${max(1, rowIdx + 1)}"
        )
    }

    private fun buildLocationsSheet(receipts: List<Receipt>): SheetSpec {
        val rows = mutableListOf<List<CellValue>>()
        rows += listOf(
            CellValue.Text("Comercio", STYLE_HEADER),
            CellValue.Text("Tienda / Sucursal", STYLE_HEADER),
            CellValue.Text("Dirección Física", STYLE_HEADER),
            CellValue.Text("Ciudad", STYLE_HEADER),
            CellValue.Text("Visitas", STYLE_HEADER),
            CellValue.Text("Productos", STYLE_HEADER),
            CellValue.Text("Ticket Medio (€)", STYLE_HEADER),
            CellValue.Text("Total Gastado (€)", STYLE_HEADER),
            CellValue.Text("% Total", STYLE_HEADER)
        )

        val totalGlobal = receipts.sumOf { it.total }.takeIf { it > 0.0 } ?: 1.0
        val grouped = receipts.groupBy {
            listOf(it.merchantName, it.storeBranch, it.storeAddress, it.city).joinToString("|")
        }.values.sortedByDescending { list -> list.sumOf { it.total } }

        grouped.forEachIndexed { idx, list ->
            val first = list.first()
            val sum = round2(list.sumOf { it.total })
            val avg = round2(sum / list.size)
            val prodCount = list.sumOf { it.items.size }
            val zebra = idx % 2 == 1
            val sTxt = if (zebra) STYLE_ZEBRA_TEXT else STYLE_TEXT
            val sQty = if (zebra) STYLE_ZEBRA_QTY else STYLE_QTY
            val sEur = if (zebra) STYLE_ZEBRA_EUR else STYLE_EUR
            val sPct = if (zebra) STYLE_ZEBRA_PCT else STYLE_PCT

            rows += listOf(
                CellValue.Text(first.merchantName, sTxt),
                CellValue.Text(first.storeBranch, sTxt),
                CellValue.Text(first.storeAddress, sTxt),
                CellValue.Text(first.city, sTxt),
                CellValue.Num(list.size.toDouble(), sQty),
                CellValue.Num(prodCount.toDouble(), sQty),
                CellValue.Num(avg, sEur),
                CellValue.Num(sum, sEur),
                CellValue.Num(sum / totalGlobal, sPct)
            )
        }

        if (grouped.isNotEmpty()) {
            val lastRow = grouped.size + 1
            rows += listOf(
                CellValue.Text("TOTAL", STYLE_TOTAL_TEXT),
                CellValue.Text("${grouped.size} ubicaciones", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Formula("SUM(E2:E$lastRow)", receipts.size.toDouble(), STYLE_TOTAL_QTY),
                CellValue.Formula("SUM(F2:F$lastRow)", receipts.sumOf { it.items.size }.toDouble(), STYLE_TOTAL_QTY),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Formula("SUM(H2:H$lastRow)", round2(receipts.sumOf { it.total }), STYLE_TOTAL_EUR),
                CellValue.Formula("SUM(I2:I$lastRow)", 1.0, STYLE_PCT)
            )
        }

        return SheetSpec(
            name = "Ubicaciones",
            rows = rows,
            colWidths = listOf(18, 24, 30, 14, 11, 12, 16, 18, 14),
            freezeTopRow = true,
            autoFilterRef = "A1:I${max(1, grouped.size + 1)}"
        )
    }

    private fun buildNutritionSheet(
        receipts: List<Receipt>,
        nutritionByKey: Map<String, ProductNutrition>
    ): SheetSpec {
        val rows = mutableListOf<List<CellValue>>()
        rows += listOf(
            CellValue.Text("Producto", STYLE_HEADER),              // A
            CellValue.Text("Comercio", STYLE_HEADER),              // B
            CellValue.Text("Categoría", STYLE_HEADER),             // C
            CellValue.Text("Grupo Alimentario", STYLE_HEADER),     // D
            CellValue.Text("Nota Salud (0-100)", STYLE_HEADER),    // E
            CellValue.Text("Nivel", STYLE_HEADER),                 // F
            CellValue.Text("Nutri-Score", STYLE_HEADER),           // G
            CellValue.Text("NOVA", STYLE_HEADER),                  // H
            CellValue.Text("Nº Aditivos", STYLE_HEADER),           // I
            CellValue.Text("Kcal / 100g", STYLE_HEADER),           // J
            CellValue.Text("Azúcares g", STYLE_HEADER),            // K
            CellValue.Text("Sal g", STYLE_HEADER),                 // L
            CellValue.Text("Fuente", STYLE_HEADER),                // M
            CellValue.Text("Código EAN", STYLE_HEADER),            // N
            CellValue.Text("Nº Compras", STYLE_HEADER)             // O
        )

        data class NutritionAgg(
            val merchant: String,
            val item: ReceiptItem,
            val nutrition: ProductNutrition,
            var count: Int
        )

        val aggregated = linkedMapOf<String, NutritionAgg>()
        for (receipt in receipts) {
            for (item in receipt.items) {
                if (!item.category.isFoodCategory || item.totalPrice <= 0.0) continue
                val key = NutritionKeys.matchKey(receipt.merchantName, item.normalizedName)
                val nutrition = nutritionByKey[key] ?: FreshFoodNutritionCatalog.match(
                    merchantName = receipt.merchantName,
                    rawName = item.rawName,
                    normalizedName = item.normalizedName,
                    category = item.category
                ) ?: continue
                val existing = aggregated[key]
                if (existing == null) {
                    aggregated[key] = NutritionAgg(receipt.merchantName, item, nutrition, 1)
                } else {
                    existing.count++
                }
            }
        }

        val sorted = aggregated.values.sortedWith(
            compareByDescending<NutritionAgg> { it.count }.thenByDescending { it.nutrition.healthScore }
        )

        sorted.forEachIndexed { idx, row ->
            val zebra = idx % 2 == 1
            val sTxt = if (zebra) STYLE_ZEBRA_TEXT else STYLE_TEXT
            val sQty = if (zebra) STYLE_ZEBRA_QTY else STYLE_QTY
            val n = row.nutrition
            val sScore = scoreStyle(n.healthScore)
            rows += listOf(
                CellValue.Text(row.item.normalizedName, sTxt),
                CellValue.Text(row.merchant, sTxt),
                CellValue.Text(row.item.category.displayName, sTxt),
                CellValue.Text(n.foodGroup.displayName, sTxt),
                CellValue.Num(n.healthScore.toDouble(), sScore),
                CellValue.Text(n.tier.labelEs, sScore),
                CellValue.Text(n.nutriScoreGrade ?: "N/D", sTxt),
                if (n.novaGroup != null) CellValue.Num(n.novaGroup.toDouble(), sQty) else CellValue.Text("N/D", sTxt),
                CellValue.Num(n.additives.size.toDouble(), sQty),
                n.nutriments.energyKcal?.let { CellValue.Num(round2(it), sQty) } ?: CellValue.Text("N/D", sTxt),
                n.nutriments.sugarsG?.let { CellValue.Num(round2(it), sQty) } ?: CellValue.Text("N/D", sTxt),
                n.nutriments.saltG?.let { CellValue.Num(round2(it), sQty) } ?: CellValue.Text("N/D", sTxt),
                CellValue.Text(n.source.labelEs, sTxt),
                CellValue.Text(n.barcode ?: "", sTxt),
                CellValue.Num(row.count.toDouble(), sQty)
            )
        }

        if (sorted.isNotEmpty()) {
            val lastRow = sorted.size + 1
            val avgScore = round2(sorted.map { it.nutrition.healthScore }.average())
            val totalPurchases = sorted.sumOf { it.count }.toDouble()
            rows += listOf(
                CellValue.Text("PROMEDIO / TOTAL", STYLE_TOTAL_TEXT),
                CellValue.Text("${sorted.size} productos", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Formula("AVERAGE(E2:E$lastRow)", avgScore, STYLE_TOTAL_QTY),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Formula("SUM(O2:O$lastRow)", totalPurchases, STYLE_TOTAL_QTY)
            )
        }

        return SheetSpec(
            name = "Nutricion_Cesta",
            rows = rows,
            colWidths = listOf(28, 16, 22, 26, 16, 12, 12, 8, 12, 12, 12, 10, 22, 16, 12),
            freezeTopRow = true,
            autoFilterRef = "A1:O${max(1, sorted.size + 1)}"
        )
    }

    private fun buildPriceComparisonSheet(receipts: List<Receipt>): SheetSpec {
        val priceReport = PriceIntelligenceEngine.analyze(receipts)
        val rows = mutableListOf<List<CellValue>>()
        rows += listOf(
            CellValue.Text("Producto", STYLE_HEADER),             // A
            CellValue.Text("Unidad", STYLE_HEADER),               // B
            CellValue.Text("Nº Compras", STYLE_HEADER),           // C
            CellValue.Text("Súper Más Barato", STYLE_HEADER),     // D
            CellValue.Text("Precio Mín. (€)", STYLE_HEADER),      // E
            CellValue.Text("Precio Máx. (€)", STYLE_HEADER),      // F
            CellValue.Text("Precio Medio (€)", STYLE_HEADER),     // G
            CellValue.Text("Último Precio (€)", STYLE_HEADER),    // H
            CellValue.Text("Inflación (%)", STYLE_HEADER),        // I
            CellValue.Text("Ahorro/compra (€)", STYLE_HEADER)     // J
        )

        priceReport.series.forEachIndexed { idx, s ->
            val zebra = idx % 2 == 1
            val sTxt = if (zebra) STYLE_ZEBRA_TEXT else STYLE_TEXT
            val sQty = if (zebra) STYLE_ZEBRA_QTY else STYLE_QTY
            val sEur = if (zebra) STYLE_ZEBRA_EUR else STYLE_EUR
            val sPct = if (zebra) STYLE_ZEBRA_PCT else STYLE_PCT
            val inflStyle = when {
                s.inflationPercent >= 8.0 -> STYLE_PCT_BAD
                s.inflationPercent > 1.0 -> STYLE_PCT_MEDIOCRE
                s.inflationPercent < -1.0 -> STYLE_PCT_EXCELLENT
                else -> sPct
            }

            rows += listOf(
                CellValue.Text(s.displayName, sTxt),
                CellValue.Text(s.unit, sTxt),
                CellValue.Num(s.points.size.toDouble(), sQty),
                CellValue.Text(s.cheapestMerchant, sTxt),
                CellValue.Num(s.minPrice, sEur),
                CellValue.Num(s.maxPrice, sEur),
                CellValue.Num(s.avgPrice, sEur),
                CellValue.Num(s.latestPrice, sEur),
                CellValue.Num(s.inflationPercent / 100.0, inflStyle),
                CellValue.Num(s.potentialSavingsPerPurchase, sEur)
            )
        }

        if (priceReport.series.isNotEmpty()) {
            val lastRow = priceReport.series.size + 1
            rows += listOf(
                CellValue.Text("RESUMEN", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("${priceReport.trackedProductsCount} productos", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text("", STYLE_TOTAL_TEXT),
                CellValue.Text(
                    priceReport.averageInflationPercent?.let {
                        String.format(Locale.forLanguageTag("es-ES"), "%+.1f%% media", it)
                    } ?: "N/D",
                    STYLE_TOTAL_TEXT
                ),
                CellValue.Formula("SUM(J2:J$lastRow)", priceReport.estimatedMonthlySavingsEur, STYLE_TOTAL_EUR)
            )
        }

        return SheetSpec(
            name = "Comparador_Precios",
            rows = rows,
            colWidths = listOf(30, 9, 12, 20, 15, 15, 16, 16, 14, 17),
            freezeTopRow = true,
            autoFilterRef = "A1:J${max(1, priceReport.series.size + 1)}"
        )
    }

    private fun scoreStyle(score: Int): Int = when {
        score >= 75 -> STYLE_SCORE_EXCELLENT
        score >= 50 -> STYLE_SCORE_GOOD
        score >= 25 -> STYLE_SCORE_MEDIOCRE
        else -> STYLE_SCORE_BAD
    }

    private fun writeZipEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun contentTypesXml(sheetCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        for (i in 1..sheetCount) {
            append("""<Override PartName="/xl/worksheets/sheet$i.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        }
        append("</Types>")
    }

    private fun rootRelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

    private fun workbookXml(sheets: List<SheetSpec>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        append("<sheets>")
        sheets.forEachIndexed { idx, s ->
            append("""<sheet name="${escapeXml(s.name)}" sheetId="${idx + 1}" r:id="rId${idx + 1}"/>""")
        }
        append("</sheets>")
        append("""<calcPr calcId="191029" fullCalcOnLoad="1"/>""")
        append("</workbook>")
    }

    private fun workbookRelsXml(sheetCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        for (i in 1..sheetCount) {
            append("""<Relationship Id="rId$i" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet$i.xml"/>""")
        }
        append("""<Relationship Id="rId${sheetCount + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        append("</Relationships>")
    }

    private fun stylesXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <numFmts count="3">
    <numFmt numFmtId="164" formatCode="#,##0.00\ &quot;€&quot;"/>
    <numFmt numFmtId="165" formatCode="0.###"/>
    <numFmt numFmtId="166" formatCode="0.0%"/>
  </numFmts>
  <fonts count="8">
    <font><sz val="11"/><color rgb="FF1F2937"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
    <font><b/><sz val="14"/><color rgb="FFD95D39"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><color rgb="FF1F2937"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><color rgb="FF1B4332"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><color rgb="FF386641"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><color rgb="FF92400E"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><color rgb="FF9B2226"/><name val="Calibri"/></font>
  </fonts>
  <fills count="9">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFD95D39"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFFFF3EE"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFFAF8F5"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFD8EFE2"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFE9F5DB"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFFFF3D1"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFFFE5DC"/></patternFill></fill>
  </fills>
  <borders count="3">
    <border><left/><right/><top/><bottom/><diagonal/></border>
    <border>
      <left style="thin"><color rgb="FFE5E7EB"/></left>
      <right style="thin"><color rgb="FFE5E7EB"/></right>
      <top style="thin"><color rgb="FFE5E7EB"/></top>
      <bottom style="thin"><color rgb="FFE5E7EB"/></bottom>
    </border>
    <border>
      <left style="thin"><color rgb="FFE5E7EB"/></left>
      <right style="thin"><color rgb="FFE5E7EB"/></right>
      <top style="medium"><color rgb="FFD95D39"/></top>
      <bottom style="double"><color rgb="FFD95D39"/></bottom>
    </border>
  </borders>
  <cellStyleXfs count="1">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0"/>
  </cellStyleXfs>
  <cellXfs count="22">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf>
    <xf numFmtId="0" fontId="2" fillId="0" borderId="0" xfId="0" applyFont="1"/>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment vertical="center"/></xf>
    <xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1"/>
    <xf numFmtId="165" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1"/>
    <xf numFmtId="166" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1"/>
    <xf numFmtId="0" fontId="0" fillId="4" borderId="1" xfId="0" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center"/></xf>
    <xf numFmtId="164" fontId="0" fillId="4" borderId="1" xfId="0" applyNumberFormat="1" applyFill="1" applyBorder="1"/>
    <xf numFmtId="165" fontId="0" fillId="4" borderId="1" xfId="0" applyNumberFormat="1" applyFill="1" applyBorder="1"/>
    <xf numFmtId="166" fontId="0" fillId="4" borderId="1" xfId="0" applyNumberFormat="1" applyFill="1" applyBorder="1"/>
    <xf numFmtId="0" fontId="3" fillId="3" borderId="2" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>
    <xf numFmtId="164" fontId="3" fillId="3" borderId="2" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>
    <xf numFmtId="0" fontId="3" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>
    <xf numFmtId="165" fontId="3" fillId="3" borderId="2" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>
    <xf numFmtId="0" fontId="4" fillId="5" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
    <xf numFmtId="0" fontId="5" fillId="6" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
    <xf numFmtId="0" fontId="6" fillId="7" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
    <xf numFmtId="0" fontId="7" fillId="8" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
    <xf numFmtId="166" fontId="4" fillId="5" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>
    <xf numFmtId="166" fontId="6" fillId="7" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>
    <xf numFmtId="166" fontId="7" fillId="8" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>
  </cellXfs>
</styleSheet>"""

    private fun sheetXml(spec: SheetSpec): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        if (spec.freezeTopRow) {
            append("""<sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>""")
        }
        if (spec.colWidths.isNotEmpty()) {
            append("<cols>")
            spec.colWidths.forEachIndexed { idx, width ->
                append("""<col min="${idx + 1}" max="${idx + 1}" width="$width" customWidth="1"/>""")
            }
            append("</cols>")
        }
        append("<sheetData>")
        spec.rows.forEachIndexed { rowIdx, row ->
            val r = rowIdx + 1
            if (row.isEmpty()) {
                append("""<row r="$r"/>""")
            } else {
                append("""<row r="$r">""")
                row.forEachIndexed { colIdx, cell ->
                    val ref = "${colLetter(colIdx)}$r"
                    when (cell) {
                        is CellValue.Text -> {
                            val escaped = escapeXml(cell.v)
                            append("""<c r="$ref" t="inlineStr" s="${cell.style}"><is><t>$escaped</t></is></c>""")
                        }
                        is CellValue.Num -> {
                            append("""<c r="$ref" s="${cell.style}"><v>${formatNum(cell.v)}</v></c>""")
                        }
                        is CellValue.Formula -> {
                            if (cell.cachedText != null) {
                                append("""<c r="$ref" t="str" s="${cell.style}"><f>${escapeXml(cell.expr)}</f><v>${escapeXml(cell.cachedText)}</v></c>""")
                            } else {
                                append("""<c r="$ref" s="${cell.style}"><f>${escapeXml(cell.expr)}</f><v>${formatNum(cell.cached)}</v></c>""")
                            }
                        }
                    }
                }
                append("</row>")
            }
        }
        append("</sheetData>")
        spec.autoFilterRef?.let { ref ->
            append("""<autoFilter ref="$ref"/>""")
        }
        append("</worksheet>")
    }

    private fun colLetter(index: Int): String {
        var i = index
        val sb = StringBuilder()
        while (i >= 0) {
            sb.append(('A' + (i % 26)))
            i = (i / 26) - 1
        }
        return sb.reverse().toString()
    }

    private fun formatNum(value: Double): String =
        if (value.isNaN() || value.isInfinite()) "0"
        else String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.').ifEmpty { "0" }

    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0

    private fun escapeXml(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> {
                    val code = ch.code
                    if (code == 0x9 || code == 0xA || code == 0xD || code >= 0x20) {
                        sb.append(ch)
                    }
                }
            }
        }
        return sb.toString()
    }
}
