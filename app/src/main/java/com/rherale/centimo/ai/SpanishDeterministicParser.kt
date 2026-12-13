package com.rherale.centimo.ai

import com.rherale.centimo.domain.CategoryRule
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ReceiptItem
import com.rherale.centimo.domain.ReceiptType
import com.rherale.centimo.domain.ValenciaStoreNormalizer
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Analizador heurístico determinista y categorizador léxico en español para tickets
 * de supermercado y comercio minorista en España. Sirve tanto como respaldo inmediato
 * (antes de descargar el modelo GGUF/LiteRT-LM) como apoyo en validación.
 */
object SpanishDeterministicParser {

    private val spanishMonths = mapOf(
        "ene" to "01", "feb" to "02", "mar" to "03", "abr" to "04",
        "may" to "05", "jun" to "06", "jul" to "07", "ago" to "08",
        "sep" to "09", "sept" to "09", "oct" to "10", "nov" to "11", "dic" to "12"
    )

    private val abbreviationExpansions = listOf(
        Regex("""\bT\.FRIT\.OLIV\.CONS\.P3\b""", RegexOption.IGNORE_CASE) to "Tomate frito con aceite de oliva (pack 3)",
        Regex("""\bTOMATE FR\.HIDA P-3\b""", RegexOption.IGNORE_CASE) to "Tomate frito Hida (pack 3)",
        Regex("""\bQ\.TIERNO PRECO\.CONS\b""", RegexOption.IGNORE_CASE) to "Queso tierno precortado Consum",
        Regex("""\bDENT\.COLGATE TR\.ACC\b""", RegexOption.IGNORE_CASE) to "Dentífrico Colgate Triple Acción",
        Regex("""\bSAL LAVAV\.DELTASAL\.?2\b""", RegexOption.IGNORE_CASE) to "Sal lavavajillas 2 kg",
        Regex("""\bSOUQUETS HILO ESCOCI\b""", RegexOption.IGNORE_CASE) to "Calcetines hilo escocés",
        Regex("""\bPIÑA NAT\.?\s*RODAJAS\b""", RegexOption.IGNORE_CASE) to "Piña natural en rodajas",
        Regex("""\bALCACHOF\.?\s*TEMPU\b""", RegexOption.IGNORE_CASE) to "Alcachofas en tempura",
        Regex("""\bALCACHOFA TROZ\.?\s*CON\b""", RegexOption.IGNORE_CASE) to "Alcachofa troceada Consum",
        Regex("""\bSALT\.?\s*CAMPESTRE CON\b""", RegexOption.IGNORE_CASE) to "Salteado campestre Consum",
        Regex("""\bSALT\.?\s*TRAD\.?\s*CONSUM\b""", RegexOption.IGNORE_CASE) to "Salteado tradicional Consum",
        Regex("""\bARROZ PRECOC\.?\s*CONS\b""", RegexOption.IGNORE_CASE) to "Arroz precocido Consum",
        Regex("""\bVINAG\.?\s*BCO CONSUM1L\b""", RegexOption.IGNORE_CASE) to "Vinagre blanco Consum 1L",
        Regex("""\bRAVI\.COST/BARB RANA\b""", RegexOption.IGNORE_CASE) to "Ravioli costilla/barbacoa Giovanni Rana",
        Regex("""\bPECHUGA ENTERA FAMI\.?\b""", RegexOption.IGNORE_CASE) to "Pechuga de pollo entera familiar",
        Regex("""\bFILETE LOMO MUY JUG\.?\b""", RegexOption.IGNORE_CASE) to "Filete de lomo de cerdo",
        Regex("""\bMINI RELL CHOCO\b""", RegexOption.IGNORE_CASE) to "Mini bollo relleno de chocolate",
        Regex("""\bCR\.BRIOCHE PISTACHO\b""", RegexOption.IGNORE_CASE) to "Croissant brioche de pistacho",
        Regex("""\bSARTÉN ACERO-?\d*\b""", RegexOption.IGNORE_CASE) to "Sartén de acero",
        Regex("""\bUVA BLANCA S/SEMILL\b""", RegexOption.IGNORE_CASE) to "Uva blanca sin semillas",
        Regex("""\bPIMIENTO T\.?\s*PADRON\b""", RegexOption.IGNORE_CASE) to "Pimiento tipo Padrón",
        Regex("""\bSECRETO IB PAPADA\b""", RegexOption.IGNORE_CASE) to "Secreto ibérico / papada",
        Regex("""\bENTRECOT VACA MADU\b""", RegexOption.IGNORE_CASE) to "Entrecot de vaca madurada",
        Regex("""\bBURGER M\. LA PICAN\b""", RegexOption.IGNORE_CASE) to "Hamburguesa La Picante",
        Regex("""\bPAPEL HIGIÉNICO 4 CA\b""", RegexOption.IGNORE_CASE) to "Papel higiénico 4 capas",
        Regex("""\bPRE SIN CAS\.?\s*PIEL\b""", RegexOption.IGNORE_CASE) to "Preparado sin cáscara ni piel",
        Regex("""\bBOLSA COMPRA RECICL\b""", RegexOption.IGNORE_CASE) to "Bolsa de compra reciclada",
        Regex("""\bFUET\s+ESPETEC(?:\s+EXTRA)?[a-zA-Z]?\b""", RegexOption.IGNORE_CASE) to "Fuet espetec extra",
        Regex("""^PLUMA$""", RegexOption.IGNORE_CASE) to "Pluma ibérica de cerdo"
    )

