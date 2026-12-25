package com.rherale.centimo.ai

import com.rherale.centimo.domain.CategoryRule
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ReceiptItem
import com.rherale.centimo.domain.ReceiptType
import com.rherale.centimo.domain.ValenciaStoreNormalizer
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Parsea la respuesta JSON estructurada de Gemma 4 / Qwen 3.5, normaliza ubicaciones
 * físicas en Valencia, aplica reglas de categoría aprendidas del usuario y comprueba
 * la reconciliación aritmética frente al total del ticket.
 */
object ReceiptJsonParser {

    fun parse(
        jsonText: String,
        rawOcrText: String,
        imagePath: String,
        imageSha256: String,
        analysisEngine: String,
        categoryRules: List<CategoryRule> = emptyList()
    ): Receipt {
        val cleaned = extractJsonObject(jsonText)
        val root = JSONObject(cleaned)

        val rawMerchant = root.optString("merchantName", "")
        val rawBranch = root.optString("storeBranch", "")
        val rawAddress = root.optString("storeAddress", "")
        val rawCity = root.optString("city", "")
        val rawType = parseReceiptType(root.optString("receiptType", ""))

        val storeInfo = ValenciaStoreNormalizer.normalize(
            merchantName = rawMerchant,
            storeBranch = rawBranch,
            storeAddress = rawAddress,
            city = rawCity,
            rawOcrText = rawOcrText,
            detectedType = rawType
        )

        val itemsArray = root.optJSONArray("items") ?: JSONArray()
        val parsedItems = mutableListOf<ReceiptItem>()

        for (i in 0 until itemsArray.length()) {
            val obj = itemsArray.optJSONObject(i) ?: continue
            val rawName = obj.optString("rawName", "").trim()
            val normName = obj.optString("normalizedName", "").trim().ifBlank {
                SpanishDeterministicParser.normalizeProductName(rawName)
            }
            if (rawName.isBlank() && normName.isBlank()) continue

            val llmCategory = ExpenseCategory.fromKeyOrName(obj.optString("category", ""))
            val llmSubcategory = obj.optString("subcategory", "").trim()
                .ifBlank { llmCategory.defaultSubcategory }

            // Descartar líneas de pago/cierre coladas como producto (p. ej. "Tarjeta bancaria")
            if (SpanishDeterministicParser.isPaymentOrSummaryFooter(rawName) ||
                SpanishDeterministicParser.isPaymentOrSummaryFooter(normName)
            ) continue

            // Regla del usuario (Mi diccionario personal) tiene prioridad sobre la predicción del modelo
            val matchedRule = SpanishDeterministicParser.findMatchingRule(rawName, normName, categoryRules)

            val finalName = matchedRule?.displayName?.trim()?.takeIf { it.isNotBlank() } ?: normName
            val qty = (readNumber(obj, "quantity") ?: 1.0).let { if (it <= 0.0) 1.0 else it }
            val unit = obj.optString("unit", "ud").trim().ifBlank { "ud" }
            val rawUnitPrice = readNumber(obj, "unitPrice")
            val discount = readNumber(obj, "discount") ?: 0.0
            val totalPrice = round2(readNumber(obj, "totalPrice") ?: 0.0)
            val safeUnitPrice = SpanishDeterministicParser.sanitizeUnitPrice(qty, rawUnitPrice, totalPrice)
            val ivaPercent = readNumber(obj, "ivaPercent")

            // Si el modelo devolvió genérico (Despensa/Bazar) pero el diccionario español reconoce
            // el producto con seguridad (p. ej. Rollo cocina, Bacón, Abrillantador), prevalece el diccionario.
            val dictMatch = if (matchedRule == null &&
                (llmCategory == ExpenseCategory.DESPENSA_PASTA || llmCategory == ExpenseCategory.BAZAR_ROPA_OTROS)
            ) {
                SpanishDeterministicParser.categorizeProduct(rawName, finalName, totalPrice, emptyList(), storeInfo.receiptType)
                    .takeIf { it.second != "General" }
            } else {
                null
            }

            val finalCategory = matchedRule?.category ?: dictMatch?.first ?: llmCategory
            val finalSubcategory = matchedRule?.subcategory ?: dictMatch?.second ?: llmSubcategory

            parsedItems.add(
                ReceiptItem(
                    rawName = rawName.ifBlank { finalName },
                    normalizedName = finalName,
                    category = finalCategory,
                    subcategory = finalSubcategory,
                    quantity = qty,
                    unit = unit,
                    unitPrice = safeUnitPrice,
                    discount = discount,
                    totalPrice = totalPrice,
                    ivaPercent = ivaPercent
                )
            )
        }

        val total = readNumber(root, "total") ?: round2(parsedItems.sumOf { it.totalPrice })
        val subtotal = readNumber(root, "subtotal")
        val taxTotal = readNumber(root, "taxTotal")
        val explicitDiscount = readNumber(root, "discountTotal") ?: 0.0
        val negativeDiscount = parsedItems.filter { it.totalPrice < 0.0 }.sumOf { abs(it.totalPrice) }
        val discountTotal = round2(maxOf(explicitDiscount, negativeDiscount))

        val itemsSum = parsedItems.sumOf { it.totalPrice }
        val discrepancy = round2(total - itemsSum)
        val needsReview = abs(discrepancy) > 0.03 || parsedItems.isEmpty() || total <= 0.0

        return Receipt(
            imagePath = imagePath,
            imageSha256 = imageSha256,
            merchantName = storeInfo.merchantName,
            storeBranch = storeInfo.storeBranch,
            storeAddress = storeInfo.storeAddress,
            city = storeInfo.city,
            receiptType = storeInfo.receiptType,
            dateIso = normalizeDateIso(root.optString("dateIso", "")),
            timeStr = root.optString("timeStr", "").trim(),
            paymentMethod = root.optString("paymentMethod", "").trim(),
            subtotal = subtotal,
            taxTotal = taxTotal,
            discountTotal = discountTotal,
            total = round2(total),
            currency = "EUR",
            rawOcrText = rawOcrText,
            analysisEngine = analysisEngine,
            needsReview = needsReview,
            discrepancyAmount = discrepancy,
            items = parsedItems
        )
    }

