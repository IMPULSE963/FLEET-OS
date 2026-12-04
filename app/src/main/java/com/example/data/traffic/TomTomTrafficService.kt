package com.example.data.traffic

import com.example.util.LatLngPoint
import com.example.util.RouteSegmentType
import com.example.util.TrafficRouteGeometrySegment
import com.example.util.TrafficSeverity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Locale
import java.util.concurrent.TimeUnit

data class MatrixRouteCell(
    val originIndex: Int,
    val destinationIndex: Int,
    val lengthInMeters: Int,
    val travelTimeInSeconds: Int,
    val trafficDelayInSeconds: Int
)

data class ParsedTomTomLeg(
    val lengthInMeters: Int,
    val travelTimeInSeconds: Int,
    val trafficDelayInSeconds: Int,
    val points: List<LatLngPoint>
)

data class ParsedTrafficSection(
    val startPointIndex: Int,
    val endPointIndex: Int,
    val severity: TrafficSeverity,
    val delaySeconds: Int
)

data class ParsedTomTomRoute(
    val totalLengthInMeters: Int,
    val totalTravelTimeInSeconds: Int,
    val totalTrafficDelayInSeconds: Int,
    val legs: List<ParsedTomTomLeg>,
    val trafficSections: List<ParsedTrafficSection>
)

data class LegDescriptor(
    val type: RouteSegmentType,
    val sequenceNumber: Int
)

// --- Serializable DTOs for TomTom Matrix Routing v2 & Calculate Route v1 ---

@Serializable
private data class TomTomMatrixRequestDto(
    val options: TomTomMatrixOptionsDto,
    val origins: List<TomTomMatrixPointWrapperDto>,
    val destinations: List<TomTomMatrixPointWrapperDto>
)

@Serializable
private data class TomTomMatrixOptionsDto(
    val routeType: String = "fastest",
    val travelMode: String = "car",
    val traffic: Boolean = true
)

@Serializable
private data class TomTomMatrixPointWrapperDto(
    val point: TomTomLatLngDto
)

@Serializable
private data class TomTomLatLngDto(
    val latitude: Double,
    val longitude: Double
)

@Serializable
private data class TomTomMatrixResponseDto(
    val data: List<TomTomMatrixCellDto> = emptyList()
)

@Serializable
private data class TomTomMatrixCellDto(
    val originIndex: Int = 0,
    val destinationIndex: Int = 0,
    val routeSummary: TomTomSummaryDto? = null
)

@Serializable
private data class TomTomCalculateRouteResponseDto(
    val routes: List<TomTomRouteDto> = emptyList()
)

@Serializable
private data class TomTomRouteDto(
    val summary: TomTomSummaryDto? = null,
    val legs: List<TomTomLegDto> = emptyList(),
    val sections: List<TomTomSectionDto> = emptyList()
)

@Serializable
private data class TomTomSummaryDto(
    val lengthInMeters: Int = 0,
    val travelTimeInSeconds: Int = 0,
    val trafficDelayInSeconds: Int = 0
)

@Serializable
private data class TomTomLegDto(
    val summary: TomTomSummaryDto? = null,
    val points: List<TomTomLatLngDto> = emptyList()
)

@Serializable
private data class TomTomSectionDto(
    val startPointIndex: Int = 0,
    val endPointIndex: Int = 0,
    val sectionType: String = "",
    val magnitudeOfDelay: String? = null,
    val delay: Int = 0
)

/**
 * Pure Kotlin JSON parser and traffic-section geometry slicer for TomTom Routing API responses.
 */
