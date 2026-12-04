package com.example.reminders

import com.example.data.db.JobEntity
import com.example.util.DateTimeUtils

data class ScheduledReminderTrigger(
    val jobId: Long,
    val offsetMinutes: Int,
    val triggerAtMillis: Long,
    val requestCode: Int
)

object ReminderTimeCalculator {

    fun parseOffsetsMinutes(raw: String?): List<Int> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(",", ";", " ")
            .mapNotNull { token -> token.trim().toIntOrNull() }
            .filter { it in 0..10_080 } // up to 7 days before departure
            .distinct()
            .sortedDescending()
    }

    fun computeFutureTriggers(
        job: JobEntity,
        nowMillis: Long = System.currentTimeMillis()
    ): List<ScheduledReminderTrigger> {
        if (!job.status.isActive || job.id <= 0L) return emptyList()
        val departureMillis = job.effectiveDepartureMillis
        val offsets = parseOffsetsMinutes(job.reminderOffsetsMinutes)
        return offsets.mapNotNull { offsetMinutes ->
            val triggerAt = departureMillis - offsetMinutes * 60_000L
            if (triggerAt > nowMillis) {
                ScheduledReminderTrigger(
                    jobId = job.id,
                    offsetMinutes = offsetMinutes,
                    triggerAtMillis = triggerAt,
                    requestCode = requestCodeFor(job.id, offsetMinutes)
                )
            } else {
                null
            }
        }
    }

    fun requestCodeFor(jobId: Long, offsetMinutes: Int): Int {
        val combined = (jobId * 31_337L) + offsetMinutes.toLong()
        return (combined and 0x7FFFFFFFL).toInt()
    }

    fun snoozeRequestCodeFor(jobId: Long): Int {
        val combined = (jobId * 31_337L) + 99_991L
        return (combined and 0x7FFFFFFFL).toInt()
    }

    fun buildNotificationContent(job: JobEntity, offsetMinutes: Int): Pair<String, String> {
        val route = DateTimeUtils.formatRouteShort(job.pickupAddress, job.dropoffAddress)
        val headlinePrefix = when {
            offsetMinutes <= 0 -> "Leave now"
            else -> "Leave in $offsetMinutes min"
        }
        val title = "$headlinePrefix: ${job.title}"
        val details = buildList {
            if (route.isNotBlank()) add(route)
            if (!job.crew.isNullOrBlank()) add("Crew: ${job.crew}")
            if (!job.vehicles.isNullOrBlank()) add(job.vehicles)
        }.joinToString(" • ")

        val body = if (details.isNotBlank()) {
            "$headlinePrefix: ${job.title}, $details"
        } else {
            "$headlinePrefix: ${job.title}"
        }
        return title to body
    }
}
