package com.example.reminders

import com.example.data.db.JobEntity
import com.example.util.DateTimeUtils
import com.example.util.OptimizedRouteResult
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt
import kotlin.math.roundToLong

@Serializable
data class PersistedRouteStop(
    val sequenceNumber: Int,
    val jobId: Long,
    val estimatedArrivalMillis: Long,
    val transitSeconds: Int? = null,
    val trafficDelaySeconds: Int = 0
)

@Serializable
data class OptimizedRouteSnapshot(
    val computedAtMillis: Long,
    val isLiveTraffic: Boolean,
    val stops: List<PersistedRouteStop>,
    val lastNotifiedJobId: Long? = null,
    val lastNotifiedArrivalMillis: Long? = null
)

data class NextArrivalCandidate(
    val stop: PersistedRouteStop,
    val job: JobEntity,
    val triggerAtMillis: Long
)

sealed interface ArrivalAlertDecision {
    /** No active upcoming stops left on today's optimized route. */
    data object None : ArrivalAlertDecision

    /** Schedule the background worker to wake up at [triggerAtMillis] (15 min before ETA). */
    data class Schedule(
        val candidate: NextArrivalCandidate,
        val delayMillis: Long
    ) : ArrivalAlertDecision

    /** Within the 15-minute pre-arrival window — post the notification immediately. */
    data class NotifyNow(
        val candidate: NextArrivalCandidate,
        val followUp: Schedule? = null
    ) : ArrivalAlertDecision
}

/**
 * Pure Kotlin calculator that derives per-stop Estimated Arrival Times (ETAs) from the current
 * optimized route and determines when [RouteArrivalAlertWorker] should fire a notification
 * 15 minutes before arrival at the next active job on the list.
 */
object RouteArrivalAlertCalculator {

    const val ALERT_LEAD_MINUTES = 15
    const val ALERT_LEAD_MILLIS = ALERT_LEAD_MINUTES * 60_000L

    /** Small grace tolerance so WorkManager waking up slightly early still posts immediately. */
    private const val EARLY_WINDOW_TOLERANCE_MILLIS = 60_000L

    /** Default on-site handling/loading buffer between a stop's arrival and departure if haul duration is unknown. */
    private const val DEFAULT_ONSITE_HANDLING_SECONDS = 15 * 60

    /** Urban van average speed estimate (~40 km/h = 90 sec/km) used when offline/no live traffic seconds. */
    private const val FALLBACK_SECONDS_PER_KM = 90.0

    fun buildSnapshot(
        result: OptimizedRouteResult,
        nowMillis: Long
    ): OptimizedRouteSnapshot {
        val persistedStops = mutableListOf<PersistedRouteStop>()
        var routeCursorMillis = nowMillis

        result.orderedStops.forEachIndexed { index, stop ->
            val transitSec = stop.liveTransitSeconds
                ?: if (stop.transitDistanceFromPreviousKm > 0.05) {
                    (stop.transitDistanceFromPreviousKm * FALLBACK_SECONDS_PER_KM).roundToInt()
                } else {
                    0
                }

            val projectedArrival = routeCursorMillis + transitSec * 1000L
            // Anchor ETA to at least the job's scheduled start time if the crew is ahead of schedule,
            // while preserving delayed live-traffic arrival estimates when running behind.
            val estimatedArrival = if (index == 0) {
                maxOf(projectedArrival, stop.job.startDateTime)
            } else {
                maxOf(projectedArrival, stop.job.startDateTime)
            }

            persistedStops.add(
                PersistedRouteStop(
                    sequenceNumber = stop.sequenceNumber,
                    jobId = stop.job.id,
                    estimatedArrivalMillis = estimatedArrival,
                    transitSeconds = stop.liveTransitSeconds ?: transitSec.takeIf { it > 0 },
                    trafficDelaySeconds = stop.trafficDelaySeconds
                )
            )

            // Advance cursor past this job's haul leg + on-site buffer to estimate the next stop's ETA
            val haulSec = stop.liveLegSeconds
                ?: if (stop.legDistanceKm > 0.05) {
                    (stop.legDistanceKm * FALLBACK_SECONDS_PER_KM).roundToInt()
                } else {
                    0
                }
            val jobDurationSec = maxOf(haulSec, DEFAULT_ONSITE_HANDLING_SECONDS)
            routeCursorMillis = estimatedArrival + jobDurationSec * 1000L
        }

        return OptimizedRouteSnapshot(
            computedAtMillis = nowMillis,
            isLiveTraffic = result.isLiveTraffic,
            stops = persistedStops
        )
    }

