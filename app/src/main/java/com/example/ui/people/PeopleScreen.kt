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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.db.ClientProfileEntity
import com.example.data.db.ClientType
import com.example.data.db.CrewAvailability
import com.example.data.db.CrewDayOverrideEntity
import com.example.data.db.CrewMemberEntity
import com.example.data.db.JobEntity
import com.example.ui.components.StatusPill
import com.example.ui.theme.FleetNavy
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RouteEmerald
import com.example.ui.theme.SafetyOrange
import com.example.util.ClientProfileWithHistory
import com.example.util.CrewCalendarCalculator
import com.example.util.CrewProfileWithHistory
import com.example.util.DateTimeUtils
import com.example.util.ExternalIntents
import com.example.util.RemovalHistoryFilter
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeopleScreen(
    viewModel: PeopleViewModel,
    onOpenJobDetail: (Long) -> Unit,
    onAddMoveForClient: (name: String, phone: String, address: String) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedCrewId by remember { mutableStateOf<Long?>(null) }
    var selectedCrewCalendarDate by remember { mutableStateOf(LocalDate.now()) }
    var selectedClientId by remember { mutableStateOf<Long?>(null) }
    var showAssignCrewModule by remember { mutableStateOf(false) }
    var editingCrew by remember { mutableStateOf<CrewMemberEntity?>(null) }
    var showCreateCrewDialog by remember { mutableStateOf(false) }
    var editingClient by remember { mutableStateOf<ClientProfileEntity?>(null) }
    var showCreateClientDialog by remember { mutableStateOf(false) }

    val selectedCrewProfile = remember(selectedCrewId, state.crewProfiles) {
        selectedCrewId?.let { id -> state.crewProfiles.firstOrNull { it.member.id == id } }
    }
    val selectedClientProfile = remember(selectedClientId, state.clientProfiles) {
        selectedClientId?.let { id -> state.clientProfiles.firstOrNull { it.client.id == id } }
    }

    LaunchedEffect(state.transientMessage) {
        state.transientMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeMessage()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.people_title),
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.people_subtitle),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            when (state.selectedTab) {
                PeopleTab.CREW -> ExtendedFloatingActionButton(
                    onClick = { showCreateCrewDialog = true },
                    icon = { Icon(Icons.Filled.PersonAdd, contentDescription = null) },
                    text = { Text(stringResource(R.string.people_add_crew)) },
                    containerColor = SafetyOrange,
                    contentColor = Color.White,
                    modifier = Modifier.testTag("people_add_crew_fab")
                )
                PeopleTab.CLIENTS -> ExtendedFloatingActionButton(
                    onClick = { showCreateClientDialog = true },
                    icon = { Icon(Icons.Filled.PersonAdd, contentDescription = null) },
                    text = { Text(stringResource(R.string.people_add_client)) },
                    containerColor = SafetyOrange,
                    contentColor = Color.White,
                    modifier = Modifier.testTag("people_add_client_fab")
                )
                PeopleTab.HISTORY -> ExtendedFloatingActionButton(
                    onClick = { onAddMoveForClient("", "", "") },
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.fab_add_job)) },
                    containerColor = SafetyOrange,
                    contentColor = Color.White,
                    modifier = Modifier.testTag("people_history_add_job_fab")
                )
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
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 820.dp)
            ) {
                // Bento KPI Strip
                item(key = "people_kpi_strip") {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        DirectoryKpiTile(
                            label = "CREW READY",
                            value = "${state.availableCrewCount}/${state.totalCrewCount}",
                            accent = RouteEmerald,
                            modifier = Modifier.weight(1f)
                        )
                        DirectoryKpiTile(
                            label = "CLIENTS",
                            value = "${state.totalClientCount}",
                            accent = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        DirectoryKpiTile(
                            label = "COMPLETED",
                            value = "${state.historySummary.completedCount}",
                            accent = SafetyOrange,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // 3-Way Segmented Directory Tabs
                item(key = "people_segment_bar") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(6.dp)
                        ) {
                            PeopleSegmentButton(
                                label = "Crew (${state.totalCrewCount})",
                                icon = Icons.Filled.Groups,
                                selected = state.selectedTab == PeopleTab.CREW,
                                onClick = { viewModel.selectTab(PeopleTab.CREW) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("people_tab_crew")
                            )
                            PeopleSegmentButton(
                                label = "Clients (${state.totalClientCount})",
                                icon = Icons.Filled.Business,
                                selected = state.selectedTab == PeopleTab.CLIENTS,
                                onClick = { viewModel.selectTab(PeopleTab.CLIENTS) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("people_tab_clients")
                            )
                            PeopleSegmentButton(
                                label = "History",
                                icon = Icons.Filled.History,
                                selected = state.selectedTab == PeopleTab.HISTORY,
                                onClick = { viewModel.selectTab(PeopleTab.HISTORY) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("people_tab_history")
                            )
                        }
                    }
                }

                // Search bar
                item(key = "people_search") {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = viewModel::updateSearch,
                        placeholder = {
                            Text(
                                when (state.selectedTab) {
                                    PeopleTab.CREW -> "Search crew name, role, license, skills…"
                                    PeopleTab.CLIENTS -> "Search client name, company, phone, address…"
                                    PeopleTab.HISTORY -> "Search moves by title, client, crew, postcode…"
                                }
                            )
                        },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = {
                            if (state.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { viewModel.updateSearch("") }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("people_search_input")
                    )
                }

                when (state.selectedTab) {
                    PeopleTab.CREW -> {
                        // Team Dispatch Assignment Module Banner
                        item(key = "crew_assign_module_card") {
                            val activeJobsCount = remember(state.assignableJobs) {
                                state.assignableJobs.count { it.status.isActive }
                            }
                            Surface(
                                onClick = { showAssignCrewModule = true },
                                color = FleetNavy,
                                contentColor = Color.White,
                                shape = RoundedCornerShape(20.dp),
                                shadowElevation = 4.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 68.dp)
                                    .testTag("crew_open_assign_module_button")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                                ) {
                                    Surface(
                                        color = SafetyOrange,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.size(44.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Filled.GroupAdd,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Assign Crew to Removal Job",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                        Text(
                                            text = "$activeJobsCount active move${if (activeJobsCount == 1) "" else "s"} • Multi-select team & check calendar conflicts",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color.White.copy(alpha = 0.78f)
                                        )
                                    }
                                }
                            }
                        }

                        if (state.unprofiledCrewNames.isNotEmpty()) {
                            item(key = "unprofiled_crew_banner") {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "Found in jobs — tap to create crew profile:",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.horizontalScroll(rememberScrollState())
                                        ) {
                                            state.unprofiledCrewNames.forEach { name ->
                                                AssistChip(
                                                    onClick = { viewModel.quickAddCrewFromJobName(name) },
                                                    label = { Text("+ $name") },
                                                    modifier = Modifier.heightIn(min = 48.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (state.crewProfiles.isEmpty()) {
                            item(key = "empty_crew") {
                                DirectoryEmptyCard(
                                    icon = Icons.Filled.Groups,
                                    title = stringResource(R.string.people_crew_empty_title),
                                    body = stringResource(R.string.people_crew_empty_body)
                                )
                            }
                        } else {
                            items(state.crewProfiles, key = { "crew_${it.member.id}" }) { profile ->
                                CrewProfileCard(
                                    profile = profile,
                                    allJobs = state.allJobs,
                                    dayOverrides = state.dayOverrides,
                                    onClick = {
                                        selectedCrewCalendarDate = LocalDate.now()
                                        selectedCrewId = profile.member.id
                                    },
                                    onDayClick = { tappedDate ->
                                        selectedCrewCalendarDate = tappedDate
                                        selectedCrewId = profile.member.id
                                    },
                                    onCall = { phone -> ExternalIntents.dialPhone(context, phone) }
                                )
                            }
                        }
                    }

                    PeopleTab.CLIENTS -> {
                        if (state.unprofiledClients.isNotEmpty()) {
                            item(key = "unprofiled_clients_banner") {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "Clients from jobs without a saved profile:",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.horizontalScroll(rememberScrollState())
                                        ) {
                                            state.unprofiledClients.forEach { candidate ->
                                                AssistChip(
                                                    onClick = { viewModel.quickAddClientFromJob(candidate) },
                                                    label = { Text("+ ${candidate.name} (${candidate.moveCount})") },
                                                    modifier = Modifier.heightIn(min = 48.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (state.clientProfiles.isEmpty()) {
                            item(key = "empty_clients") {
                                DirectoryEmptyCard(
                                    icon = Icons.Filled.Business,
                                    title = stringResource(R.string.people_clients_empty_title),
                                    body = stringResource(R.string.people_clients_empty_body)
                                )
                            }
                        } else {
                            items(state.clientProfiles, key = { "client_${it.client.id}" }) { profile ->
                                ClientProfileCard(
                                    profile = profile,
                                    onClick = { selectedClientId = profile.client.id },
                                    onCall = { phone -> ExternalIntents.dialPhone(context, phone) }
                                )
                            }
                        }
                    }

                    PeopleTab.HISTORY -> {
                        item(key = "history_filters") {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                            ) {
                                RemovalHistoryFilter.entries.forEach { filter ->
                                    FilterChip(
                                        selected = state.historyFilter == filter,
                                        onClick = { viewModel.selectHistoryFilter(filter) },
                                        label = { Text(filter.label) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("history_filter_${filter.name.lowercase()}")
                                    )
                                }
                            }
                        }

                        if (state.historyJobs.isEmpty()) {
                            item(key = "empty_history") {
                                DirectoryEmptyCard(
                                    icon = Icons.Filled.History,
                                    title = stringResource(R.string.people_history_empty_title),
                                    body = stringResource(R.string.people_history_empty_body)
                                )
                            }
                        } else {
                            items(state.historyJobs, key = { "hist_${it.id}" }) { job ->
                                RemovalHistoryCard(
                                    job = job,
                                    onClick = { onOpenJobDetail(job.id) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Crew Profile Detail, Availability Calendar & Move History Bottom Sheet
    selectedCrewProfile?.let { profile ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { selectedCrewId = null },
            sheetState = sheetState
        ) {
            CrewDetailSheetContent(
                profile = profile,
                allJobs = state.allJobs,
                dayOverrides = state.dayOverrides,
                initialCalendarDate = selectedCrewCalendarDate,
                onChangeAvailability = { availability ->
                    viewModel.updateCrewAvailability(profile.member.id, availability)
                },
                onSetDayOverride = { date, dayStatus ->
                    viewModel.setCrewDayOverride(profile.member.id, date, dayStatus)
                },
                onClearDayOverride = { date ->
                    viewModel.clearCrewDayOverride(profile.member.id, date)
                },
                onCall = { phone -> ExternalIntents.dialPhone(context, phone) },
                onEdit = {
                    editingCrew = profile.member
                    selectedCrewId = null
                },
                onDelete = {
                    viewModel.deleteCrewMember(profile.member)
                    selectedCrewId = null
                },
                onOpenJob = { jobId ->
                    selectedCrewId = null
                    onOpenJobDetail(jobId)
                }
            )
        }
    }

    // Multi-Member Crew Assignment Module Bottom Sheet
    if (showAssignCrewModule) {
        val assignSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showAssignCrewModule = false },
            sheetState = assignSheetState
        ) {
            AssignCrewToJobSheetContent(
                assignableJobs = state.assignableJobs,
                lockedJob = null,
                crewMembers = state.allCrewMembers,
                allJobs = state.allJobs,
                dayOverrides = state.dayOverrides,
                onSaveAssignment = { job, selectedNames ->
                    viewModel.assignCrewToJob(job, selectedNames)
                },
                onDismiss = { showAssignCrewModule = false }
            )
        }
    }

    // Client Profile Detail & Move History Bottom Sheet
    selectedClientProfile?.let { profile ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { selectedClientId = null },
            sheetState = sheetState
        ) {
            ClientDetailSheetContent(
                profile = profile,
                onCall = { phone -> ExternalIntents.dialPhone(context, phone) },
                onNavigate = { address -> ExternalIntents.launchNavigation(context, address, null, null) },
                onNewMoveForClient = {
                    val client = profile.client
                    selectedClientId = null
                    onAddMoveForClient(
                        client.name,
                        client.phone.orEmpty(),
                        client.primaryAddress.orEmpty()
                    )
                },
                onEdit = {
                    editingClient = profile.client
                    selectedClientId = null
                },
                onDelete = {
                    viewModel.deleteClientProfile(profile.client)
                    selectedClientId = null
                },
                onOpenJob = { jobId ->
                    selectedClientId = null
                    onOpenJobDetail(jobId)
                }
            )
        }
    }

    if (showCreateCrewDialog || editingCrew != null) {
        CrewFormDialog(
            initial = editingCrew,
            onDismiss = {
                showCreateCrewDialog = false
                editingCrew = null
            },
            onSave = { id, name, role, phone, email, license, certs, availability, notes ->
                viewModel.saveCrewMember(
                    id = id,
                    name = name,
                    role = role,
                    phone = phone,
                    email = email,
                    licenseClass = license,
                    certifications = certs,
                    availability = availability,
                    notes = notes
                )
                showCreateCrewDialog = false
                editingCrew = null
            }
        )
    }

    if (showCreateClientDialog || editingClient != null) {
        ClientFormDialog(
            initial = editingClient,
            onDismiss = {
                showCreateClientDialog = false
                editingClient = null
            },
            onSave = { id, name, company, phone, email, address, accessNotes, clientType, notes ->
                viewModel.saveClientProfile(
                    id = id,
                    name = name,
                    companyName = company,
                    phone = phone,
                    email = email,
                    primaryAddress = address,
                    accessNotes = accessNotes,
                    clientType = clientType,
                    notes = notes
                )
                showCreateClientDialog = false
                editingClient = null
            }
        )
    }
}

@Composable
private fun DirectoryKpiTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
        shadowElevation = 2.dp,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                color = accent
            )
        }
    }
}

@Composable
private fun PeopleSegmentButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        color = if (selected) FleetNavy else Color.Transparent,
        contentColor = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CrewProfileCard(
    profile: CrewProfileWithHistory,
    allJobs: List<JobEntity>,
    dayOverrides: List<CrewDayOverrideEntity>,
    onClick: () -> Unit,
    onDayClick: (LocalDate) -> Unit,
    onCall: (String) -> Unit
) {
    val member = profile.member
    val statusColor = availabilityColor(member.availability)
    val nextSevenDays = remember(member, allJobs, dayOverrides) {
        CrewCalendarCalculator.buildNextSevenDays(
            member = member,
            allJobs = allJobs,
            overrides = dayOverrides
        )
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.24f)),
        shadowElevation = 3.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .testTag("crew_profile_card_${member.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(statusColor.copy(alpha = 0.14f))
                ) {
                    Text(
                        text = initialsFor(member.name),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = statusColor
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = member.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            color = statusColor.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = member.availability.displayName,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = statusColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = member.role,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (!member.phone.isNullOrBlank()) {
                    IconButton(
                        onClick = { onCall(member.phone) },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(RouteEmerald.copy(alpha = 0.12f))
                            .testTag("crew_call_${member.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Call,
                            contentDescription = "Call ${member.name}",
                            tint = RouteEmerald
                        )
                    }
                }
            }

            // Immediate 7-day availability calendar strip right on the card
            CrewWeekAvailabilityStrip(
                days = nextSevenDays,
                onDayClick = onDayClick
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                member.licenseClass?.let { license ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Badge,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = license,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFontFamily
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                Text(
                    text = "${profile.completedMoves} done • ${profile.activeMoves} active",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun ClientProfileCard(
    profile: ClientProfileWithHistory,
    onClick: () -> Unit,
    onCall: (String) -> Unit
) {
    val client = profile.client
    val typeAccent = clientTypeColor(client.clientType)

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.24f)),
        shadowElevation = 3.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .testTag("client_profile_card_${client.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(typeAccent.copy(alpha = 0.14f))
                ) {
                    Icon(
                        imageVector = if (client.clientType == ClientType.COMMERCIAL) {
                            Icons.Filled.Business
                        } else {
                            Icons.Filled.Person
                        },
                        contentDescription = null,
                        tint = typeAccent,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = client.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            color = typeAccent.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = client.clientType.displayName,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = typeAccent,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    val subtitle = client.companyName ?: client.primaryAddress ?: client.phone ?: "No address saved"
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (!client.phone.isNullOrBlank()) {
                    IconButton(
                        onClick = { onCall(client.phone) },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(RouteEmerald.copy(alpha = 0.12f))
                            .testTag("client_call_${client.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Call,
                            contentDescription = "Call ${client.name}",
                            tint = RouteEmerald
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (profile.lastMoveMillis != null) {
                        "Last move: ${DateTimeUtils.formatDateUk(profile.lastMoveMillis!!)}"
                    } else {
                        "No linked moves yet"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${profile.totalMoves} move${if (profile.totalMoves == 1) "" else "s"} (${profile.completedMoves} done)",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun RemovalHistoryCard(
    job: JobEntity,
    onClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.24f)),
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .testTag("history_job_card_${job.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = DateTimeUtils.formatRouteShort(job.pickupAddress, job.dropoffAddress),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = JetBrainsMonoFontFamily,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                job.clientName?.takeIf { it.isNotBlank() }?.let { client ->
                    HistoryMetaTag(icon = Icons.Filled.Person, text = client)
                }
                job.crew?.takeIf { it.isNotBlank() }?.let { crew ->
                    HistoryMetaTag(icon = Icons.Filled.Groups, text = crew)
                }
                job.vehicles?.takeIf { it.isNotBlank() }?.let { vehicle ->
                    HistoryMetaTag(icon = Icons.Filled.LocalShipping, text = vehicle)
                }
            }
        }
    }
}

@Composable
private fun HistoryMetaTag(icon: ImageVector, text: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DirectoryEmptyCard(
    icon: ImageVector,
    title: String,
    body: String
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(24.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                modifier = Modifier.size(36.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

internal fun availabilityColor(availability: CrewAvailability): Color = when (availability) {
    CrewAvailability.AVAILABLE -> RouteEmerald
    CrewAvailability.ON_JOB -> SafetyOrange
    CrewAvailability.OFF_DUTY -> Color(0xFF64748B)
}

internal fun clientTypeColor(type: ClientType): Color = when (type) {
    ClientType.RESIDENTIAL -> FleetNavy
    ClientType.COMMERCIAL -> Color(0xFF0284C7)
    ClientType.VIP_REPEAT -> SafetyOrange
}

internal fun initialsFor(name: String): String {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return when {
        parts.isEmpty() -> "?"
        parts.size == 1 -> parts[0].take(2).uppercase()
        else -> "${parts.first().first()}${parts.last().first()}".uppercase()
    }
}
