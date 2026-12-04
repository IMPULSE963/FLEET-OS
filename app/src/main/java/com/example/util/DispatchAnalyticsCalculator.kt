package com.example.util

import com.example.data.db.JobEntity
import com.example.data.db.JobStatus
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

data class DailyRemovalMetric(
    val date: LocalDate,
    val shortDayLabel: String,
    val fullDateLabel: String,
    val isToday: Boolean,
    val activeCount: Int,
    val inProgressCount: Int,
    val doneCount: Int
) {
    val totalOperationalCount: Int
        get() = activeCount + doneCount

    val completionRatePercent: Int
        get() = if (totalOperationalCount == 0) {
            0
        } else {
            ((doneCount.toDouble() / totalOperationalCount.toDouble()) * 100.0).roundToInt()
        }
}

data class DispatchOperationalInsights(
    val completionRatePercent: Int = 0,
    val todayCompletionRatePercent: Int = 0,
    val activeFieldRemovalsCount: Int = 0,
    val inProgressCount: Int = 0,
    val plannedCount: Int = 0,
    val doneCount: Int = 0,
    val cancelledCount: Int = 0,
    val dailySeries: List<DailyRemovalMetric> = emptyList()
) {
    val totalNonCancelledCount: Int
        get() = plannedCount + inProgressCount + doneCount
}

/**
 * Pure Kotlin real-time operational analytics aggregator for the Dispatch HUD charts.
 * Computes live completion rates and 7-day Active Field Removals distributions directly
 * from Room [JobEntity] records.
 */
object DispatchAnalyticsCalculator {

    private val shortDayFormatter = DateTimeFormatter.ofPattern("EEE", Locale.UK)
    private val fullDateFormatter = DateTimeFormatter.ofPattern("EEE dd MMM", Locale.UK)

    fun compute(
        allJobs: List<JobEntity>,
        nowMillis: Long = System.currentTimeMillis()
    ): DispatchOperationalInsights {
        val today = DateTimeUtils.toLocalDate(nowMillis)

        var planned = 0
        var inProgress = 0
        var done = 0
        var cancelled = 0

        var todayDone = 0
        var todayOperational = 0

        val jobsByDate = mutableMapOf<LocalDate, MutableList<JobEntity>>()

        for (job in allJobs) {
            val jobDate = DateTimeUtils.toLocalDate(job.startDateTime)
            jobsByDate.getOrPut(jobDate) { mutableListOf() }.add(job)

            when (job.status) {
                JobStatus.PLANNED -> planned++
                JobStatus.IN_PROGRESS -> inProgress++
                JobStatus.DONE -> done++
                JobStatus.CANCELLED -> cancelled++
            }

            if (jobDate == today && job.status != JobStatus.CANCELLED) {
                todayOperational++
                if (job.status == JobStatus.DONE) {
                    todayDone++
                }
            }
        }

        val totalOperational = planned + inProgress + done
        val overallRate = if (totalOperational == 0) {
            0
        } else {
            ((done.toDouble() / totalOperational.toDouble()) * 100.0).roundToInt()
        }

        val todayRate = if (todayOperational == 0) {
            0
        } else {
            ((todayDone.toDouble() / todayOperational.toDouble()) * 100.0).roundToInt()
        }

        // 7-day dispatch window: [today - 2 days .. today + 4 days] so recent completions,
        // live today removals, and upcoming scheduled load are visible in one sweep.
        val windowStart = today.minusDays(2)
        val series = (0L..6L).map { offset ->
            val date = windowStart.plusDays(offset)
            val dayJobs = jobsByDate[date].orEmpty()
            val dayInProgress = dayJobs.count { it.status == JobStatus.IN_PROGRESS }
            val dayActive = dayJobs.count { it.status.isActive }
            val dayDone = dayJobs.count { it.status == JobStatus.DONE }

            DailyRemovalMetric(
                date = date,
                shortDayLabel = if (date == today) "TDY" else date.format(shortDayFormatter).uppercase(Locale.UK),
                fullDateLabel = date.format(fullDateFormatter),
                isToday = date == today,
                activeCount = dayActive,
                inProgressCount = dayInProgress,
                doneCount = dayDone
            )
        }

        return DispatchOperationalInsights(
            completionRatePercent = overallRate,
            todayCompletionRatePercent = todayRate,
            activeFieldRemovalsCount = planned + inProgress,
            inProgressCount = inProgress,
            plannedCount = planned,
            doneCount = done,
            cancelledCount = cancelled,
            dailySeries = series
        )
    }
}