    /**
     * Aplica la salida ultracompacta del Modo Enriquecedor Turbo (`[[idx,"Nombre","CAT"],...]`)
     * sobre una factura ya cuadrada por OCR, preservando precios y cantidades exactas y
     * aplicando prioridad a «Mi diccionario personal».
     */
    /**
     * Audita una respuesta de enriquecimiento (`[[i,"Nombre",c],...]`) y devuelve cuántos
     * índices distintos válidos `0 until expectedCount` contienen nombre y categoría legibles.
     * Sirve tanto para el Benchmark Pro como para detectar salidas truncadas en runtime.
     */
    fun countValidEnrichmentItems(jsonText: String, expectedCount: Int): Int {
        if (expectedCount <= 0 || jsonText.isBlank()) return 0
        val arr = runCatching { extractEnrichmentArray(jsonText) }.getOrNull() ?: return 0
        val validIndices = HashSet<Int>()
        for (i in 0 until arr.length()) {
            val entry = arr.opt(i) ?: continue
            when (entry) {
                is JSONArray -> {
                    val idx = entry.optInt(0, -1)
                    val cleanName = entry.optString(1, "").trim()
                    val catToken = parseCategoryToken(entry.opt(2))
                    if (idx in 0 until expectedCount && cleanName.isNotBlank() && catToken.isNotBlank()) {
                        validIndices.add(idx)
                    }
                }
                is JSONObject -> {
                    val idx = if (entry.has("i")) entry.optInt("i", -1) else entry.optInt("index", -1)
                    val cleanName = entry.optString("n", entry.optString("normalizedName", "")).trim()
                    val catRaw = if (entry.has("c")) entry.opt("c") else entry.opt("category")
                    val catToken = parseCategoryToken(catRaw)
                    if (idx in 0 until expectedCount && cleanName.isNotBlank() && catToken.isNotBlank()) {
                        validIndices.add(idx)
                    }
                }
            }
        }
        return validIndices.size
    }

