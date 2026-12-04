package com.example.ui.jobdetail

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Notes
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Traffic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.example.R
import com.example.ai.GeminiJobPhotoInspector
import com.example.ai.ImageStorageHelper
import com.example.ai.JobPhotoInspectionOutcome
import com.example.data.JobRepository
import com.example.data.PeopleRepository
import com.example.data.db.CrewAvailability
import com.example.data.db.CrewDayOverrideEntity
import com.example.data.db.CrewMemberEntity
import com.example.data.db.JobEntity
import com.example.data.db.JobStatus
import com.example.data.traffic.SingleJobTrafficEstimate
import com.example.data.traffic.TrafficRoutingRepository
import com.example.reminders.ReminderTimeCalculator
import com.example.ui.components.EmptyStateView
import com.example.ui.components.LeaveCountdownBadge
import com.example.ui.components.StatusPill
import com.example.ui.people.AssignCrewToJobSheetContent
import com.example.ui.theme.FleetNavy
import com.example.ui.theme.FleetNavyDeep
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RouteEmerald
import com.example.ui.theme.SafetyOrange
import com.example.ui.theme.TrafficClear
import com.example.ui.theme.TrafficHeavy
import com.example.ui.theme.TrafficModerate
import com.example.util.AssignedCrewStatusItem
import com.example.util.CrewCalendarCalculator
import com.example.util.DateTimeUtils
import com.example.util.ExternalIntents
import com.example.util.TrafficSeverity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

data class JobTrafficUiState(
    val isLoading: Boolean = false,
    val estimate: SingleJobTrafficEstimate? = null,
    val error: String? = null,
    val message: String? = null
)

data class JobCrewDispatchState(
    val assignedCrew: List<AssignedCrewStatusItem> = emptyList(),
    val allCrewMembers: List<CrewMemberEntity> = emptyList(),
    val allJobs: List<JobEntity> = emptyList(),
    val dayOverrides: List<CrewDayOverrideEntity> = emptyList()
)

