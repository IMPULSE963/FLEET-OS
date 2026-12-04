package com.example.reminders

import com.example.data.db.JobEntity
import com.example.data.db.JobStatus
import com.example.util.OptimizedJobStop
import com.example.util.OptimizedRouteResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class RouteArrivalAlertCalculatorTest {

    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.of(2026, 12, 2)

    private fun millisAt(hour: Int, minute: Int = 0): Long =
        ZonedDateTime.of(today, LocalTime.of(hour, minute), zone).toInstant().toEpochMilli()

    private fun job(
        id: Long,
        title: String,
        hour: Int,
        minute: Int = 0,
        status: JobStatus = JobStatus.PLANNED
    ): JobEntity = JobEntity(
        id = id,
        title = title,
        pickupAddress = "10 High St, London",
        startDateTime = millisAt(hour, minute),
        status = status,
        pickupLat = 51.50,
        pickupLng = -0.12
    )

    @Test
    fun `schedules wakeup exactly 15 minutes before next active job ETA`() {
        val now = millisAt(8, 0)
        val stop1Job = job(1L, "Northwood Move", hour = 9, minute = 0)
        val stop2Job = job(2L, "Guildford Move", hour = 11, minute = 30)

        val route = OptimizedRouteResult(
            orderedStops = listOf(
                OptimizedJobStop(
                    sequenceNumber = 1,
                    job = stop1Job,
                    transitDistanceFromPreviousKm = 12.0,
                    legDistanceKm = 20.0,
                    liveTransitSeconds = 1800, // 30m -> projected 08:30, anchored to scheduled 09:00
                    liveLegSeconds = 2400
                ),
                OptimizedJobStop(
                    sequenceNumber = 2,
                    job = stop2Job,
                    transitDistanceFromPreviousKm = 18.0,
                    legDistanceKm = 15.0,
                    liveTransitSeconds = 2100
                )
            ),
            totalDistanceKm = 65.0,
            startedFromUserLocation = true,
            skippedUngeocodedCount = 0,
            isLiveTraffic = true
        )

        val snapshot = RouteArrivalAlertCalculator.buildSnapshot(route, nowMillis = now)
        val decision = RouteArrivalAlertCalculator.evaluateNextAlert(
            snapshot = snapshot,
            liveJobs = listOf(stop1Job, stop2Job),
            nowMillis = now
        )

        assertTrue(decision is ArrivalAlertDecision.Schedule)
        val scheduled = decision as ArrivalAlertDecision.Schedule
        assertEquals(1L, scheduled.candidate.job.id)
        // ETA is 09:00 -> alert fires at 08:45 (45 minutes from 08:00)
        assertEquals(millisAt(8, 45), scheduled.candidate.triggerAtMillis)
        assertEquals(45 * 60_000L, scheduled.delayMillis)
    }

    @Test
    fun `skips completed stop 1 and alerts immediately when inside 15-minute window for stop 2 while chaining stop 3`() {
        val now = millisAt(10, 48) // 12 minutes before Stop 2's 11:00 ETA
        val stop1Done = job(1L, "Done Job", hour = 9, minute = 0, status = JobStatus.DONE)
        val stop2Active = job(2L, "Next Stop", hour = 11, minute = 0, status = JobStatus.PLANNED)
        val stop3Active = job(3L, "Later Stop", hour = 14, minute = 0, status = JobStatus.PLANNED)

        val snapshot = OptimizedRouteSnapshot(
            computedAtMillis = millisAt(8, 0),
            isLiveTraffic = true,
            stops = listOf(
                PersistedRouteStop(1, 1L, millisAt(9, 0)),
                PersistedRouteStop(2, 2L, millisAt(11, 0), trafficDelaySeconds = 240),
                PersistedRouteStop(3, 3L, millisAt(14, 0))
            )
        )

        val decision = RouteArrivalAlertCalculator.evaluateNextAlert(
            snapshot = snapshot,
            liveJobs = listOf(stop1Done, stop2Active, stop3Active),
            nowMillis = now
        )

        assertTrue(decision is ArrivalAlertDecision.NotifyNow)
        val notify = decision as ArrivalAlertDecision.NotifyNow
        assertEquals(2L, notify.candidate.job.id)
        assertNotNull(notify.followUp)
        assertEquals(3L, notify.followUp!!.candidate.job.id)
        assertEquals(millisAt(13, 45), notify.followUp!!.candidate.triggerAtMillis)

        val (title, body) = RouteArrivalAlertCalculator.buildArrivalNotificationContent(notify.candidate, now)
        assertTrue(title.contains("Stop #2"))
        assertTrue(title.contains("12 min"))
        assertTrue(body.contains("+4m live traffic"))
    }

    @Test
    fun `does not re-notify already notified stop and advances to next stop`() {
        val now = millisAt(10, 50)
        val stop1 = job(1L, "Current Stop", hour = 11, minute = 0)
        val stop2 = job(2L, "Following Stop", hour = 13, minute = 0)

        val snapshot = OptimizedRouteSnapshot(
            computedAtMillis = millisAt(8, 0),
            isLiveTraffic = false,
            stops = listOf(
                PersistedRouteStop(1, 1L, millisAt(11, 0)),
                PersistedRouteStop(2, 2L, millisAt(13, 0))
            ),
            lastNotifiedJobId = 1L,
            lastNotifiedArrivalMillis = millisAt(11, 0)
        )

        val decision = RouteArrivalAlertCalculator.evaluateNextAlert(
            snapshot = snapshot,
            liveJobs = listOf(stop1, stop2),
            nowMillis = now
        )

        assertTrue(decision is ArrivalAlertDecision.Schedule)
        val next = decision as ArrivalAlertDecision.Schedule
        assertEquals(2L, next.candidate.job.id)
        assertEquals(millisAt(12, 45), next.candidate.triggerAtMillis)
    }

    @Test
    fun `delayed live traffic pushes ETA past scheduled start time`() {
        val now = millisAt(8, 30)
        val stop1 = job(1L, "Delayed Stop", hour = 9, minute = 0)

        val route = OptimizedRouteResult(
            orderedStops = listOf(
                OptimizedJobStop(
                    sequenceNumber = 1,
                    job = stop1,
                    transitDistanceFromPreviousKm = 25.0,
                    legDistanceKm = 10.0,
                    liveTransitSeconds = 50 * 60, // 50m drive -> ETA 09:20 (20m past scheduled 09:00)
                    trafficDelaySeconds = 12 * 60
                )
            ),
            totalDistanceKm = 35.0,
            startedFromUserLocation = true,
            skippedUngeocodedCount = 0,
            isLiveTraffic = true
        )

        val snapshot = RouteArrivalAlertCalculator.buildSnapshot(route, nowMillis = now)
        assertEquals(millisAt(9, 20), snapshot.stops.single().estimatedArrivalMillis)

        val decision = RouteArrivalAlertCalculator.evaluateNextAlert(snapshot, listOf(stop1), now)
        assertTrue(decision is ArrivalAlertDecision.Schedule)
        // 15 minutes before 09:20 = 09:05
        assertEquals(millisAt(9, 5), (decision as ArrivalAlertDecision.Schedule).candidate.triggerAtMillis)
    }
}
