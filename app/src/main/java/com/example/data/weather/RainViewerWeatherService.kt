package com.example.data.weather

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class WeatherRadarFrame(
    val timestampSeconds: Long,
    val path: String
)

data class WeatherRadarMetadata(
    val host: String,
    val generatedSeconds: Long,
    val frames: List<WeatherRadarFrame>
) {
    val latestFrame: WeatherRadarFrame?
        get() = frames.maxByOrNull { it.timestampSeconds }

    /**
     * Builds a RainViewer public free-tier PNG tile URL (Universal Blue color scheme 2,
     * smoothed + snow 1_1, zoom clamped to RainViewer's free-tier max zoom 7).
     */
    fun buildTileUrl(frame: WeatherRadarFrame, zoom: Int, x: Int, y: Int): String {
        val cleanHost = host.trimEnd('/')
        val cleanPath = if (frame.path.startsWith("/")) frame.path else "/${frame.path}"
        val clampedZoom = zoom.coerceIn(0, MAX_FREE_TIER_ZOOM)
        return "$cleanHost$cleanPath/$TILE_SIZE/$clampedZoom/$x/$y/$COLOR_SCHEME_UNIVERSAL_BLUE/$OPTIONS_SMOOTH_SNOW.png"
    }

    companion object {
        const val MAX_FREE_TIER_ZOOM = 7
        const val TILE_SIZE = 256
        const val COLOR_SCHEME_UNIVERSAL_BLUE = 2
        const val OPTIONS_SMOOTH_SNOW = "1_1"
    }
}

@Serializable
private data class RainViewerMapsResponseDto(
    val generated: Long = 0L,
    val host: String = "",
    val radar: RainViewerRadarBlockDto? = null
)

@Serializable
private data class RainViewerRadarBlockDto(
    val past: List<RainViewerFrameDto> = emptyList(),
    val nowcast: List<RainViewerFrameDto> = emptyList()
)

@Serializable
private data class RainViewerFrameDto(
    val time: Long = 0L,
    val path: String = ""
)

object RainViewerResponseParser {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    fun parseWeatherMapsResponse(rawJson: String): Result<WeatherRadarMetadata> = runCatching {
        val dto = json.decodeFromString(RainViewerMapsResponseDto.serializer(), rawJson)
        val host = dto.host.trim()
        if (host.isEmpty()) {
            error("Weather radar response missing tile host.")
        }

        val pastFrames = dto.radar?.past.orEmpty()
            .filter { it.time > 0L && it.path.isNotBlank() }
            .map { WeatherRadarFrame(timestampSeconds = it.time, path = it.path.trim()) }
            .sortedBy { it.timestampSeconds }

        if (pastFrames.isEmpty()) {
            error("No live precipitation radar frames available.")
        }

        WeatherRadarMetadata(
            host = host,
            generatedSeconds = dto.generated,
            frames = pastFrames
        )
    }
}

class RainViewerWeatherService(
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()
) {
    suspend fun fetchLatestRadar(): Result<WeatherRadarMetadata> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(WEATHER_MAPS_URL)
                .get()
                .header("Accept", "application/json")
                .header("User-Agent", "FieldFleetManager/1.0 (Android osmdroid)")
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error("Weather radar unavailable (HTTP ${response.code}).")
                }
                RainViewerResponseParser.parseWeatherMapsResponse(body).getOrThrow()
            }
        }
    }

    companion object {
        const val WEATHER_MAPS_URL = "https://api.rainviewer.com/public/weather-maps.json"
    }
}