    fun applyEnrichmentJson(
        baseReceipt: Receipt,
        jsonText: String,
        analysisEngine: String,
        categoryRules: List<CategoryRule> = emptyList(),
        preserveDisplayNames: Boolean = false
    ): Receipt {
        val arr = extractEnrichmentArray(jsonText)
        val updatesByIdx = mutableMapOf<Int, Pair<String, String>>()
        for (i in 0 until arr.length()) {
            val entry = arr.opt(i) ?: continue
            when (entry) {
                is JSONArray -> {
                    val idx = entry.optInt(0, -1)
                    val cleanName = entry.optString(1, "").trim()
                    val catToken = parseCategoryToken(entry.opt(2))
                    if (idx in baseReceipt.items.indices) {
                        updatesByIdx[idx] = cleanName to catToken
                    }
                }
                is JSONObject -> {
                    val idx = if (entry.has("i")) entry.optInt("i", -1) else entry.optInt("index", -1)
                    val cleanName = entry.optString("n", entry.optString("normalizedName", "")).trim()
                    val catRaw = if (entry.has("c")) entry.opt("c") else entry.opt("category")
                    val catToken = parseCategoryToken(catRaw)
                    if (idx in baseReceipt.items.indices) {
                        updatesByIdx[idx] = cleanName to catToken
                    }
                }
            }
        }
        if (updatesByIdx.isEmpty()) {
            throw IllegalArgumentException("Respuesta de enriquecimiento sin artículos válidos")
        }

        // Reconciliation-gated -1 deletion: if candidate items already match the receipt total
        // within ±0.02 EUR, ignore LLM -1 discards so an already-reconciled ticket stays intact.
        val preDiscardSum = baseReceipt.items.sumOf { it.totalPrice }
        val alreadyReconciled = baseReceipt.total > 0.0 && abs(baseReceipt.total - preDiscardSum) <= 0.02

        val updatedItems = mutableListOf<ReceiptItem>()
        baseReceipt.items.forEachIndexed { idx, item ->
            val upd = updatesByIdx[idx]
            val isDiscard = upd != null && upd.second.equals("DESCARTAR", ignoreCase = true)
            if (isDiscard && !alreadyReconciled) {
                return@forEachIndexed
            }
            val llmName = if (isDiscard || preserveDisplayNames) {
                item.normalizedName
            } else {
                upd?.first?.takeIf { it.isNotBlank() } ?: item.normalizedName
            }
            val matchedRule = SpanishDeterministicParser.findMatchingRule(item.rawName, llmName, categoryRules)
            val finalName = matchedRule?.displayName?.trim()?.takeIf { it.isNotBlank() } ?: llmName

            val llmCategory = if (isDiscard) {
                item.category
            } else {
                upd?.second?.takeIf { it.isNotBlank() }?.let { ExpenseCategory.fromKeyOrName(it) } ?: item.category
            }
            val dictFallback = if (matchedRule == null &&
                (llmCategory == ExpenseCategory.DESPENSA_PASTA || llmCategory == ExpenseCategory.BAZAR_ROPA_OTROS)
            ) {
                SpanishDeterministicParser.categorizeProduct(
                    item.rawName,
                    finalName,
                    item.totalPrice,
                    emptyList(),
                    baseReceipt.receiptType
                ).takeIf { it.second != "General" }
            } else {
                null
            }

            val finalCategory = matchedRule?.category ?: dictFallback?.first ?: llmCategory
            val finalSubcategory = matchedRule?.subcategory ?: dictFallback?.second ?: finalCategory.defaultSubcategory

            updatedItems.add(
                item.copy(
                    normalizedName = finalName,
                    category = finalCategory,
                    subcategory = finalSubcategory,
                    unitPrice = SpanishDeterministicParser.sanitizeUnitPrice(item.quantity, item.unitPrice, item.totalPrice)
                )
            )
        }

        val itemsSum = updatedItems.sumOf { it.totalPrice }
        val discrepancy = round2(baseReceipt.total - itemsSum)
        val needsReview = abs(discrepancy) > 0.03 || updatedItems.isEmpty() || baseReceipt.total <= 0.0
        return baseReceipt.copy(
            analysisEngine = analysisEngine,
            items = updatedItems,
            discrepancyAmount = discrepancy,
            needsReview = needsReview
        )
    }

