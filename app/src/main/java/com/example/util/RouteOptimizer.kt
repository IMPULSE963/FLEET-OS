package com.example.util

import com.example.data.db.JobEntity
import com.example.data.db.JobStatus
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class LatLngPoint(
    val lat: Double,
    val lng: Double
)

enum class TrafficSeverity(val label: String) {
    FREE_FLOW("Clear"),
    MODERATE("Moderate"),
    HEAVY("Heavy"),
    UNKNOWN("Direct")
}

data class OptimizedJobStop(
    val sequenceNumber: Int,
    val job: JobEntity,
    val transitDistanceFromPreviousKm: Double,
    val legDistanceKm: Double,
    val liveTransitSeconds: Int? = null,
    val liveLegSeconds: Int? = null,
    val trafficDelaySeconds: Int = 0,
    val roadDistanceMeters: Int? = null,
    val recommendedTravelMinutes: Int? = null
)

enum class RouteSegmentType {
    /** Driving from GPS origin or previous stop's end to the next job's pickup. */
    TRANSIT,

    /** Active haul from a job's pickup to its drop-off. */
    JOB_LEG
}

data class RoutePolylineSegment(
    val startLat: Double,
    val startLng: Double,
    val endLat: Double,
    val endLng: Double,
    val type: RouteSegmentType,
    val sequenceNumber: Int,
    val distanceKm: Double,
    val bearingDegrees: Float
) {
    val midLat: Double get() = (startLat + endLat) / 2.0
    val midLng: Double get() = (startLng + endLng) / 2.0
}

/**
 * Rich road-following or direct polyline segment carrying live traffic severity and ETA metrics.
 */
data class TrafficRouteGeometrySegment(
    val points: List<LatLngPoint>,
    val type: RouteSegmentType,
    val severity: TrafficSeverity,
    val sequenceNumber: Int,
    val travelTimeSeconds: Int? = null,
    val trafficDelaySeconds: Int = 0,
    val distanceMeters: Int? = null
) {
    val midPoint: LatLngPoint?
        get() = if (points.isEmpty()) null else points[points.size / 2]

    val midBearingDegrees: Float
        get() {
            if (points.size < 2) return 0f
            val midIdx = (points.size / 2).coerceIn(1, points.lastIndex)
            val prev = points[midIdx - 1]
            val curr = points[midIdx]
            return RouteOptimizer.computeBearingDegrees(prev.lat, prev.lng, curr.lat, curr.lng)
        }

    val approxLengthKm: Double
        get() {
            if (distanceMeters != null && distanceMeters > 0) return distanceMeters / 1000.0
            if (points.size < 2) return 0.0
            return RouteOptimizer.haversineDistanceKm(
                points.first().lat,
                points.first().lng,
                points.last().lat,
                points.last().lng
            )
        }
}

data class OptimizedRouteResult(
    val orderedStops: List<OptimizedJobStop>,
    val totalDistanceKm: Double,
    val startedFromUserLocation: Boolean,
    val skippedUngeocodedCount: Int,
    val originLat: Double? = null,
    val originLng: Double? = null,
    val isLiveTraffic: Boolean = false,
    val totalTravelSeconds: Int? = null,
    val totalTrafficDelaySeconds: Int = 0,
    val totalRoadDistanceMeters: Int? = null,
    val geometrySegments: List<TrafficRouteGeometrySegment> = emptyList(),
    val fallbackNotice: String? = null
) {
    val sequenceByJobId: Map<Long, Int>
        get() = orderedStops.associate { it.job.id to it.sequenceNumber }

    val totalMiles: Double
        get() = if (totalRoadDistanceMeters != null && totalRoadDistanceMeters > 0) {
            (totalRoadDistanceMeters / 1000.0) * 0.621371
        } else {
            totalDistanceKm * 0.621371
        }

    val totalTravelMinutes: Int?
        get() = totalTravelSeconds?.let { ((it + 59) / 60).coerceAtLeast(1) }

    val totalTrafficDelayMinutes: Int
        get() = if (totalTrafficDelaySeconds >= 30) ((totalTrafficDelaySeconds + 30) / 60) else 0
}

object RouteOptimizer {

    private const val EARTH_RADIUS_KM = 6371.0088

    /**
     * Offline Haversine greedy nearest-neighbor optimization over all non-cancelled "Today" jobs
     * with pickup coordinates.
     */
    fun optimizeTodayJobs(
        allJobs: List<JobEntity>,
        nowMillis: Long = System.currentTimeMillis(),
        startLat: Double? = null,
        startLng: Double? = null
    ): OptimizedRouteResult = optimizeTodayJobsWithCost(
        allJobs = allJobs,
        nowMillis = nowMillis,
        startLat = startLat,
        startLng = startLng,
        liveTravelSecondsProvider = null
    )

