package com.rherale.centimo.nutrition

import com.rherale.centimo.domain.AdditiveFinding
import com.rherale.centimo.domain.AdditiveRiskLevel
import com.rherale.centimo.domain.DietaryFoodGroup
import com.rherale.centimo.domain.MatchConfidence
import com.rherale.centimo.domain.NutrimentsPer100g
import com.rherale.centimo.domain.NutritionSource
import com.rherale.centimo.domain.ProductNutrition
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Calculadora abierta 0-100 inspirada en Yuka (60% Nutri-Score/nutrientes,
 * 30% aditivos y ultraprocesamiento, 10% carácter natural o ecológico).
 */
object HealthScoreCalculator {

    fun calculate(
        matchKey: String,
        barcode: String? = null,
        matchedProductName: String,
        matchedBrand: String = "",
        imageUrl: String? = null,
        nutriScoreGrade: String? = null,
        nutriScoreNumeric: Int? = null,
        novaGroup: Int? = null,
        ecoScoreGrade: String? = null,
        labelsTags: List<String> = emptyList(),
        additiveTags: List<String> = emptyList(),
        preResolvedAdditives: List<AdditiveFinding>? = null,
        nutriments: NutrimentsPer100g = NutrimentsPer100g(),
        leafCategoryTag: String? = null,
        foodGroup: DietaryFoodGroup,
        keyMicronutrients: List<String> = emptyList(),
        source: NutritionSource = NutritionSource.OFF_SEARCH,
        confidence: MatchConfidence = MatchConfidence.MEDIUM
    ): ProductNutrition {
        val cleanGrade = nutriScoreGrade?.trim()?.lowercase()
            ?.takeIf { it in setOf("a", "b", "c", "d", "e") }
        val cleanEco = ecoScoreGrade?.trim()?.lowercase()
            ?.takeIf { it in setOf("a", "b", "c", "d", "e") }
        val isOrganic = labelsTags.any {
            val low = it.lowercase()
            "organic" in low || "bio" in low || "ecolog" in low
        }

        val additives = preResolvedAdditives ?: AdditiveRiskCatalog.resolveTags(additiveTags)

        // 1. 60 pts: Calidad nutricional
        val nutritionPoints = computeNutritionPoints(cleanGrade, nutriScoreNumeric, novaGroup, nutriments)

        // 2. 30 pts: Aditivos y procesamiento
        val additivePenalty = additives.sumOf { it.risk.penaltyPoints }
        val ultraProcessedFallbackPenalty = if (additives.isEmpty() && novaGroup == 4) 12 else 0
        val additivePoints = (30 - additivePenalty - ultraProcessedFallbackPenalty).coerceIn(0, 30)

        // 3. 10 pts: Natural / Ecológico
        val ecoNaturalPoints = when {
            isOrganic || novaGroup == 1 -> 10
            cleanEco in setOf("a", "b") -> 6
            novaGroup == 2 -> 5
            else -> 0
        }

        var score = (nutritionPoints + additivePoints + ecoNaturalPoints).coerceIn(0, 100)
        val hasHighRiskAdditive = additives.any { it.risk == AdditiveRiskLevel.HIGH }
        if (hasHighRiskAdditive) {
            score = score.coerceAtMost(49)
        }

        val positives = buildPositives(
            novaGroup = novaGroup,
            cleanGrade = cleanGrade,
            isOrganic = isOrganic,
            additives = additives,
            n = nutriments,
            keyMicronutrients = keyMicronutrients
        )
        val negatives = buildNegatives(
            novaGroup = novaGroup,
            cleanGrade = cleanGrade,
            additives = additives,
            n = nutriments,
            hasHighRiskAdditive = hasHighRiskAdditive
        )

        return ProductNutrition(
            matchKey = matchKey,
            barcode = barcode,
            matchedProductName = matchedProductName,
            matchedBrand = matchedBrand,
            imageUrl = imageUrl,
            nutriScoreGrade = cleanGrade?.uppercase(),
            nutriScoreNumeric = nutriScoreNumeric,
            novaGroup = novaGroup,
            ecoScoreGrade = cleanEco?.uppercase(),
            isOrganic = isOrganic,
            healthScore = score,
            additives = additives,
            nutriments = nutriments,
            positives = positives,
            negatives = negatives,
            leafCategoryTag = leafCategoryTag,
            foodGroup = foodGroup,
            keyMicronutrients = keyMicronutrients,
            source = source,
            confidence = confidence
        )
    }