    private val nonItemLineKeywords = listOf(
        "TOTAL", "SUBTOTAL", "IMPORTE A ABONAR", "TARJ.", "TARJETA", "CAMBIO",
        "ENTREGA", "BASE IMPONIBLE", "CUOTA", "FACTURA SIMPLIFICADA", "IVA",
        "NIE SOCIO", "SOCIO-CLIENTE", "VENTA TARJETA", "AJENAS", "AUTORI",
        "AUT:", "REF:", "DEBIT MASTERCARD", "VISA", "MASTERCARD", "CONTACTLESS",
        "COPIA PARA", "RECIBO PARA", "PARA EL CLIENTE", "TE HA ATENDIDO",
        "LE ATENDIO", "DPTO:", "CODIGO:", "CÓDIGO:", "CODIGO DE CONTROL",
        "BONO COMERCIO", "NUM. TOTAL", "ART. TOTAL", "DESC. TOTAL", "TOTAL OFERTA",
        "LEY 7/2022", "ENVASES", "DEVOLUCIONES", "GARANT", "TELEFONO", "TELÉFONO",
        "ATENCION AL CLIENTE", "ATENCIÓN AL CLIENTE", "GRACIAS", "VISITE",
        "MAIL:", "FIRMA NO NECESARIA", "OPERACION ACEPTADA", "VERIFICADO POR",
        "PLAZO DEVOLUC", "VERODA EXPRESS", "CLUB CARREFOUR", "ESCANEA Y GANA",
        "ESTABLECIMIENTO", "LOCALIDAD", "FECHA - HORA", "NUMERO TARJETA",
        "NUMERO OPERACION", "TIPO DE TRANSACCION", "CODIGO RESPUESTA", "IMPORTE / MONEDA",
        "NUMERO AUTORIZACION", "ETIQUETA APLI", "VERIFICACION USUARIO", "N. REFERENCIA",
        "ENTIDAD:", "ALCAMPO SA CIF", "SANTIAGO DE COMPOSTELA", "HERMOSILLA",
        "ALGINET", "A-46103834", "A-28017895", "A60195278", "B-96058862", "F46078986",
        "CANT ARTICULO", "CANT DESCRIPCION", "DESCRIPCIÓN", "DESCRIPCION",
        "PVP", "EUROS", "IMP.(€)", "IMPORTE", "TIPO BASE", "IVA%", "SUMA",
        "RESUMEN DE IMPUESTOS", "DETALLE DESGLOSE", "N. TOTAL DE ARTICULOS", "NO DE PRODUCTOS"
    )

    fun parse(
        rawOcrText: String,
        imagePath: String = "",
        imageSha256: String = "",
        categoryRules: List<CategoryRule> = emptyList()
    ): Receipt {
        val lines = rawOcrText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val storeInfo = ValenciaStoreNormalizer.normalize(
            merchantName = null,
            storeBranch = null,
            storeAddress = null,
            city = null,
            rawOcrText = rawOcrText
        )

        val (dateIso, timeStr) = extractDateTime(rawOcrText)
        val paymentMethod = extractPaymentMethod(rawOcrText)
        val total = extractTotal(lines)
        val taxTotal = extractTaxTotal(lines)
        val items = extractItems(lines, storeInfo.merchantName, storeInfo.receiptType, categoryRules)

        val discountTotal = items.filter { it.totalPrice < 0.0 }.sumOf { abs(it.totalPrice) }
        val itemsSum = items.sumOf { it.totalPrice }
        val resolvedTotal = if (total > 0.0) total else round2(itemsSum.coerceAtLeast(0.0))
        val discrepancy = round2(resolvedTotal - itemsSum)
        val needsReview = abs(discrepancy) > 0.03 || items.isEmpty() || resolvedTotal <= 0.0

        return Receipt(
            imagePath = imagePath,
            imageSha256 = imageSha256,
            merchantName = storeInfo.merchantName,
            storeBranch = storeInfo.storeBranch,
            storeAddress = storeInfo.storeAddress,
            city = storeInfo.city,
            receiptType = storeInfo.receiptType,
            dateIso = dateIso,
            timeStr = timeStr,
            paymentMethod = paymentMethod,
            subtotal = taxTotal?.let { round2(resolvedTotal - it) },
            taxTotal = taxTotal,
            discountTotal = round2(discountTotal),
            total = resolvedTotal,
            currency = "EUR",
            rawOcrText = rawOcrText,
            analysisEngine = "ocr-heuristico",
            needsReview = needsReview,
            discrepancyAmount = discrepancy,
            items = items
        )
    }

