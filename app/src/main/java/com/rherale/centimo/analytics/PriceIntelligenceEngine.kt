package com.rherale.centimo.analytics

import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.PriceIntelligenceReport
import com.rherale.centimo.domain.PricePoint
import com.rherale.centimo.domain.ProductPriceSeries
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ReceiptItem
import com.rherale.centimo.domain.StorePriceStat
import com.rherale.centimo.nutrition.FreshFoodNutritionCatalog
import kotlin.math.roundToInt

/**
 * Motor offline de histórico de precios, cálculo de inflación personal y comparador entre supermercados.
 */
object PriceIntelligenceEngine {

    private val STORE_NOISE_WORDS = setOf(
        "consum", "hacendado", "mercadona", "lidl", "carrefour", "alcampo", "auchan",
        "dia", "el corte ingles", "el", "de", "la", "y", "con", "en"
    )

    fun analyze(receipts: List<Receipt>): PriceIntelligenceReport {
        data class RawSample(
            val displayName: String,
            val unit: String,
            val point: PricePoint
        )

        val buckets = linkedMapOf<String, MutableList<RawSample>>()

        val sortedReceipts = receipts.sortedBy { it.dateIso }
        for (receipt in sortedReceipts) {
            if (receipt.dateIso.isBlank()) continue
            for (item in receipt.items) {
                if (item.category == ExpenseCategory.DESCUENTOS_PROMOS || item.totalPrice <= 0.0) continue
                val unit = canonicalUnit(item.unit)
                val unitPrice = resolveComparableUnitPrice(item) ?: continue
                if (unitPrice <= 0.0) continue

                val normKey = canonicalProductKey(item.normalizedName)
                if (normKey.length < 3) continue
                val bucketKey = "$normKey|$unit"

                buckets.getOrPut(bucketKey) { mutableListOf() }.add(
                    RawSample(
                        displayName = cleanDisplayName(item.normalizedName),
                        unit = unit,
                        point = PricePoint(
                            dateIso = receipt.dateIso,
                            merchantName = receipt.merchantName,
                            unitPrice = unitPrice,
                            unit = unit,
                            receiptId = receipt.id
                        )
                    )
                )
            }
        }

        val seriesList = buckets.entries.mapNotNull { (key, samples) ->
            if (samples.size < 2) return@mapNotNull null
            val points = samples.map { it.point }.sortedBy { it.dateIso }
            val earliest = points.first().unitPrice
            val latest = points.last().unitPrice
            val inflation = if (earliest > 0.0) {
                round1(((latest - earliest) / earliest) * 100.0)
            } else {
                0.0
            }

            val byMerchant = points.groupBy { it.merchantName }.entries.map { (merchant, list) ->
                StorePriceStat(
                    merchantName = merchant,
                    minPrice = round2(list.minOf { it.unitPrice }),
                    avgPrice = round2(list.map { it.unitPrice }.average()),
                    lastPrice = round2(list.last().unitPrice),
                    purchaseCount = list.size
                )
            }.sortedBy { it.avgPrice }

            val minPrice = round2(points.minOf { it.unitPrice })
            val maxPrice = round2(points.maxOf { it.unitPrice })
            val avgPrice = round2(points.map { it.unitPrice }.average())
            val cheapest = byMerchant.firstOrNull()?.merchantName ?: points.first().merchantName
            val savings = if (byMerchant.size >= 2) {
                round2((avgPrice - minPrice).coerceAtLeast(0.0))
            } else {
                0.0
            }

            val bestDisplay = samples.groupingBy { it.displayName }.eachCount()
                .maxByOrNull { it.value }?.key ?: samples.first().displayName

            ProductPriceSeries(
                productKey = key,
                displayName = bestDisplay,
                unit = samples.first().unit,
                points = points,
                storeStats = byMerchant,
                minPrice = minPrice,
                maxPrice = maxPrice,
                avgPrice = avgPrice,
                latestPrice = round2(latest),
                inflationPercent = inflation,
                cheapestMerchant = cheapest,
                potentialSavingsPerPurchase = savings
            )
        }.sortedWith(
            compareByDescending<ProductPriceSeries> { it.points.size }
                .thenByDescending { it.potentialSavingsPerPurchase }
        )

        val datedInflationSeries = seriesList.filter { s ->
            s.points.map { it.dateIso }.distinct().size >= 2
        }
        val avgInflation = if (datedInflationSeries.isNotEmpty()) {
            round1(datedInflationSeries.map { it.inflationPercent }.average())
        } else {
            null
        }
        val estimatedMonthlySavings = round2(seriesList.sumOf { it.potentialSavingsPerPurchase })

        return PriceIntelligenceReport(
            series = seriesList,
            averageInflationPercent = avgInflation,
            estimatedMonthlySavingsEur = estimatedMonthlySavings,
            trackedProductsCount = seriesList.size
        )
    }

    fun canonicalProductKey(normalizedName: String): String {
        val rawTokens = FreshFoodNutritionCatalog.normalizeForSearch(normalizedName)
            .lowercase()
            .split(Regex("""[^a-z0-9]+"""))
            .filter { it.length >= 2 && it !in STORE_NOISE_WORDS && !it.matches(Regex("""^p\d+$""")) }
        return rawTokens.joinToString(" ").trim()
    }

    private fun cleanDisplayName(normalizedName: String): String =
        normalizedName.trim()
            .replace(Regex("""\b(Consum|Hacendado)\b""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .ifBlank { normalizedName.trim() }

    private fun canonicalUnit(rawUnit: String): String = when (rawUnit.trim().lowercase()) {
        "kg", "kilo", "kilos" -> "kg"
        "l", "lt", "litro", "litros" -> "L"
        else -> "ud"
    }

    private fun resolveComparableUnitPrice(item: ReceiptItem): Double? {
        item.unitPrice?.takeIf { it > 0.0 }?.let { return round2(it) }
        val qty = item.quantity
        if (qty > 0.0) {
            return round2(item.totalPrice / qty)
        }
        return round2(item.totalPrice)
    }

    private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0
    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
}
