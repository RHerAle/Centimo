package com.rherale.centimo.nutrition

import com.rherale.centimo.domain.DietWindow
import com.rherale.centimo.domain.DietWindowReport
import com.rherale.centimo.domain.DietaryFoodGroup
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.FoodGroupStatus
import com.rherale.centimo.domain.GapSeverity
import com.rherale.centimo.domain.NutrientGapAlert
import com.rherale.centimo.domain.NutritionKeys
import com.rherale.centimo.domain.ProductNutrition
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ReceiptItem
import com.rherale.centimo.domain.StapleImprovementItem
import java.security.MessageDigest
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Analizador 100% offline de la cesta alimentaria sobre ventanas temporales.
 * Combina datos cacheados de Open Food Facts + catálogo fresco offline para evaluar
 * calidad nutricional media, distribución NOVA y posibles carencias respecto a guías AESAN/Harvard.
 */
object DietAnalyzer {

    fun analyze(
        receipts: List<Receipt>,
        nutritionByKey: Map<String, ProductNutrition>,
        window: DietWindow,
        excludeSharedHousehold: Boolean = true,
        referenceDate: LocalDate = LocalDate.now()
    ): DietWindowReport {
        val cutoffDate = window.days?.let { referenceDate.minusDays(it.toLong()) }

        val eligibleReceipts = receipts.filter { receipt ->
            if (excludeSharedHousehold && receipt.isSharedHousehold) return@filter false
            if (cutoffDate == null) return@filter true
            val date = runCatching { LocalDate.parse(receipt.dateIso.trim()) }.getOrNull()
                ?: return@filter false
            !date.isBefore(cutoffDate) && !date.isAfter(referenceDate)
        }

        val scaleFactor = when (window) {
            DietWindow.DAYS_14 -> 0.5
            DietWindow.DAYS_30 -> 1.0
            DietWindow.DAYS_90 -> 2.5
            DietWindow.ALL -> max(1.0, eligibleReceipts.size / 6.0)
        }

        var foodItemsCount = 0
        var evaluatedCount = 0
        var scoreSum = 0
        var nova1Count = 0
        var nova23Count = 0
        var nova4Count = 0

        val groupCounts = DietaryFoodGroup.entries.associateWith { 0 }.toMutableMap()
        val groupSpend = DietaryFoodGroup.entries.associateWith { 0.0 }.toMutableMap()
        val stapleAggregator = linkedMapOf<String, MutableList<Pair<ReceiptItem, ProductNutrition>>>()
        val stapleMerchants = mutableMapOf<String, String>()
        val hashInput = StringBuilder("${window.key}|${eligibleReceipts.size}|")

        for (receipt in eligibleReceipts) {
            for (item in receipt.items) {
                if (!item.category.isFoodCategory || item.totalPrice <= 0.0) continue
                foodItemsCount++

                val key = NutritionKeys.matchKey(receipt.merchantName, item.normalizedName)
                val nutrition = nutritionByKey[key] ?: FreshFoodNutritionCatalog.match(
                    merchantName = receipt.merchantName,
                    rawName = item.rawName,
                    normalizedName = item.normalizedName,
                    category = item.category
                )

                val inferredGroup = nutrition?.foodGroup ?: FreshFoodNutritionCatalog.classifyFoodGroup(
                    normalizedName = item.normalizedName,
                    category = item.category
                )
                groupCounts[inferredGroup] = (groupCounts[inferredGroup] ?: 0) + 1
                groupSpend[inferredGroup] = (groupSpend[inferredGroup] ?: 0.0) + item.totalPrice

                if (nutrition != null) {
                    evaluatedCount++
                    scoreSum += nutrition.healthScore
                    when (nutrition.novaGroup) {
                        1 -> nova1Count++
                        2, 3 -> nova23Count++
                        4 -> nova4Count++
                        else -> {
                            if (inferredGroup == DietaryFoodGroup.ULTRAPROCESADOS_DULCES) nova4Count++
                            else nova23Count++
                        }
                    }
                    stapleAggregator.getOrPut(key) { mutableListOf() }.add(item to nutrition)
                    stapleMerchants.putIfAbsent(key, receipt.merchantName)
                    hashInput.append(key).append(':').append(nutrition.healthScore).append(';')
                } else {
                    hashInput.append(key).append(":?;")
                }
            }
        }

        val averageScore = if (evaluatedCount > 0) (scoreSum.toDouble() / evaluatedCount).roundToInt() else null
        val novaTotal = (nova1Count + nova23Count + nova4Count).coerceAtLeast(1)
        val nova1Pct = if (evaluatedCount > 0) ((nova1Count * 100.0) / novaTotal).roundToInt() else 0
        val nova4Pct = if (evaluatedCount > 0) ((nova4Count * 100.0) / novaTotal).roundToInt() else 0
        val nova23Pct = if (evaluatedCount > 0) (100 - nova1Pct - nova4Pct).coerceAtLeast(0) else 0

        val groupStatuses = DietaryFoodGroup.entries.map { group ->
            val count = groupCounts[group] ?: 0
            val spend = groupSpend[group] ?: 0.0
            val target = max(1, (group.targetMonthlyCount * scaleFactor).roundToInt())
            val (statusLabel, healthy) = if (group.isLimitGroup) {
                when {
                    count == 0 -> "Ninguno" to true
                    count <= target -> "Moderado" to true
                    else -> "Elevado" to false
                }
            } else {
                when {
                    count == 0 -> "Ausente" to false
                    count < max(1, target / 2) -> "Bajo" to false
                    else -> "Correcto" to true
                }
            }
            FoodGroupStatus(
                group = group,
                purchaseCount = count,
                spendEur = spend,
                statusLabel = statusLabel,
                isHealthyState = healthy
            )
        }

        val gaps = if (foodItemsCount > 0) {
            detectDietaryGaps(
                foodItemsCount = foodItemsCount,
                groupCounts = groupCounts,
                nova4Pct = nova4Pct,
                scaleFactor = scaleFactor
            )
        } else {
            emptyList()
        }

        val lowestStaples = stapleAggregator.entries
            .mapNotNull { (key, list) ->
                val sample = list.first()
                if (sample.second.healthScore >= 60) return@mapNotNull null
                StapleImprovementItem(
                    merchantName = stapleMerchants[key].orEmpty(),
                    normalizedName = sample.first.normalizedName,
                    matchKey = key,
                    purchaseCount = list.size,
                    nutrition = sample.second
                )
            }
            .sortedWith(compareByDescending<StapleImprovementItem> { it.purchaseCount }.thenBy { it.nutrition.healthScore })
            .take(5)

        return DietWindowReport(
            window = window,
            receiptsAnalyzed = eligibleReceipts.size,
            foodItemsCount = foodItemsCount,
            evaluatedItemsCount = evaluatedCount,
            pendingItemsCount = (foodItemsCount - evaluatedCount).coerceAtLeast(0),
            averageScore = averageScore,
            nova1Pct = nova1Pct,
            nova23Pct = nova23Pct,
            nova4Pct = nova4Pct,
            foodGroupStatuses = groupStatuses,
            detectedGaps = gaps,
            lowestScoredStaples = lowestStaples,
            basketHash = sha256Short(hashInput.toString())
        )
    }

