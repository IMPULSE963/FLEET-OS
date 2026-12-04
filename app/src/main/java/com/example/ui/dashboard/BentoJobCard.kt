package com.example.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.db.JobEntity
import com.example.data.db.JobStatus
import com.example.ui.components.LeaveCountdownBadge
import com.example.ui.components.StatusPill
import com.example.ui.theme.FleetNavy
import com.example.ui.theme.FleetNavyDeep
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RouteEmerald
import com.example.ui.theme.SafetyOrange
import com.example.ui.theme.SafetyOrangeLight
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.StatusCancelledAccent
import com.example.ui.theme.StatusDoneAccent
import com.example.ui.theme.StatusInProgressAccent
import com.example.ui.theme.StatusPlannedAccent
import com.example.util.DateTimeUtils

private val BentoCardShape = RoundedCornerShape(24.dp)
private val BentoInnerTileShape = RoundedCornerShape(16.dp)
private val BentoChipShape = RoundedCornerShape(12.dp)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun SwipeableBentoJobCard(
    job: JobEntity,
    nowMillis: Long,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onSwipeAdvanceStatus: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.StartToEnd) {
                onSwipeAdvanceStatus()
            }
            false
        }
    )

    val countdown = remember(job.effectiveDepartureMillis, job.status, nowMillis) {
        if (job.status.isActive) {
            DateTimeUtils.leaveCountdownLabel(job.effectiveDepartureMillis, nowMillis)
        } else null
    }

    val statusAccent = when (job.status) {
        JobStatus.PLANNED -> StatusPlannedAccent
        JobStatus.IN_PROGRESS -> StatusInProgressAccent
        JobStatus.DONE -> StatusDoneAccent
        JobStatus.CANCELLED -> StatusCancelledAccent
    }

    val isUrgent = countdown != null

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromEndToStart = false,
        modifier = modifier,
        backgroundContent = {
            val nextStatus = job.status.nextQuickStatus()
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(BentoCardShape)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(FleetNavy, FleetNavyDeep)
                        )
                    )
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        color = RouteEmerald,
                        shape = CircleShape,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (nextStatus == JobStatus.DONE) Icons.Filled.CheckCircle else Icons.Filled.SwapHoriz,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "QUICK STATUS",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.7f),
                            letterSpacing = 1.sp
                        )
                        Text(
                            text = "Mark ${nextStatus.displayName}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }
        }
    ) {
        Surface(
            shape = BentoCardShape,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
            border = BorderStroke(
                width = if (isUrgent) 1.75.dp else 1.dp,
                color = if (isUrgent) {
                    SafetyOrange
                } else {
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.42f)
                }
            ),
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = if (isUrgent) 10.dp else 6.dp,
                    shape = BentoCardShape,
                    ambientColor = if (isUrgent) SafetyOrange.copy(alpha = 0.28f) else FleetNavy.copy(alpha = 0.18f),
                    spotColor = if (isUrgent) SafetyOrange.copy(alpha = 0.34f) else FleetNavy.copy(alpha = 0.24f)
                )
                .clip(BentoCardShape)
                .combinedClickable(
                    role = Role.Button,
                    onClick = onTap,
                    onLongClick = onLongPress
                )
                .testTag("job_card_${job.id}")
        ) {
            Row(modifier = Modifier.height(IntrinsicSize.Min)) {
                // High-contrast Dispatch HUD status rail
                Box(
                    modifier = Modifier
                        .width(6.dp)
                        .fillMaxHeight()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(statusAccent, statusAccent.copy(alpha = 0.65f))
                            )
                        )
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Row 1: Elevated Bento Time Telemetry Block + Date/Status Column
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // High-Contrast Navy Time Tile
                        Surface(
                            shape = BentoInnerTileShape,
                            shadowElevation = 2.dp
                        ) {
                            Box(
                                modifier = Modifier
                                    .background(
                                        Brush.linearGradient(
                                            colors = listOf(FleetNavy, FleetNavyDeep)
                                        )
                                    )
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Column(horizontalAlignment = Alignment.Start) {
                                    Text(
                                        text = DateTimeUtils.formatTime24(job.startDateTime),
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 20.sp,
                                        lineHeight = 22.sp,
                                        letterSpacing = (-0.5).sp,
                                        color = Color.White
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "DEP ${DateTimeUtils.formatTime24(job.effectiveDepartureMillis)}",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 10.sp,
                                        lineHeight = 12.sp,
                                        color = SafetyOrangeLight,
                                        letterSpacing = 0.5.sp
                                    )
                                }
                            }
                        }

                        // Date + Travel Buffer Mini-Bento Info
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = DateTimeUtils.formatShortDateUk(job.startDateTime).uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Schedule,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "${job.travelMinutes}m buffer",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        // Status Pill + Drill-down Chevron
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            StatusPill(status = job.status)
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "Open job details",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // Urgent Departure Alert Strip (when departing within 3h)
                    if (countdown != null) {
                        LeaveCountdownBadge(label = countdown)
                    }

                    // Row 2: High-Contrast Dispatch Job Title
                    Text(
                        text = job.title,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.3).sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    // Row 3: Recessed Bento Route Telemetry Well (Pickup -> Drop-off)
                    BentoRouteWell(
                        pickupAddress = job.pickupAddress,
                        dropoffAddress = job.dropoffAddress
                    )

                    // Row 4: Modular Bento Metadata Mini-Tiles (Client, Crew, Vehicles, AI Inspection)
                    val inspectionSummaryTag = job.debrisTypes?.takeIf { it.isNotBlank() }
                        ?: job.equipmentStatus?.takeIf { it.isNotBlank() }
                    val hasMeta = !job.clientName.isNullOrBlank() ||
                        !job.crew.isNullOrBlank() ||
                        !job.vehicles.isNullOrBlank() ||
                        inspectionSummaryTag != null

                    if (hasMeta) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (!job.clientName.isNullOrBlank()) {
                                BentoMetaTile(
                                    icon = Icons.Filled.Person,
                                    label = "CLIENT",
                                    value = job.clientName,
                                    accent = StatusPlannedAccent
                                )
                            }
                            if (!job.crew.isNullOrBlank()) {
                                BentoMetaTile(
                                    icon = Icons.Filled.Group,
                                    label = "CREW",
                                    value = job.crew,
                                    accent = RouteEmerald
                                )
                            }
                            if (!job.vehicles.isNullOrBlank()) {
                                BentoMetaTile(
                                    icon = Icons.Filled.LocalShipping,
                                    label = "FLEET",
                                    value = job.vehicles,
                                    accent = SafetyOrange
                                )
                            }
                            if (inspectionSummaryTag != null) {
                                BentoMetaTile(
                                    icon = Icons.Filled.AutoAwesome,
                                    label = "AI SITE TAGS",
                                    value = inspectionSummaryTag,
                                    accent = RouteEmerald
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BentoRouteWell(
    pickupAddress: String,
    dropoffAddress: String?
) {
    val hasDropoff = !dropoffAddress.isNullOrBlank()
    val connectorColor = MaterialTheme.colorScheme.outline

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.52f),
        shape = BentoInnerTileShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Vertical route node rail (Emerald pickup dot -> dashed stem -> Orange dropoff dot)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(vertical = 4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(RouteEmerald)
                )
                if (hasDropoff) {
                    Canvas(
                        modifier = Modifier
                            .width(2.dp)
                            .weight(1f)
                            .padding(vertical = 3.dp)
                    ) {
                        drawLine(
                            color = connectorColor,
                            start = Offset(size.width / 2f, 0f),
                            end = Offset(size.width / 2f, size.height),
                            strokeWidth = 3f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(SafetyOrange)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = "PICKUP",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        color = RouteEmerald
                    )
                    Text(
                        text = pickupAddress,
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (hasDropoff) {
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = "DROP-OFF",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = SafetyOrange
                        )
                        Text(
                            text = dropoffAddress!!,
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BentoMetaTile(
    icon: ImageVector,
    label: String,
    value: String,
    accent: Color
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f),
        shape = BentoChipShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        modifier = Modifier.heightIn(min = 36.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
        ) {
            Surface(
                color = accent.copy(alpha = 0.16f),
                shape = RoundedCornerShape(7.dp),
                modifier = Modifier.size(22.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = accent,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
