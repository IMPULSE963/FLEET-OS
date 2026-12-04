package com.example.ui.dashboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.FleetNavy
import com.example.ui.theme.FleetNavyDeep
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RouteEmerald
import com.example.ui.theme.SafetyOrange
import com.example.ui.theme.SafetyOrangeLight
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.StatusPlannedAccent
import com.example.util.DailyRemovalMetric
import com.example.util.DispatchOperationalInsights
import kotlin.math.max

private val InsightsCardShape = RoundedCornerShape(24.dp)
private val InsightsWellShape = RoundedCornerShape(16.dp)

@Composable
fun DispatchInsightsCard(
    insights: DispatchOperationalInsights,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(true) }
    val todayIndex = remember(insights.dailySeries) {
        insights.dailySeries.indexOfFirst { it.isToday }.coerceAtLeast(0)
    }
    var selectedDayIndex by remember(insights.dailySeries.size) {
        mutableIntStateOf(todayIndex)
    }

    val safeIndex = selectedDayIndex.coerceIn(0, (insights.dailySeries.size - 1).coerceAtLeast(0))
    val selectedDay = insights.dailySeries.getOrNull(safeIndex)

    Surface(
        shape = InsightsCardShape,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.42f)),
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 6.dp,
                shape = InsightsCardShape,
                ambientColor = FleetNavy.copy(alpha = 0.18f),
                spotColor = FleetNavy.copy(alpha = 0.22f)
            )
            .testTag("dashboard_insights_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Card Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = FleetNavy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.BarChart,
                                contentDescription = null,
                                tint = SafetyOrangeLight,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.insights_title),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${insights.activeFieldRemovalsCount} ACTIVE FIELD REMOVALS • ${insights.completionRatePercent}% DONE",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                IconButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.testTag("dashboard_insights_toggle")
                ) {
                    Icon(
                        imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (expanded) "Collapse operational insights" else "Expand operational insights"
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Panel 1: Completion Rates Radial Gauge + Live Status Breakdown
                    CompletionRatesBentoPanel(insights = insights)

                    // Panel 2: Active Field Removals 7-Day Bar + Completion Trend Visualization
                    if (insights.dailySeries.isNotEmpty()) {
                        ActiveRemovalsChartPanel(
                            series = insights.dailySeries,
                            selectedIndex = safeIndex,
                            selectedDay = selectedDay,
                            onSelectDay = { idx -> selectedDayIndex = idx }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompletionRatesBentoPanel(insights: DispatchOperationalInsights) {
    val total = insights.totalNonCancelledCount.coerceAtLeast(1).toFloat()
    val doneFraction by animateFloatAsState(
        targetValue = if (insights.totalNonCancelledCount == 0) 0f else insights.doneCount / total,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "done_arc"
    )
    val inProgressFraction by animateFloatAsState(
        targetValue = if (insights.totalNonCancelledCount == 0) 0f else insights.inProgressCount / total,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "in_progress_arc"
    )
    val plannedFraction by animateFloatAsState(
        targetValue = if (insights.totalNonCancelledCount == 0) 0f else insights.plannedCount / total,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "planned_arc"
    )

    val trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.24f)

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        shape = InsightsWellShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Animated Segmented Donut Gauge
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(106.dp)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokePx = 11.dp.toPx()
                    val diameter = size.minDimension - strokePx
                    val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
                    val arcSize = Size(diameter, diameter)
                    val stroke = Stroke(width = strokePx, cap = StrokeCap.Butt)

                    drawArc(
                        color = trackColor,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = stroke
                    )

                    var startAngle = -90f
                    val segments = listOf(
                        doneFraction to RouteEmerald,
                        inProgressFraction to SafetyOrange,
                        plannedFraction to StatusPlannedAccent
                    )
                    segments.forEach { (fraction, color) ->
                        val sweep = fraction * 360f
                        if (sweep > 0.5f) {
                            drawArc(
                                color = color,
                                startAngle = startAngle,
                                sweepAngle = sweep,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = stroke
                            )
                            startAngle += sweep
                        }
                    }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "${insights.completionRatePercent}%",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 21.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "RATE",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.5.sp,
                        letterSpacing = 0.8.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Completion Rates & Active Removals Breakdown
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.insights_completion_rates),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(
                        color = RouteEmerald.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = "Today ${insights.todayCompletionRatePercent}%",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = RouteEmerald,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }

                MetricLegendRow(
                    color = RouteEmerald,
                    label = "Completed",
                    count = insights.doneCount
                )
                MetricLegendRow(
                    color = SafetyOrange,
                    label = "In Progress",
                    count = insights.inProgressCount
                )
                MetricLegendRow(
                    color = StatusPlannedAccent,
                    label = "Planned",
                    count = insights.plannedCount
                )
            }
        }
    }
}