    private fun detectDietaryGaps(
        foodItemsCount: Int,
        groupCounts: Map<DietaryFoodGroup, Int>,
        nova4Pct: Int,
        scaleFactor: Double
    ): List<NutrientGapAlert> {
        val alerts = mutableListOf<NutrientGapAlert>()
        val legumes = groupCounts[DietaryFoodGroup.LEGUMBRES] ?: 0
        val oilyFish = groupCounts[DietaryFoodGroup.PESCADO_AZUL] ?: 0
        val veggies = groupCounts[DietaryFoodGroup.VERDURAS] ?: 0
        val fruits = groupCounts[DietaryFoodGroup.FRUTAS] ?: 0
        val dairy = groupCounts[DietaryFoodGroup.LACTEOS] ?: 0
        val wholeNuts = groupCounts[DietaryFoodGroup.CEREALES_INTEGRALES_FRUTOS_SECOS] ?: 0
        val ultra = groupCounts[DietaryFoodGroup.ULTRAPROCESADOS_DULCES] ?: 0

        if (legumes == 0) {
            alerts += NutrientGapAlert(
                title = "Sin legumbres registradas en tu cesta",
                missingNutrients = listOf("Fibra prebiótica", "Folatos (B9)", "Hierro vegetal", "Proteína vegetal"),
                explanation = "Las guías recomiendan 3–4 raciones de legumbres por semana. Añadir un bote cocido o lentejas secas mejora saciedad y fibra.",
                suggestedFoods = listOf("Lentejas pardinas", "Garbanzos cocidos en tarro", "Alubias blancas", "Hummus natural"),
                severity = GapSeverity.HIGH
            )
        }

        if (oilyFish == 0) {
            alerts += NutrientGapAlert(
                title = "Ausencia de pescado azul en tus compras",
                missingNutrients = listOf("Omega-3 (EPA/DHA)", "Vitamina D", "Selenio"),
                explanation = "No aparecen pescados ricos en omega-3 en el periodo. Incluirlos 1–2 veces por semana cubre ácidos grasos esenciales.",
                suggestedFoods = listOf("Sardinas al natural", "Salmón fresco", "Caballa en aceite de oliva", "Boquerones"),
                severity = GapSeverity.HIGH
            )
        }

        val minProduce = max(2, (5 * scaleFactor).roundToInt())
        if (veggies + fruits < minProduce) {
            alerts += NutrientGapAlert(
                title = "Baja presencia de fruta y verdura fresca",
                missingNutrients = listOf("Vitamina C", "Potasio", "Antioxidantes", "Fibra"),
                explanation = "Solo ${veggies + fruits} compras pertenecen a frutas u hortalizas frescas frente a $foodItemsCount artículos totales.",
                suggestedFoods = listOf("Espinacas / canónigos", "Brócoli", "Pimiento y tomate", "Naranja, kiwi o frutos rojos"),
                severity = GapSeverity.HIGH
            )
        }

        if (nova4Pct >= 28 || (foodItemsCount >= 6 && ultra * 100 / foodItemsCount >= 30)) {
            alerts += NutrientGapAlert(
                title = "Peso elevado de ultraprocesados (NOVA 4)",
                missingNutrients = listOf("Control de sodio", "Azúcares libres", "Aditivos"),
                explanation = "Un $nova4Pct% de los artículos evaluados son ultraprocesados. Cambiar 2–3 recurrentes por versiones NOVA 1/2 sube mucho la nota media.",
                suggestedFoods = listOf("Yogur natural sin azúcar", "Frutos secos tostados sin sal", "Platos caseros con base fresca"),
                severity = GapSeverity.MEDIUM
            )
        }

        if (dairy == 0 && foodItemsCount >= 5) {
            alerts += NutrientGapAlert(
                title = "Sin lácteos ni bebidas enriquecidas en calcio",
                missingNutrients = listOf("Calcio", "Vitamina B12", "Probióticos"),
                explanation = "Si no tomas leche, yogur o bebidas vegetales con calcio fuera de casa, conviene vigilar el aporte diario de calcio.",
                suggestedFoods = listOf("Yogur natural o kéfir", "Queso fresco pasteurizado", "Bebida de soja enriquecida en calcio"),
                severity = GapSeverity.INFO
            )
        }

        if (wholeNuts == 0 && foodItemsCount >= 5) {
            alerts += NutrientGapAlert(
                title = "Faltan cereales integrales y frutos secos naturales",
                missingNutrients = listOf("Magnesio", "Vitamina E", "Fibra soluble"),
                explanation = "Sustituir harinas refinadas por versión integral y tener un puñado de nueces o almendras aporta magnesio y energía sostenida.",
                suggestedFoods = listOf("Copos de avena", "Pan 100% integral", "Nueces o almendras al natural"),
                severity = GapSeverity.INFO
            )
        }

        return alerts
    }

    private fun sha256Short(raw: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }
}