object TomTomResponseParser {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    fun parseMatrixResponse(rawJson: String): Result<Map<Pair<Int, Int>, MatrixRouteCell>> =
        runCatching {
            val dto = json.decodeFromString(TomTomMatrixResponseDto.serializer(), rawJson)
            buildMap {
                dto.data.forEach { cell ->
                    val summary = cell.routeSummary ?: return@forEach
                    if (summary.travelTimeInSeconds > 0 || summary.lengthInMeters > 0) {
                        put(
                            cell.originIndex to cell.destinationIndex,
                            MatrixRouteCell(
                                originIndex = cell.originIndex,
                                destinationIndex = cell.destinationIndex,
                                lengthInMeters = summary.lengthInMeters,
                                travelTimeInSeconds = summary.travelTimeInSeconds,
                                trafficDelayInSeconds = summary.trafficDelayInSeconds
                            )
                        )
                    }
                }
            }
        }

    fun parseCalculateRouteResponse(rawJson: String): Result<ParsedTomTomRoute> =
        runCatching {
            val dto = json.decodeFromString(TomTomCalculateRouteResponseDto.serializer(), rawJson)
            val route = dto.routes.firstOrNull() ?: error("TomTom response contained no routes.")
            val summary = route.summary ?: TomTomSummaryDto()

            val legs = route.legs.map { leg ->
                val legSummary = leg.summary ?: TomTomSummaryDto()
                ParsedTomTomLeg(
                    lengthInMeters = legSummary.lengthInMeters,
                    travelTimeInSeconds = legSummary.travelTimeInSeconds,
                    trafficDelayInSeconds = legSummary.trafficDelayInSeconds,
                    points = leg.points.map { LatLngPoint(it.latitude, it.longitude) }
                )
            }

            val trafficSections = route.sections
                .filter { it.sectionType.equals("TRAFFIC", ignoreCase = true) }
                .mapNotNull { sec ->
                    if (sec.endPointIndex <= sec.startPointIndex) return@mapNotNull null
                    ParsedTrafficSection(
                        startPointIndex = sec.startPointIndex,
                        endPointIndex = sec.endPointIndex,
                        severity = mapSeverity(sec.magnitudeOfDelay, sec.delay),
                        delaySeconds = sec.delay
                    )
                }

            ParsedTomTomRoute(
                totalLengthInMeters = summary.lengthInMeters,
                totalTravelTimeInSeconds = summary.travelTimeInSeconds,
                totalTrafficDelayInSeconds = summary.trafficDelayInSeconds,
                legs = legs,
                trafficSections = trafficSections
            )
        }

