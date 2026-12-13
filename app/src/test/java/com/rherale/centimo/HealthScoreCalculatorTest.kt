package com.rherale.centimo

import com.rherale.centimo.domain.DietaryFoodGroup
import com.rherale.centimo.domain.HealthScoreTier
import com.rherale.centimo.domain.MatchConfidence
import com.rherale.centimo.domain.NutrimentsPer100g
import com.rherale.centimo.domain.NutritionSource
import com.rherale.centimo.nutrition.AdditiveRiskCatalog
import com.rherale.centimo.nutrition.HealthScoreCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthScoreCalculatorTest {

    @Test
    fun `fresh NOVA 1 food scores Excellent above 85`() {
        val result = HealthScoreCalculator.calculate(
            matchKey = "CONSUM|PIÑA",
            matchedProductName = "Piña natural",
            nutriScoreGrade = "a",
            novaGroup = 1,
            ecoScoreGrade = "a",
            nutriments = NutrimentsPer100g(energyKcal = 50.0, fiberG = 1.4, sugarsG = 9.9, saltG = 0.01),
            foodGroup = DietaryFoodGroup.FRUTAS,
            source = NutritionSource.OFFLINE_FRESH,
            confidence = MatchConfidence.HIGH
        )
        assertTrue(result.healthScore >= 90)
        assertEquals(HealthScoreTier.EXCELENTE, result.tier)
        assertTrue(result.positives.any { "NOVA 1" in it })
    }

    @Test
    fun `high-risk additive caps final score at 49 even with decent NutriScore`() {
        val result = HealthScoreCalculator.calculate(
            matchKey = "TEST|JAMON",
            matchedProductName = "Jamón cocido extra",
            nutriScoreGrade = "a",
            novaGroup = 4,
            additiveTags = listOf("en:e250"),
            foodGroup = DietaryFoodGroup.CARNES_ROJAS_PROCESADAS
        )
        assertTrue("Con E250 la nota nunca puede superar 49 (fue ${result.healthScore})", result.healthScore <= 49)
        assertTrue(result.negatives.any { "E250" in it })
    }

    @Test
    fun `subvariants of same additive collapse without triple penalty`() {
        val findings = AdditiveRiskCatalog.resolveTags(listOf("en:e450", "en:e450i", "en:e450iii", "en:e450v"))
        assertEquals(1, findings.size)
        assertEquals("E450", findings.first().code)
    }

    @Test
    fun `organic label grants eco bonus and nutriment fallback works without NutriScore`() {
        val organicSnack = HealthScoreCalculator.calculate(
            matchKey = "TEST|AVENA_BIO",
            matchedProductName = "Copos de avena ecológicos",
            nutriScoreGrade = null,
            novaGroup = 1,
            labelsTags = listOf("en:eu-organic"),
            nutriments = NutrimentsPer100g(energyKcal = 360.0, fiberG = 9.5, proteinsG = 13.5, sugarsG = 1.1, saturatedFatG = 1.2, saltG = 0.02),
            foodGroup = DietaryFoodGroup.CEREALES_INTEGRALES_FRUTOS_SECOS
        )
        assertTrue(organicSnack.isOrganic)
        assertTrue(organicSnack.healthScore >= 80)
        assertTrue(organicSnack.positives.any { "ecológica" in it.lowercase() || "fibra" in it.lowercase() })
    }
}