    /**
     * Aplica la respuesta del Batching Multi-Ticket (`[[t,i,"Nombre limpio",c],...]`)
     * sobre hasta 4 facturas simultáneamente en una sola llamada GPU/CPU.
     */
    fun applyMultiTicketEnrichmentJson(
        baseReceipts: List<Receipt>,
        jsonText: String,
        analysisEngine: String,
        categoryRules: List<CategoryRule> = emptyList(),
        preserveDisplayNames: Boolean = false
    ): List<Receipt> {
        val arr = extractEnrichmentArray(jsonText)
        val updatesByTicket = mutableMapOf<Int, MutableMap<Int, Pair<String, String>>>()

        for (k in 0 until arr.length()) {
            val entry = arr.opt(k) ?: continue
            when (entry) {
                is JSONArray -> {
                    if (entry.length() >= 4) {
                        val tIdx = entry.optInt(0, -1)
                        val iIdx = entry.optInt(1, -1)
                        val cleanName = entry.optString(2, "").trim()
                        val catToken = parseCategoryToken(entry.opt(3))
                        if (tIdx in baseReceipts.indices && iIdx in baseReceipts[tIdx].items.indices) {
                            updatesByTicket.getOrPut(tIdx) { mutableMapOf() }[iIdx] = cleanName to catToken
                        }
                    }
                }
                is JSONObject -> {
                    val tIdx = entry.optInt("t", -1)
                    val iIdx = entry.optInt("i", -1)
                    val cleanName = entry.optString("n", entry.optString("normalizedName", "")).trim()
                    val catToken = parseCategoryToken(if (entry.has("c")) entry.opt("c") else entry.opt("category"))
                    if (tIdx in baseReceipts.indices && iIdx in baseReceipts[tIdx].items.indices) {
                        updatesByTicket.getOrPut(tIdx) { mutableMapOf() }[iIdx] = cleanName to catToken
                    }
                }
            }
        }
        if (updatesByTicket.isEmpty()) {
            throw IllegalArgumentException("Respuesta multi-ticket sin actualizaciones válidas")
        }

        return baseReceipts.mapIndexed { tIdx, base ->
            val updMap = updatesByTicket[tIdx]
            if (updMap.isNullOrEmpty()) {
                return@mapIndexed base.copy(analysisEngine = analysisEngine)
            }
            val preDiscardSum = base.items.sumOf { it.totalPrice }
            val alreadyReconciled = base.total > 0.0 && abs(base.total - preDiscardSum) <= 0.02

            val updatedItems = mutableListOf<ReceiptItem>()
            base.items.forEachIndexed { idx, item ->
                val upd = updMap[idx]
                val isDiscard = upd != null && upd.second.equals("DESCARTAR", ignoreCase = true)
                if (isDiscard && !alreadyReconciled) {
                    return@forEachIndexed
                }
                val llmName = if (isDiscard || preserveDisplayNames) {
                    item.normalizedName
                } else {
                    upd?.first?.takeIf { it.isNotBlank() } ?: item.normalizedName
                }
                val matchedRule = SpanishDeterministicParser.findMatchingRule(item.rawName, llmName, categoryRules)
                val finalName = matchedRule?.displayName?.trim()?.takeIf { it.isNotBlank() } ?: llmName
                val llmCategory = if (isDiscard) {
                    item.category
                } else {
                    upd?.second?.takeIf { it.isNotBlank() }?.let { ExpenseCategory.fromKeyOrName(it) } ?: item.category
                }
                val dictFallback = if (matchedRule == null &&
                    (llmCategory == ExpenseCategory.DESPENSA_PASTA || llmCategory == ExpenseCategory.BAZAR_ROPA_OTROS)
                ) {
                    SpanishDeterministicParser.categorizeProduct(
                        item.rawName,
                        finalName,
                        item.totalPrice,
                        emptyList(),
                        base.receiptType
                    ).takeIf { it.second != "General" }
                } else {
                    null
                }
                val finalCategory = matchedRule?.category ?: dictFallback?.first ?: llmCategory
                val finalSubcategory = matchedRule?.subcategory ?: dictFallback?.second ?: finalCategory.defaultSubcategory
                updatedItems.add(
                    item.copy(
                        normalizedName = finalName,
                        category = finalCategory,
                        subcategory = finalSubcategory,
                        unitPrice = SpanishDeterministicParser.sanitizeUnitPrice(item.quantity, item.unitPrice, item.totalPrice)
                    )
                )
            }
            val itemsSum = updatedItems.sumOf { it.totalPrice }
            val discrepancy = round2(base.total - itemsSum)
            val needsReview = abs(discrepancy) > 0.03 || updatedItems.isEmpty() || base.total <= 0.0
            base.copy(
                analysisEngine = analysisEngine,
                items = updatedItems,
                discrepancyAmount = discrepancy,
                needsReview = needsReview
            )
        }
    }

