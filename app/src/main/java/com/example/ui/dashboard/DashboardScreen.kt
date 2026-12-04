package com.example.ui.dashboard

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AltRoute
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.EventNote
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.db.JobEntity
import com.example.data.db.JobStatus
import com.example.reminders.ReminderScheduler
import com.example.ui.components.EmptyStateView
import com.example.ui.components.LeaveCountdownBadge
import com.example.ui.components.OfflineStatusBanner
import com.example.ui.components.PermissionRationaleDialog
import com.example.ui.components.StatusPickerDialog
import com.example.ui.theme.FleetNavy
import com.example.ui.theme.FleetNavyDeep
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RouteEmerald
import com.example.ui.theme.SafetyOrange
import com.example.ui.theme.StatusPlannedAccent
import com.example.util.DateTimeUtils
import com.example.util.ExternalIntents
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    reminderScheduler: ReminderScheduler,
    onOpenJobDetail: (Long) -> Unit,
    onOpenMap: () -> Unit,
    onAddManual: () -> Unit,
    onAddFromPhoto: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var fabExpanded by remember { mutableStateOf(false) }
    var statusDialogJob by remember { mutableStateOf<JobEntity?>(null) }
    var showNotifRationale by remember { mutableStateOf(false) }
    var showExactAlarmRationale by remember { mutableStateOf(false) }

    var hasNotifPermission by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
        )
    }
    var canExactAlarms by remember { mutableStateOf(reminderScheduler.canScheduleExactAlarms()) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
        if (!granted) {
            coroutineScope.launch {
                snackbarHostState.showSnackbar("Notifications disabled — enable them in Settings for departure alerts.")
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.dashboard_title),
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Surface(
                            color = if (state.isOnline) {
                                MaterialTheme.colorScheme.tertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer
                            },
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Surface(
                                    color = if (state.isOnline) RouteEmerald else SafetyOrange,
                                    shape = CircleShape,
                                    modifier = Modifier.size(7.dp)
                                ) {}
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = if (state.isOnline) "LIVE" else "OFFLINE",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AnimatedVisibility(
                    visible = fabExpanded,
                    enter = fadeIn() + slideInVertically { it / 2 },
                    exit = fadeOut() + slideOutVertically { it / 2 }
                ) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ExtendedFloatingActionButton(
                            onClick = {
                                fabExpanded = false
                                onAddFromPhoto()
                            },
                            icon = { Icon(Icons.Filled.DocumentScanner, contentDescription = null) },
                            text = { Text(stringResource(R.string.fab_add_photo)) },
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary,
                            modifier = Modifier
                                .heightIn(min = 52.dp)
                                .testTag("fab_add_photo")
                        )
                        ExtendedFloatingActionButton(
                            onClick = {
                                fabExpanded = false
                                onAddManual()
                            },
                            icon = { Icon(Icons.Filled.EditNote, contentDescription = null) },
                            text = { Text(stringResource(R.string.fab_add_manual)) },
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .heightIn(min = 52.dp)
                                .testTag("fab_add_manual")
                        )
                    }
                }
                FloatingActionButton(
                    onClick = { fabExpanded = !fabExpanded },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier
                        .size(60.dp)
                        .testTag("fab_main")
                ) {
                    Icon(
                        imageVector = if (fabExpanded) Icons.Filled.Close else Icons.Filled.Add,
                        contentDescription = stringResource(R.string.fab_add_job)
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 4.dp,
                    bottom = 112.dp
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp)
            ) {
                // Elevated Dispatch Bento HUD Hero
                item(key = "dispatch_bento_hud") {
                    DispatchBentoHud(
                        todayJobs = state.todayJobs,
                        upcomingCount = state.upcomingJobs.size,
                        doneCount = state.doneJobs.size,
                        nowMillis = state.nowMillis,
                        onOpenMap = onOpenMap
                    )
                }

                // Real-Time Operational Insights Visualization (Completion Rates & Active Field Removals)
                item(key = "dispatch_operational_insights") {
                    DispatchInsightsCard(insights = state.insights)
                }

                if (!state.isOnline) {
                    item(key = "offline_banner") {
                        OfflineStatusBanner(message = stringResource(R.string.offline_banner))
                    }
                }

                if (!hasNotifPermission || !canExactAlarms) {
                    item(key = "reminder_setup_banner") {
                        ReminderPermissionCard(
                            needsNotifications = !hasNotifPermission,
                            needsExactAlarm = !canExactAlarms,
                            onRequestNotifications = { showNotifRationale = true },
                            onRequestExactAlarm = { showExactAlarmRationale = true }
                        )
                    }
                }

                item(key = "search_bar") {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = viewModel::onSearchQueryChanged,
                        placeholder = { Text(stringResource(R.string.dashboard_search_hint)) },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = {
                            if (state.searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { viewModel.onSearchQueryChanged("") },
                                    modifier = Modifier.testTag("clear_search_button")
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dashboard_search_input")
                    )
                }

                item(key = "status_filters") {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        FilterChip(
                            selected = state.selectedStatusFilter == null,
                            onClick = { viewModel.onStatusFilterSelected(null) },
                            label = { Text(stringResource(R.string.status_all)) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("filter_status_all")
                        )
                        JobStatus.entries.forEach { status ->
                            FilterChip(
                                selected = state.selectedStatusFilter == status,
                                onClick = {
                                    viewModel.onStatusFilterSelected(
                                        if (state.selectedStatusFilter == status) null else status
                                    )
                                },
                                label = { Text(status.displayName) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("filter_status_${status.name.lowercase()}")
                            )
                        }
                    }
                }

                if (!state.hasAnyVisibleJobs) {
                    item(key = "empty_state") {
                        if (state.totalJobCount == 0) {
                            EmptyStateView(
                                icon = Icons.Filled.LocalShipping,
                                title = stringResource(R.string.dashboard_empty_title),
                                subtitle = stringResource(R.string.dashboard_empty_subtitle),
                                actionLabel = stringResource(R.string.fab_add_manual),
                                onAction = onAddManual
                            )
                        } else {
                            EmptyStateView(
                                icon = Icons.Filled.Search,
                                title = stringResource(R.string.dashboard_filter_empty_title),
                                subtitle = stringResource(R.string.dashboard_filter_empty_subtitle),
                                actionLabel = "Reset Filters",
                                onAction = {
                                    viewModel.onSearchQueryChanged("")
                                    viewModel.onStatusFilterSelected(null)
                                }
                            )
                        }
                    }
                } else {
                    if (state.todayJobs.isNotEmpty()) {
                        item(key = "header_today") {
                            SectionHeader(
                                title = stringResource(R.string.dashboard_section_today),
                                count = state.todayJobs.size
                            )
                        }
                        items(state.todayJobs, key = { "today_${it.id}" }) { job ->
                            SwipeableBentoJobCard(
                                job = job,
                                nowMillis = state.nowMillis,
                                onTap = { onOpenJobDetail(job.id) },
                                onLongPress = { statusDialogJob = job },
                                onSwipeAdvanceStatus = {
                                    val next = job.status.nextQuickStatus()
                                    viewModel.updateJobStatus(job.id, next)
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar("Moved \"${job.title}\" to ${next.displayName}")
                                    }
                                }
                            )
                        }
                    }

                    if (state.upcomingJobs.isNotEmpty()) {
                        item(key = "header_upcoming") {
                            SectionHeader(
                                title = stringResource(R.string.dashboard_section_upcoming),
                                count = state.upcomingJobs.size
                            )
                        }
                        items(state.upcomingJobs, key = { "upcoming_${it.id}" }) { job ->
                            SwipeableBentoJobCard(
                                job = job,
                                nowMillis = state.nowMillis,
                                onTap = { onOpenJobDetail(job.id) },
                                onLongPress = { statusDialogJob = job },
                                onSwipeAdvanceStatus = {
                                    val next = job.status.nextQuickStatus()
                                    viewModel.updateJobStatus(job.id, next)
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar("Moved \"${job.title}\" to ${next.displayName}")
                                    }
                                }
                            )
                        }
                    }

                    if (state.doneJobs.isNotEmpty()) {
                        item(key = "header_done") {
                            SectionHeader(
                                title = stringResource(R.string.dashboard_section_done),
                                count = state.doneJobs.size
                            )
                        }
                        items(state.doneJobs, key = { "done_${it.id}" }) { job ->
                            SwipeableBentoJobCard(
                                job = job,
                                nowMillis = state.nowMillis,
                                onTap = { onOpenJobDetail(job.id) },
                                onLongPress = { statusDialogJob = job },
                                onSwipeAdvanceStatus = {
                                    val next = job.status.nextQuickStatus()
                                    viewModel.updateJobStatus(job.id, next)
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar("Moved \"${job.title}\" to ${next.displayName}")
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    statusDialogJob?.let { job ->
        StatusPickerDialog(
            jobTitle = job.title,
            currentStatus = job.status,
            onSelectStatus = { newStatus ->
                viewModel.updateJobStatus(job.id, newStatus)
                statusDialogJob = null
            },
            onDismiss = { statusDialogJob = null }
        )
    }

    if (showNotifRationale && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        PermissionRationaleDialog(
            title = "Allow Departure Alerts",
            message = "Field Fleet sends local notifications before your departure time so you never miss a pickup. No data leaves your phone.",
            confirmLabel = "Allow Notifications",
            onConfirm = {
                showNotifRationale = false
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            },
            onDismiss = { showNotifRationale = false }
        )
    }

    if (showExactAlarmRationale) {
        PermissionRationaleDialog(
            title = "Allow Exact Alarms",
            message = "Android requires permission to fire exact departure reminders on time even when your phone is asleep. You can turn this on in system settings.",
            confirmLabel = "Open Alarm Settings",
            onConfirm = {
                showExactAlarmRationale = false
                ExternalIntents.openExactAlarmSettings(context)
                canExactAlarms = reminderScheduler.canScheduleExactAlarms()
            },
            onDismiss = { showExactAlarmRationale = false }
        )
    }
}

@Composable
private fun DispatchBentoHud(
    todayJobs: List<JobEntity>,
    upcomingCount: Int,
    doneCount: Int,
    nowMillis: Long,
    onOpenMap: () -> Unit
) {
    val nextJob = remember(todayJobs) { todayJobs.firstOrNull { it.status.isActive } }
    val nextCountdown = remember(nextJob, nowMillis) {
        nextJob?.let { DateTimeUtils.leaveCountdownLabel(it.effectiveDepartureMillis, nowMillis) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Primary Navy Dispatch Telemetry Banner
        Surface(
            shape = RoundedCornerShape(20.dp),
            shadowElevation = 4.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(FleetNavy, FleetNavyDeep)
                        )
                    )
                    .padding(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = DateTimeUtils.formatShortDateUk(nowMillis).uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.72f)
                            )
                            Text(
                                text = "${todayJobs.size} Today",
                                style = MaterialTheme.typography.displaySmall,
                                color = Color.White
                            )
                        }
                        Surface(
                            onClick = onOpenMap,
                            color = SafetyOrange,
                            contentColor = Color.White,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("hud_route_map_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AltRoute,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Route",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }

                    if (nextJob != null) {
                        Surface(
                            color = Color.White.copy(alpha = 0.11f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "NEXT DEPARTURE • ${DateTimeUtils.formatTime24(nextJob.effectiveDepartureMillis)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFFFFB685)
                                    )
                                    Text(
                                        text = nextJob.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (nextCountdown != null) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    LeaveCountdownBadge(label = nextCountdown)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Secondary 2-Column Bento Metric Tiles
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            BentoStatTile(
                icon = Icons.Filled.EventNote,
                label = "UPCOMING",
                value = upcomingCount.toString(),
                accent = StatusPlannedAccent,
                modifier = Modifier.weight(1f)
            )
            BentoStatTile(
                icon = Icons.Filled.TaskAlt,
                label = "COMPLETED",
                value = doneCount.toString(),
                accent = RouteEmerald,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun BentoStatTile(
    icon: ImageVector,
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Surface(
                color = accent.copy(alpha = 0.14f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.size(38.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.padding(8.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleLarge,
                    fontFamily = JetBrainsMonoFontFamily
                )
            }
        }
    }
}

@Composable
private fun ReminderPermissionCard(
    needsNotifications: Boolean,
    needsExactAlarm: Boolean,
    onRequestNotifications: () -> Unit,
    onRequestExactAlarm: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.NotificationsActive,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Enable Reliable Departure Alerts",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            Text(
                text = "Grant notification and exact alarm access so leave-time alerts trigger reliably while driving or in Doze mode.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (needsNotifications) {
                    OutlinedButton(
                        onClick = onRequestNotifications,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("grant_notifications_button")
                    ) {
                        Text("Allow Alerts")
                    }
                }
                if (needsExactAlarm) {
                    OutlinedButton(
                        onClick = onRequestExactAlarm,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("grant_exact_alarm_button")
                    ) {
                        Text("Exact Alarms")
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, count: Int) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 2.dp)
    ) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.width(8.dp))
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(999.dp)
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelMedium,
                fontFamily = JetBrainsMonoFontFamily,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
    }
}