    private fun computeNutritionPoints(
        grade: String?,
        numericScore: Int?,
        novaGroup: Int?,
        n: NutrimentsPer100g
    ): Int {
        if (grade != null) {
            val base = when (grade) {
                "a" -> 58
                "b" -> 47
                "c" -> 32
                "d" -> 16
                else -> 5
            }
            val nudge = when {
                numericScore == null -> 0
                grade == "a" && numericScore <= -4 -> 2
                grade == "b" && numericScore <= 1 -> 2
                grade == "c" && numericScore <= 5 -> 2
                grade == "d" && numericScore >= 16 -> -2
                grade == "e" && numericScore >= 25 -> -2
                else -> 0
            }
            return (base + nudge).coerceIn(0, 60)
        }

        val hasAnyMacro = listOf(n.sugarsG, n.saturatedFatG, n.saltG, n.fiberG, n.proteinsG, n.energyKcal)
            .any { it != null }
        if (hasAnyMacro) {
            var pts = 38.0
            n.sugarsG?.let { s ->
                pts -= when {
                    s > 22 -> 18.0
                    s > 12 -> 10.0
                    s > 5 -> 4.0
                    else -> 0.0
                }
            }
            n.saturatedFatG?.let { sf ->
                pts -= when {
                    sf > 8 -> 14.0
                    sf > 4 -> 7.0
                    else -> 0.0
                }
            }
            n.saltG?.let { salt ->
                pts -= when {
                    salt > 1.8 -> 14.0
                    salt > 1.0 -> 7.0
                    salt > 0.5 -> 2.0
                    else -> 0.0
                }
            }
            n.fiberG?.let { f ->
                pts += when {
                    f >= 6 -> 8.0
                    f >= 3 -> 4.0
                    else -> 0.0
                }
            }
            n.proteinsG?.let { p ->
                pts += when {
                    p >= 12 -> 8.0
                    p >= 6 -> 4.0
                    else -> 0.0
                }
            }
            return pts.roundToInt().coerceIn(4, 60)
        }

        return when (novaGroup) {
            1 -> 54
            2 -> 38
            3 -> 32
            4 -> 18
            else -> 30
        }
    }

    private fun buildPositives(
        novaGroup: Int?,
        cleanGrade: String?,
        isOrganic: Boolean,
        additives: List<AdditiveFinding>,
        n: NutrimentsPer100g,
        keyMicronutrients: List<String>
    ): List<String> {
        val list = mutableListOf<String>()
        if (novaGroup == 1) list += "Alimento fresco o mínimo procesado (NOVA 1)"
        if (isOrganic) list += "Certificación ecológica / Bio"
        if (cleanGrade in setOf("a", "b")) list += "Buen perfil nutricional (Nutri-Score ${cleanGrade!!.uppercase()})"
        if (additives.isEmpty() && novaGroup != 4) {
            list += "Sin aditivos controvertidos detectados"
        } else if (additives.isNotEmpty() && additives.all { it.risk == AdditiveRiskLevel.SAFE }) {
            list += "Solo aditivos considerados seguros"
        }
        n.fiberG?.takeIf { it >= 5.0 }?.let {
            list += "Buena fuente de fibra (${fmt1(it)} g / 100 g)"
        }
        n.proteinsG?.takeIf { it >= 12.0 }?.let {
            list += "Alto en proteínas (${fmt1(it)} g / 100 g)"
        }
        n.sugarsG?.takeIf { it <= 2.5 }?.let {
            list += "Muy bajo en azúcares (${fmt1(it)} g / 100 g)"
        }
        n.saltG?.takeIf { it <= 0.25 }?.let {
            list += "Muy bajo en sal (${fmt2(it)} g / 100 g)"
        }
        if (keyMicronutrients.isNotEmpty() && list.size < 4) {
            list += "Aporte de ${keyMicronutrients.take(3).joinToString(", ")}"
        }
        return list.distinct().take(4)
    }

    private fun buildNegatives(
        novaGroup: Int?,
        cleanGrade: String?,
        additives: List<AdditiveFinding>,
        n: NutrimentsPer100g,
        hasHighRiskAdditive: Boolean
    ): List<String> {
        val list = mutableListOf<String>()
        val high = additives.filter { it.risk == AdditiveRiskLevel.HIGH }
        val moderate = additives.filter { it.risk == AdditiveRiskLevel.MODERATE }
        if (high.isNotEmpty()) {
            val top = high.take(2).joinToString(", ") { "${it.code} (${it.nameEs})" }
            list += "Aditivo de riesgo alto: $top"
        } else if (hasHighRiskAdditive) {
            list += "Contiene aditivos de riesgo alto"
        }
        if (moderate.isNotEmpty()) {
            val top = moderate.take(2).joinToString(", ") { it.code }
            list += "Aditivos a moderar (${moderate.size}): $top"
        }
        if (novaGroup == 4) list += "Producto ultraprocesado (NOVA 4)"
        n.sugarsG?.takeIf { it >= 15.0 }?.let {
            list += "Alto contenido en azúcares (${fmt1(it)} g / 100 g)"
        }
        n.saturatedFatG?.takeIf { it >= 5.0 }?.let {
            list += "Alto en grasas saturadas (${fmt1(it)} g / 100 g)"
        }
        n.saltG?.takeIf { it >= 1.5 }?.let {
            list += "Alto en sal (${fmt2(it)} g / 100 g)"
        }
        if (cleanGrade in setOf("d", "e") && list.none { "Nutri-Score" in it }) {
            list += "Nutri-Score desfavorable (${cleanGrade!!.uppercase()})"
        }
        n.energyKcal?.takeIf { it >= 420.0 }?.let {
            list += "Alta densidad calórica (${it.roundToInt()} kcal / 100 g)"
        }
        return list.distinct().take(4)
    }

    private fun fmt1(v: Double): String = String.format(Locale.forLanguageTag("es-ES"), "%.1f", v)
    private fun fmt2(v: Double): String = String.format(Locale.forLanguageTag("es-ES"), "%.2f", v)
}
