package com.example.data.geocoding

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import com.example.data.db.GeocodeCacheDao
import com.example.data.db.GeocodeCacheEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

data class GeoPointResult(
    val lat: Double,
    val lng: Double,
    val provider: String
)

@Serializable
private data class NominatimPlaceDto(
    val lat: String? = null,
    val lon: String? = null
)

class GeocodingService(
    private val context: Context,
    private val cacheDao: GeocodeCacheDao,
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()
) {
    private val nominatimMutex = Mutex()
    private var lastNominatimCallMs: Long = 0L

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun geocode(rawAddress: String?): GeoPointResult? {
        val cleaned = rawAddress?.trim().orEmpty()
        if (cleaned.isBlank()) return null

        val normalizedKey = normalizeAddress(cleaned)
        cacheDao.getByAddress(normalizedKey)?.let { cached ->
            return GeoPointResult(cached.lat, cached.lng, cached.provider)
        }

        // 1. Try Android's built-in Geocoder first
        val androidResult = geocodeWithAndroid(cleaned)
            ?: geocodeWithAndroid("$cleaned, United Kingdom")

        if (androidResult != null) {
            cacheDao.upsert(
                GeocodeCacheEntity(
                    normalizedAddress = normalizedKey,
                    lat = androidResult.lat,
                    lng = androidResult.lng,
                    provider = androidResult.provider
                )
            )
            return androidResult
        }

        // 2. Fall back to Nominatim (OpenStreetMap) with 1 req/sec rate limit and proper User-Agent
        val nominatimResult = geocodeWithNominatim(cleaned)
            ?: geocodeWithNominatim("$cleaned, UK")

        if (nominatimResult != null) {
            cacheDao.upsert(
                GeocodeCacheEntity(
                    normalizedAddress = normalizedKey,
                    lat = nominatimResult.lat,
                    lng = nominatimResult.lng,
                    provider = nominatimResult.provider
                )
            )
            return nominatimResult
        }

        return null
    }

    private suspend fun geocodeWithAndroid(query: String): GeoPointResult? =
        withContext(Dispatchers.IO) {
            if (!Geocoder.isPresent()) return@withContext null
            try {
                val geocoder = Geocoder(context, Locale.UK)
                val addresses: List<Address> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    suspendCancellableCoroutine { cont ->
                        geocoder.getFromLocationName(query, 1, object : Geocoder.GeocodeListener {
                            override fun onGeocode(results: MutableList<Address>) {
                                if (cont.isActive) cont.resume(results)
                            }

                            override fun onError(errorMessage: String?) {
                                if (cont.isActive) cont.resume(emptyList())
                            }
                        })
                    }
                } else {
                    @Suppress("DEPRECATION")
                    geocoder.getFromLocationName(query, 1).orEmpty()
                }
                val match = addresses.firstOrNull() ?: return@withContext null
                GeoPointResult(
                    lat = match.latitude,
                    lng = match.longitude,
                    provider = "android_geocoder"
                )
            } catch (_: Exception) {
                null
            }
        }

    private suspend fun geocodeWithNominatim(query: String): GeoPointResult? =
        withContext(Dispatchers.IO) {
            nominatimMutex.withLock {
                val now = System.currentTimeMillis()
                val elapsed = now - lastNominatimCallMs
                if (elapsed in 0 until NOMINATIM_MIN_INTERVAL_MS) {
                    delay(NOMINATIM_MIN_INTERVAL_MS - elapsed)
                }
                lastNominatimCallMs = System.currentTimeMillis()

                try {
                    val url = "https://nominatim.openstreetmap.org/search".toHttpUrl()
                        .newBuilder()
                        .addQueryParameter("q", query)
                        .addQueryParameter("format", "json")
                        .addQueryParameter("limit", "1")
                        .addQueryParameter("countrycodes", "gb")
                        .build()

                    val request = Request.Builder()
                        .url(url)
                        .header("User-Agent", "FieldFleetManager/1.0 (${context.packageName})")
                        .header("Accept", "application/json")
                        .build()

                    okHttpClient.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) return@withLock null
                        val body = response.body?.string().orEmpty()
                        if (body.isBlank()) return@withLock null
                        val results = json.decodeFromString<List<NominatimPlaceDto>>(body)
                        val first = results.firstOrNull() ?: return@withLock null
                        val lat = first.lat?.toDoubleOrNull() ?: return@withLock null
                        val lng = first.lon?.toDoubleOrNull() ?: return@withLock null
                        GeoPointResult(lat = lat, lng = lng, provider = "nominatim")
                    }
                } catch (_: Exception) {
                    null
                }
            }
        }

    companion object {
        private const val NOMINATIM_MIN_INTERVAL_MS = 1_100L

        fun normalizeAddress(address: String): String =
            address.trim().replace(Regex("\\s+"), " ").lowercase(Locale.UK)
    }
}
