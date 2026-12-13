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

    private fun extractJsonObject(raw: String): String {
        var text = raw.trim()
        if (text.startsWith("```")) {
            text = text.removePrefix("```json").removePrefix("```JSON").removePrefix("```")
                .removeSuffix("```").trim()
        }
        val firstBrace = text.indexOf('{')
        val lastBrace = text.lastIndexOf('}')
        if (firstBrace >= 0 && lastBrace > firstBrace) {
            text = text.substring(firstBrace, lastBrace + 1)
        }
        return text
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
