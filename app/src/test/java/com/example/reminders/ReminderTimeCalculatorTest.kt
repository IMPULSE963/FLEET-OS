package com.example.reminders

import com.example.data.db.JobEntity
import com.example.data.db.JobStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderTimeCalculatorTest {

    @Test
    fun `parses deduplicated descending reminder offsets and ignores invalid values`() {
        val parsed = ReminderTimeCalculator.parseOffsetsMinutes("30, 60, invalid, -5, 30, 120")
        assertEquals(listOf(120, 60, 30), parsed)
    }

    @Test
    fun `computes triggers relative to departure time and skips past triggers`() {
        val now = 1_700_000_000_000L
        val startMillis = now + 90 * 60_000L // starts in 90 min
        // travelMinutes = 45 => departure is in 45 min
        // offsets = 60, 30, 15 => 60 min before departure is 15 min in the past (skip!), 30 & 15 are future
        val job = JobEntity(
            id = 42L,
            title = "Paul + Ross",
            pickupAddress = "14 Green Lane, HA6 3QU",
            dropoffAddress = "28 Sea Road, BN16 2TW",
            startDateTime = startMillis,
            departureDateTime = null,
            travelMinutes = 45,
            status = JobStatus.PLANNED,
            reminderOffsetsMinutes = "60,30,15"
        )

        val triggers = ReminderTimeCalculator.computeFutureTriggers(job, nowMillis = now)
        assertEquals(2, triggers.size)
        assertEquals(30, triggers[0].offsetMinutes)
        assertEquals(now + 15 * 60_000L, triggers[0].triggerAtMillis)
        assertEquals(15, triggers[1].offsetMinutes)
        assertEquals(now + 30 * 60_000L, triggers[1].triggerAtMillis)
    }

    @Test
    fun `returns no triggers for DONE or CANCELLED jobs`() {
        val now = 1_700_000_000_000L
        val futureStart = now + 4 * 60 * 60_000L

        val doneJob = JobEntity(
            id = 7L,
            title = "Finished Move",
            pickupAddress = "HA6 3QU",
            startDateTime = futureStart,
            status = JobStatus.DONE
        )
        val cancelledJob = doneJob.copy(id = 8L, status = JobStatus.CANCELLED)

        assertTrue(ReminderTimeCalculator.computeFutureTriggers(doneJob, now).isEmpty())
        assertTrue(ReminderTimeCalculator.computeFutureTriggers(cancelledJob, now).isEmpty())
    }

    @Test
    fun `builds notification message with leave offset, title, and UK postcode route`() {
        val job = JobEntity(
            id = 10L,
            title = "Paul + Ross",
            pickupAddress = "14 Green Lane, Northwood, HA6 3QU",
            dropoffAddress = "28 Sea Road, Rustington, BN16 2TW",
            startDateTime = 1_700_000_000_000L,
            crew = "Grzes, Paul"
        )

        val (title, body) = ReminderTimeCalculator.buildNotificationContent(job, offsetMinutes = 30)
        assertEquals("Leave in 30 min: Paul + Ross", title)
        assertTrue(body.contains("Leave in 30 min: Paul + Ross"))
        assertTrue(body.contains("HA6 3QU → BN16 2TW"))
    }

    @Test
    fun `produces distinct request codes for different jobs and offsets`() {
        val c1 = ReminderTimeCalculator.requestCodeFor(jobId = 1L, offsetMinutes = 60)
        val c2 = ReminderTimeCalculator.requestCodeFor(jobId = 1L, offsetMinutes = 30)
        val c3 = ReminderTimeCalculator.requestCodeFor(jobId = 2L, offsetMinutes = 60)
        assertNotEquals(c1, c2)
        assertNotEquals(c1, c3)
        assertNotEquals(c2, c3)
    }
}
