package com.rherale.centimo.analytics

import com.rherale.centimo.domain.DietWindow
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.ProductNutrition
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ShoppingItemSource
import com.rherale.centimo.domain.ShoppingListItem
import com.rherale.centimo.nutrition.DietAnalyzer
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/**
 * Combina tu historial de reposición (cada cuántos días compras básicos habituales)
 * con las carencias nutricionales detectadas en los últimos 30 días para proponer
 * una lista de la compra inteligente y accionable.
 */
object SmartShoppingListEngine {

    fun generateSuggestions(
        receipts: List<Receipt>,
        nutritionByKey: Map<String, ProductNutrition>,
        existingList: List<ShoppingListItem>,
        excludeSharedHousehold: Boolean = true,
        referenceDate: LocalDate = LocalDate.now()
    ): List<ShoppingListItem> {
        val existingNames = existingList
            .map { PriceIntelligenceEngine.canonicalProductKey(it.name) }
            .filter { it.isNotBlank() }
            .toMutableSet()

        val suggestions = mutableListOf<ShoppingListItem>()

        // 1) Reposición predictiva por cadencia de compra
        data class PurchaseRecord(val name: String, val category: ExpenseCategory, val date: LocalDate)
        val byKey = linkedMapOf<String, MutableList<PurchaseRecord>>()

        for (receipt in receipts) {
            val date = runCatching { LocalDate.parse(receipt.dateIso.trim()) }.getOrNull() ?: continue
            if (date.isAfter(referenceDate)) continue
            for (item in receipt.items) {
                if (item.category == ExpenseCategory.DESCUENTOS_PROMOS ||
                    item.category == ExpenseCategory.RESTAURACION_BARES ||
                    item.category == ExpenseCategory.COMBUSTIBLE_TRANSPORTE ||
                    item.totalPrice <= 0.0
                ) continue
                val key = PriceIntelligenceEngine.canonicalProductKey(item.normalizedName)
                if (key.length < 3) continue
                byKey.getOrPut(key) { mutableListOf() }
                    .add(PurchaseRecord(item.normalizedName, item.category, date))
            }
        }

        for ((key, list) in byKey) {
            if (key in existingNames) continue
            val distinctDates = list.map { it.date }.distinct().sorted()
            if (distinctDates.size < 2) continue

            val spanDays = ChronoUnit.DAYS.between(distinctDates.first(), distinctDates.last()).toDouble()
            if (spanDays < 2.0) continue
            val avgInterval = (spanDays / (distinctDates.size - 1)).roundToInt().coerceIn(3, 60)
            val daysSinceLast = ChronoUnit.DAYS.between(distinctDates.last(), referenceDate).toInt()

            if (daysSinceLast >= (avgInterval - 3)) {
                val sample = list.last()
                existingNames += key
                suggestions += ShoppingListItem(
                    name = sample.name,
                    category = sample.category,
                    reason = "Reposición: compras cada ~$avgInterval días (hace $daysSinceLast d)",
                    source = ShoppingItemSource.RESTOCK
                )
            }
        }

        // 2) Sugerencias nutricionales de los huecos de 30 días
        val dietReport = DietAnalyzer.analyze(
            receipts = receipts,
            nutritionByKey = nutritionByKey,
            window = DietWindow.DAYS_30,
            excludeSharedHousehold = excludeSharedHousehold,
            referenceDate = referenceDate
        )

        for (gap in dietReport.detectedGaps) {
            val candidateFood = gap.suggestedFoods.firstOrNull { food ->
                val ck = PriceIntelligenceEngine.canonicalProductKey(food)
                ck.isNotBlank() && ck !in existingNames
            } ?: continue
            existingNames += PriceIntelligenceEngine.canonicalProductKey(candidateFood)
            suggestions += ShoppingListItem(
                name = candidateFood,
                category = inferCategoryForSuggestion(candidateFood),
                reason = "Nutrición: aporta ${gap.missingNutrients.take(2).joinToString(" y ")}",
                source = ShoppingItemSource.NUTRITION_GAP
            )
        }

        return suggestions
    }

    private fun inferCategoryForSuggestion(name: String): ExpenseCategory {
        val low = name.lowercase()
        return when {
            "sardina" in low || "salmón" in low || "salmon" in low || "caballa" in low || "boquer" in low ->
                ExpenseCategory.CARNICERIA_PESCADERIA
            "espinaca" in low || "brócoli" in low || "pimiento" in low || "naranja" in low || "fruta" in low ->
                ExpenseCategory.FRUTAS_VERDURAS
            "yogur" in low || "kéfir" in low || "leche" in low || "queso" in low ->
                ExpenseCategory.LACTEOS_HUEVOS
            "nuez" in low || "nueces" in low || "almendra" in low ->
                ExpenseCategory.SNACKS_DULCES
            else -> ExpenseCategory.DESPENSA_PASTA
        }
    }
}