    private fun extractDateTime(text: String): Pair<String, String> {
        // 1) dd.mm.yyyy HH:mm or dd/mm/yyyy HH:mm(:ss)
        Regex("""(\d{2})[./-](\d{2})[./-](\d{4})\s*(?:-?\s*)?(\d{2}:\d{2})""").find(text)?.let { m ->
            val dd = m.groupValues[1]
            val mm = m.groupValues[2]
            val yyyy = m.groupValues[3]
            val hhmm = m.groupValues[4]
            return "$yyyy-$mm-$dd" to hhmm
        }
        // 2) dd/mmm/yy HH:mm (El Corte Inglés: 23/sep/26 20:30)
        Regex("""(\d{2})/([a-zA-Z]{3,4})/(\d{2,4})\s+(\d{2}:\d{2})""").find(text)?.let { m ->
            val dd = m.groupValues[1]
            val mon = spanishMonths[m.groupValues[2].lowercase()] ?: "01"
            val rawYear = m.groupValues[3]
            val yyyy = if (rawYear.length == 2) "20$rawYear" else rawYear
            return "$yyyy-$mon-$dd" to m.groupValues[4]
        }
        // 3) dd/mm/yy - HH:mm or dd.mm.yy HH:mm (Alcampo / Lidl)
        Regex("""(\d{2})[./-](\d{2})[./-](\d{2})\s*(?:-\s*)?(\d{2}:\d{2})""").find(text)?.let { m ->
            val dd = m.groupValues[1]
            val mm = m.groupValues[2]
            val yyyy = "20${m.groupValues[3]}"
            return "$yyyy-$mm-$dd" to m.groupValues[4]
        }
        // 4) Date without time
        Regex("""(\d{2})[./-](\d{2})[./-](\d{4})""").find(text)?.let { m ->
            return "${m.groupValues[3]}-${m.groupValues[2]}-${m.groupValues[1]}" to ""
        }
        return "" to ""
    }

    private fun extractPaymentMethod(text: String): String {
        val u = text.uppercase()
        return when {
            "BONO COMERCIO" in u -> "Bono Comercio"
            "MASTERCARD" in u || "DEBIT MASTERCARD" in u -> "Tarjeta (Mastercard)"
            "VISA" in u -> "Tarjeta (Visa)"
            "TARJ. CRÉDITO" in u || "TARJ. CREDITO" in u || "TARJETA" in u -> "Tarjeta"
            "EFECTIVO" in u || "METÁLICO" in u -> "Efectivo"
            else -> ""
        }
    }

    private fun extractTotal(lines: List<String>): Double {
        val totalPatterns = listOf(
            Regex("""(?i)TOTAL\s+FACTURA\s*:?\s*(-?\d+[.,]\d{2})"""),
            Regex("""(?i)TOTAL\s+A\s+PAGAR\s*:?\s*(-?\d+[.,]\d{2})"""),
            Regex("""(?i)TOTAL\s+COMPRA\s*€?\s*(-?\d+[.,]\d{2})"""),
            Regex("""(?i)TOTAL\s*\(€\)\s*(-?\d+[.,]\d{2})"""),
            Regex("""(?i)IMPORTE\s+A\s+ABONAR\s*:?\s*(-?\d+[.,]\d{2})"""),
            Regex("""(?i)^(?:€\*\s*)?TOT(?:AL)?\s*:?\s*(-?\d+[.,]\d{2})\s*€?$"""),
            Regex("""(?i)\bTOTAL\s*:?\s*(-?\d+[.,]\d{2})\s*€?""")
        )
        for (pattern in totalPatterns) {
            for (line in lines) {
                if ("SUBTOTAL" in line.uppercase() || "TOTAL ART" in line.uppercase() || "TOTAL OFERTA" in line.uppercase()) continue
                pattern.find(line)?.let { m ->
                    parseSpanishDecimal(m.groupValues[1])?.let { if (it > 0.0) return it }
                }
            }
        }
        // Fallback: Carrefour VENTA 2,05 or IMPORTE: 31,16 EUR
        for (line in lines) {
            Regex("""(?i)^VENTA\s+(\d+[.,]\d{2})$""").find(line)?.let { m ->
                parseSpanishDecimal(m.groupValues[1])?.let { if (it > 0.0) return it }
            }
            Regex("""(?i)IMP\.?:\s*(\d+[.,]\d{2})\s*EUR""").find(line)?.let { m ->
                parseSpanishDecimal(m.groupValues[1])?.let { if (it > 0.0) return it }
            }
        }
        return 0.0
    }

    private fun extractTaxTotal(lines: List<String>): Double? {
        for (line in lines) {
            // Lidl: "Suma  5,27  25,89  31,16"
            Regex("""(?i)^Suma\s+(\d+[.,]\d{2})\s+\d+[.,]\d{2}\s+\d+[.,]\d{2}$""").find(line)?.let { m ->
                return parseSpanishDecimal(m.groupValues[1])
            }
            // Mercadona: "TOTAL  5,50  1,15"
            Regex("""(?i)^TOTAL\s+\d+[.,]\d{2}\s+(\d+[.,]\d{2})$""").find(line)?.let { m ->
                return parseSpanishDecimal(m.groupValues[1])
            }
        }
        return null
    }

