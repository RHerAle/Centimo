package com.rherale.centimo.nutrition

import com.rherale.centimo.domain.MatchConfidence

data class OffProductCandidate(
    val code: String,
    val name: String,
    val brands: String,
    val stores: String,
    val nutriScoreGrade: String?,
    val nutriScoreNumeric: Int?,
    val novaGroup: Int?,
    val ecoScoreGrade: String?,
    val labelsTags: List<String>,
    val additivesTags: List<String>,
    val categoriesTags: List<String>,
    val imageUrl: String?
)

object ProductMatchScorer {

    private val MERCHANT_BRAND_HINTS = mapOf(
        "MERCADONA" to listOf("hacendado", "mercadona"),
        "CONSUM" to listOf("consum", "sannia", "kyrey"),
        "LIDL" to listOf("lidl", "milbona", "chef select", "trattoria", "alesto", "solevita", "cimarosa"),
        "CARREFOUR" to listOf("carrefour", "carrefour bio", "simpl"),
        "ALCAMPO" to listOf("alcampo", "auchan"),
        "DIA" to listOf("dia", "al punto", "seleccion mundial"),
        "EL CORTE" to listOf("el corte ingles", "aliada")
    )

    private val ABBREVIATIONS = mapOf(
        "CONS" to "consum",
        "HAC" to "hacendado",
        "NAT" to "natural",
        "TROZ" to "troceada",
        "PRECOC" to "precocido",
        "INTEG" to "integral",
        "DESN" to "desnatada",
        "SEMI" to "semidesnatada",
        "PECH" to "pechuga",
        "Q" to "queso",
        "T" to "tomate",
        "FRIT" to "frito",
        "OLIV" to "oliva",
        "SALT" to "salteado",
        "CAMP" to "campestre",
        "BIZC" to "bizcocho",
        "CHOC" to "chocolate",
        "GAL" to "galletas",
        "BARB" to "barbacoa",
        "YOG" to "yogur",
        "AZUC" to "azucar"
    )

    private val STOP_WORDS = setOf(
        "de", "del", "la", "las", "el", "los", "con", "sin", "en", "y", "a", "al",
        "para", "por", "en", "ud", "uds", "kg", "gr", "g", "ml", "cl", "l", "pack"
    )

    fun expandReceiptText(merchantName: String, rawName: String, normalizedName: String): String {
        val base = normalizedName.ifBlank { rawName }
        val expandedTokens = base
            .replace("S/AZUC", "sin azucar", ignoreCase = true)
            .replace("S/SEMILL", "sin semillas", ignoreCase = true)
            .replace("S/LACT", "sin lactosa", ignoreCase = true)
            .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
            .split(Regex("""\s+"""))
            .filter { it.isNotBlank() }
            .mapNotNull { tok ->
                val upper = tok.uppercase()
                if (upper.matches(Regex("""^\d+(?:[GM]|ML|KG|CL|L)?$"""))) return@mapNotNull null
                val mapped = ABBREVIATIONS[upper] ?: tok.lowercase()
                mapped.takeIf { it.length >= 2 }
            }
        return expandedTokens.distinct().joinToString(" ")
    }

    fun buildSearchQuery(merchantName: String, rawName: String, normalizedName: String): String {
        val tokens = expandReceiptText(merchantName, rawName, normalizedName)
            .split(' ')
            .filter { it.length >= 3 && it !in STOP_WORDS }
            .take(4)
            .toMutableList()

        val storeHint = brandHintsForMerchant(merchantName).firstOrNull()
        if (storeHint != null && storeHint.lowercase() !in tokens && tokens.size <= 3) {
            tokens += storeHint
        }
        return tokens.joinToString(" ").trim()
    }

    fun brandHintsForMerchant(merchantName: String): List<String> {
        val up = merchantName.uppercase()
        return MERCHANT_BRAND_HINTS.entries
            .firstOrNull { it.key in up }
            ?.value
            ?: emptyList()
    }

    fun pickBest(
        merchantName: String,
        rawName: String,
        normalizedName: String,
        candidates: List<OffProductCandidate>
    ): Pair<OffProductCandidate, MatchConfidence>? {
        if (candidates.isEmpty()) return null

        val queryTokens = tokenizeMeaningful(expandReceiptText(merchantName, rawName, normalizedName))
        if (queryTokens.isEmpty()) return null
        val hints = brandHintsForMerchant(merchantName)

        var bestCandidate: OffProductCandidate? = null
        var bestScore = -1.0

        for (cand in candidates) {
            val candNameTokens = tokenizeMeaningful(cand.name)
            if (candNameTokens.isEmpty()) continue

            val exactOverlap = queryTokens.count { qt ->
                candNameTokens.any { ct -> ct == qt || (qt.length >= 4 && (ct.startsWith(qt) || qt.startsWith(ct))) }
            }
            if (exactOverlap == 0) continue

            val coverage = exactOverlap.toDouble() / queryTokens.size.toDouble()
            val precision = exactOverlap.toDouble() / maxOf(candNameTokens.size, 1).toDouble()
            val brandStoreBlob = "${cand.brands} ${cand.stores} ${cand.name}".lowercase()
            val brandBonus = if (hints.any { it in brandStoreBlob }) 0.25 else 0.0
            val completenessBonus =
                (if (!cand.nutriScoreGrade.isNullOrBlank()) 0.08 else 0.0) +
                    (if (cand.novaGroup != null) 0.06 else 0.0)

            val totalScore = (coverage * 0.65) + (precision * 0.20) + brandBonus + completenessBonus
            if (totalScore > bestScore) {
                bestScore = totalScore
                bestCandidate = cand
            }
        }

        val winner = bestCandidate ?: return null
        if (bestScore < 0.30) return null

        val confidence = when {
            bestScore >= 0.72 -> MatchConfidence.HIGH
            bestScore >= 0.45 -> MatchConfidence.MEDIUM
            else -> MatchConfidence.LOW
        }
        return winner to confidence
    }

    private fun tokenizeMeaningful(text: String): List<String> =
        FreshFoodNutritionCatalog.normalizeForSearch(text)
            .lowercase()
            .split(Regex("""[^a-z0-9]+"""))
            .filter { it.length >= 3 && it !in STOP_WORDS }
            .distinct()
}
