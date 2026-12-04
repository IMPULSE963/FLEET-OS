package com.example.ui.people

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.db.CrewDayOverrideEntity
import com.example.data.db.CrewDayStatus
import com.example.data.db.CrewMemberEntity
import com.example.data.db.JobEntity
import com.example.ui.components.StatusPill
import com.example.ui.theme.FleetNavy
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RouteEmerald
import com.example.ui.theme.SafetyOrange
import com.example.ui.theme.TrafficHeavy
import com.example.ui.theme.TrafficModerate
import com.example.util.CrewCalendarCalculator
import com.example.util.CrewCalendarDayState
import com.example.util.DateTimeUtils
import com.example.util.EffectiveDayAvailability
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val fullDayHeaderFormatter = DateTimeFormatter.ofPattern("EEE dd MMM yyyy", Locale.UK)
private val weekdayHeaders = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")

internal fun dayStatusColor(status: EffectiveDayAvailability): Color = when (status) {
    EffectiveDayAvailability.AVAILABLE -> RouteEmerald
    EffectiveDayAvailability.BOOKED -> SafetyOrange
    EffectiveDayAvailability.OFF_DUTY -> Color(0xFF64748B)
    EffectiveDayAvailability.LEAVE -> TrafficHeavy
}

/**
 * Compact 7-day rolling availability calendar strip rendered right inside every CrewProfileCard
 * so dispatchers can see each crew member's schedule immediately at a glance.
 */
