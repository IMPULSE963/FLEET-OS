package com.example.util

import com.example.data.db.CrewAvailability
import com.example.data.db.CrewDayOverrideEntity
import com.example.data.db.CrewDayStatus
import com.example.data.db.CrewMemberEntity
import com.example.data.db.JobEntity
import com.example.data.db.JobStatus
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class EffectiveDayAvailability(val shortLabel: String) {
    AVAILABLE("Free"),
    BOOKED("Booked"),
    OFF_DUTY("Off"),
    LEAVE("Leave")
}

data class CrewCalendarDayState(
    val date: LocalDate,
    val shortDayOfWeek: String,
    val isToday: Boolean,
    val effectiveStatus: EffectiveDayAvailability,
    val explicitOverride: CrewDayStatus?,
    val overrideNote: String?,
    val scheduledJobs: List<JobEntity>,
    val activeJobCount: Int,
    val completedJobCount: Int
)

data class AssignedCrewStatusItem(
    val displayName: String,
    val profile: CrewMemberEntity?,
    val dayStatusForJobDate: EffectiveDayAvailability?,
    val otherActiveJobsOnDateCount: Int
)

data class CrewAssignmentCandidate(
    val member: CrewMemberEntity,
    val isCurrentlyAssigned: Boolean,
    val dayStatusForJobDate: EffectiveDayAvailability,
    val otherActiveJobsOnDate: Int,
    val availabilitySummary: String
)

/**
 * Pure Kotlin crew availability calendar and job-assignment conflict evaluator.
 * Combines each crew member's live status, scheduled [JobEntity] dates, and explicit
 * per-day [CrewDayOverrideEntity] entries.
 */
object CrewCalendarCalculator {