    /**
     * Maps TomTom road legs and global-indexed TRAFFIC sections into typed, congestion-colored
     * polyline segments ready to render on osmdroid.
     */
    fun buildTrafficGeometrySegments(
        route: ParsedTomTomRoute,
        legDescriptors: List<LegDescriptor>
    ): List<TrafficRouteGeometrySegment> {
        val result = mutableListOf<TrafficRouteGeometrySegment>()
        var globalCursor = 0

        route.legs.forEachIndexed { legIndex, leg ->
            val pts = leg.points
            if (pts.size < 2) {
                globalCursor += pts.size
                return@forEachIndexed
            }

            val descriptor = legDescriptors.getOrElse(legIndex) {
                LegDescriptor(RouteSegmentType.JOB_LEG, legIndex + 1)
            }

            val legGlobalStart = globalCursor
            val legGlobalEnd = globalCursor + pts.lastIndex
            globalCursor += pts.size

            // For TRANSIT legs, keep clean dashed transit visual while retaining live ETA/delay
            if (descriptor.type == RouteSegmentType.TRANSIT) {
                result.add(
                    TrafficRouteGeometrySegment(
                        points = pts,
                        type = RouteSegmentType.TRANSIT,
                        severity = inferLegSeverity(leg.travelTimeInSeconds, leg.trafficDelayInSeconds),
                        sequenceNumber = descriptor.sequenceNumber,
                        travelTimeSeconds = leg.travelTimeInSeconds,
                        trafficDelaySeconds = leg.trafficDelayInSeconds,
                        distanceMeters = leg.lengthInMeters
                    )
                )
                return@forEachIndexed
            }

            // For JOB_LEG, split along any overlapping TRAFFIC sections so congestion hotspots
            // stand out clearly in Amber/Crimson over Emerald free-flow stretches.
            val overlapping = route.trafficSections
                .filter { it.endPointIndex > legGlobalStart && it.startPointIndex < legGlobalEnd }
                .sortedBy { it.startPointIndex }

            if (overlapping.isEmpty()) {
                result.add(
                    TrafficRouteGeometrySegment(
                        points = pts,
                        type = RouteSegmentType.JOB_LEG,
                        severity = inferLegSeverity(leg.travelTimeInSeconds, leg.trafficDelayInSeconds),
                        sequenceNumber = descriptor.sequenceNumber,
                        travelTimeSeconds = leg.travelTimeInSeconds,
                        trafficDelaySeconds = leg.trafficDelayInSeconds,
                        distanceMeters = leg.lengthInMeters
                    )
                )
            } else {
                var localCursor = 0
                for (sec in overlapping) {
                    val secLocalStart = (sec.startPointIndex - legGlobalStart).coerceIn(0, pts.lastIndex)
                    val secLocalEnd = (sec.endPointIndex - legGlobalStart).coerceIn(0, pts.lastIndex)

                    if (secLocalStart > localCursor) {
                        val freeSlice = pts.subList(localCursor, secLocalStart + 1)
                        if (freeSlice.size >= 2) {
                            result.add(
                                TrafficRouteGeometrySegment(
                                    points = freeSlice,
                                    type = RouteSegmentType.JOB_LEG,
                                    severity = TrafficSeverity.FREE_FLOW,
                                    sequenceNumber = descriptor.sequenceNumber
                                )
                            )
                        }
                    }

                    val clampedStart = secLocalStart.coerceAtLeast(localCursor)
                    if (secLocalEnd > clampedStart) {
                        val trafficSlice = pts.subList(clampedStart, secLocalEnd + 1)
                        if (trafficSlice.size >= 2) {
                            result.add(
                                TrafficRouteGeometrySegment(
                                    points = trafficSlice,
                                    type = RouteSegmentType.JOB_LEG,
                                    severity = sec.severity,
                                    sequenceNumber = descriptor.sequenceNumber,
                                    trafficDelaySeconds = sec.delaySeconds
                                )
                            )
                        }
                        localCursor = secLocalEnd
                    }
                }

                if (localCursor < pts.lastIndex) {
                    val tailSlice = pts.subList(localCursor, pts.size)
                    if (tailSlice.size >= 2) {
                        result.add(
                            TrafficRouteGeometrySegment(
                                points = tailSlice,
                                type = RouteSegmentType.JOB_LEG,
                                severity = TrafficSeverity.FREE_FLOW,
                                sequenceNumber = descriptor.sequenceNumber
                            )
                        )
                    }
                }
            }
        }

        return result
    }

    internal fun mapSeverity(magnitudeOfDelay: String?, delaySeconds: Int): TrafficSeverity {
        val norm = magnitudeOfDelay?.trim()?.lowercase(Locale.UK).orEmpty()
        return when {
            norm.contains("major") || norm.contains("severe") || norm.contains("closed") || norm == "3" || norm == "4" ->
                TrafficSeverity.HEAVY
            norm.contains("moderate") || norm == "2" ->
                TrafficSeverity.MODERATE
            norm.contains("minor") || norm == "1" ->
                if (delaySeconds >= 180) TrafficSeverity.MODERATE else TrafficSeverity.FREE_FLOW
            delaySeconds >= 300 -> TrafficSeverity.HEAVY
            delaySeconds >= 90 -> TrafficSeverity.MODERATE
            else -> TrafficSeverity.FREE_FLOW
        }
    }

