package com.example.util

import com.example.data.db.JobEntity
import com.example.data.db.JobStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class DispatchAnalyticsCalculatorTest {

    private val anchorDate = LocalDate.of(2026, 6, 15)
    private val nowMillis = DateTimeUtils.combineDateAndTime(anchorDate, LocalTime.of(10, 0))

    private fun jobOn(
        id: Long,
        dayOffset: Long,
        status: JobStatus,
        hour: Int = 9
    ): JobEntity {
        val date = anchorDate.plusDays(dayOffset)
        return JobEntity(
            id = id,
            title = "Removal #$id",
            pickupAddress = "10 High Street, London SW1A 1AA",
            startDateTime = DateTimeUtils.combineDateAndTime(date, LocalTime.of(hour, 0)),
            status = status
        )
    }

    @Test
    fun emptyJobListReturnsZeroMetricsAndSevenDaySeries() {
        val insights = DispatchAnalyticsCalculator.compute(emptyList(), nowMillis = nowMillis)

        assertEquals(0, insights.completionRatePercent)
        assertEquals(0, insights.todayCompletionRatePercent)
        assertEquals(0, insights.activeFieldRemovalsCount)
        assertEquals(0, insights.inProgressCount)
        assertEquals(0, insights.plannedCount)
        assertEquals(0, insights.doneCount)
        assertEquals(0, insights.cancelledCount)
        assertEquals(0, insights.totalNonCancelledCount)

        assertEquals(7, insights.dailySeries.size)
        assertEquals(anchorDate.minusDays(2), insights.dailySeries.first().date)
        assertEquals(anchorDate.plusDays(4), insights.dailySeries.last().date)

        val todayBucket = insights.dailySeries[2]
        assertTrue(todayBucket.isToday)
        assertEquals("TDY", todayBucket.shortDayLabel)
        assertEquals(0, todayBucket.activeCount)
        assertEquals(0, todayBucket.doneCount)
        assertEquals(0, todayBucket.completionRatePercent)

        insights.dailySeries.filterIndexed { index, _ -> index != 2 }.forEach { bucket ->
            assertFalse(bucket.isToday)
        }
    }

    @Test
    fun completionRatesExcludeCancelledJobsAndTrackActiveRemovals() {
        val jobs = listOf(
            // Today: 2 DONE, 1 IN_PROGRESS, 1 PLANNED, 2 CANCELLED -> today rate = 2 / 4 = 50%
            jobOn(1, dayOffset = 0, status = JobStatus.DONE),
            jobOn(2, dayOffset = 0, status = JobStatus.DONE),
            jobOn(3, dayOffset = 0, status = JobStatus.IN_PROGRESS),
            jobOn(4, dayOffset = 0, status = JobStatus.PLANNED),
            jobOn(5, dayOffset = 0, status = JobStatus.CANCELLED),
            jobOn(6, dayOffset = 0, status = JobStatus.CANCELLED),
            // Yesterday: 1 DONE
            jobOn(7, dayOffset = -1, status = JobStatus.DONE),
            // Tomorrow: 1 PLANNED
            jobOn(8, dayOffset = 1, status = JobStatus.PLANNED)
        )
        // Overall operational = 3 DONE + 1 IN_PROGRESS + 2 PLANNED = 6 -> 3/6 = 50%
        val insights = DispatchAnalyticsCalculator.compute(jobs, nowMillis = nowMillis)

        assertEquals(50, insights.completionRatePercent)
        assertEquals(50, insights.todayCompletionRatePercent)
        assertEquals(3, insights.activeFieldRemovalsCount)
        assertEquals(1, insights.inProgressCount)
        assertEquals(2, insights.plannedCount)
        assertEquals(3, insights.doneCount)
        assertEquals(2, insights.cancelledCount)
        assertEquals(6, insights.totalNonCancelledCount)
    }

    @Test
    fun dailySeriesBucketsSevenDayWindowAndComputesPerDayCompletionRate() {
        val jobs = listOf(
            // Outside window (-5 days): included in overall totals, excluded from 7-day series
            jobOn(1, dayOffset = -5, status = JobStatus.DONE),
            // Day -2 (index 0): 2 DONE, 1 PLANNED -> 67%
            jobOn(2, dayOffset = -2, status = JobStatus.DONE),
            jobOn(3, dayOffset = -2, status = JobStatus.DONE),
            jobOn(4, dayOffset = -2, status = JobStatus.PLANNED),
            // Today (index 2): 1 DONE, 2 IN_PROGRESS, 1 PLANNED, 1 CANCELLED -> active=3, inProgress=2, done=1 -> 25%
            jobOn(5, dayOffset = 0, status = JobStatus.DONE),
            jobOn(6, dayOffset = 0, status = JobStatus.IN_PROGRESS),
            jobOn(7, dayOffset = 0, status = JobStatus.IN_PROGRESS),
            jobOn(8, dayOffset = 0, status = JobStatus.PLANNED),
            jobOn(9, dayOffset = 0, status = JobStatus.CANCELLED),
            // Day +4 (index 6): 2 PLANNED -> active=2, done=0 -> 0%
            jobOn(10, dayOffset = 4, status = JobStatus.PLANNED),
            jobOn(11, dayOffset = 4, status = JobStatus.PLANNED),
            // Outside window (+6 days): included in overall totals, excluded from 7-day series
            jobOn(12, dayOffset = 6, status = JobStatus.PLANNED)
        )

        val insights = DispatchAnalyticsCalculator.compute(jobs, nowMillis = nowMillis)

        // Overall: 4 DONE, 2 IN_PROGRESS, 5 PLANNED = 11 operational -> round(4/11 * 100) = 36%
        assertEquals(36, insights.completionRatePercent)
        assertEquals(25, insights.todayCompletionRatePercent)
        assertEquals(7, insights.activeFieldRemovalsCount)
        assertEquals(2, insights.inProgressCount)

        val dayMinusTwo = insights.dailySeries[0]
        assertEquals(1, dayMinusTwo.activeCount)
        assertEquals(0, dayMinusTwo.inProgressCount)
        assertEquals(2, dayMinusTwo.doneCount)
        assertEquals(3, dayMinusTwo.totalOperationalCount)
        assertEquals(67, dayMinusTwo.completionRatePercent)

        val todayBucket = insights.dailySeries[2]
        assertTrue(todayBucket.isToday)
        assertEquals(3, todayBucket.activeCount)
        assertEquals(2, todayBucket.inProgressCount)
        assertEquals(1, todayBucket.doneCount)
        assertEquals(25, todayBucket.completionRatePercent)

        val dayPlusFour = insights.dailySeries[6]
        assertEquals(2, dayPlusFour.activeCount)
        assertEquals(0, dayPlusFour.doneCount)
        assertEquals(0, dayPlusFour.completionRatePercent)
    }
}