    private fun extractItems(
        lines: List<String>,
        merchantName: String,
        receiptType: ReceiptType,
        categoryRules: List<CategoryRule>
    ): List<ReceiptItem> {
        val items = mutableListOf<ReceiptItem>()
        var inItemsZone = false
        var pendingMultiLineName: String? = null

        for (rawLine in lines) {
            val line = rawLine.trim()
            val upper = line.uppercase()

            // Start markers
            if (!inItemsZone) {
                if (
                    ("CANT" in upper && ("ARTICULO" in upper || "DESCRIPCION" in upper || "CONCEPTO" in upper)) ||
                    ("DESCRIPCI" in upper && ("IMP" in upper || "IMPORTE" in upper)) ||
                    ("CONCEPTO" in upper && "IMPORTE" in upper) ||
                    ("UNID" in upper && "PRECIO" in upper) ||
                    (merchantName == "Lidl" && (upper == "EUR" || upper.endsWith(" EUR"))) ||
                    (merchantName == "Carrefour" || merchantName == "Carrefour Express") && ("*" in upper && "IVA" in upper || "ATENCION" in upper || "ATENCIÓN" in upper) ||
                    (merchantName == "Alcampo" && "FACTURA SIMPLIFICADA" in upper)
                ) {
                    inItemsZone = true
                    continue
                }
            }

            if (!inItemsZone) {
                val canAutoStart = merchantName in listOf("Carrefour", "Carrefour Express", "Lidl", "Alcampo") ||
                    receiptType != ReceiptType.SUPERMERCADO
                if (canAutoStart && looksLikeDirectItemLine(line) && !isNonItemLine(upper)) {
                    inItemsZone = true
                } else {
                    continue
                }
            }

            // End markers
            if (
                "TOTAL FACTURA" in upper ||
                "TOTAL A PAGAR" in upper ||
                "TOTAL COMPRA" in upper ||
                "TOTAL (€)" in upper ||
                "NIE SOCIO" in upper ||
                "IMPORTE A ABONAR" in upper ||
                "NUM. TOTAL" in upper ||
                "VENTA TARJETA" in upper ||
                upper.startsWith("SUBTOTAL") ||
                upper.startsWith("TOTAL :") ||
                upper.startsWith("TOTAL ") && Regex("""(?i)^TOTAL\s+\d+[.,]\d{2}$""").matches(line) ||
                Regex("""^(?:€\*\s*)?TOT\s+\d+[.,]\d{2}$""").matches(upper) ||
                (items.isNotEmpty() && (upper.startsWith("===") || upper.startsWith("---")) &&
                    lines.drop(lines.indexOf(rawLine) + 1).take(3).any { "TOTAL" in it.uppercase() || "TOT " in it.uppercase() || "IVA" in it.uppercase() })
            ) {
                if (upper.startsWith("===") || upper.startsWith("---")) {
                    // Only break on divider if we have items and near totals
                    if (items.isNotEmpty()) break
                    continue
                }
                break
            }

            if (line.all { it == '-' || it == '=' || it == '*' || it == ' ' }) continue
            if (isNonItemLine(upper)) continue

            // Lidl weighted detail line: "0,906 kg x 6,19 EUR/kg"
            Regex("""^(\d+[.,]\d+)\s*kg\s*[xX×]\s*(\d+[.,]\d{2})\s*EUR/kg""", RegexOption.IGNORE_CASE).find(line)?.let { m ->
                if (items.isNotEmpty()) {
                    val qty = parseSpanishDecimal(m.groupValues[1]) ?: 1.0
                    val uPrice = parseSpanishDecimal(m.groupValues[2])
                    val last = items.removeAt(items.lastIndex)
                    items.add(last.copy(quantity = qty, unit = "kg", unitPrice = uPrice))
                }
                pendingMultiLineName = null
                continue
            }

            // Carrefour Express multi-line quantity: "2 x ( 0,48 ) 0,96"
            Regex("""^(\d+(?:[.,]\d+)?)\s*[xX×]\s*\(?\s*(\d+[.,]\d{2})\s*\)?\s+(\d+[.,]\d{2})$""").find(line)?.let { m ->
                val name = pendingMultiLineName
                pendingMultiLineName = null
                if (!name.isNullOrBlank()) {
                    val qty = parseSpanishDecimal(m.groupValues[1]) ?: 1.0
                    val uPrice = parseSpanishDecimal(m.groupValues[2])
                    val tot = parseSpanishDecimal(m.groupValues[3]) ?: 0.0
                    items.add(buildItem(name, qty, "ud", uPrice, 0.0, tot, categoryRules, receiptType))
                    continue
                }
            }

            // Fuel two-line detail: "38,45 L x 1,549 EUR/L 59,56"
            Regex("""^(\d+[.,]\d{1,3})\s*(?:L|LTS|LITROS?)\s*[xX×]\s*(\d+[.,]\d{2,3})\s*(?:€|EUR)?(?:/L)?\s+(\d+[.,]\d{2})$""", RegexOption.IGNORE_CASE)
                .find(line)?.let { m ->
                    val name = pendingMultiLineName ?: "Combustible"
                    pendingMultiLineName = null
                    val qty = parseSpanishDecimal(m.groupValues[1]) ?: 1.0
                    val uPrice = parseSpanishDecimal(m.groupValues[2])
                    val tot = parseSpanishDecimal(m.groupValues[3]) ?: 0.0
                    items.add(buildItem(name, qty, "L", uPrice, 0.0, tot, categoryRules, receiptType))
                    continue
                }

            // Lidl promo line: "PROMO LIDL PLUS -0,40"
            Regex("""^(PROMO[^\d-]*)\s+(-?\d+[.,]\d{2})\s*[A-C]?$""", RegexOption.IGNORE_CASE).find(line)?.let { m ->
                val raw = m.groupValues[1].trim()
                val amount = parseSpanishDecimal(m.groupValues[2]) ?: 0.0
                val signed = if (amount > 0) -amount else amount
                items.add(
                    ReceiptItem(
                        rawName = raw,
                        normalizedName = "Descuento Lidl Plus",
                        category = ExpenseCategory.DESCUENTOS_PROMOS,
                        subcategory = "Promociones",
                        quantity = 1.0,
                        unit = "ud",
                        unitPrice = signed,
                        discount = abs(signed),
                        totalPrice = signed
                    )
                )
                pendingMultiLineName = null
                continue
            }

            val parsed = parseItemLine(line, merchantName, receiptType, categoryRules)
            if (parsed != null) {
                items.add(parsed)
                pendingMultiLineName = null
            } else if (!line.any { it.isDigit() && line.endsWith("€") } &&
                line.length in 3..45 &&
                !Regex("""^[\d\s.,€*%/-]+$""").matches(line)
            ) {
                // Potential Carrefour 2-line product title
                pendingMultiLineName = line
            }
        }

        return items
    }