    private fun parseCategoryToken(raw: Any?): String {
        if (raw == null || raw == JSONObject.NULL) return ""
        val asInt = when (raw) {
            is Number -> raw.toInt()
            is String -> raw.trim().toIntOrNull()
            else -> null
        }
        if (asInt != null) {
            if (asInt < 0) return "DESCARTAR"
            return ExpenseCategory.entries.getOrNull(asInt)?.name ?: ""
        }
        val str = raw.toString().trim()
        if (str.equals("X", ignoreCase = true) || str.equals("DESCARTAR", ignoreCase = true)) {
            return "DESCARTAR"
        }
        return str
    }

    private fun extractEnrichmentArray(raw: String): JSONArray {
        var text = raw.trim()
        Regex("""```(?:json|JSON)?\s*([\s\S]*?)```""").find(text)?.let { m ->
            text = m.groupValues[1].trim()
        }
        text = stripLineCommentsOutsideStrings(text)
        text = text.replace(Regex(""",\s*([}\]])"""), "$1")
        text = text.replace(Regex("""\]\s*\["""), "], [")

        val firstBracket = text.indexOf('[')
        if (firstBracket >= 0) {
            val sub = text.substring(firstBracket).trim()
            runCatching { return JSONArray(sub) }
            // Recuperación si se truncó antes del último ']'
            val lastInnerClose = sub.lastIndexOf(']')
            if (lastInnerClose > 0) {
                val repaired = sub.substring(0, lastInnerClose + 1).trimEnd().trimEnd(',') + "]"
                runCatching { return JSONArray(repaired) }
                val direct = sub.substring(0, lastInnerClose + 1)
                runCatching { return JSONArray(direct) }
            }
        }
        // Fallback si el modelo lo envolvió en {"items":[...]}
        val obj = JSONObject(extractJsonObject(text))
        return obj.optJSONArray("items") ?: JSONArray()
    }

    fun extractJsonObject(raw: String): String {
        val candidate = normalizeBasicJsonSyntax(raw)
        if (runCatching { JSONObject(candidate) }.isSuccess) return candidate

        // Intento 1: reparar JSON truncado cerrando corchetes/llaves abiertas tras el último objeto completo
        val repaired = repairTruncatedJson(candidate)
        if (runCatching { JSONObject(repaired) }.isSuccess) return repaired

        // Intento 2: recorte clásico primer '{' .. último '}' + reparación
        val firstBrace = candidate.indexOf('{')
        val lastBrace = candidate.lastIndexOf('}')
        if (firstBrace >= 0 && lastBrace > firstBrace) {
            val sliced = repairTruncatedJson(candidate.substring(firstBrace, lastBrace + 1))
            if (runCatching { JSONObject(sliced) }.isSuccess) return sliced
            return sliced
        }
        return repaired
    }

    private fun normalizeBasicJsonSyntax(raw: String): String {
        var text = raw.trim()
        // Quitar bloques ```json ... ``` aunque tengan texto antes o después
        Regex("""```(?:json|JSON)?\s*([\s\S]*?)```""").find(text)?.let { m ->
            text = m.groupValues[1].trim()
        }
        val firstBrace = text.indexOf('{')
        if (firstBrace > 0) {
            text = text.substring(firstBrace)
        }
        // Eliminar posibles comentarios // fuera de cadenas
        text = stripLineCommentsOutsideStrings(text)
        // Corregir decimales españoles sin comillas (: 3,95 -> : 3.95)
        text = text.replace(Regex("""(:\s*-?\d+),(\d{1,3})(?=\s*[,}\]\n\r])"""), "$1.$2")
        // Insertar comas olvidadas entre objetos consecutivos en arrays (} { -> }, {)
        text = text.replace(Regex("""\}\s*\{"""), "}, {")
        // Eliminar comas sobrantes antes de ] o }
        text = text.replace(Regex(""",\s*([}\]])"""), "$1")
        return text.trim()
    }

