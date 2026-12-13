package com.rherale.centimo.nutrition

import com.rherale.centimo.BuildConfig
import com.rherale.centimo.domain.DietaryFoodGroup
import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.domain.HealthierAlternative
import com.rherale.centimo.domain.MatchConfidence
import com.rherale.centimo.domain.NutrimentsPer100g
import com.rherale.centimo.domain.NutritionSource
import com.rherale.centimo.domain.ProductNutrition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class OffProductDetail(
    val candidate: OffProductCandidate,
    val nutriments: NutrimentsPer100g
)

class OpenFoodFactsClient(
    private val client: OkHttpClient = defaultHttpClient(),
    private val searchUrl: String = "https://search.openfoodfacts.org/search",
    private val legacySearchUrl: String = "https://es.openfoodfacts.org/cgi/search.pl",
    private val productBaseUrl: String = "https://world.openfoodfacts.org/api/v2/product",
    private val minSearchIntervalMs: Long = 650L
) {

    private val rateMutex = Mutex()
    private var lastSearchAtMs = 0L

    private val userAgent = "Centimo/${BuildConfig.VERSION_NAME} (https://rherale.github.io/Centimo/)"

    suspend fun searchProducts(query: String, pageSize: Int = 5): List<OffProductCandidate> =
        withContext(Dispatchers.IO) {
            val clean = query.replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (clean.length < 2) return@withContext emptyList()

            throttleSearch()

            val encoded = URLEncoder.encode(clean, "UTF-8")
            val primaryUrl =
                "$searchUrl?q=$encoded&langs=es&page_size=$pageSize&fields=$SEARCH_FIELDS"
            val primary = executeGetJson(primaryUrl)
            val hits = primary?.optJSONArray("hits")?.let { parseCandidatesArray(it) }.orEmpty()
            if (hits.isNotEmpty()) return@withContext hits

            val fallbackUrl =
                "$legacySearchUrl?search_terms=$encoded&search_simple=1&action=process&json=1&page_size=$pageSize&fields=$SEARCH_FIELDS"
            val legacy = executeGetJson(fallbackUrl)
            legacy?.optJSONArray("products")?.let { parseCandidatesArray(it) }.orEmpty()
        }

    suspend fun fetchProductByBarcode(barcode: String): OffProductDetail? =
        withContext(Dispatchers.IO) {
            val cleanCode = barcode.trim().filter { it.isDigit() }
            if (cleanCode.isEmpty()) return@withContext null

            val url = "$productBaseUrl/$cleanCode.json?fields=$DETAIL_FIELDS"
            val root = executeGetJson(url) ?: return@withContext null
            val productObj = root.optJSONObject("product") ?: return@withContext null
            val cand = parseCandidateObject(productObj, fallbackCode = cleanCode) ?: return@withContext null
            val nutriments = parseNutriments(productObj.optJSONObject("nutriments"))
            OffProductDetail(candidate = cand, nutriments = nutriments)
        }

    suspend fun findHealthierAlternatives(
        leafCategoryTag: String,
        currentScore: Int,
        currentBarcode: String?,
        preferredStore: String?
    ): List<HealthierAlternative> = withContext(Dispatchers.IO) {
        val cleanTag = leafCategoryTag.trim()
        if (cleanTag.isBlank()) return@withContext emptyList()

        throttleSearch()
        val lucene = """categories:"$cleanTag" AND countries:"en:spain" AND (nutriscore_grade:a OR nutriscore_grade:b)"""
        val encoded = URLEncoder.encode(lucene, "UTF-8")
        val url = "$searchUrl?q=$encoded&page_size=8&fields=$SEARCH_FIELDS"
        val json = executeGetJson(url) ?: return@withContext emptyList()
        val hits = json.optJSONArray("hits")?.let { parseCandidatesArray(it) }.orEmpty()

        val preferredHints = preferredStore?.let { ProductMatchScorer.brandHintsForMerchant(it) }.orEmpty()
        val minTargetScore = (currentScore + 12).coerceAtMost(85)

        val scored = hits.mapNotNull { cand ->
            if (!currentBarcode.isNullOrBlank() && cand.code == currentBarcode) return@mapNotNull null
            if (cand.name.isBlank()) return@mapNotNull null

            val evaluated = HealthScoreCalculator.calculate(
                matchKey = "alt|${cand.code}",
                barcode = cand.code,
                matchedProductName = cand.name,
                matchedBrand = cand.brands,
                imageUrl = cand.imageUrl,
                nutriScoreGrade = cand.nutriScoreGrade,
                nutriScoreNumeric = cand.nutriScoreNumeric,
                novaGroup = cand.novaGroup,
                ecoScoreGrade = cand.ecoScoreGrade,
                labelsTags = cand.labelsTags,
                additiveTags = cand.additivesTags,
                foodGroup = DietaryFoodGroup.VERDURAS,
                source = NutritionSource.OFF_SEARCH,
                confidence = MatchConfidence.MEDIUM
            )
            if (evaluated.healthScore < minTargetScore) return@mapNotNull null

            val storeOrBrand = "${cand.stores} ${cand.brands}".lowercase()
            val sameStore = preferredHints.any { it in storeOrBrand }
            val storeLabel = cand.stores.ifBlank { cand.brands }
            val delta = evaluated.healthScore - currentScore
            val reason = buildString {
                if (delta > 0) append("+$delta pts")
                cand.nutriScoreGrade?.uppercase()?.let {
                    if (isNotEmpty()) append(" · ")
                    append("Nutri-Score $it")
                }
                if (cand.additivesTags.isEmpty()) {
                    if (isNotEmpty()) append(" · ")
                    append("Sin aditivos")
                }
            }
            sameStore to HealthierAlternative(
                barcode = cand.code,
                name = cand.name,
                brand = cand.brands,
                store = storeLabel,
                score = evaluated.healthScore,
                nutriScoreGrade = cand.nutriScoreGrade?.uppercase(),
                novaGroup = cand.novaGroup,
                imageUrl = cand.imageUrl,
                reasonEs = reason
            )
        }

        scored.sortedWith(
            compareByDescending<Pair<Boolean, HealthierAlternative>> { it.first }
                .thenByDescending { it.second.score }
        ).map { it.second }.take(3)
    }

    fun toProductNutrition(
        matchKey: String,
        rawOrNormalizedName: String,
        category: ExpenseCategory,
        candidate: OffProductCandidate,
        nutriments: NutrimentsPer100g = NutrimentsPer100g(),
        source: NutritionSource,
        confidence: MatchConfidence
    ): ProductNutrition {
        val foodGroup = FreshFoodNutritionCatalog.classifyFoodGroup(
            normalizedName = "${candidate.name} $rawOrNormalizedName",
            category = category,
            categoriesTags = candidate.categoriesTags,
            novaGroup = candidate.novaGroup
        )
        val leafTag = candidate.categoriesTags.lastOrNull()
        return HealthScoreCalculator.calculate(
            matchKey = matchKey,
            barcode = candidate.code.takeIf { it.isNotBlank() },
            matchedProductName = candidate.name.ifBlank { rawOrNormalizedName },
            matchedBrand = candidate.brands,
            imageUrl = candidate.imageUrl,
            nutriScoreGrade = candidate.nutriScoreGrade,
            nutriScoreNumeric = candidate.nutriScoreNumeric,
            novaGroup = candidate.novaGroup,
            ecoScoreGrade = candidate.ecoScoreGrade,
            labelsTags = candidate.labelsTags,
            additiveTags = candidate.additivesTags,
            nutriments = nutriments,
            leafCategoryTag = leafTag,
            foodGroup = foodGroup,
            source = source,
            confidence = confidence
        )
    }

    private suspend fun throttleSearch() {
        if (minSearchIntervalMs <= 0L) return
        rateMutex.withLock {
            val elapsed = System.currentTimeMillis() - lastSearchAtMs
            if (elapsed in 0 until minSearchIntervalMs) {
                delay(minSearchIntervalMs - elapsed)
            }
            lastSearchAtMs = System.currentTimeMillis()
        }
    }

    private fun executeGetJson(url: String): JSONObject? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Accept", "application/json")
            .get()
            .build()
        return try {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = resp.body.string()
                if (raw.isBlank()) null else JSONObject(raw)
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun parseCandidatesArray(array: JSONArray): List<OffProductCandidate> {
        val out = mutableListOf<OffProductCandidate>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            parseCandidateObject(obj)?.let { out += it }
        }
        return out
    }

    private fun parseCandidateObject(obj: JSONObject, fallbackCode: String = ""): OffProductCandidate? {
        val code = obj.optString("code", fallbackCode).ifBlank { fallbackCode }
        val name = obj.optString("product_name_es", "").trim()
            .ifBlank { obj.optString("product_name", "").trim() }
        if (name.isBlank() && code.isBlank()) return null

        val brands = readStringOrTags(obj, "brands")
        val stores = readStringOrTags(obj, "stores")
        val nutriScoreGrade = obj.optString("nutriscore_grade", "")
            .trim()
            .lowercase()
            .takeIf { it in setOf("a", "b", "c", "d", "e") }
        val nutriScoreNumeric = if (obj.has("nutriscore_score") && !obj.isNull("nutriscore_score")) {
            obj.optInt("nutriscore_score")
        } else {
            null
        }
        val nova = obj.optInt("nova_group", 0).takeIf { it in 1..4 }
        val eco = obj.optString("ecoscore_grade", "")
            .trim()
            .lowercase()
            .takeIf { it in setOf("a", "b", "c", "d", "e") }

        return OffProductCandidate(
            code = code,
            name = name.ifBlank { "Producto $code" },
            brands = brands,
            stores = stores,
            nutriScoreGrade = nutriScoreGrade,
            nutriScoreNumeric = nutriScoreNumeric,
            novaGroup = nova,
            ecoScoreGrade = eco,
            labelsTags = readStringArray(obj.optJSONArray("labels_tags")),
            additivesTags = readStringArray(obj.optJSONArray("additives_tags")),
            categoriesTags = readStringArray(obj.optJSONArray("categories_tags")),
            imageUrl = obj.optString("image_small_url", "").trim().takeIf { it.startsWith("http") }
        )
    }

    private fun parseNutriments(obj: JSONObject?): NutrimentsPer100g {
        if (obj == null) return NutrimentsPer100g()
        return NutrimentsPer100g(
            energyKcal = obj.optDoubleOrNull("energy-kcal_100g") ?: obj.optDoubleOrNull("energy-kcal"),
            fatG = obj.optDoubleOrNull("fat_100g"),
            saturatedFatG = obj.optDoubleOrNull("saturated-fat_100g"),
            carbsG = obj.optDoubleOrNull("carbohydrates_100g"),
            sugarsG = obj.optDoubleOrNull("sugars_100g"),
            fiberG = obj.optDoubleOrNull("fiber_100g"),
            proteinsG = obj.optDoubleOrNull("proteins_100g"),
            saltG = obj.optDoubleOrNull("salt_100g")
        )
    }

    private fun readStringOrTags(obj: JSONObject, key: String): String {
        val raw = obj.opt(key) ?: return ""
        val tokens = when (raw) {
            is JSONArray -> (0 until raw.length()).mapNotNull { idx ->
                raw.optString(idx, "").trim().takeIf { it.isNotBlank() }
            }
            is String -> raw.split(',').map { it.trim() }.filter { it.isNotBlank() }
            else -> emptyList()
        }
        return tokens.joinToString(", ") { token ->
            token.replace(Regex("""^[a-z]{2}:"""), "").trim()
        }
    }

    private fun readStringArray(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { idx ->
            arr.optString(idx, "").trim().takeIf { it.isNotBlank() }
        }
    }

    private fun JSONObject.optDoubleOrNull(key: String): Double? {
        if (!has(key) || isNull(key)) return null
        val v = optDouble(key, Double.NaN)
        return if (v.isNaN() || v.isInfinite()) null else v
    }

    companion object {
        private const val SEARCH_FIELDS =
            "code,product_name,product_name_es,brands,stores,nutriscore_grade,nutriscore_score,nova_group,additives_tags,ecoscore_grade,labels_tags,categories_tags,image_small_url"
        private const val DETAIL_FIELDS = "$SEARCH_FIELDS,nutriments"

        private fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }
}