    private fun looksLikeDirectItemLine(line: String): Boolean =
        Regex(""".*\s+-?(?:\d+[.,]\d{2}|,\d{2})\s*[A-C]?$""").matches(line)

    private fun parseItemLine(
        line: String,
        merchantName: String,
        receiptType: ReceiptType,
        categoryRules: List<CategoryRule>
    ): ReceiptItem? {
        // 0) Fuel single-line (solo en gasolineras o con indicador explícito €/L para no confundir botellas "1,5L"):
        if (receiptType == ReceiptType.GASOLINERA || "/L" in line.uppercase()) {
            Regex("""^(.+?)\s+(\d+[.,]\d{1,3})\s*(?:L|LTS)\s*(?:[xX×]\s*)?(?:(\d+[.,]\d{2,3})\s*(?:€/L|EUR/L)?\s+)?(\d+[.,]\d{2})\s*€?$""", RegexOption.IGNORE_CASE)
                .find(line)?.let { m ->
                    val name = m.groupValues[1].trim()
                    val liters = parseSpanishDecimal(m.groupValues[2]) ?: 1.0
                    val ppl = parseSpanishDecimal(m.groupValues[3])
                    val total = parseSpanishDecimal(m.groupValues[4]) ?: return null
                    if (name.length >= 2 && name.any { it.isLetter() }) {
                        return buildItem(name, liters, "L", ppl, 0.0, total, categoryRules, receiptType)
                    }
                }
        }

        // 1) Consum / Mercadona / Carnes Varea: "<qty> <name> [<unitPrice>] <total>"
        Regex("""^(\d+(?:[.,]\d+)?)\s+(.+?)\s+(?:(\d+[.,]\d{2})\s+)?(-?(?:\d+[.,]\d{2}|,\d{2}))\s*€?$""").find(line)?.let { m ->
            val qtyStr = m.groupValues[1]
            val name = m.groupValues[2].trim()
            val uPriceStr = m.groupValues[3]
            val totalStr = m.groupValues[4]

            // Guard against Alcampo "20 VASOS CARTON 1,50 A" (handled below if trailing letter) or "40%" noise
            val qty = parseSpanishDecimal(qtyStr) ?: 1.0
            val uPrice = parseSpanishDecimal(uPriceStr)
            val total = parseSpanishDecimal(totalStr) ?: return null

            // Check if prefix number is actually part of product name like "20 VASOS CARTON 1,50" where qty is 1 pack
            val isDecimalWeight = "," in qtyStr || "." in qtyStr
            val unit = if (isDecimalWeight) "kg" else "ud"
            val finalQty: Double
            val finalName: String
            if (qtyStr == "20" && "VASOS" in name.uppercase()) {
                finalQty = 1.0
                finalName = "$qtyStr $name"
            } else {
                finalQty = qty
                finalName = name
            }

            if (finalName.length < 2 || finalName.all { !it.isLetter() }) return null
            return buildItem(finalName, finalQty, unit, uPrice, 0.0, total, categoryRules, receiptType)
        }

        // 2) Lidl inline multiplier: "SARTÉN ACERO-0525619 14,99x 2 29,98 C"
        Regex("""^(.+?)\s+(\d+[.,]\d{2})\s*[xX×]\s*(\d+(?:[.,]\d+)?)\s+(\d+[.,]\d{2})\s*[A-C]?$""").find(line)?.let { m ->
            val name = m.groupValues[1].trim()
            val uPrice = parseSpanishDecimal(m.groupValues[2])
            val qty = parseSpanishDecimal(m.groupValues[3]) ?: 1.0
            val total = parseSpanishDecimal(m.groupValues[4]) ?: return null
            return buildItem(name, qty, "ud", uPrice, 0.0, total, categoryRules, receiptType)
        }

        // 3) El Corte Inglés: "SOUQUETS HILO ESCOCI 1 C 14,95"
        Regex("""^(.+?)\s+(\d+)\s+[A-C]\s+(\d+[.,]\d{2})$""").find(line)?.let { m ->
            val name = m.groupValues[1].trim()
            val qty = m.groupValues[2].toDoubleOrNull() ?: 1.0
            val total = parseSpanishDecimal(m.groupValues[3]) ?: return null
            return buildItem(name, qty, "ud", if (qty == 1.0) total else null, 0.0, total, categoryRules, receiptType)
        }

        // 4) Generic / Lidl / Carrefour / Alcampo: "<name> [40%] <price> [A|B|C]"
        Regex("""^(.+?)\s+(-?(?:\d+[.,]\d{2}|,\d{2}))\s*(?:[A-C])?$""").find(line)?.let { m ->
            var name = m.groupValues[1].trim()
            val total = parseSpanishDecimal(m.groupValues[2]) ?: return null
            // Clean trailing discount indicator like "40%" if Carrefour printed it between name and price
            name = name.replace(Regex("""\s+\d{1,2}%$"""), "").trim()
            if (name.length < 2 || name.all { !it.isLetter() }) return null
            if (isNonItemLine(name.uppercase())) return null
            return buildItem(name, 1.0, "ud", total, 0.0, total, categoryRules, receiptType)
        }

        return null
    }