    /**
     * Traffic-aware greedy nearest-neighbor optimizer.
     *
     * When [liveTravelSecondsProvider] is supplied (backed by TomTom Matrix Routing v2), each
     * greedy step selects the unvisited job with the lowest live driving time (including current
     * traffic delays) rather than straight-line distance. Falls back per-pair to estimated driving
     * time from Haversine distance if a pair is missing.
     */
    fun optimizeTodayJobsWithCost(
        allJobs: List<JobEntity>,
        nowMillis: Long = System.currentTimeMillis(),
        startLat: Double? = null,
        startLng: Double? = null,
        liveTravelSecondsProvider: ((fromLat: Double, fromLng: Double, toLat: Double, toLng: Double) -> Pair<Int, Int>?)?
    ): OptimizedRouteResult {
        val todayJobs = allJobs.filter { job ->
            DateTimeUtils.isToday(job.startDateTime, nowMillis) &&
                job.status != JobStatus.CANCELLED
        }

        val geocoded = todayJobs.filter { it.pickupLat != null && it.pickupLng != null }
        val skippedCount = todayJobs.size - geocoded.size
        val useUserOrigin = startLat != null && startLng != null

        if (geocoded.isEmpty()) {
            return OptimizedRouteResult(
                orderedStops = emptyList(),
                totalDistanceKm = 0.0,
                startedFromUserLocation = useUserOrigin,
                skippedUngeocodedCount = skippedCount,
                originLat = if (useUserOrigin) startLat else null,
                originLng = if (useUserOrigin) startLng else null
            )
        }

        val remaining = geocoded.sortedBy { it.startDateTime }.toMutableList()
        val orderedStops = mutableListOf<OptimizedJobStop>()
        var totalKm = 0.0
        var totalLiveSec = 0
        var totalDelaySec = 0
        var usedAnyLiveMetric = false

        var currentLat: Double
        var currentLng: Double

        if (useUserOrigin) {
            currentLat = startLat!!
            currentLng = startLng!!
        } else {
            val first = remaining.removeAt(0)
            val firstLegKm = jobLegDistanceKm(first)
            totalKm += firstLegKm
            orderedStops.add(
                OptimizedJobStop(
                    sequenceNumber = 1,
                    job = first,
                    transitDistanceFromPreviousKm = 0.0,
                    legDistanceKm = firstLegKm
                )
            )
            val (endLat, endLng) = jobEndCoords(first)
            currentLat = endLat
            currentLng = endLng
        }

        while (remaining.isNotEmpty()) {
            var bestIndex = 0
            var bestScore = Double.POSITIVE_INFINITY
            var bestTransitKm = 0.0
            var bestLiveSec: Int? = null
            var bestDelaySec = 0

            for (i in remaining.indices) {
                val candidate = remaining[i]
                val pLat = candidate.pickupLat!!
                val pLng = candidate.pickupLng!!
                val directKm = haversineDistanceKm(currentLat, currentLng, pLat, pLng)

                val livePair = liveTravelSecondsProvider?.invoke(currentLat, currentLng, pLat, pLng)
                val score = if (livePair != null) {
                    livePair.first.toDouble()
                } else if (liveTravelSecondsProvider != null) {
                    // Fallback estimate (~40 km/h urban van speed => 90 sec/km) so units align
                    directKm * 90.0
                } else {
                    directKm
                }

                if (score < bestScore) {
                    bestScore = score
                    bestIndex = i
                    bestTransitKm = directKm
                    bestLiveSec = livePair?.first
                    bestDelaySec = livePair?.second ?: 0
                }
            }

            val nextJob = remaining.removeAt(bestIndex)
            val legKm = jobLegDistanceKm(nextJob)
            totalKm += bestTransitKm + legKm
            if (bestLiveSec != null) {
                usedAnyLiveMetric = true
                totalLiveSec += bestLiveSec
                totalDelaySec += bestDelaySec
            }

            orderedStops.add(
                OptimizedJobStop(
                    sequenceNumber = orderedStops.size + 1,
                    job = nextJob,
                    transitDistanceFromPreviousKm = bestTransitKm,
                    legDistanceKm = legKm,
                    liveTransitSeconds = bestLiveSec,
                    trafficDelaySeconds = bestDelaySec
                )
            )

            val (endLat, endLng) = jobEndCoords(nextJob)
            currentLat = endLat
            currentLng = endLng
        }

        val baseResult = OptimizedRouteResult(
            orderedStops = orderedStops,
            totalDistanceKm = totalKm,
            startedFromUserLocation = useUserOrigin,
            skippedUngeocodedCount = skippedCount,
            originLat = if (useUserOrigin) startLat else null,
            originLng = if (useUserOrigin) startLng else null,
            isLiveTraffic = usedAnyLiveMetric,
            totalTravelSeconds = if (usedAnyLiveMetric) totalLiveSec else null,
            totalTrafficDelaySeconds = totalDelaySec
        )

        val fallbackSegments = buildRouteSegments(baseResult).map { seg ->
            TrafficRouteGeometrySegment(
                points = listOf(
                    LatLngPoint(seg.startLat, seg.startLng),
                    LatLngPoint(seg.endLat, seg.endLng)
                ),
                type = seg.type,
                severity = TrafficSeverity.UNKNOWN,
                sequenceNumber = seg.sequenceNumber,
                distanceMeters = (seg.distanceKm * 1000.0).toInt()
            )
        }

        return baseResult.copy(geometrySegments = fallbackSegments)
    }

