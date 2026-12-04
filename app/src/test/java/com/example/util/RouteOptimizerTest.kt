package com.example.util

import com.example.data.db.JobEntity
import com.example.data.db.JobStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class RouteOptimizerTest {

    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.of(2026, 12, 1)
    private val nowMillis = ZonedDateTime.of(today, LocalTime.of(7, 0), zone).toInstant().toEpochMilli()

    private fun jobAt(
        id: Long,
        title: String,
        date: LocalDate = today,
        hour: Int,
        pickupLat: Double?,
        pickupLng: Double?,
        dropoffLat: Double? = null,
        dropoffLng: Double? = null,
        status: JobStatus = JobStatus.PLANNED
    ): JobEntity {
        val start = ZonedDateTime.of(date, LocalTime.of(hour, 0), zone).toInstant().toEpochMilli()
        return JobEntity(
            id = id,
            title = title,
            pickupAddress = "$title Pickup",
            dropoffAddress = if (dropoffLat != null) "$title Dropoff" else null,
            startDateTime = start,
            pickupLat = pickupLat,
            pickupLng = pickupLng,
            dropoffLat = dropoffLat,
            dropoffLng = dropoffLng,
            status = status
        )
    }

    @Test
    fun `greedy optimizer chains nearest pickup from previous drop-off starting at earliest job`() {
        // Job 1 (earliest, 08:00): London (51.50, -0.12) -> Brighton (50.82, -0.14)
        // Job 2 (09:00): Oxford (51.75, -1.25) — far from Brighton
        // Job 3 (11:00): Worthing (50.81, -0.37) — right next to Brighton!
        val job1 = jobAt(1L, "London to Brighton", hour = 8, pickupLat = 51.50, pickupLng = -0.12, dropoffLat = 50.82, dropoffLng = -0.14)
        val job2 = jobAt(2L, "Oxford Job", hour = 9, pickupLat = 51.75, pickupLng = -1.25)
        val job3 = jobAt(3L, "Worthing Job", hour = 11, pickupLat = 50.81, pickupLng = -0.37)

        val result = RouteOptimizer.optimizeTodayJobs(
            allJobs = listOf(job2, job3, job1),
            nowMillis = nowMillis
        )

        assertFalse(result.startedFromUserLocation)
        assertEquals(0, result.skippedUngeocodedCount)
        assertEquals(listOf(1L, 3L, 2L), result.orderedStops.map { it.job.id })
        assertEquals(listOf(1, 2, 3), result.orderedStops.map { it.sequenceNumber })
        assertEquals(mapOf(1L to 1, 3L to 2, 2L to 3), result.sequenceByJobId)
        assertTrue(result.totalDistanceKm > 100.0)
    }

    @Test
    fun `greedy optimizer starts from nearest pickup to user GPS when location is provided`() {
        val london = jobAt(10L, "London", hour = 8, pickupLat = 51.50, pickupLng = -0.12)
        val reading = jobAt(20L, "Reading", hour = 10, pickupLat = 51.45, pickupLng = -0.97)
        val oxford = jobAt(30L, "Oxford", hour = 12, pickupLat = 51.75, pickupLng = -1.25)

        // User is right next to Oxford (51.74, -1.24)
        val result = RouteOptimizer.optimizeTodayJobs(
            allJobs = listOf(london, reading, oxford),
            nowMillis = nowMillis,
            startLat = 51.74,
            startLng = -1.24
        )

        assertTrue(result.startedFromUserLocation)
        assertEquals(listOf(30L, 20L, 10L), result.orderedStops.map { it.job.id })
    }

    @Test
    fun `excludes tomorrow, cancelled, and ungeocoded jobs while reporting skipped count`() {
        val todayValid = jobAt(1L, "Valid Today", hour = 9, pickupLat = 51.50, pickupLng = -0.12)
        val todayNoCoords = jobAt(2L, "Ungeocoded Today", hour = 10, pickupLat = null, pickupLng = null)
        val todayCancelled = jobAt(3L, "Cancelled Today", hour = 11, pickupLat = 51.51, pickupLng = -0.13, status = JobStatus.CANCELLED)
        val tomorrow = jobAt(4L, "Tomorrow Job", date = today.plusDays(1), hour = 8, pickupLat = 51.52, pickupLng = -0.14)

        val result = RouteOptimizer.optimizeTodayJobs(
            allJobs = listOf(todayValid, todayNoCoords, todayCancelled, tomorrow),
            nowMillis = nowMillis
        )

        assertEquals(1, result.orderedStops.size)
        assertEquals(1L, result.orderedStops.single().job.id)
        assertEquals(1, result.skippedUngeocodedCount)
    }

    @Test
    fun `builds typed polyline segments with job legs and inter-stop transit legs`() {
        val job1 = jobAt(1L, "London to Brighton", hour = 8, pickupLat = 51.50, pickupLng = -0.12, dropoffLat = 50.82, dropoffLng = -0.14)
        val job2 = jobAt(2L, "Worthing to Guildford", hour = 10, pickupLat = 50.81, pickupLng = -0.37, dropoffLat = 51.23, dropoffLng = -0.57)

        val result = RouteOptimizer.optimizeTodayJobs(
            allJobs = listOf(job2, job1),
            nowMillis = nowMillis,
            startLat = 51.60,
            startLng = -0.40
        )

        val segments = RouteOptimizer.buildRouteSegments(result)
        // Expected: GPS -> Job1 Pickup (TRANSIT), Job1 Pickup -> Dropoff (JOB_LEG),
        //           Job1 Dropoff -> Job2 Pickup (TRANSIT), Job2 Pickup -> Dropoff (JOB_LEG)
        assertEquals(4, segments.size)
        assertEquals(
            listOf(
                RouteSegmentType.TRANSIT,
                RouteSegmentType.JOB_LEG,
                RouteSegmentType.TRANSIT,
                RouteSegmentType.JOB_LEG
            ),
            segments.map { it.type }
        )
        assertTrue(segments.all { it.distanceKm > 0.0 })
        assertTrue(segments.all { it.bearingDegrees in 0f..360f })
    }

    @Test
    fun `computeBearingDegrees returns expected cardinal directions`() {
        val north = RouteOptimizer.computeBearingDegrees(51.0, 0.0, 52.0, 0.0)
        val east = RouteOptimizer.computeBearingDegrees(51.0, 0.0, 51.0, 1.0)
        val south = RouteOptimizer.computeBearingDegrees(52.0, 0.0, 51.0, 0.0)
        assertEquals(0f, north, 1.0f)
        assertEquals(90f, east, 1.0f)
        assertEquals(180f, south, 1.0f)
    }

    @Test
    fun `traffic-weighted optimizer selects faster clear job over geographically closer gridlocked job`() {
        // User origin: 51.500, -0.100
        // Closer job (id=101): ~3 km away at 51.525, -0.100, but heavily gridlocked (2400s, +1500s delay)
        // Farther job (id=102): ~8 km away at 51.570, -0.100, clear motorway (720s, 0s delay)
        val gridlockedCloserJob = jobAt(101L, "City Centre Gridlock", hour = 8, pickupLat = 51.525, pickupLng = -0.100)
        val clearFartherJob = jobAt(102L, "Motorway Clear", hour = 9, pickupLat = 51.570, pickupLng = -0.100)

        // First verify offline distance-only picks closer job 101 first
        val offlineResult = RouteOptimizer.optimizeTodayJobs(
            allJobs = listOf(gridlockedCloserJob, clearFartherJob),
            nowMillis = nowMillis,
            startLat = 51.500,
            startLng = -0.100
        )
        assertFalse(offlineResult.isLiveTraffic)
        assertEquals(listOf(101L, 102L), offlineResult.orderedStops.map { it.job.id })

        // Now supply live traffic matrix costs where 101 is gridlocked from origin, so 102 should win first
        val liveResult = RouteOptimizer.optimizeTodayJobsWithCost(
            allJobs = listOf(gridlockedCloserJob, clearFartherJob),
            nowMillis = nowMillis,
            startLat = 51.500,
            startLng = -0.100,
            liveTravelSecondsProvider = { fromLat, _, toLat, _ ->
                when {
                    fromLat < 51.51 && toLat in 51.52..51.53 -> 2400 to 1500
                    fromLat < 51.51 && toLat > 51.56 -> 720 to 0
                    else -> 600 to 120
                }
            }
        )

        assertTrue(liveResult.isLiveTraffic)
        assertEquals(listOf(102L, 101L), liveResult.orderedStops.map { it.job.id })
        assertEquals(1320, liveResult.totalTravelSeconds)
        assertEquals(120, liveResult.totalTrafficDelaySeconds)
    }
}