    internal fun inferLegSeverity(travelSeconds: Int, delaySeconds: Int): TrafficSeverity {
        if (delaySeconds <= 30) return TrafficSeverity.FREE_FLOW
        val ratio = if (travelSeconds > 0) delaySeconds.toDouble() / travelSeconds.toDouble() else 0.0
        return when {
            delaySeconds >= 420 || ratio >= 0.28 -> TrafficSeverity.HEAVY
            delaySeconds >= 120 || ratio >= 0.12 -> TrafficSeverity.MODERATE
            else -> TrafficSeverity.FREE_FLOW
        }
    }
}

class TomTomTrafficService(
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun fetchDurationMatrix(
        apiKey: String,
        origins: List<LatLngPoint>,
        destinations: List<LatLngPoint>
    ): Result<Map<Pair<Int, Int>, MatrixRouteCell>> = withContext(Dispatchers.IO) {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("TomTom API key is missing."))
        }
        if (origins.isEmpty() || destinations.isEmpty()) {
            return@withContext Result.success(emptyMap())
        }

        runCatching {
            val payload = TomTomMatrixRequestDto(
                options = TomTomMatrixOptionsDto(
                    routeType = "fastest",
                    travelMode = "car",
                    traffic = true
                ),
                origins = origins.map { TomTomMatrixPointWrapperDto(TomTomLatLngDto(it.lat, it.lng)) },
                destinations = destinations.map { TomTomMatrixPointWrapperDto(TomTomLatLngDto(it.lat, it.lng)) }
            )
            val bodyString = json.encodeToString(TomTomMatrixRequestDto.serializer(), payload)
            val url = "https://api.tomtom.com/routing/matrix/2?key=$trimmedKey"

            val request = Request.Builder()
                .url(url)
                .post(bodyString.toRequestBody(jsonMediaType))
                .header("Accept", "application/json")
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error(friendlyHttpError(response.code))
                }
                TomTomResponseParser.parseMatrixResponse(body).getOrThrow()
            }
        }
    }

    suspend fun fetchRouteGeometry(
        apiKey: String,
        waypoints: List<LatLngPoint>
    ): Result<ParsedTomTomRoute> = withContext(Dispatchers.IO) {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("TomTom API key is missing."))
        }
        if (waypoints.size < 2) {
            return@withContext Result.failure(IllegalArgumentException("At least two waypoints are required."))
        }

        runCatching {
            val locationsPath = waypoints.joinToString(":") { pt ->
                String.format(Locale.US, "%.6f,%.6f", pt.lat, pt.lng)
            }
            val url = "https://api.tomtom.com/routing/1/calculateRoute/$locationsPath/json" +
                "?traffic=true&sectionType=traffic&departAt=now&routeType=fastest&key=$trimmedKey"

            val request = Request.Builder()
                .url(url)
                .get()
                .header("Accept", "application/json")
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error(friendlyHttpError(response.code))
                }
                TomTomResponseParser.parseCalculateRouteResponse(body).getOrThrow()
            }
        }
    }

    suspend fun testApiKey(apiKey: String): Result<String> {
        val trimmed = apiKey.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter a TomTom API key first."))
        }
        // Short test leg in central London to validate key + live traffic response
        val testWaypoints = listOf(
            LatLngPoint(51.5074, -0.1278),
            LatLngPoint(51.5155, -0.1419)
        )
        return fetchRouteGeometry(trimmed, testWaypoints).map { parsed ->
            val mins = ((parsed.totalTravelTimeInSeconds + 59) / 60).coerceAtLeast(1)
            val delayMins = (parsed.totalTrafficDelayInSeconds + 30) / 60
            if (delayMins > 0) {
                "Connected to TomTom Live Traffic (London sample: ${mins}m, +${delayMins}m delay)"
            } else {
                "Connected to TomTom Live Traffic (London sample: ${mins}m clear)"
            }
        }
    }

    private fun friendlyHttpError(code: Int): String = when (code) {
        401, 403 -> "TomTom API key rejected (HTTP $code). Check your key in Settings."
        429 -> "TomTom daily/per-second quota reached (HTTP 429). Try again shortly."
        else -> "TomTom routing error (HTTP $code)."
    }
}