    private fun isNonItemLine(upper: String): Boolean =
        nonItemLineKeywords.any { it in upper }

    fun buildItem(
        rawName: String,
        quantity: Double,
        unit: String,
        unitPrice: Double?,
        discount: Double,
        totalPrice: Double,
        categoryRules: List<CategoryRule>,
        receiptType: ReceiptType = ReceiptType.SUPERMERCADO
    ): ReceiptItem {
        val baseNormalized = normalizeProductName(rawName)
        val matchedRule = findMatchingRule(rawName, baseNormalized, categoryRules)
        val finalNormalized = matchedRule?.displayName?.trim()?.takeIf { it.isNotBlank() } ?: baseNormalized
        val (category, subcategory) = if (matchedRule != null) {
            matchedRule.category to matchedRule.subcategory
        } else {
            categorizeProduct(rawName, finalNormalized, totalPrice, categoryRules, receiptType)
        }
        val safeQty = if (quantity <= 0.0) 1.0 else quantity
        val safeTotal = round2(totalPrice)
        val safeUnitPrice = sanitizeUnitPrice(safeQty, unitPrice, safeTotal)
        return ReceiptItem(
            rawName = rawName.trim(),
            normalizedName = finalNormalized,
            category = category,
            subcategory = subcategory,
            quantity = safeQty,
            unit = unit,
            unitPrice = safeUnitPrice,
            discount = discount,
            totalPrice = safeTotal
        )
    }

    fun findMatchingRule(
        rawName: String,
        normalizedName: String,
        categoryRules: List<CategoryRule>
    ): CategoryRule? {
        val normUpper = normalizedName.trim().uppercase()
        val rawUpper = rawName.trim().uppercase()
        return categoryRules.firstOrNull { rule ->
            val p = rule.normalizedPattern.trim().uppercase()
            p.isNotEmpty() && (
                p == normUpper ||
                    p == rawUpper ||
                    (p.length >= 4 && (normUpper.contains(p) || rawUpper.contains(p)))
                )
        }
    }

    /**
     * Corrige incoherencias habituales del OCR cuando el precio de una línea adyacente se cuela
     * como unitPrice (por ejemplo: 1 PLUMA · total 4,40 € con unitPrice 3,95 €/ud).
     */
    fun sanitizeUnitPrice(quantity: Double, unitPrice: Double?, totalPrice: Double): Double? {
        if (totalPrice <= 0.0) return unitPrice
        val safeQty = if (quantity <= 0.0) 1.0 else quantity
        if (abs(safeQty - 1.0) < 0.005) {
            return round2(totalPrice)
        }
        if (unitPrice == null || unitPrice <= 0.0) {
            return round2(totalPrice / safeQty)
        }
        val expectedTotal = safeQty * unitPrice
        val tolerance = maxOf(0.15, totalPrice * 0.15)
        return if (abs(expectedTotal - totalPrice) > tolerance) {
            round2(totalPrice / safeQty)
        } else {
            unitPrice
        }
    }

    fun normalizeProductName(rawName: String): String {
        var text = rawName.trim().replace(Regex("""\s+"""), " ")
        for ((pattern, replacement) in abbreviationExpansions) {
            if (pattern.containsMatchIn(text)) {
                text = pattern.replace(text, replacement)
                return text
            }
        }
        // Clean mild Consum/Mercadona suffixes and capitalize nicely
        val cleaned = text
            .replace(Regex("""\bCONS(?:UM)?\.?$""", RegexOption.IGNORE_CASE), "")
            .trim()
            .ifBlank { text }
        return cleaned.lowercase().replaceFirstChar { it.uppercase() }
    }

