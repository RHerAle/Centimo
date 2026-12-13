package com.rherale.centimo.analytics

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import com.rherale.centimo.BuildConfig
import com.rherale.centimo.data.ReceiptRepository
import com.rherale.centimo.domain.GeocodedStoreLocation
import com.rherale.centimo.domain.Receipt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Geocodifica únicamente direcciones públicas de comercios/tiendas (nunca ubicación del usuario)
 * mediante Android Geocoder + respaldo OpenStreetMap Nominatim y caché en SQLite.
 */
class StoreGeocoder(
    private val context: Context,
    private val repository: ReceiptRepository,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
) {

    suspend fun geocodeMissingStores(receipts: List<Receipt>): Int = withContext(Dispatchers.IO) {
        val uniqueStores = receipts.groupBy { locationKey(it) }
            .mapValues { (_, list) -> list.first() }
        val existing = repository.storeLocations.value
        var resolvedCount = 0

        for ((key, sample) in uniqueStores) {
            if (existing.containsKey(key)) continue
            val query = buildQuery(sample)
            if (query.isBlank()) continue

            val coords = geocodeWithAndroid(query) ?: geocodeWithNominatim(query)
            if (coords != null) {
                val loc = GeocodedStoreLocation(
                    locationKey = key,
                    merchantName = sample.merchantName,
                    addressLabel = sample.fullLocationLabel.ifBlank { sample.city },
                    latitude = coords.first,
                    longitude = coords.second
                )
                repository.upsertStoreLocation(loc)
                resolvedCount++
            }
        }
        resolvedCount
    }

    private suspend fun geocodeWithAndroid(query: String): Pair<Double, Double>? {
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(context, Locale.forLanguageTag("es-ES"))
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                suspendCancellableCoroutine { cont ->
                    geocoder.getFromLocationName(query, 1, object : Geocoder.GeocodeListener {
                        override fun onGeocode(addresses: MutableList<Address>) {
                            val first = addresses.firstOrNull()
                            cont.resume(first?.let { it.latitude to it.longitude })
                        }

                        override fun onError(errorMessage: String?) {
                            cont.resume(null)
                        }
                    })
                }
            } else {
                @Suppress("DEPRECATION")
                val list = geocoder.getFromLocationName(query, 1)
                list?.firstOrNull()?.let { it.latitude to it.longitude }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun geocodeWithNominatim(query: String): Pair<Double, Double>? {
        delay(1100L) // Límite cortés de OpenStreetMap Nominatim (<= 1 req/s)
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://nominatim.openstreetmap.org/search?format=json&limit=1&countrycodes=es&q=$encoded"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Centimo/${BuildConfig.VERSION_NAME} (https://rherale.github.io/Centimo/)")
            .get()
            .build()
        return try {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val arr = JSONArray(resp.body.string())
                if (arr.length() == 0) return null
                val obj = arr.getJSONObject(0)
                val lat = obj.optString("lat").toDoubleOrNull() ?: return null
                val lon = obj.optString("lon").toDoubleOrNull() ?: return null
                lat to lon
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun buildQuery(r: Receipt): String {
        val street = r.storeAddress.trim().takeIf {
            it.isNotBlank() && "TIENDA " !in it.uppercase()
        } ?: r.storeBranch.trim().takeIf { it.isNotBlank() }
        val city = r.city.trim().ifBlank { "Valencia" }
        return listOfNotNull(
            street?.let { "${r.merchantName} $it" } ?: r.merchantName,
            city,
            "España"
        ).joinToString(", ")
    }

    companion object {
        fun locationKey(r: Receipt): String =
            listOf(r.merchantName, r.storeBranch, r.storeAddress, r.city).joinToString("|")
    }
}