@Composable
fun CrewWeekAvailabilityStrip(
    days: List<CrewCalendarDayState>,
    onDayClick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.CalendarMonth,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "7-DAY AVAILABILITY",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                text = "Tap day for calendar",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            days.forEach { day ->
                val accent = dayStatusColor(day.effectiveStatus)
                Surface(
                    color = accent.copy(alpha = if (day.effectiveStatus == EffectiveDayAvailability.AVAILABLE) 0.12f else 0.18f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        width = if (day.isToday) 1.5.dp else 1.dp,
                        color = if (day.isToday) FleetNavy else accent.copy(alpha = 0.45f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onDayClick(day.date) }
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(vertical = 5.dp, horizontal = 2.dp)
                    ) {
                        Text(
                            text = day.shortDayOfWeek,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = day.date.dayOfMonth.toString(),
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Box(
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(accent)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Full interactive month calendar panel inside each crew member's profile sheet.
 * Displays booked moves and per-day overrides, and allows marking any day Available, Off Duty, or Leave.
 */
@Composable
fun CrewMonthCalendarPanel(
    member: CrewMemberEntity,
    allJobs: List<JobEntity>,
    dayOverrides: List<CrewDayOverrideEntity>,
    initialSelectedDate: LocalDate = LocalDate.now(),
    onSetDayOverride: (LocalDate, CrewDayStatus) -> Unit,
    onClearDayOverride: (LocalDate) -> Unit,
    onOpenJob: (Long) -> Unit
) {
    val today = remember { LocalDate.now() }
    var visibleMonth by remember(member.id, initialSelectedDate) {
        mutableStateOf(YearMonth.from(initialSelectedDate))
    }
    var selectedDate by remember(member.id, initialSelectedDate) {
        mutableStateOf(initialSelectedDate)
    }

    val monthCells = remember(member, visibleMonth, allJobs, dayOverrides) {
        CrewCalendarCalculator.buildMonthCalendarCells(
            member = member,
            yearMonth = visibleMonth,
            allJobs = allJobs,
            overrides = dayOverrides,
            today = today
        )
    }
    val selectedDayState = remember(member, selectedDate, allJobs, dayOverrides) {
        CrewCalendarCalculator.evaluateDay(
            member = member,
            date = selectedDate,
            allJobs = allJobs,
            overrides = dayOverrides,
            today = today
        )
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("crew_month_calendar_${member.id}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Month navigation header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(
                    onClick = { visibleMonth = visibleMonth.minusMonths(1) },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("crew_cal_prev_month")
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous month")
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = CrewCalendarCalculator.formatMonthTitle(visibleMonth),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Availability Calendar",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = { visibleMonth = visibleMonth.plusMonths(1) },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("crew_cal_next_month")
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next month")
                }
            }

            // Legend
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier.fillMaxWidth()
            ) {
                CalendarLegendDot(RouteEmerald, "Free")
                CalendarLegendDot(SafetyOrange, "Booked")
                CalendarLegendDot(Color(0xFF64748B), "Off")
                CalendarLegendDot(TrafficHeavy, "Leave")
            }

            // Weekday header row
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                weekdayHeaders.forEach { dow ->
                    Text(
                        text = dow,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Month week rows (chunked by 7)
            val rows = monthCells.chunked(7)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                rows.forEach { week ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        for (col in 0 until 7) {
                            val cell = week.getOrNull(col)
                            if (cell == null) {
                                Spacer(modifier = Modifier.weight(1f).height(44.dp))
                            } else {
                                val isSelected = cell.date == selectedDate
                                val accent = dayStatusColor(cell.effectiveStatus)
                                Surface(
                                    color = if (isSelected) {
                                        accent
                                    } else {
                                        accent.copy(
                                            alpha = if (cell.effectiveStatus == EffectiveDayAvailability.AVAILABLE) 0.10f else 0.22f
                                        )
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(
                                        width = if (cell.isToday || isSelected) 1.5.dp else 0.75.dp,
                                        color = when {
                                            isSelected -> FleetNavy
                                            cell.isToday -> FleetNavy
                                            else -> accent.copy(alpha = 0.38f)
                                        }
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(46.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { selectedDate = cell.date }
                                        .testTag("crew_cal_day_${cell.date.dayOfMonth}")
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            text = cell.date.dayOfMonth.toString(),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = if (cell.isToday || isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface
                                        )
                                        if (cell.activeJobCount > 0) {
                                            Text(
                                                text = "${cell.activeJobCount}j",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                color = if (isSelected) Color.White else accent
                                            )
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .size(5.dp)
                                                    .clip(CircleShape)
                                                    .background(if (isSelected) Color.White else accent)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Selected Day Inspector & Availability Override Controls
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = selectedDate.format(fullDayHeaderFormatter),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        val badgeColor = dayStatusColor(selectedDayState.effectiveStatus)
                        Surface(
                            color = badgeColor.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = selectedDayState.effectiveStatus.shortLabel.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = badgeColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    // Mark day override chips
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        CrewDayStatus.entries.forEach { dayStatus ->
                            FilterChip(
                                selected = selectedDayState.explicitOverride == dayStatus,
                                onClick = { onSetDayOverride(selectedDate, dayStatus) },
                                label = { Text(dayStatus.displayName) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("crew_day_override_${dayStatus.name.lowercase()}")
                            )
                        }
                        if (selectedDayState.explicitOverride != null) {
                            TextButton(
                                onClick = { onClearDayOverride(selectedDate) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Auto")
                            }
                        }
                    }

                    // Scheduled jobs on this selected date
                    if (selectedDayState.scheduledJobs.isEmpty()) {
                        Text(
                            text = "No removals scheduled for ${member.name} on this date.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        selectedDayState.scheduledJobs.forEach { job ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onOpenJob(job.id) }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${DateTimeUtils.formatTime24(job.startDateTime)} • ${job.title}",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = DateTimeUtils.formatRouteShort(job.pickupAddress, job.dropoffAddress),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    StatusPill(status = job.status)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarLegendDot(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Multi-member Crew Assignment Module Sheet.
 * Supports picking any removal job (when [lockedJob] is null, e.g., from Team Management)
 * OR assigning directly to [lockedJob] (from Job Details), with live current-status pills
 * and calendar availability conflict indicators for the job's date.
 */
@Composable
fun AssignCrewToJobSheetContent(
    assignableJobs: List<JobEntity>,
    lockedJob: JobEntity?,
    crewMembers: List<CrewMemberEntity>,
    allJobs: List<JobEntity>,
    dayOverrides: List<CrewDayOverrideEntity>,
    onSaveAssignment: (job: JobEntity, selectedCrewNames: List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedJobId by remember(lockedJob?.id, assignableJobs) {
        mutableStateOf(lockedJob?.id ?: assignableJobs.firstOrNull()?.id)
    }
    val activeJob = remember(lockedJob, selectedJobId, assignableJobs) {
        lockedJob ?: assignableJobs.firstOrNull { it.id == selectedJobId }
    }

    val candidates = remember(activeJob, crewMembers, allJobs, dayOverrides) {
        if (activeJob == null) emptyList()
        else CrewCalendarCalculator.buildAssignmentCandidates(
            targetJob = activeJob,
            crewMembers = crewMembers,
            allJobs = allJobs,
            overrides = dayOverrides
        )
    }

    var selectedNames by remember(activeJob?.id, activeJob?.crew, crewMembers) {
        mutableStateOf(
            candidates.filter { it.isCurrentlyAssigned }.map { it.member.name }.toSet()
        )
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .testTag("assign_crew_module_sheet")
    ) {
        item(key = "assign_header") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = SafetyOrange.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.GroupAdd,
                            contentDescription = null,
                            tint = SafetyOrange,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Assign Crew to Removal",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Select multiple team members & verify live status",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Job selector when opened from Team Management
        if (lockedJob == null) {
            item(key = "job_picker") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "1. Choose Removal Job",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (assignableJobs.isEmpty()) {
                        Text(
                            text = "No removal jobs available yet. Create a job first.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            assignableJobs.forEach { job ->
                                val isSel = job.id == activeJob?.id
                                FilterChip(
                                    selected = isSel,
                                    onClick = { selectedJobId = job.id },
                                    label = {
                                        Text(
                                            text = "${DateTimeUtils.formatShortDateUk(job.startDateTime)} • ${job.title.take(24)}",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("assign_job_chip_${job.id}")
                                )
                            }
                        }
                    }
                }
            }
        }

        // Selected job summary card
        activeJob?.let { job ->
            item(key = "selected_job_summary") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.24f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = DateTimeUtils.formatDateTimeUk(job.startDateTime),
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = MaterialTheme.colorScheme.primary
                            )
                            StatusPill(status = job.status)
                        }
                        Text(
                            text = job.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = DateTimeUtils.formatRouteShort(job.pickupAddress, job.dropoffAddress),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item(key = "crew_select_label") {
                Text(
                    text = if (lockedJob == null) {
                        "2. Select Crew Members (${selectedNames.size} selected)"
                    } else {
                        "Select Crew Members (${selectedNames.size} selected)"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (candidates.isEmpty()) {
                item(key = "no_crew_candidates") {
                    Text(
                        text = "No crew profiles yet. Add crew members in the Crew tab first.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(candidates, key = { "cand_${it.member.id}" }) { candidate ->
                    val member = candidate.member
                    val checked = member.name in selectedNames
                    val liveColor = availabilityColor(member.availability)
                    val dateColor = dayStatusColor(candidate.dayStatusForJobDate)
                    val hasConflict = candidate.dayStatusForJobDate != EffectiveDayAvailability.AVAILABLE

                    Surface(
                        color = if (checked) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(
                            width = if (checked) 1.5.dp else 1.dp,
                            color = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                selectedNames = if (checked) {
                                    selectedNames - member.name
                                } else {
                                    selectedNames + member.name
                                }
                            }
                            .testTag("assign_crew_checkbox_${member.id}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isNowChecked ->
                                    selectedNames = if (isNowChecked) {
                                        selectedNames + member.name
                                    } else {
                                        selectedNames - member.name
                                    }
                                }
                            )

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = member.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Surface(
                                        color = liveColor.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(999.dp)
                                    ) {
                                        Text(
                                            text = member.availability.displayName,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = liveColor,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = listOfNotNull(member.role, member.licenseClass).joinToString(" • "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (hasConflict) Icons.Filled.Warning else Icons.Filled.EventAvailable,
                                        contentDescription = null,
                                        tint = if (candidate.dayStatusForJobDate == EffectiveDayAvailability.BOOKED) {
                                            TrafficModerate
                                        } else {
                                            dateColor
                                        },
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = candidate.availabilitySummary,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = if (candidate.dayStatusForJobDate == EffectiveDayAvailability.BOOKED) {
                                            TrafficModerate
                                        } else {
                                            dateColor
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "assign_actions") {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.heightIn(min = 52.dp)
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            onSaveAssignment(job, selectedNames.toList())
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SafetyOrange,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .testTag("assign_crew_save_button")
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Save Crew (${selectedNames.size})",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