    fun categorizeProduct(
        rawName: String,
        normalizedName: String,
        totalPrice: Double,
        categoryRules: List<CategoryRule> = emptyList(),
        receiptType: ReceiptType = ReceiptType.SUPERMERCADO
    ): Pair<ExpenseCategory, String> {
        val normUpper = normalizedName.uppercase()
        val rawUpper = rawName.uppercase()

        // 1) User learned overrides always take top priority
        findMatchingRule(rawName, normalizedName, categoryRules)?.let {
            return it.category to it.subcategory
        }

        if (totalPrice < 0.0 || "PROMO" in rawUpper || "DTO" in rawUpper || "DESCUENTO" in rawUpper) {
            return ExpenseCategory.DESCUENTOS_PROMOS to "Descuentos"
        }

        val haystack = "$rawUpper $normUpper"

        return when {
            // Gasolina y Transporte
            receiptType == ReceiptType.GASOLINERA && anyIn(haystack, "GASOLINA", "GASOLEO", "GASÓLEO", "DIESEL", "DIÉSEL", "SP95", "SP98", "EFITEC", "OPTIMA", "ADBLUE", "LAVADO") ->
                ExpenseCategory.COMBUSTIBLE_TRANSPORTE to "Carburante"
            anyIn(haystack, "GASOLINA", "GASOLEO", "GASÓLEO", "DIESEL E", "SP95", "SP98", "EFITEC", "COMBUSTIBLE", "PEAJE") ->
                ExpenseCategory.COMBUSTIBLE_TRANSPORTE to "Movilidad"

            // Farmacia y Parafarmacia
            receiptType == ReceiptType.FARMACIA || anyIn(haystack, "PARACETAMOL", "IBUPROFENO", "OMEPRAZOL", "JARABE", "ANTIBIOT", "MASCARILLA", "TIRITAS", "TERMOMETR", "CREMA SOLAR") ->
                ExpenseCategory.FARMACIA_SALUD to "Farmacia"

            // Restauración / Bares (cuando el comercio es bar/restaurante o son conceptos hosteleros claros)
            receiptType == ReceiptType.RESTAURANTE_BAR || anyIn(haystack, "MENU DEL DIA", "MENÚ DEL DÍA", "CAÑA", "TERCIO", "DOBLE", "CORTADO", "CARAJILLO", "BOCATA", "TAPA ", "TAPAS", "RACION", "RACIÓN", "A LA BRASA", " BRASA", "PAELLA", "PROPINA", "CUBIERTO") ->
                ExpenseCategory.RESTAURACION_BARES to "Restauración"

            // Higiene Personal
            anyIn(haystack, "DENT.", "DENTIFRICO", "DENTÍFRICO", "COLGATE", "GEL ", "GEL BANO", "GEL BAÑO",
                "CHAMPU", "CHAMPÚ", "DESODORANTE", "DEO ", "PAPEL HIGIEN", "PAPEL HIGIÉN", "CEPILLO", "CREMA FACIAL", "DERMO") ->
                ExpenseCategory.HIGIENE_PERSONAL to "Cuidado personal"

            // Limpieza y Hogar
            anyIn(haystack, "LAVAVAJ", "SAL LAVAV", "DELTASAL", "ROLLO COCINA", "FREGASUEL", "LEJIA", "LEJÍA",
                "DETERGENTE", "SUAVIZANTE", "SANYTOL", "ESTROPAJO", "BICARBONATO", "BOLSA ", "BOLSAS",
                "BASURA", "SERVILLETA", "VASOS CARTON", "PARKING") ->
                ExpenseCategory.LIMPIEZA_HOGAR to "Limpieza y consumibles"

            // Bazar, Ropa y Otros
            anyIn(haystack, "SARTEN", "SARTÉN", "SOUQUET", "CALCETIN", "CALCETÍN", "FUNDA", "AIRTAG",
                "CAZUELA", "CUCHILLO", "CAMISETA", "PANTALON", "ZAPAT") ->
                ExpenseCategory.BAZAR_ROPA_OTROS to "Bazar y moda"

            // Platos preparados & congelados
            anyIn(haystack, "PIZZA", "YAKISOBA", "FIDEOS", "RAVI.", "RAVIOLI", "SALTEAR Y LISTO",
                "SALTEADO", "SALT.CAMPESTRE", "SALT.TRAD", "EMPANADA", "CROQUETA", "LASAÑA",
                "TORTILLA", "SAN JACOBO", "CARRILLERA", "TEMPU", "TEMPURA", "PRECOC", "GOURMET", "HIELO", "CUBITOS") ->
                ExpenseCategory.PLATOS_PREPARADOS to "Platos preparados"

            // Bebidas
            anyIn(haystack, "AGUA", "CERVEZA", "AMSTEL", "MAHOU", "ESTRELLA", "VINO", "REFRESCO",
                "COCA", "FANTA", "ZUMO", "CAFE", "CAFÉ", "LECHE VEGETAL", "BEBIDA", "TE ") ->
                ExpenseCategory.BEBIDAS to if ("CERVEZA" in haystack || "VINO" in haystack) "Cerveza y vino" else "Agua y bebidas"

            // Carnicería, Charcutería y Pescadería
            anyIn(haystack, "OSSO-BUCO", "OSOBUCO", "AÑOJO", "VACUNO", "PICADA", "SECRETO", "PAPADA",
                "TAQUITO", "ENTRECOT", "CACHOPO", "BURGER", "HAMBURGUESA", "PECHUGA", "POLLO",
                "LOMO", "FILETE", "JAMON", "JAMÓN", "BACON", "BEICON", "CABEZA LOMO", "CHORIZO",
                "FUET", "ESPETEC", "SECALLONA", "LONGANIZA", "SALCHICHON", "SALCHICHÓN",
                "PLUMA", "PRESA", "LAGARTO", "SOLOMILLO", "COSTILLA", "CHULETA", "CHULETON", "CHULETÓN",
                "PANCETA", "CHISTORRA", "MORCILLA", "SOBRASADA", "BUTIFARRA", "BOTIFARRA",
                "LACON", "LACÓN", "CECINA", "PASTRAMI", "MORTADELA", "CHOPED", "CHOPPED",
                "PAVO", "PALETA", "TERNERA", "CORDERO", "CONEJO", "ALITAS", "CONTRAMUSLO", "MUSLO",
                "ALBONDIGA", "ALBÓNDIGA", "SALCHICHA", "FRANKFURT", "CODILLO", "MOLLEJA", "CERDO", "IBERICO", "IBÉRICO",
                "SALMON", "SALMÓN", "ATUN", "ATÚN", "MERLUZA", "GAMBA", "BACALAO", "DORADA",
                "LUBINA", "CALAMAR", "PULPO", "MEJILLON", "MEJILLÓN", "LANGOSTINO", "BOQUERON",
                "BOQUERÓN", "SARDINA", "SEPIA", "TRUCHA", "EMPERADOR", "RAPE", "CABALLA", "CARNE", "PESCADO") ->
                ExpenseCategory.CARNICERIA_PESCADERIA to "Carne y pescado"

            // Frutas y Verduras
            anyIn(haystack, "PIÑA", "UVA", "PIMIENTO", "ALCACHOFA", "ALCACHOF", "APIO", "ZANAHORIA",
                "PEREJIL", "TOMATE", "PATATA", "CEBOLLA", "AJO", "PLATANO", "PLÁTANO", "MANZANA",
                "NARANJA", "BERENJENA", "CALABACIN", "CALABACÍN", "LECHUGA", "ENSALADA", "ESPINACA",
                "AGUACATE", "FRUTA", "VERDURA", "PRE SIN CAS") ->
                ExpenseCategory.FRUTAS_VERDURAS to "Fruta y verdura fresca"

            // Lácteos y Huevos
            anyIn(haystack, "QUESO", "Q.TIERNO", "Q.GRANA", "GRANA PADANO", "MOZZARELLA", "YOGUR",
                "YOG.", "LECHE", "HUEVO", "MANTEQUILLA", "NATA", "KEFIR", "KÉFIR", "NATILLAS") ->
                ExpenseCategory.LACTEOS_HUEVOS to "Lácteos y huevos"

            // Panadería y Bollería
            anyIn(haystack, "PAN ", "PAN.", "BOCADILLO", "BRETZEL", "PRETZEL", "CROISSANT",
                "BRIOCHE", "NAPOLITANA", "MAGDALENA", "BOREK", "BAGUETTE", "PANECILLO") ->
                ExpenseCategory.PANADERIA_BOLLERIA to "Panadería y horno"

            // Snacks y Dulces
            anyIn(haystack, "ALMENDRA", "FRUTOS SECOS", "CACAHUETE", "NUEZ", "NUECES", "CHOCO",
                "SUCHARD", "PATATAS FRITAS", "SNACK", "GALLETA", "CARAMELO", "HELADO", "PISTACHO") ->
                ExpenseCategory.SNACKS_DULCES to "Frutos secos y dulces"

            // Despensa y Pasta
            anyIn(haystack, "ARROZ", "PASTA", "TAGLIAT", "ARRABBIATA", "PESTO", "SALSA", "SOJA",
                "OSTRAS", "VINAG", "ACEITE", "AC.OLIV", "TOMATE FR", "T.FRIT", "TOMATE RALLADO",
                "SAL ", "AZUCAR", "AZÚCAR", "HARINA", "LEGUMBR", "LENTEJA", "GARBANZO", "ALUBIA",
                "CONSERVA", "AC.MANZ") ->
                ExpenseCategory.DESPENSA_PASTA to "Despensa y salsas"

            else -> ExpenseCategory.DESPENSA_PASTA to "General"
        }
    }

    private fun anyIn(haystack: String, vararg needles: String): Boolean =
        needles.any { it in haystack }

    fun parseSpanishDecimal(raw: String?): Double? {
        if (raw.isNullOrBlank()) return null
        var cleaned = raw.trim().replace("€", "").replace(" ", "").replace(",", ".")
        if (cleaned.startsWith(".")) cleaned = "0$cleaned"
        if (cleaned.startsWith("-.")) cleaned = "-0${cleaned.substring(1)}"
        return cleaned.toDoubleOrNull()
    }

    private fun round2(value: Double): Double = (value * 100.0).roundToInt() / 100.0
}