    private val shortDowFormatter = DateTimeFormatter.ofPattern("EEE", Locale.UK)
    private val monthTitleFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.UK)

    fun formatMonthTitle(yearMonth: YearMonth): String =
        yearMonth.atDay(1).format(monthTitleFormatter)

    fun evaluateDay(
        member: CrewMemberEntity,
        date: LocalDate,
        allJobs: List<JobEntity>,
        overrides: List<CrewDayOverrideEntity>,
        today: LocalDate = LocalDate.now(),
        excludeJobId: Long? = null,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): CrewCalendarDayState {
        val epochDay = date.toEpochDay()
        val dayOverride = overrides.firstOrNull {
            it.crewMemberId == member.id && it.epochDay == epochDay
        }

        val dayJobs = allJobs.filter { job ->
            (excludeJobId == null || job.id != excludeJobId) &&
                DateTimeUtils.toLocalDate(job.startDateTime, zoneId) == date &&
                PeopleHistoryMatcher.crewMatchesJob(member.name, job)
        }.sortedBy { it.startDateTime }

        val activeCount = dayJobs.count { it.status.isActive }
        val completedCount = dayJobs.count { it.status == JobStatus.DONE }

        val effective = when {
            dayOverride?.status == CrewDayStatus.LEAVE -> EffectiveDayAvailability.LEAVE
            dayOverride?.status == CrewDayStatus.OFF_DUTY -> EffectiveDayAvailability.OFF_DUTY
            dayOverride?.status == CrewDayStatus.AVAILABLE && activeCount == 0 -> EffectiveDayAvailability.AVAILABLE
            activeCount > 0 -> EffectiveDayAvailability.BOOKED
            date == today && member.availability == CrewAvailability.OFF_DUTY && dayOverride == null ->
                EffectiveDayAvailability.OFF_DUTY
            else -> EffectiveDayAvailability.AVAILABLE
        }

        return CrewCalendarDayState(
            date = date,
            shortDayOfWeek = date.format(shortDowFormatter).take(2).uppercase(Locale.UK),
            isToday = date == today,
            effectiveStatus = effective,
            explicitOverride = dayOverride?.status,
            overrideNote = dayOverride?.note,
            scheduledJobs = dayJobs,
            activeJobCount = activeCount,
            completedJobCount = completedCount
        )
    }

    /**
     * Builds a compact 7-day rolling strip starting from [startDate] (default today)
     * so crew cards display immediate availability at a glance.
     */
    fun buildNextSevenDays(
        member: CrewMemberEntity,
        allJobs: List<JobEntity>,
        overrides: List<CrewDayOverrideEntity>,
        startDate: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<CrewCalendarDayState> =
        (0L..6L).map { offset ->
            evaluateDay(
                member = member,
                date = startDate.plusDays(offset),
                allJobs = allJobs,
                overrides = overrides,
                today = startDate,
                zoneId = zoneId
            )
        }

    /**
     * Builds a Monday-first calendar grid for [yearMonth] with leading null padding cells
     * so weeks align cleanly in a 7-column Compose grid.
     */
    fun buildMonthCalendarCells(
        member: CrewMemberEntity,
        yearMonth: YearMonth,
        allJobs: List<JobEntity>,
        overrides: List<CrewDayOverrideEntity>,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<CrewCalendarDayState?> {
        val firstDay = yearMonth.atDay(1)
        val leadingEmptyCount = (firstDay.dayOfWeek.value - DayOfWeek.MONDAY.value + 7) % 7
        val cells = ArrayList<CrewCalendarDayState?>(leadingEmptyCount + yearMonth.lengthOfMonth())
        repeat(leadingEmptyCount) { cells.add(null) }

        for (day in 1..yearMonth.lengthOfMonth()) {
            val date = yearMonth.atDay(day)
            cells.add(
                evaluateDay(
                    member = member,
                    date = date,
                    allJobs = allJobs,
                    overrides = overrides,
                    today = today,
                    zoneId = zoneId
                )
            )
        }
        return cells
    }

    /**
     * Resolves all crew members assigned to [job] into rich status rows for Job Details,
     * preserving ad-hoc crew names that don't yet have a saved profile.
     */
    fun resolveAssignedCrewForJob(
        job: JobEntity,
        crewMembers: List<CrewMemberEntity>,
        allJobs: List<JobEntity>,
        overrides: List<CrewDayOverrideEntity>,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<AssignedCrewStatusItem> {
        val tokens = PeopleHistoryMatcher.parseCrewTokens(job.crew)
        if (tokens.isEmpty()) return emptyList()
        val jobDate = DateTimeUtils.toLocalDate(job.startDateTime, zoneId)

        return tokens.map { token ->
            val matchedProfile = crewMembers.firstOrNull { member ->
                val full = member.name.trim()
                full.equals(token, ignoreCase = true) ||
                    full.substringBefore(" ").equals(token, ignoreCase = true)
            }
            if (matchedProfile != null) {
                val dayEval = evaluateDay(
                    member = matchedProfile,
                    date = jobDate,
                    allJobs = allJobs,
                    overrides = overrides,
                    today = today,
                    excludeJobId = job.id,
                    zoneId = zoneId
                )
                AssignedCrewStatusItem(
                    displayName = matchedProfile.name,
                    profile = matchedProfile,
                    dayStatusForJobDate = dayEval.effectiveStatus,
                    otherActiveJobsOnDateCount = dayEval.activeJobCount
                )
            } else {
                AssignedCrewStatusItem(
                    displayName = token,
                    profile = null,
                    dayStatusForJobDate = null,
                    otherActiveJobsOnDateCount = 0
                )
            }
        }
    }

    /**
     * Evaluates all saved crew members as candidates for assignment to [targetJob],
     * surfacing calendar conflicts (leave, off duty, or other bookings on that date).
     */
    fun buildAssignmentCandidates(
        targetJob: JobEntity,
        crewMembers: List<CrewMemberEntity>,
        allJobs: List<JobEntity>,
        overrides: List<CrewDayOverrideEntity>,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<CrewAssignmentCandidate> {
        val jobDate = DateTimeUtils.toLocalDate(targetJob.startDateTime, zoneId)
        val shortDate = DateTimeUtils.formatShortDateUk(targetJob.startDateTime, zoneId)

        return crewMembers.map { member ->
            val assigned = PeopleHistoryMatcher.crewMatchesJob(member.name, targetJob)
            val dayEval = evaluateDay(
                member = member,
                date = jobDate,
                allJobs = allJobs,
                overrides = overrides,
                today = today,
                excludeJobId = targetJob.id,
                zoneId = zoneId
            )
            val summary = when (dayEval.effectiveStatus) {
                EffectiveDayAvailability.LEAVE -> "On leave ($shortDate)"
                EffectiveDayAvailability.OFF_DUTY -> "Off duty ($shortDate)"
                EffectiveDayAvailability.BOOKED -> {
                    val c = dayEval.activeJobCount
                    "Booked: $c other move${if (c == 1) "" else "s"} on $shortDate"
                }
                EffectiveDayAvailability.AVAILABLE -> "Available on $shortDate"
            }

            CrewAssignmentCandidate(
                member = member,
                isCurrentlyAssigned = assigned,
                dayStatusForJobDate = dayEval.effectiveStatus,
                otherActiveJobsOnDate = dayEval.activeJobCount,
                availabilitySummary = summary
            )
        }
    }

    /**
     * Builds the canonical comma-separated `JobEntity.crew` string when saving
     * multi-member assignments while preserving any unprofiled custom names if requested.
     */
    fun formatAssignedCrewNames(selectedNames: List<String>): String? =
        selectedNames
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .joinToString(", ")
            .ifBlank { null }
}