    /**
     * Converts an [OptimizedRouteResult] into ordered, typed direct polyline segments distinguishing
     * active job legs (pickup -> drop-off) from inter-stop transit legs.
     */
    fun buildRouteSegments(result: OptimizedRouteResult): List<RoutePolylineSegment> {
        if (result.orderedStops.isEmpty()) return emptyList()

        val segments = mutableListOf<RoutePolylineSegment>()
        var prevLat: Double? = if (result.startedFromUserLocation) result.originLat else null
        var prevLng: Double? = if (result.startedFromUserLocation) result.originLng else null

        for (stop in result.orderedStops) {
            val job = stop.job
            val pLat = job.pickupLat ?: continue
            val pLng = job.pickupLng ?: continue

            if (prevLat != null && prevLng != null && !isSamePoint(prevLat, prevLng, pLat, pLng)) {
                val transitKm = haversineDistanceKm(prevLat, prevLng, pLat, pLng)
                segments.add(
                    RoutePolylineSegment(
                        startLat = prevLat,
                        startLng = prevLng,
                        endLat = pLat,
                        endLng = pLng,
                        type = RouteSegmentType.TRANSIT,
                        sequenceNumber = stop.sequenceNumber,
                        distanceKm = transitKm,
                        bearingDegrees = computeBearingDegrees(prevLat, prevLng, pLat, pLng)
                    )
                )
            }

            val dLat = job.dropoffLat
            val dLng = job.dropoffLng
            if (dLat != null && dLng != null && !isSamePoint(pLat, pLng, dLat, dLng)) {
                val legKm = haversineDistanceKm(pLat, pLng, dLat, dLng)
                segments.add(
                    RoutePolylineSegment(
                        startLat = pLat,
                        startLng = pLng,
                        endLat = dLat,
                        endLng = dLng,
                        type = RouteSegmentType.JOB_LEG,
                        sequenceNumber = stop.sequenceNumber,
                        distanceKm = legKm,
                        bearingDegrees = computeBearingDegrees(pLat, pLng, dLat, dLng)
                    )
                )
                prevLat = dLat
                prevLng = dLng
            } else {
                prevLat = pLat
                prevLng = pLng
            }
        }

        return segments
    }

    fun haversineDistanceKm(
        lat1: Double,
        lng1: Double,
        lat2: Double,
        lng2: Double
    ): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)

        val a = sin(dLat / 2).pow(2) +
            cos(rLat1) * cos(rLat2) * sin(dLng / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt((1.0 - a).coerceAtLeast(0.0)))
        return EARTH_RADIUS_KM * c
    }

    /**
     * Computes initial forward azimuth in degrees clockwise from North [0, 360).
     */
    fun computeBearingDegrees(
        lat1: Double,
        lng1: Double,
        lat2: Double,
        lng2: Double
    ): Float {
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)
        val dLng = Math.toRadians(lng2 - lng1)
        val y = sin(dLng) * cos(rLat2)
        val x = cos(rLat1) * sin(rLat2) - sin(rLat1) * cos(rLat2) * cos(dLng)
        val deg = Math.toDegrees(atan2(y, x))
        return (((deg + 360.0) % 360.0)).toFloat()
    }

    fun isSamePoint(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Boolean =
        abs(lat1 - lat2) < 1e-6 && abs(lng1 - lng2) < 1e-6

    private fun jobLegDistanceKm(job: JobEntity): Double {
        val pLat = job.pickupLat ?: return 0.0
        val pLng = job.pickupLng ?: return 0.0
        val dLat = job.dropoffLat ?: return 0.0
        val dLng = job.dropoffLng ?: return 0.0
        return haversineDistanceKm(pLat, pLng, dLat, dLng)
    }

    private fun jobEndCoords(job: JobEntity): Pair<Double, Double> {
        return if (job.dropoffLat != null && job.dropoffLng != null) {
            job.dropoffLat to job.dropoffLng
        } else {
            job.pickupLat!! to job.pickupLng!!
        }
    }
}
