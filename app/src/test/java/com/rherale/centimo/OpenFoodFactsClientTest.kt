package com.rherale.centimo

import com.rherale.centimo.domain.ExpenseCategory
import com.rherale.centimo.nutrition.OpenFoodFactsClient
import com.rherale.centimo.nutrition.ProductMatchScorer
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenFoodFactsClientTest {

    @Test
    fun `searchProducts sends User-Agent, parses array brands, and falls back to legacy search`() = runBlocking {
        var seenUserAgent = ""
        val interceptor = Interceptor { chain ->
            val req = chain.request()
            seenUserAgent = req.header("User-Agent").orEmpty()
            val url = req.url.toString()
            val (code, body) = when {
                url.contains("search.openfoodfacts.org") && url.contains("legacy") ->
                    200 to """{"hits":[]}"""
                url.contains("es.openfoodfacts.org/cgi/search.pl") ->
                    200 to """{"products":[{"code":"8480000123456","product_name":"Tomate frito Hacendado","brands":"Hacendado","nutriscore_grade":"b","nova_group":3}]}"""
                url.contains("search.openfoodfacts.org") ->
                    200 to """{"hits":[{"code":"8414807557056","brands":["xx:Consum"],"nutriscore_grade":"d","nutriscore_score":11,"nova_group":4,"product_name":"Pizza barbacoa consum"}]}"""
                else -> 404 to "{}"
            }
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("OK")
                .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
                .build()
        }

        val off = OpenFoodFactsClient(
            client = OkHttpClient.Builder().addInterceptor(interceptor).build(),
            minSearchIntervalMs = 0L
        )

        val hits = off.searchProducts("pizza barbacoa consum")
        assertTrue(seenUserAgent.startsWith("Centimo/"))
        assertEquals(1, hits.size)
        assertEquals("Consum", hits.first().brands)
        assertEquals("d", hits.first().nutriScoreGrade)

        val best = ProductMatchScorer.pickBest("Consum", "PIZZA BARBACOA CONS", "Pizza barbacoa Consum", hits)
        assertNotNull(best)

        val fallbackHits = off.searchProducts("legacy_trigger tomate frito")
        assertEquals(1, fallbackHits.size)
        assertEquals("Hacendado", fallbackHits.first().brands)
    }

    @Test
    fun `fetchProductByBarcode handles rate limit and parses nutriments cleanly`() = runBlocking {
        val interceptor = Interceptor { chain ->
            val req = chain.request()
            val url = req.url.toString()
            val (code, body) = when {
                url.contains("429000") -> 429 to """{"status":0}"""
                url.contains("8414807525581.json") -> 200 to """
                    {
                      "code":"8414807525581",
                      "product":{
                        "code":"8414807525581",
                        "product_name_es":"Pizza barbacoa Consum",
                        "brands":"Consum",
                        "nutriscore_grade":"d",
                        "nutriscore_score":11,
                        "nova_group":4,
                        "additives_tags":["en:e250","en:e450i","en:e450iii"],
                        "categories_tags":["en:meals","en:pizzas"],
                        "nutriments":{"energy-kcal_100g":247,"proteins_100g":11.2,"sugars_100g":3.4,"salt_100g":1.65}
                      }
                    }
                """.trimIndent()
                url.contains("search.openfoodfacts.org") -> 200 to """
                    {
                      "hits":[
                        {"code":"8414807525581","product_name":"Misma pizza","brands":["Consum"],"nutriscore_grade":"a","nova_group":1},
                        {"code":"111111","product_name":"Pizza veggie integral","brands":["Hacendado"],"stores":["Mercadona"],"nutriscore_grade":"a","nova_group":3},
                        {"code":"222222","product_name":"Pizza ligera Consum","brands":["Consum"],"stores":["Consum"],"nutriscore_grade":"b","nova_group":3}
                      ]
                    }
                """.trimIndent()
                else -> 404 to "{}"
            }
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("OK")
                .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
                .build()
        }

        val off = OpenFoodFactsClient(
            client = OkHttpClient.Builder().addInterceptor(interceptor).build(),
            minSearchIntervalMs = 0L
        )

        val rateLimited = off.fetchProductByBarcode("429000")
        assertEquals(null, rateLimited)

        val detail = off.fetchProductByBarcode("8414807525581")
        assertNotNull(detail)
        val nutrition = off.toProductNutrition(
            matchKey = "CONSUM|PIZZA BARBACOA CONSUM",
            rawOrNormalizedName = "Pizza barbacoa Consum",
            category = ExpenseCategory.PLATOS_PREPARADOS,
            candidate = detail!!.candidate,
            nutriments = detail.nutriments,
            source = com.rherale.centimo.domain.NutritionSource.BARCODE,
            confidence = com.rherale.centimo.domain.MatchConfidence.EXACT
        )
        assertTrue(nutrition.healthScore <= 49)
        assertEquals(247, nutrition.nutriments.energyKcal?.toInt())

        val alts = off.findHealthierAlternatives(
            leafCategoryTag = "en:pizzas",
            currentScore = nutrition.healthScore,
            currentBarcode = "8414807525581",
            preferredStore = "Consum"
        )
        assertEquals(2, alts.size)
        // Misma cadena (Consum) priorizada primero
        assertEquals("222222", alts.first().barcode)
    }
}
