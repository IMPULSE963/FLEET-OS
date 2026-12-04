package com.example.ui.jobdetail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.db.CrewAvailability
import com.example.ui.people.availabilityColor
import com.example.ui.people.dayStatusColor
import com.example.ui.people.initialsFor
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RouteEmerald
import com.example.ui.theme.SafetyOrange
import com.example.ui.theme.TrafficModerate
import com.example.util.AssignedCrewStatusItem
import com.example.util.EffectiveDayAvailability

@Composable
fun JobAssignedCrewCard(
    assignedCrew: List<AssignedCrewStatusItem>,
    onOpenAssignSheet: () -> Unit,
    onCycleMemberStatus: (crewId: Long, nextStatus: CrewAvailability) -> Unit,
    onCallMember: (String) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("job_detail_assigned_crew_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Groups,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = "Assigned Crew (${assignedCrew.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Live status & job-date calendar check",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                OutlinedButton(
                    onClick = onOpenAssignSheet,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("job_detail_assign_crew_button")
                ) {
                    Icon(Icons.Filled.GroupAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Assign")
                }
            }

            if (assignedCrew.isEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No crew assigned yet. Tap Assign to select multiple team members and check their availability.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    assignedCrew.forEach { item ->
                        val profile = item.profile
                        val liveStatus = profile?.availability
                        val statusColor = liveStatus?.let { availabilityColor(it) } ?: Color(0xFF64748B)

                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("job_assigned_crew_row_${item.displayName.lowercase()}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(statusColor.copy(alpha = 0.16f))
                                ) {
                                    Text(
                                        text = initialsFor(item.displayName),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = statusColor
                                    )
                                }

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = item.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (profile != null && liveStatus != null) {
                                            val nextStatus = when (liveStatus) {
                                                CrewAvailability.AVAILABLE -> CrewAvailability.ON_JOB
                                                CrewAvailability.ON_JOB -> CrewAvailability.OFF_DUTY
                                                CrewAvailability.OFF_DUTY -> CrewAvailability.AVAILABLE
                                            }
                                            Surface(
                                                color = statusColor.copy(alpha = 0.16f),
                                                shape = RoundedCornerShape(999.dp),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .clickable { onCycleMemberStatus(profile.id, nextStatus) }
                                                    .testTag("job_crew_status_pill_${profile.id}")
                                            ) {
                                                Text(
                                                    text = liveStatus.displayName,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = statusColor,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                        } else {
                                            Surface(
                                                color = MaterialTheme.colorScheme.surfaceVariant,
                                                shape = RoundedCornerShape(999.dp)
                                            ) {
                                                Text(
                                                    text = "Unprofiled",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }

                                    if (profile != null) {
                                        Text(
                                            text = listOfNotNull(profile.role, profile.licenseClass).joinToString(" • "),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    // Calendar conflict warning if member is off/leave or double-booked on this job's date
                                    val dayStatus = item.dayStatusForJobDate
                                    if (dayStatus != null && dayStatus != EffectiveDayAvailability.AVAILABLE) {
                                        val warnColor = if (dayStatus == EffectiveDayAvailability.BOOKED) {
                                            TrafficModerate
                                        } else {
                                            dayStatusColor(dayStatus)
                                        }
                                        val warnText = when (dayStatus) {
                                            EffectiveDayAvailability.BOOKED ->
                                                "Also assigned to ${item.otherActiveJobsOnDateCount} other move(s) this day"
                                            EffectiveDayAvailability.LEAVE ->
                                                "Calendar marked Leave / Holiday on this date"
                                            EffectiveDayAvailability.OFF_DUTY ->
                                                "Calendar marked Off Duty on this date"
                                            EffectiveDayAvailability.AVAILABLE -> ""
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Warning,
                                                contentDescription = null,
                                                tint = warnColor,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = warnText,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                color = warnColor
                                            )
                                        }
                                    }
                                }

                                val phone = profile?.phone
                                if (!phone.isNullOrBlank()) {
                                    IconButton(
                                        onClick = { onCallMember(phone) },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .background(RouteEmerald.copy(alpha = 0.12f))
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Call,
                                            contentDescription = "Call ${item.displayName}",
                                            tint = RouteEmerald,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Text(
                    text = "Tip: tap any status pill to toggle Available / On Job / Off Duty.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
