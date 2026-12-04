package com.example.util

import com.example.data.db.CrewAvailability
import com.example.data.db.CrewDayOverrideEntity
import com.example.data.db.CrewDayStatus
import com.example.data.db.CrewMemberEntity
import com.example.data.db.JobEntity
import com.example.data.db.JobStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

class CrewCalendarCalculatorTest {

    private val anchorDate = LocalDate.of(2026, 6, 15) // Monday

    private val grzes = CrewMemberEntity(id = 1L, name = "Grzes", role = "Lead Driver", availability = CrewAvailability.ON_JOB)
    private val paul = CrewMemberEntity(id = 2L, name = "Paul", role = "Senior Mover", availability = CrewAvailability.AVAILABLE)
    private val dan = CrewMemberEntity(id = 3L, name = "Dan", role = "Porter", availability = CrewAvailability.OFF_DUTY)

    private fun jobOn(id: Long, date: LocalDate, crew: String?, status: JobStatus = JobStatus.PLANNED): JobEntity =
        JobEntity(
            id = id,
            title = "Move #$id",
            pickupAddress = "10 High St, London SW1A 1AA",
            startDateTime = DateTimeUtils.combineDateAndTime(date, LocalTime.of(9, 0)),
            crew = crew,
            status = status
        )

    @Test
    fun evaluateDayCombinesOverridesScheduledJobsAndTodayLiveStatus() {
        val jobs = listOf(
            jobOn(1L, anchorDate, "Grzes, Paul", JobStatus.PLANNED),
            jobOn(2L, anchorDate.plusDays(1), "Grzes", JobStatus.DONE)
        )
        val overrides = listOf(
            CrewDayOverrideEntity(crewMemberId = 2L, epochDay = anchorDate.plusDays(2).toEpochDay(), status = CrewDayStatus.LEAVE)
        )

        // Grzes has an active job on anchorDate -> BOOKED
        val grzesToday = CrewCalendarCalculator.evaluateDay(grzes, anchorDate, jobs, overrides, today = anchorDate)
        assertEquals(EffectiveDayAvailability.BOOKED, grzesToday.effectiveStatus)
        assertEquals(1, grzesToday.activeJobCount)

        // Grzes only has a DONE job on anchorDate + 1 -> AVAILABLE
        val grzesTomorrow = CrewCalendarCalculator.evaluateDay(grzes, anchorDate.plusDays(1), jobs, overrides, today = anchorDate)
        assertEquals(EffectiveDayAvailability.AVAILABLE, grzesTomorrow.effectiveStatus)
        assertEquals(1, grzesTomorrow.completedJobCount)

        // Paul has LEAVE override on anchorDate + 2 -> LEAVE
        val paulLeave = CrewCalendarCalculator.evaluateDay(paul, anchorDate.plusDays(2), jobs, overrides, today = anchorDate)
        assertEquals(EffectiveDayAvailability.LEAVE, paulLeave.effectiveStatus)
        assertEquals(CrewDayStatus.LEAVE, paulLeave.explicitOverride)

        // Dan has live status OFF_DUTY on today without override -> OFF_DUTY today, AVAILABLE tomorrow
        val danToday = CrewCalendarCalculator.evaluateDay(dan, anchorDate, jobs, overrides, today = anchorDate)
        val danTomorrow = CrewCalendarCalculator.evaluateDay(dan, anchorDate.plusDays(1), jobs, overrides, today = anchorDate)
        assertEquals(EffectiveDayAvailability.OFF_DUTY, danToday.effectiveStatus)
        assertEquals(EffectiveDayAvailability.AVAILABLE, danTomorrow.effectiveStatus)
    }

    @Test
    fun monthCalendarCellsAlignMondayFirstAndNextSevenDaysReturnsSevenItems() {
        val sevenDays = CrewCalendarCalculator.buildNextSevenDays(paul, emptyList(), emptyList(), startDate = anchorDate)
        assertEquals(7, sevenDays.size)
        assertTrue(sevenDays.first().isToday)
        assertEquals(anchorDate.plusDays(6), sevenDays.last().date)

        // June 2026 starts on Monday (0 leading blanks) and has 30 days
        val juneCells = CrewCalendarCalculator.buildMonthCalendarCells(paul, YearMonth.of(2026, 6), emptyList(), emptyList(), today = anchorDate)
        assertEquals(30, juneCells.size)
        assertEquals(LocalDate.of(2026, 6, 1), juneCells.first()?.date)

        // July 2026 starts on Wednesday (2 leading blanks) and has 31 days -> 33 cells
        val julyCells = CrewCalendarCalculator.buildMonthCalendarCells(paul, YearMonth.of(2026, 7), emptyList(), emptyList(), today = anchorDate)
        assertEquals(33, julyCells.size)
        assertNull(julyCells[0])
        assertNull(julyCells[1])
        assertEquals(LocalDate.of(2026, 7, 1), julyCells[2]?.date)
    }

    @Test
    fun resolveAssignedCrewAndAssignmentCandidatesDetectDoubleBookingsAndLeave() {
        val targetJob = jobOn(10L, anchorDate.plusDays(1), "Grzes, GuestPorter")
        val conflictingJob = jobOn(11L, anchorDate.plusDays(1), "Grzes, Paul")
        val allJobs = listOf(targetJob, conflictingJob)
        val overrides = listOf(
            CrewDayOverrideEntity(crewMemberId = 3L, epochDay = anchorDate.plusDays(1).toEpochDay(), status = CrewDayStatus.LEAVE)
        )

        val resolved = CrewCalendarCalculator.resolveAssignedCrewForJob(
            job = targetJob,
            crewMembers = listOf(grzes, paul, dan),
            allJobs = allJobs,
            overrides = overrides,
            today = anchorDate
        )
        assertEquals(2, resolved.size)
        assertEquals("Grzes", resolved[0].displayName)
        assertEquals(EffectiveDayAvailability.BOOKED, resolved[0].dayStatusForJobDate)
        assertEquals(1, resolved[0].otherActiveJobsOnDateCount)
        assertEquals("GuestPorter", resolved[1].displayName)
        assertNull(resolved[1].profile)

        val candidates = CrewCalendarCalculator.buildAssignmentCandidates(
            targetJob = targetJob,
            crewMembers = listOf(grzes, paul, dan),
            allJobs = allJobs,
            overrides = overrides,
            today = anchorDate
        )
        assertTrue(candidates.first { it.member.id == 1L }.isCurrentlyAssigned)
        assertEquals(EffectiveDayAvailability.BOOKED, candidates.first { it.member.id == 2L }.dayStatusForJobDate)
        assertEquals(EffectiveDayAvailability.LEAVE, candidates.first { it.member.id == 3L }.dayStatusForJobDate)

        assertEquals("Grzes, Paul", CrewCalendarCalculator.formatAssignedCrewNames(listOf("Grzes", "Paul", "grzes", "  ")))
        assertNull(CrewCalendarCalculator.formatAssignedCrewNames(emptyList()))
    }
}
