package com.rherale.centimo.ai

import com.rherale.centimo.domain.AiDietCoachingReport
import com.rherale.centimo.domain.DietWindowReport
import org.json.JSONArray
import org.json.JSONObject

object NutritionInsightPrompts {

    val SYSTEM_PROMPT = """
Eres un guía práctico de compra saludable y educación nutricional en supermercados de España.
Analiza los datos agregados de la cesta de la compra del usuario y devuelve EXCLUSIVAMENTE un objeto JSON válido con consejos claros, positivos, realistas y accionables en español.

REGLAS ESTRICTAS:
1. NO emitas diagnósticos médicos ni afirmes enfermedades o déficits clínicos; habla siempre en términos orientativos de variedad de la cesta ("posible menor aporte", "conviene reforzar en tus compras").
2. Propón alimentos concretos disponibles en supermercados españoles (Mercadona, Consum, Lidl, Carrefour, mercados de barrio).
3. Sé conciso: máximo 3–4 puntos por lista.
""".trimIndent()

    val AI_DIET_JSON_SCHEMA = """
{
  "type": "object",
  "properties": {
    "headline": {"type": "string"},
    "strengths": {"type": "array", "items": {"type": "string"}},
    "watchouts": {"type": "array", "items": {"type": "string"}},
    "nutrientFocus": {"type": "array", "items": {"type": "string"}},
    "nextShoppingSuggestions": {"type": "array", "items": {"type": "string"}}
  },
  "required": ["headline", "strengths", "watchouts", "nutrientFocus", "nextShoppingSuggestions"]
}
""".trimIndent()

    fun buildBasketPrompt(report: DietWindowReport, topMerchants: List<String>): String = buildString {
        appendLine("Resumen cesta últimos ${report.window.label}:")
        appendLine("- Facturas analizadas: ${report.receiptsAnalyzed} · Artículos alimentarios: ${report.foodItemsCount} (evaluados: ${report.evaluatedItemsCount})")
        appendLine("- Nota media tipo Yuka: ${report.averageScore ?: "N/D"}/100")
        appendLine("- Procesamiento: NOVA 1 frescos ${report.nova1Pct}%, NOVA 2-3 ${report.nova23Pct}%, NOVA 4 ultraprocesados ${report.nova4Pct}%")
        if (topMerchants.isNotEmpty()) {
            appendLine("- Comercios habituales: ${topMerchants.joinToString(", ")}")
        }
        appendLine("- Grupos alimentarios:")
        report.foodGroupStatuses.forEach { st ->
            appendLine("  * ${st.group.displayName}: ${st.purchaseCount} compras (${st.statusLabel})")
        }
        if (report.detectedGaps.isNotEmpty()) {
            appendLine("- Alertas detectadas:")
            report.detectedGaps.forEach { gap ->
                appendLine("  * ${gap.title} -> Nutrientes: ${gap.missingNutrients.joinToString(", ")}")
            }
        }
        if (report.lowestScoredStaples.isNotEmpty()) {
            appendLine("- Recurrentes con peor nota:")
            report.lowestScoredStaples.forEach { s ->
                appendLine("  * ${s.normalizedName} (${s.merchantName}, ${s.purchaseCount}x, nota ${s.nutrition.healthScore}/100)")
            }
        }
        appendLine("Devuelve únicamente el JSON siguiendo el esquema.")
    }

    fun parseCoachingJson(rawText: String, engineLabel: String): AiDietCoachingReport? {
        val cleaned = extractJsonObject(rawText) ?: return null
        return try {
            val obj = JSONObject(cleaned)
            val headline = obj.optString("headline", "").trim()
            if (headline.isBlank()) return null
            AiDietCoachingReport(
                headline = headline,
                strengths = obj.optJSONArray("strengths").toStringList(),
                watchouts = obj.optJSONArray("watchouts").toStringList(),
                nutrientFocus = obj.optJSONArray("nutrientFocus").toStringList(),
                nextShoppingSuggestions = obj.optJSONArray("nextShoppingSuggestions").toStringList(),
                generatedByEngine = engineLabel,
                generatedAt = System.currentTimeMillis()
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun extractJsonObject(raw: String): String? {
        val trimmed = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        if (start == -1 || end <= start) return null
        return trimmed.substring(start, end + 1)
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { idx ->
            optString(idx, "").trim().takeIf { it.isNotBlank() }
        }.take(5)
    }
}