    private fun stripLineCommentsOutsideStrings(input: String): String {
        val sb = StringBuilder(input.length)
        var inString = false
        var escaped = false
        var i = 0
        while (i < input.length) {
            val c = input[i]
            if (inString) {
                sb.append(c)
                if (escaped) {
                    escaped = false
                } else if (c == '\\') {
                    escaped = true
                } else if (c == '"') {
                    inString = false
                }
                i++
            } else {
                if (c == '"') {
                    inString = true
                    sb.append(c)
                    i++
                } else if (c == '/' && i + 1 < input.length && input[i + 1] == '/') {
                    while (i < input.length && input[i] != '\n') i++
                } else {
                    sb.append(c)
                    i++
                }
            }
        }
        return sb.toString()
    }

    /**
     * Recupera respuestas JSON truncadas a mitad del array "items" (causa típica de
     * `Unterminated array at character N` cuando un modelo local agota tokens o corta antes de `]}`).
     */
    private fun repairTruncatedJson(input: String): String {
        val text = input.trim()
        if (!text.startsWith("{")) return text

        val stack = ArrayList<Char>()
        var inString = false
        var escaped = false
        var lastSafeCut = -1
        var stackAtLastSafeCut: List<Char> = emptyList()

        for (i in text.indices) {
            val c = text[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (c == '\\') {
                    escaped = true
                } else if (c == '"') {
                    inString = false
                }
                continue
            }
            when (c) {
                '"' -> inString = true
                '{', '[' -> stack.add(c)
                '}' -> {
                    if (stack.isNotEmpty() && stack.last() == '{') {
                        stack.removeAt(stack.lastIndex)
                        lastSafeCut = i + 1
                        stackAtLastSafeCut = stack.toList()
                        if (stack.isEmpty()) {
                            return text.substring(0, i + 1)
                        }
                    }
                }
                ']' -> {
                    if (stack.isNotEmpty() && stack.last() == '[') {
                        stack.removeAt(stack.lastIndex)
                        lastSafeCut = i + 1
                        stackAtLastSafeCut = stack.toList()
                    }
                }
            }
        }

        // Si quedó abierto/truncado, cortamos en el último '}' o ']' válido y cerramos lo pendiente
        val base = if (lastSafeCut > 0) {
            text.substring(0, lastSafeCut).trimEnd().trimEnd(',')
        } else {
            text.trimEnd().trimEnd(',')
        }
        val remaining = if (lastSafeCut > 0) stackAtLastSafeCut else stack
        val suffix = buildString {
            for (k in remaining.lastIndex downTo 0) {
                append(if (remaining[k] == '[') ']' else '}')
            }
        }
        return (base + suffix).replace(Regex(""",\s*([}\]])"""), "$1")
    }

    private fun readNumber(obj: JSONObject, key: String): Double? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val v = obj.opt(key) ?: return null
        return when (v) {
            is Number -> v.toDouble()
            is String -> SpanishDeterministicParser.parseSpanishDecimal(v)
            else -> null
        }
    }

    private fun parseReceiptType(raw: String): ReceiptType {
        val u = raw.trim().uppercase()
        return ReceiptType.entries.firstOrNull { it.name == u } ?: ReceiptType.SUPERMERCADO
    }

    private fun normalizeDateIso(raw: String): String {
        val t = raw.trim()
        if (Regex("""^\d{4}-\d{2}-\d{2}$""").matches(t)) return t
        Regex("""(\d{2})[./-](\d{2})[./-](\d{4})""").find(t)?.let { m ->
            return "${m.groupValues[3]}-${m.groupValues[2]}-${m.groupValues[1]}"
        }
        Regex("""(\d{2})[./-](\d{2})[./-](\d{2})""").find(t)?.let { m ->
            return "20${m.groupValues[3]}-${m.groupValues[2]}-${m.groupValues[1]}"
        }
        return t
    }

    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
}
