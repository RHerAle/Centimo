package com.rherale.centimo.domain

import kotlinx.serialization.Serializable

object NutritionKeys {
    fun matchKey(merchantName: String, normalizedName: String): String =
        "${merchantName.trim().uppercase()}|${normalizedName.trim().uppercase()}"

    fun barcodeKey(barcode: String): String = "BARCODE|${barcode.trim()}"
}

@Serializable
enum class NutritionSource(val labelEs: String) {
    BARCODE("Código de barras (OFF)"),
    OFF_SEARCH("Open Food Facts"),
    OFFLINE_FRESH("Catálogo fresco local"),
    MANUAL("Manual")
}

@Serializable
enum class MatchConfidence(val labelEs: String) {
    EXACT("Código de barras exacto"),
    HIGH("Coincidencia alta"),
    MEDIUM("Coincidencia media"),
    LOW("Estimación orientativa")
}

@Serializable
enum class AdditiveRiskLevel(
    val labelEs: String,
    val penaltyPoints: Int,
    val colorHex: Long
) {
    SAFE("Sin riesgo", 0, 0xFF2D6A4F),
    LOW("Riesgo bajo", 3, 0xFF6A994E),
    MODERATE("Riesgo moderado", 10, 0xFFD97706),
    HIGH("Riesgo alto", 25, 0xFFC84B31)
}

@Serializable
enum class HealthScoreTier(val labelEs: String, val colorHex: Long) {
    EXCELENTE("Excelente", 0xFF2D6A4F),
    BUENO("Bueno", 0xFF6A994E),
    MEDIOCRE("Mediocre", 0xFFD97706),
    MALO("Malo", 0xFFC84B31);

    companion object {
        fun fromScore(score: Int): HealthScoreTier = when {
            score >= 75 -> EXCELENTE
            score >= 50 -> BUENO
            score >= 25 -> MEDIOCRE
            else -> MALO
        }
    }
}

@Serializable
enum class DietaryFoodGroup(
    val displayName: String,
    val emoji: String,
    val targetMonthlyCount: Int,
    val isLimitGroup: Boolean = false
) {
    VERDURAS("Verduras y hortalizas", "🥦", 10),
    FRUTAS("Frutas frescas", "🍎", 10),
    LEGUMBRES("Legumbres", "🫘", 4),
    PESCADO_AZUL("Pescado azul (Omega-3)", "🐟", 3),
    PESCADO_BLANCO_MARISCO("Pescado blanco y marisco", "🦐", 2),
    CARNES_BLANCAS_HUEVOS("Aves y huevos", "🥚", 6),
    CARNES_ROJAS_PROCESADAS("Carnes rojas / procesadas", "🥩", 4, isLimitGroup = true),
    LACTEOS("Lácteos y fermentados", "🥛", 6),
    CEREALES_INTEGRALES_FRUTOS_SECOS("Cereales integrales y frutos secos", "🌾", 4),
    GRASAS_SALUDABLES("Aceite de oliva y grasas sanas", "🫒", 1),
    ULTRAPROCESADOS_DULCES("Ultraprocesados y dulces", "🍕", 4, isLimitGroup = true),
    AGUA_BEBIDAS("Agua e infusiones", "💧", 2)
}

@Serializable
data class NutrimentsPer100g(
    val energyKcal: Double? = null,
    val fatG: Double? = null,
    val saturatedFatG: Double? = null,
    val carbsG: Double? = null,
    val sugarsG: Double? = null,
    val fiberG: Double? = null,
    val proteinsG: Double? = null,
    val saltG: Double? = null
)

@Serializable
data class AdditiveFinding(
    val code: String,
    val nameEs: String,
    val risk: AdditiveRiskLevel,
    val noteEs: String
)

@Serializable
data class HealthierAlternative(
    val barcode: String,
    val name: String,
    val brand: String = "",
    val store: String = "",
    val score: Int,
    val nutriScoreGrade: String? = null,
    val novaGroup: Int? = null,
    val imageUrl: String? = null,
    val reasonEs: String = ""
)

@Serializable
data class ProductNutrition(
    val matchKey: String,
    val barcode: String? = null,
    val matchedProductName: String,
    val matchedBrand: String = "",
    val imageUrl: String? = null,
    val nutriScoreGrade: String? = null,
    val nutriScoreNumeric: Int? = null,
    val novaGroup: Int? = null,
    val ecoScoreGrade: String? = null,
    val isOrganic: Boolean = false,
    val healthScore: Int,
    val additives: List<AdditiveFinding> = emptyList(),
    val nutriments: NutrimentsPer100g = NutrimentsPer100g(),
    val positives: List<String> = emptyList(),
    val negatives: List<String> = emptyList(),
    val leafCategoryTag: String? = null,
    val foodGroup: DietaryFoodGroup = DietaryFoodGroup.ULTRAPROCESADOS_DULCES,
    val keyMicronutrients: List<String> = emptyList(),
    val alternatives: List<HealthierAlternative> = emptyList(),
    val source: NutritionSource = NutritionSource.OFF_SEARCH,
    val confidence: MatchConfidence = MatchConfidence.MEDIUM,
    val updatedAt: Long = System.currentTimeMillis()
) {
    val tier: HealthScoreTier
        get() = HealthScoreTier.fromScore(healthScore)
}

enum class DietWindow(val key: String, val label: String, val days: Int?) {
    DAYS_14("14d", "14 días", 14),
    DAYS_30("30d", "30 días", 30),
    DAYS_90("90d", "90 días", 90),
    ALL("all", "Todo", null)
}

enum class GapSeverity {
    HIGH,
    MEDIUM,
    INFO
}

data class NutrientGapAlert(
    val title: String,
    val missingNutrients: List<String>,
    val explanation: String,
    val suggestedFoods: List<String>,
    val severity: GapSeverity
)

data class FoodGroupStatus(
    val group: DietaryFoodGroup,
    val purchaseCount: Int,
    val spendEur: Double,
    val statusLabel: String,
    val isHealthyState: Boolean
)

data class StapleImprovementItem(
    val merchantName: String,
    val normalizedName: String,
    val matchKey: String,
    val purchaseCount: Int,
    val nutrition: ProductNutrition
)

@Serializable
data class AiDietCoachingReport(
    val headline: String,
    val strengths: List<String>,
    val watchouts: List<String>,
    val nutrientFocus: List<String>,
    val nextShoppingSuggestions: List<String>,
    val generatedByEngine: String = "",
    val generatedAt: Long = System.currentTimeMillis()
)

data class DietWindowReport(
    val window: DietWindow,
    val receiptsAnalyzed: Int,
    val foodItemsCount: Int,
    val evaluatedItemsCount: Int,
    val pendingItemsCount: Int,
    val averageScore: Int?,
    val nova1Pct: Int,
    val nova23Pct: Int,
    val nova4Pct: Int,
    val foodGroupStatuses: List<FoodGroupStatus>,
    val detectedGaps: List<NutrientGapAlert>,
    val lowestScoredStaples: List<StapleImprovementItem>,
    val basketHash: String
)

data class NutritionSyncProgress(
    val isRunning: Boolean = false,
    val current: Int = 0,
    val total: Int = 0,
    val currentLabel: String = "",
    val error: String? = null,
    val completedMessage: String? = null
)