    /**
     * Evaluates the persisted optimized route against live Room jobs and decides whether to
     * notify immediately, schedule a future WorkManager wakeup 15 minutes before ETA, or cancel.
     */
    fun evaluateNextAlert(
        snapshot: OptimizedRouteSnapshot?,
        liveJobs: List<JobEntity>,
        nowMillis: Long
    ): ArrivalAlertDecision {
        if (snapshot == null || snapshot.stops.isEmpty()) return ArrivalAlertDecision.None
        if (!DateTimeUtils.isToday(snapshot.computedAtMillis, nowMillis)) {
            return ArrivalAlertDecision.None
        }

        val jobsById = liveJobs.associateBy { it.id }

        val activeCandidates = snapshot.stops
            .sortedBy { it.sequenceNumber }
            .mapNotNull { stop ->
                val job = jobsById[stop.jobId] ?: return@mapNotNull null
                if (!job.status.isActive) return@mapNotNull null
                if (stop.estimatedArrivalMillis <= nowMillis) return@mapNotNull null
                val alreadyNotified = snapshot.lastNotifiedJobId == stop.jobId &&
                    snapshot.lastNotifiedArrivalMillis == stop.estimatedArrivalMillis
                if (alreadyNotified) return@mapNotNull null

                NextArrivalCandidate(
                    stop = stop,
                    job = job,
                    triggerAtMillis = stop.estimatedArrivalMillis - ALERT_LEAD_MILLIS
                )
            }

        val next = activeCandidates.firstOrNull() ?: return ArrivalAlertDecision.None

        val delayMillis = next.triggerAtMillis - nowMillis
        return if (delayMillis <= EARLY_WINDOW_TOLERANCE_MILLIS) {
            val followUpCandidate = activeCandidates.getOrNull(1)
            val followUp = followUpCandidate?.let { second ->
                val secondDelay = (second.triggerAtMillis - nowMillis).coerceAtLeast(60_000L)
                ArrivalAlertDecision.Schedule(
                    candidate = second,
                    delayMillis = secondDelay
                )
            }
            ArrivalAlertDecision.NotifyNow(
                candidate = next,
                followUp = followUp
            )
        } else {
            ArrivalAlertDecision.Schedule(
                candidate = next,
                delayMillis = delayMillis
            )
        }
    }

    fun buildArrivalNotificationContent(
        candidate: NextArrivalCandidate,
        nowMillis: Long
    ): Pair<String, String> {
        val minutesToEta = ((candidate.stop.estimatedArrivalMillis - nowMillis) / 60_000.0)
            .roundToLong()
            .coerceAtLeast(1L)

        val etaClock = DateTimeUtils.formatTime24(candidate.stop.estimatedArrivalMillis)
        val title = "Stop #${candidate.stop.sequenceNumber} in ~$minutesToEta min: ${candidate.job.title}"

        val body = buildString {
            append("ETA $etaClock • ${candidate.job.pickupAddress}")
            if (candidate.stop.trafficDelaySeconds >= 60) {
                val delayMins = (candidate.stop.trafficDelaySeconds + 30) / 60
                append(" (+${delayMins}m live traffic)")
            }
            if (!candidate.job.clientName.isNullOrBlank()) {
                append("\nClient: ${candidate.job.clientName}")
            }
        }
        return title to body
    }

    fun formatArmedSummary(
        decision: ArrivalAlertDecision
    ): String? = when (decision) {
        is ArrivalAlertDecision.Schedule -> {
            val alertTime = DateTimeUtils.formatTime24(decision.candidate.triggerAtMillis)
            val etaTime = DateTimeUtils.formatTime24(decision.candidate.stop.estimatedArrivalMillis)
            "15m ETA alert armed • Stop #${decision.candidate.stop.sequenceNumber} at $alertTime (ETA $etaTime)"
        }
        is ArrivalAlertDecision.NotifyNow -> {
            val etaTime = DateTimeUtils.formatTime24(decision.candidate.stop.estimatedArrivalMillis)
            "Arriving soon • Stop #${decision.candidate.stop.sequenceNumber} (ETA $etaTime)"
        }
        ArrivalAlertDecision.None -> null
    }
}
