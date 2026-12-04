package com.example.data.traffic

import com.example.data.db.JobEntity
import com.example.data.db.JobStatus
import com.example.data.settings.SettingsRepository
import com.example.util.DateTimeUtils
import com.example.util.LatLngPoint
import com.example.util.NetworkMonitor
import com.example.util.OptimizedRouteResult
import com.example.util.RouteOptimizer
import com.example.util.RouteSegmentType
import com.example.util.TrafficSeverity

data class SingleJobTrafficEstimate(
    val travelMinutes: Int,
    val trafficDelayMinutes: Int,
    val roadMiles: Double,
    val recommendedBufferMinutes: Int,
    val severity: TrafficSeverity
)

class TrafficRoutingRepository(
    private val tomTomService: TomTomTrafficService,
    private val settingsRepository: SettingsRepository,
    private val networkMonitor: NetworkMonitor
) {

    suspend fun optimizeTodayRoute(
        allJobs: List<JobEntity>,
        nowMillis: Long = System.currentTimeMillis(),
        startLat: Double? = null,
        startLng: Double? = null
    ): OptimizedRouteResult {
        val settings = settingsRepository.getSettingsOnce()
        val apiKey = settings.tomTomApiKey.trim()
        val paddingMinutes = settings.trafficBufferPaddingMinutes

        val fallbackBase = RouteOptimizer.optimizeTodayJobs(
            allJobs = allJobs,
            nowMillis = nowMillis,
            startLat = startLat,
            startLng = startLng
        )

        if (fallbackBase.orderedStops.isEmpty()) {
            return fallbackBase
        }

        if (apiKey.isEmpty()) {
            return fallbackBase.copy(
                fallbackNotice = "Add a TomTom API key in Settings for live traffic ETAs & road routes."
            )
        }

        if (!networkMonitor.isOnlineNow()) {
            return fallbackBase.copy(
                fallbackNotice = "Offline — using direct distance sequencing."
            )
        }

        // Step 1: Gather unique candidate origins (GPS + job end coords) and destinations (job pickups)
        val todayGeocoded = allJobs.filter { job ->
            DateTimeUtils.isToday(job.startDateTime, nowMillis) &&
                job.status != JobStatus.CANCELLED &&
                job.pickupLat != null && job.pickupLng != null
        }

        val originPoints = mutableListOf<LatLngPoint>()
        if (startLat != null && startLng != null) {
            originPoints.add(LatLngPoint(startLat, startLng))
        }
        todayGeocoded.forEach { job ->
            val endPt = if (job.dropoffLat != null && job.dropoffLng != null) {
                LatLngPoint(job.dropoffLat, job.dropoffLng)
            } else {
                LatLngPoint(job.pickupLat!!, job.pickupLng!!)
            }
            if (originPoints.none { RouteOptimizer.isSamePoint(it.lat, it.lng, endPt.lat, endPt.lng) }) {
                originPoints.add(endPt)
            }
        }

        val destinationPoints = mutableListOf<LatLngPoint>()
        todayGeocoded.forEach { job ->
            val pPt = LatLngPoint(job.pickupLat!!, job.pickupLng!!)
            if (destinationPoints.none { RouteOptimizer.isSamePoint(it.lat, it.lng, pPt.lat, pPt.lng) }) {
                destinationPoints.add(pPt)
            }
        }

        // Only call Matrix v2 when there are multiple jobs to sequence
        val matrixResult = if (todayGeocoded.size > 1 && originPoints.isNotEmpty() && destinationPoints.isNotEmpty()) {
            tomTomService.fetchDurationMatrix(apiKey, originPoints, destinationPoints)
        } else {
            Result.success(emptyMap())
        }

        val matrixLookup: Map<Pair<Int, Int>, MatrixRouteCell> = matrixResult.getOrElse { err ->
            return fallbackBase.copy(
                fallbackNotice = "${err.localizedMessage ?: "Live traffic unavailable"} — using direct fallback."
            )
        }

        // Step 2: Run traffic-weighted greedy nearest-neighbor using live matrix driving seconds
        val greedyOrdered = RouteOptimizer.optimizeTodayJobsWithCost(
            allJobs = allJobs,
            nowMillis = nowMillis,
            startLat = startLat,
            startLng = startLng,
            liveTravelSecondsProvider = if (matrixLookup.isNotEmpty()) {
                { fLat, fLng, tLat, tLng ->
                    val oIdx = originPoints.indexOfFirst { RouteOptimizer.isSamePoint(it.lat, it.lng, fLat, fLng) }
                    val dIdx = destinationPoints.indexOfFirst { RouteOptimizer.isSamePoint(it.lat, it.lng, tLat, tLng) }
                    val cell = if (oIdx >= 0 && dIdx >= 0) matrixLookup[oIdx to dIdx] else null
                    cell?.let { it.travelTimeInSeconds to it.trafficDelayInSeconds }
                }
            } else {
                null
            }
        )

        // Step 3: Build ordered waypoint chain + leg descriptors for Calculate Route v1
        val waypoints = mutableListOf<LatLngPoint>()
        val legDescriptors = mutableListOf<LegDescriptor>()
        val legToStopMapping = mutableListOf<Pair<Int, RouteSegmentType>>() // (stopIndex, type)

        if (greedyOrdered.startedFromUserLocation && startLat != null && startLng != null) {
            waypoints.add(LatLngPoint(startLat, startLng))
        }

        greedyOrdered.orderedStops.forEachIndexed { stopIdx, stop ->
            val job = stop.job
            val pPt = LatLngPoint(job.pickupLat!!, job.pickupLng!!)
            if (waypoints.isNotEmpty()) {
                val prev = waypoints.last()
                if (!RouteOptimizer.isSamePoint(prev.lat, prev.lng, pPt.lat, pPt.lng)) {
                    waypoints.add(pPt)
                    legDescriptors.add(LegDescriptor(RouteSegmentType.TRANSIT, stop.sequenceNumber))
                    legToStopMapping.add(stopIdx to RouteSegmentType.TRANSIT)
                }
            } else {
                waypoints.add(pPt)
            }

            if (job.dropoffLat != null && job.dropoffLng != null) {
                val dPt = LatLngPoint(job.dropoffLat, job.dropoffLng)
                if (!RouteOptimizer.isSamePoint(waypoints.last().lat, waypoints.last().lng, dPt.lat, dPt.lng)) {
                    waypoints.add(dPt)
                    legDescriptors.add(LegDescriptor(RouteSegmentType.JOB_LEG, stop.sequenceNumber))
                    legToStopMapping.add(stopIdx to RouteSegmentType.JOB_LEG)
                }
            }
        }

        if (waypoints.size < 2) {
            return greedyOrdered.copy(
                fallbackNotice = "Add a drop-off address or second Today stop to calculate road traffic."
            )
        }

        val routeGeometryResult = tomTomService.fetchRouteGeometry(apiKey, waypoints)
        val parsedRoute = routeGeometryResult.getOrElse { err ->
            return greedyOrdered.copy(
                fallbackNotice = "${err.localizedMessage ?: "Live traffic geometry unavailable"} — using direct fallback."
            )
        }

        // Step 4: Merge per-leg live durations, delays, and recommended travel buffers into stops
        val mutableStops = greedyOrdered.orderedStops.toMutableList()
        parsedRoute.legs.forEachIndexed { legIdx, leg ->
            val mapping = legToStopMapping.getOrNull(legIdx) ?: return@forEachIndexed
            val (stopIdx, segType) = mapping
            val current = mutableStops[stopIdx]
            val updated = when (segType) {
                RouteSegmentType.TRANSIT -> {
                    val mins = ((leg.travelTimeInSeconds + 59) / 60).coerceAtLeast(1)
                    current.copy(
                        liveTransitSeconds = leg.travelTimeInSeconds,
                        trafficDelaySeconds = current.trafficDelaySeconds + leg.trafficDelayInSeconds,
                        roadDistanceMeters = (current.roadDistanceMeters ?: 0) + leg.lengthInMeters,
                        recommendedTravelMinutes = mins + paddingMinutes
                    )
                }

                RouteSegmentType.JOB_LEG -> {
                    val mins = ((leg.travelTimeInSeconds + 59) / 60).coerceAtLeast(1)
                    current.copy(
                        liveLegSeconds = leg.travelTimeInSeconds,
                        trafficDelaySeconds = current.trafficDelaySeconds + leg.trafficDelayInSeconds,
                        roadDistanceMeters = (current.roadDistanceMeters ?: 0) + leg.lengthInMeters,
                        recommendedTravelMinutes = current.recommendedTravelMinutes ?: (mins + paddingMinutes)
                    )
                }
            }
            mutableStops[stopIdx] = updated
        }

        val geometrySegments = TomTomResponseParser.buildTrafficGeometrySegments(
            route = parsedRoute,
            legDescriptors = legDescriptors
        )

        return greedyOrdered.copy(
            orderedStops = mutableStops,
            isLiveTraffic = true,
            totalTravelSeconds = parsedRoute.totalTravelTimeInSeconds,
            totalTrafficDelaySeconds = parsedRoute.totalTrafficDelayInSeconds,
            totalRoadDistanceMeters = parsedRoute.totalLengthInMeters,
            geometrySegments = geometrySegments,
            fallbackNotice = null
        )
    }

    suspend fun fetchSingleJobTraffic(job: JobEntity): Result<SingleJobTrafficEstimate> {
        val settings = settingsRepository.getSettingsOnce()
        val apiKey = settings.tomTomApiKey.trim()
        if (apiKey.isEmpty()) {
            return Result.failure(IllegalStateException("Add your TomTom API key in Settings to fetch live traffic."))
        }
        if (!networkMonitor.isOnlineNow()) {
            return Result.failure(IllegalStateException("Device is offline. Connect to refresh live traffic."))
        }
        val pLat = job.pickupLat
        val pLng = job.pickupLng
        val dLat = job.dropoffLat
        val dLng = job.dropoffLng
        if (pLat == null || pLng == null || dLat == null || dLng == null) {
            return Result.failure(IllegalStateException("Both pickup and drop-off coordinates are required."))
        }

        return tomTomService.fetchRouteGeometry(
            apiKey = apiKey,
            waypoints = listOf(LatLngPoint(pLat, pLng), LatLngPoint(dLat, dLng))
        ).map { parsed ->
            val driveMins = ((parsed.totalTravelTimeInSeconds + 59) / 60).coerceAtLeast(1)
            val delayMins = if (parsed.totalTrafficDelayInSeconds >= 30) {
                (parsed.totalTrafficDelayInSeconds + 30) / 60
            } else 0
            SingleJobTrafficEstimate(
                travelMinutes = driveMins,
                trafficDelayMinutes = delayMins,
                roadMiles = (parsed.totalLengthInMeters / 1000.0) * 0.621371,
                recommendedBufferMinutes = driveMins + settings.trafficBufferPaddingMinutes,
                severity = TomTomResponseParser.inferLegSeverity(
                    parsed.totalTravelTimeInSeconds,
                    parsed.totalTrafficDelayInSeconds
                )
            )
        }
    }

    suspend fun testTomTomKey(apiKey: String): Result<String> {
        if (!networkMonitor.isOnlineNow()) {
            return Result.failure(IllegalStateException("Device is offline. Connect to test the TomTom key."))
        }
        return tomTomService.testApiKey(apiKey)
    }
}