@Composable
private fun MetricLegendRow(
    color: Color,
    label: String,
    count: Int
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelLarge,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun ActiveRemovalsChartPanel(
    series: List<DailyRemovalMetric>,
    selectedIndex: Int,
    selectedDay: DailyRemovalMetric?,
    onSelectDay: (Int) -> Unit
) {
    val maxDayTotal = remember(series) {
        max(1, series.maxOfOrNull { it.totalOperationalCount } ?: 1)
    }
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.30f)
    val selectedHighlight = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        shape = InsightsWellShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Chart Title + Series Legend
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.insights_active_removals),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SeriesDotLabel(color = SafetyOrange, label = "Active")
                    SeriesDotLabel(color = RouteEmerald, label = "Done")
                }
            }

            // Interactive Dark-Navy Dispatch Telemetry Tooltip for Selected Day
            selectedDay?.let { day ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Brush.horizontalGradient(listOf(FleetNavy, FleetNavyDeep)))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = day.fullDateLabel.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = SafetyOrangeLight
                        )
                        Text(
                            text = "${day.activeCount} active • ${day.doneCount} done (${day.completionRatePercent}%)",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = Color.White
                        )
                    }
                }
            }

            // Responsive Canvas Dual-Bar + Trend Overlay Chart
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(124.dp)
            ) {
                val count = series.size
                if (count == 0) return@Canvas

                val topPad = 10.dp.toPx()
                val bottomPad = 6.dp.toPx()
                val chartHeight = (size.height - topPad - bottomPad).coerceAtLeast(1f)
                val slotWidth = size.width / count.toFloat()

                // 3 horizontal dashed reference lines
                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                for (step in 0..2) {
                    val y = topPad + (chartHeight * step / 2f)
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = dashEffect
                    )
                }

                // Selected column subtle highlight
                drawRoundRect(
                    color = selectedHighlight,
                    topLeft = Offset(selectedIndex * slotWidth + 3.dp.toPx(), 0f),
                    size = Size((slotWidth - 6.dp.toPx()).coerceAtLeast(1f), size.height),
                    cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                )

                val barWidth = (slotWidth * 0.28f).coerceIn(6.dp.toPx(), 16.dp.toPx())
                val barGap = 3.dp.toPx()
                val trendPoints = mutableListOf<Offset>()

                series.forEachIndexed { idx, day ->
                    val centerX = (idx + 0.5f) * slotWidth
                    val baseY = topPad + chartHeight

                    // Active Field Removals bar (SafetyOrange)
                    val activeHeight = if (day.activeCount > 0) {
                        (day.activeCount / maxDayTotal.toFloat()) * chartHeight
                    } else 3.dp.toPx()
                    drawRoundRect(
                        color = if (day.activeCount > 0) SafetyOrange else SafetyOrange.copy(alpha = 0.18f),
                        topLeft = Offset(centerX - barWidth - barGap / 2f, baseY - activeHeight),
                        size = Size(barWidth, activeHeight),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    )

                    // Completed bar (RouteEmerald)
                    val doneHeight = if (day.doneCount > 0) {
                        (day.doneCount / maxDayTotal.toFloat()) * chartHeight
                    } else 3.dp.toPx()
                    drawRoundRect(
                        color = if (day.doneCount > 0) RouteEmerald else RouteEmerald.copy(alpha = 0.18f),
                        topLeft = Offset(centerX + barGap / 2f, baseY - doneHeight),
                        size = Size(barWidth, doneHeight),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    )

                    // Completion rate trend line coordinate (0..100%)
                    val rateY = baseY - (day.completionRatePercent / 100f) * chartHeight
                    trendPoints.add(Offset(centerX, rateY))
                }

                // Draw smooth completion rate trend path across the 7-day window
                if (trendPoints.size >= 2) {
                    val path = Path().apply {
                        moveTo(trendPoints.first().x, trendPoints.first().y)
                        for (i in 1 until trendPoints.size) {
                            val prev = trendPoints[i - 1]
                            val curr = trendPoints[i]
                            val midX = (prev.x + curr.x) / 2f
                            cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
                        }
                    }
                    drawPath(
                        path = path,
                        color = StatusPlannedAccent.copy(alpha = 0.85f),
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                    )
                    trendPoints.forEachIndexed { idx, pt ->
                        val isSelected = idx == selectedIndex
                        drawCircle(
                            color = Color.White,
                            radius = if (isSelected) 4.5.dp.toPx() else 3.dp.toPx(),
                            center = pt
                        )
                        drawCircle(
                            color = if (isSelected) SafetyOrange else StatusPlannedAccent,
                            radius = if (isSelected) 3.dp.toPx() else 2.dp.toPx(),
                            center = pt
                        )
                    }
                }
            }

            // Accessible Day Selector Pills (>= 48dp touch target height)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                series.forEachIndexed { idx, day ->
                    val isSelected = idx == selectedIndex
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelectDay(idx) }
                            .testTag("insights_day_button_$idx")
                    ) {
                        Surface(
                            color = when {
                                isSelected -> FleetNavy
                                day.isToday -> SafetyOrange.copy(alpha = 0.16f)
                                else -> Color.Transparent
                            },
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = day.shortDayLabel,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                fontWeight = if (isSelected || day.isToday) FontWeight.Bold else FontWeight.Medium,
                                color = when {
                                    isSelected -> Color.White
                                    day.isToday -> SafetyOrange
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SeriesDotLabel(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