class JobDetailViewModel(
    private val jobId: Long,
    private val jobRepository: JobRepository,
    private val peopleRepository: PeopleRepository,
    private val trafficRoutingRepository: TrafficRoutingRepository,
    private val imageStorageHelper: ImageStorageHelper,
    private val geminiJobPhotoInspector: GeminiJobPhotoInspector
) : ViewModel() {

    val job: StateFlow<JobEntity?> = jobRepository.observeJob(jobId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null
        )

    val crewDispatchState: StateFlow<JobCrewDispatchState> = combine(
        jobRepository.observeJob(jobId),
        peopleRepository.allCrewMembers,
        jobRepository.allJobs,
        peopleRepository.allDayOverrides
    ) { currentJob, crewMembers, allJobs, overrides ->
        val assigned = if (currentJob == null) {
            emptyList()
        } else {
            CrewCalendarCalculator.resolveAssignedCrewForJob(
                job = currentJob,
                crewMembers = crewMembers,
                allJobs = allJobs,
                overrides = overrides
            )
        }
        JobCrewDispatchState(
            assignedCrew = assigned,
            allCrewMembers = crewMembers,
            allJobs = allJobs,
            dayOverrides = overrides
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = JobCrewDispatchState()
    )

    private val _trafficState = MutableStateFlow(JobTrafficUiState())
    val trafficState: StateFlow<JobTrafficUiState> = _trafficState.asStateFlow()

    private val _inspectionState = MutableStateFlow(JobPhotoInspectionUiState())
    val inspectionState: StateFlow<JobPhotoInspectionUiState> = _inspectionState.asStateFlow()

    fun updateStatus(status: JobStatus) {
        viewModelScope.launch {
            jobRepository.updateStatus(jobId, status)
        }
    }

    fun updateCrewAssignment(selectedCrewNames: List<String>) {
        viewModelScope.launch {
            val formatted = CrewCalendarCalculator.formatAssignedCrewNames(selectedCrewNames)
            jobRepository.updateJobCrew(jobId, formatted)
            val count = selectedCrewNames.distinctBy { it.trim().lowercase() }.count { it.isNotBlank() }
            _trafficState.update {
                it.copy(
                    message = if (count == 0) {
                        "Cleared crew assignment."
                    } else {
                        "Updated crew assignment ($count member${if (count == 1) "" else "s"})."
                    }
                )
            }
        }
    }

    fun updateCrewMemberAvailability(crewId: Long, availability: CrewAvailability) {
        viewModelScope.launch {
            peopleRepository.updateCrewAvailability(crewId, availability)
        }
    }

    fun deleteJob(onDeleted: () -> Unit) {
        viewModelScope.launch {
            jobRepository.deleteJob(jobId)
            onDeleted()
        }
    }

    fun retryGeocoding() {
        viewModelScope.launch {
            jobRepository.geocodeMissingForJob(jobId)
        }
    }

    fun refreshLiveTraffic() {
        val current = job.value ?: return
        _trafficState.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            val result = trafficRoutingRepository.fetchSingleJobTraffic(current)
            result.onSuccess { est ->
                _trafficState.update { it.copy(isLoading = false, estimate = est, error = null) }
            }.onFailure { err ->
                _trafficState.update {
                    it.copy(isLoading = false, error = err.localizedMessage ?: "Traffic check failed.")
                }
            }
        }
    }

    fun applyRecommendedBuffer() {
        val rec = _trafficState.value.estimate?.recommendedBufferMinutes ?: return
        viewModelScope.launch {
            if (jobRepository.updateTravelBuffer(jobId, rec)) {
                _trafficState.update {
                    it.copy(message = "Travel buffer updated to ${rec}m and departure reminders rescheduled.")
                }
            }
        }
    }

    fun analyzeUploadedPhoto(sourceUri: Uri) {
        val currentJob = job.value ?: return
        _inspectionState.update {
            it.copy(isAnalyzing = true, missingApiKey = false, error = null)
        }
        viewModelScope.launch {
            val prepared = imageStorageHelper.prepareAndStorePrivateImage(sourceUri)
            prepared.onFailure { err ->
                _inspectionState.update {
                    it.copy(
                        isAnalyzing = false,
                        error = err.localizedMessage ?: "Could not load selected photo."
                    )
                }
                return@launch
            }

            val img = prepared.getOrThrow()
            runGeminiInspection(
                bitmap = img.bitmap,
                privatePhotoPath = img.privateFilePath,
                jobTitle = currentJob.title
            )
        }
    }

    fun retryPendingPhotoInspection() {
        val currentJob = job.value ?: return
        val path = _inspectionState.value.pendingRetryPhotoPath
            ?: currentJob.inspectionPhotoPath
            ?: return

        _inspectionState.update {
            it.copy(isAnalyzing = true, missingApiKey = false, error = null)
        }
        viewModelScope.launch {
            val loaded = imageStorageHelper.loadDownscaledBitmapFromPath(path)
            loaded.onFailure { err ->
                _inspectionState.update {
                    it.copy(
                        isAnalyzing = false,
                        error = err.localizedMessage ?: "Could not reopen saved photo."
                    )
                }
                return@launch
            }
            runGeminiInspection(
                bitmap = loaded.getOrThrow(),
                privatePhotoPath = path,
                jobTitle = currentJob.title
            )
        }
    }

    private suspend fun runGeminiInspection(
        bitmap: android.graphics.Bitmap,
        privatePhotoPath: String,
        jobTitle: String
    ) {
        val outcome = try {
            geminiJobPhotoInspector.inspectJobPhoto(bitmap, jobTitle)
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }

        when (outcome) {
            is JobPhotoInspectionOutcome.Success -> {
                val parsed = outcome.inspection
                jobRepository.updateJobInspectionMetadata(
                    jobId = jobId,
                    debrisTypes = parsed.debrisTypesCsv,
                    equipmentStatus = parsed.formattedEquipmentStatus,
                    inspectionSummary = parsed.formattedSummary,
                    inspectionPhotoPath = privatePhotoPath
                )
                _inspectionState.update {
                    JobPhotoInspectionUiState(
                        isAnalyzing = false,
                        missingApiKey = false,
                        error = null,
                        pendingRetryPhotoPath = null
                    )
                }
                val debrisCount = parsed.debrisTypes.size
                val summaryMsg = if (debrisCount > 0) {
                    "Job metadata saved ($debrisCount debris type${if (debrisCount == 1) "" else "s"} identified)."
                } else {
                    "Job inspection metadata updated in database."
                }
                _trafficState.update { it.copy(message = summaryMsg) }
            }

            JobPhotoInspectionOutcome.MissingApiKey -> {
                _inspectionState.update {
                    it.copy(
                        isAnalyzing = false,
                        missingApiKey = true,
                        error = null,
                        pendingRetryPhotoPath = privatePhotoPath
                    )
                }
            }

            JobPhotoInspectionOutcome.Offline -> {
                _inspectionState.update {
                    it.copy(
                        isAnalyzing = false,
                        error = "You are offline. Photo saved locally — tap Retry once connected.",
                        pendingRetryPhotoPath = privatePhotoPath
                    )
                }
            }

            is JobPhotoInspectionOutcome.InvalidJson -> {
                _inspectionState.update {
                    it.copy(
                        isAnalyzing = false,
                        error = "Gemini response could not be parsed (${outcome.errorMessage}). Tap Retry.",
                        pendingRetryPhotoPath = privatePhotoPath
                    )
                }
            }

            is JobPhotoInspectionOutcome.Error -> {
                _inspectionState.update {
                    it.copy(
                        isAnalyzing = false,
                        error = outcome.message,
                        pendingRetryPhotoPath = privatePhotoPath
                    )
                }
            }
        }
    }

    fun consumeMessage() {
        _trafficState.update { it.copy(message = null) }
    }

    companion object {
        fun factory(
            jobId: Long,
            jobRepository: JobRepository,
            peopleRepository: PeopleRepository,
            trafficRoutingRepository: TrafficRoutingRepository,
            imageStorageHelper: ImageStorageHelper,
            geminiJobPhotoInspector: GeminiJobPhotoInspector
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                JobDetailViewModel(
                    jobId = jobId,
                    jobRepository = jobRepository,
                    peopleRepository = peopleRepository,
                    trafficRoutingRepository = trafficRoutingRepository,
                    imageStorageHelper = imageStorageHelper,
                    geminiJobPhotoInspector = geminiJobPhotoInspector
                ) as T
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JobDetailScreen(
    viewModel: JobDetailViewModel,
    imageStorageHelper: ImageStorageHelper,
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    onOpenSettings: () -> Unit
) {
    val job by viewModel.job.collectAsStateWithLifecycle()
    val crewDispatchState by viewModel.crewDispatchState.collectAsStateWithLifecycle()
    val trafficState by viewModel.trafficState.collectAsStateWithLifecycle()
    val inspectionState by viewModel.inspectionState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showAssignCrewSheet by remember { mutableStateOf(false) }
    var fullScreenPhotoPath by remember { mutableStateOf<String?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    val takePhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            viewModel.analyzeUploadedPhoto(uri)
        }
    }

    val pickPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.analyzeUploadedPhoto(uri)
        }
    }

    LaunchedEffect(trafficState.message) {
        trafficState.message?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeMessage()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.job_detail_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("detail_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    job?.let { current ->
                        IconButton(
                            onClick = { onEdit(current.id) },
                            modifier = Modifier.testTag("detail_edit_button")
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = "Edit job")
                        }
                        IconButton(
                            onClick = { showDeleteConfirm = true },
                            modifier = Modifier.testTag("detail_delete_button")
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete job")
                        }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        val current = job
        if (current == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                EmptyStateView(
                    icon = Icons.Filled.LocalShipping,
                    title = "Job not found",
                    subtitle = "This job may have been deleted.",
                    actionLabel = "Back to Jobs",
                    onAction = onBack
                )
            }
            return@Scaffold
        }

        val countdown = remember(current.effectiveDepartureMillis, current.status) {
            if (current.status.isActive) {
                DateTimeUtils.leaveCountdownLabel(current.effectiveDepartureMillis)
            } else null
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Dispatch HUD Navy Header Hero
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    shadowElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Brush.linearGradient(listOf(FleetNavy, FleetNavyDeep)))
                            .padding(18.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusPill(status = current.status)
                                if (countdown != null) {
                                    LeaveCountdownBadge(label = countdown)
                                }
                            }
                            Text(
                                text = current.title,
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color.White
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                HeroMetricPill(
                                    label = "START",
                                    value = DateTimeUtils.formatDateTimeUk(current.startDateTime),
                                    modifier = Modifier.weight(1f)
                                )
                                HeroMetricPill(
                                    label = "LEAVE (${current.travelMinutes}m)",
                                    value = DateTimeUtils.formatTime24(current.effectiveDepartureMillis),
                                    valueColor = Color(0xFFFFB685),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                // Live TomTom Traffic Bento Card
                if (!current.dropoffAddress.isNullOrBlank()) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.Traffic,
                                        contentDescription = null,
                                        tint = SafetyOrange
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Live Traffic ETA", style = MaterialTheme.typography.titleMedium)
                                }
                                OutlinedButton(
                                    onClick = viewModel::refreshLiveTraffic,
                                    enabled = !trafficState.isLoading,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("detail_refresh_traffic_button")
                                ) {
                                    if (trafficState.isLoading) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Check")
                                    }
                                }
                            }

                            trafficState.estimate?.let { est ->
                                val severityColor = when (est.severity) {
                                    TrafficSeverity.FREE_FLOW -> TrafficClear
                                    TrafficSeverity.MODERATE -> TrafficModerate
                                    TrafficSeverity.HEAVY -> TrafficHeavy
                                    TrafficSeverity.UNKNOWN -> MaterialTheme.colorScheme.primary
                                }
                                Surface(
                                    color = severityColor.copy(alpha = 0.12f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(
                                                text = "${est.travelMinutes} min drive • ${String.format(Locale.UK, "%.1f mi", est.roadMiles)}",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                color = severityColor
                                            )
                                            Text(
                                                text = if (est.trafficDelayMinutes > 0) {
                                                    "+${est.trafficDelayMinutes} min live traffic delay (${est.severity.label})"
                                                } else {
                                                    "Roads clear right now"
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                                Button(
                                    onClick = viewModel::applyRecommendedBuffer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 50.dp)
                                        .testTag("detail_apply_buffer_button")
                                ) {
                                    Icon(Icons.Filled.Schedule, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Set Travel Buffer to ${est.recommendedBufferMinutes} min")
                                }
                            }

                            trafficState.error?.let { err ->
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }

                // Status quick-switcher
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Quick Status",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            JobStatus.entries.forEach { status ->
                                FilterChip(
                                    selected = current.status == status,
                                    onClick = { viewModel.updateStatus(status) },
                                    label = { Text(status.displayName) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("detail_status_${status.name.lowercase()}")
                                )
                            }
                        }
                    }
                }

                // Route & Navigation card
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Route & Navigation", style = MaterialTheme.typography.titleMedium)
                            val missingCoords = (current.pickupLat == null || current.pickupLng == null) ||
                                (!current.dropoffAddress.isNullOrBlank() && (current.dropoffLat == null || current.dropoffLng == null))
                            if (missingCoords) {
                                TextButton(
                                    onClick = viewModel::retryGeocoding,
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Geocode")
                                }
                            }
                        }

                        AddressRow(
                            label = "PICKUP",
                            address = current.pickupAddress,
                            hasCoords = current.pickupLat != null && current.pickupLng != null,
                            accentColor = SafetyOrange
                        )
                        Button(
                            onClick = {
                                ExternalIntents.launchNavigation(
                                    context,
                                    current.pickupAddress,
                                    current.pickupLat,
                                    current.pickupLng
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("navigate_pickup_button")
                        ) {
                            Icon(Icons.Filled.Navigation, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.job_navigate_pickup))
                        }

                        if (!current.dropoffAddress.isNullOrBlank()) {
                            HorizontalDivider()
                            AddressRow(
                                label = "DROP-OFF",
                                address = current.dropoffAddress,
                                hasCoords = current.dropoffLat != null && current.dropoffLng != null,
                                accentColor = RouteEmerald
                            )
                            OutlinedButton(
                                onClick = {
                                    ExternalIntents.launchNavigation(
                                        context,
                                        current.dropoffAddress,
                                        current.dropoffLat,
                                        current.dropoffLng
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .testTag("navigate_dropoff_button")
                            ) {
                                Icon(Icons.Filled.Navigation, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.job_navigate_dropoff))
                            }
                        }
                    }
                }

                // Assigned Crew & Live Status Bento Card
                JobAssignedCrewCard(
                    assignedCrew = crewDispatchState.assignedCrew,
                    onOpenAssignSheet = { showAssignCrewSheet = true },
                    onCycleMemberStatus = { crewId, nextStatus ->
                        viewModel.updateCrewMemberAvailability(crewId, nextStatus)
                    },
                    onCallMember = { phone -> ExternalIntents.dialPhone(context, phone) }
                )

                // Client, Crew, Vehicles, Notes
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Client & Job Info", style = MaterialTheme.typography.titleMedium)

                        if (!current.clientName.isNullOrBlank() || !current.clientPhone.isNullOrBlank()) {
                            DetailRow(
                                icon = Icons.Filled.Person,
                                label = "Client",
                                value = listOfNotNull(current.clientName, current.clientPhone)
                                    .joinToString(" • ")
                            )
                            if (!current.clientPhone.isNullOrBlank()) {
                                OutlinedButton(
                                    onClick = { ExternalIntents.dialPhone(context, current.clientPhone) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 50.dp)
                                        .testTag("call_client_button")
                                ) {
                                    Icon(Icons.Filled.Call, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("${stringResource(R.string.job_call_client)} (${current.clientPhone})")
                                }
                            }
                        }

                        if (!current.crew.isNullOrBlank()) {
                            DetailRow(icon = Icons.Filled.Group, label = "Crew", value = current.crew)
                        }

                        if (!current.vehicles.isNullOrBlank()) {
                            DetailRow(icon = Icons.Filled.LocalShipping, label = "Vehicles", value = current.vehicles)
                        }

                        val parsedOffsets = ReminderTimeCalculator.parseOffsetsMinutes(current.reminderOffsetsMinutes)
                        DetailRow(
                            icon = Icons.Filled.NotificationsActive,
                            label = "Departure Reminders",
                            value = if (parsedOffsets.isEmpty()) {
                                "None configured"
                            } else {
                                parsedOffsets.joinToString(", ") { "$it min before leave" }
                            }
                        )

                        if (!current.notes.isNullOrBlank()) {
                            DetailRow(icon = Icons.Filled.Notes, label = "Notes", value = current.notes)
                        }
                    }
                }

                // Gemini AI Field Photo Inspection Bento Card
                JobPhotoInspectionCard(
                    job = current,
                    inspectionState = inspectionState,
                    onTakePhoto = {
                        val (uri, _) = imageStorageHelper.createCameraCaptureUri()
                        pendingCameraUri = uri
                        takePhotoLauncher.launch(uri)
                    },
                    onUploadPhoto = {
                        pickPhotoLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onRetryAnalysis = viewModel::retryPendingPhotoInspection,
                    onOpenSettings = onOpenSettings,
                    onOpenPhotoFullScreen = { path -> fullScreenPhotoPath = path }
                )

                // Source schedule photo thumbnail
                val photoFile = current.sourceImagePath?.let { File(it) }?.takeIf { it.exists() }
                if (photoFile != null) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Source Schedule Photo", style = MaterialTheme.typography.titleMedium)
                            AsyncImage(
                                model = photoFile,
                                contentDescription = "Original schedule photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(190.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { fullScreenPhotoPath = photoFile.absolutePath }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }

        if (showAssignCrewSheet) {
            val assignSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showAssignCrewSheet = false },
                sheetState = assignSheetState
            ) {
                AssignCrewToJobSheetContent(
                    assignableJobs = listOf(current),
                    lockedJob = current,
                    crewMembers = crewDispatchState.allCrewMembers,
                    allJobs = crewDispatchState.allJobs,
                    dayOverrides = crewDispatchState.dayOverrides,
                    onSaveAssignment = { _, selectedNames ->
                        viewModel.updateCrewAssignment(selectedNames)
                    },
                    onDismiss = { showAssignCrewSheet = false }
                )
            }
        }

        if (showDeleteConfirm) {
            AlertDialog(
                onDismissRequest = { showDeleteConfirm = false },
                title = { Text("Delete Job?") },
                text = { Text("Delete \"${current.title}\" and cancel all scheduled departure reminders?") },
                confirmButton = {
                    Button(
                        onClick = {
                            showDeleteConfirm = false
                            viewModel.deleteJob(onDeleted = onBack)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Delete")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { showDeleteConfirm = false },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Cancel")
                    }
                }
            )
        }

        fullScreenPhotoPath?.let { photoPath ->
            Dialog(onDismissRequest = { fullScreenPhotoPath = null }) {
                Surface(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        AsyncImage(
                            model = File(photoPath),
                            contentDescription = "Full job photo",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 520.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        TextButton(
                            onClick = { fullScreenPhotoPath = null },
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text("Close")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroMetricPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = Color.White
) {
    Surface(
        color = Color.White.copy(alpha = 0.11f),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.72f)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontFamily = JetBrainsMonoFontFamily,
                color = valueColor
            )
        }
    }
}

@Composable
private fun AddressRow(
    label: String,
    address: String,
    hasCoords: Boolean,
    accentColor: Color
) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            imageVector = Icons.Filled.LocationOn,
            contentDescription = null,
            tint = accentColor,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(22.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = accentColor,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (hasCoords) "• Map pinned" else "• Pending map pin",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = address,
                style = MaterialTheme.typography.bodyLarge,
                fontFamily = JetBrainsMonoFontFamily
            )
        }
    }
}

@Composable
private fun DetailRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String
) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(20.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyLarge
            )
        }
    }
}
