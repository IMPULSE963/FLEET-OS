package com.example.ui.jobform

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.JobRepository
import com.example.data.PeopleRepository
import com.example.data.db.ClientProfileEntity
import com.example.data.db.CrewMemberEntity
import com.example.data.db.JobEntity
import com.example.data.db.JobStatus
import com.example.data.settings.SettingsRepository
import com.example.util.DateTimeUtils
import com.example.util.PeopleHistoryMatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

data class JobFormUiState(
    val editingJobId: Long? = null,
    val title: String = "",
    val clientName: String = "",
    val clientPhone: String = "",
    val pickupAddress: String = "",
    val dropoffAddress: String = "",
    val startDate: LocalDate = LocalDate.now(),
    val startTime: LocalTime = LocalTime.of(8, 30),
    val travelMinutesText: String = "45",
    val crew: String = "",
    val vehicles: String = "",
    val notes: String = "",
    val reminderOffsetsMinutes: String = "60,30",
    val status: JobStatus = JobStatus.PLANNED,
    val existingSourceImagePath: String? = null,
    val existingPickupLat: Double? = null,
    val existingPickupLng: Double? = null,
    val existingDropoffLat: Double? = null,
    val existingDropoffLng: Double? = null,
    val titleError: String? = null,
    val pickupError: String? = null,
    val savedCrewMembers: List<CrewMemberEntity> = emptyList(),
    val savedClients: List<ClientProfileEntity> = emptyList(),
    val isSaving: Boolean = false,
    val isLoaded: Boolean = false
) {
    val travelMinutesInt: Int
        get() = travelMinutesText.trim().toIntOrNull()?.coerceIn(0, 600) ?: 45

    val computedStartMillis: Long
        get() = DateTimeUtils.combineDateAndTime(startDate, startTime)

    val computedDepartureMillis: Long
        get() = computedStartMillis - travelMinutesInt * 60_000L
}

class JobFormViewModel(
    private val editingJobId: Long?,
    private val prefillClientName: String,
    private val prefillClientPhone: String,
    private val prefillPickupAddress: String,
    private val jobRepository: JobRepository,
    private val peopleRepository: PeopleRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(JobFormUiState(editingJobId = editingJobId))
    val uiState: StateFlow<JobFormUiState> = _uiState.asStateFlow()

    init {
        loadInitialData()
        observeDirectory()
    }

    private fun observeDirectory() {
        viewModelScope.launch {
            peopleRepository.allCrewMembers.collect { crew ->
                _uiState.update { it.copy(savedCrewMembers = crew) }
            }
        }
        viewModelScope.launch {
            peopleRepository.allClients.collect { clients ->
                _uiState.update { it.copy(savedClients = clients) }
            }
        }
    }

    private fun loadInitialData() {
        viewModelScope.launch {
            if (editingJobId != null && editingJobId > 0L) {
                val existing = jobRepository.getJobById(editingJobId)
                if (existing != null) {
                    _uiState.update {
                        it.copy(
                            editingJobId = existing.id,
                            title = existing.title,
                            clientName = existing.clientName.orEmpty(),
                            clientPhone = existing.clientPhone.orEmpty(),
                            pickupAddress = existing.pickupAddress,
                            dropoffAddress = existing.dropoffAddress.orEmpty(),
                            startDate = DateTimeUtils.toLocalDate(existing.startDateTime),
                            startTime = DateTimeUtils.toLocalTime(existing.startDateTime),
                            travelMinutesText = existing.travelMinutes.toString(),
                            crew = existing.crew.orEmpty(),
                            vehicles = existing.vehicles.orEmpty(),
                            notes = existing.notes.orEmpty(),
                            reminderOffsetsMinutes = existing.reminderOffsetsMinutes,
                            status = existing.status,
                            existingSourceImagePath = existing.sourceImagePath,
                            existingPickupLat = existing.pickupLat,
                            existingPickupLng = existing.pickupLng,
                            existingDropoffLat = existing.dropoffLat,
                            existingDropoffLng = existing.dropoffLng,
                            isLoaded = true
                        )
                    }
                    return@launch
                }
            }

            val settings = settingsRepository.getSettingsOnce()
            _uiState.update {
                it.copy(
                    clientName = prefillClientName.ifBlank { it.clientName },
                    clientPhone = prefillClientPhone.ifBlank { it.clientPhone },
                    pickupAddress = prefillPickupAddress.ifBlank { it.pickupAddress },
                    travelMinutesText = settings.defaultTravelMinutes.toString(),
                    reminderOffsetsMinutes = settings.defaultReminderOffsets,
                    isLoaded = true
                )
            }
        }
    }

    fun onTitleChange(value: String) = _uiState.update { it.copy(title = value, titleError = null) }
    fun onClientNameChange(value: String) = _uiState.update { it.copy(clientName = value) }
    fun onClientPhoneChange(value: String) = _uiState.update { it.copy(clientPhone = value) }
    fun onPickupAddressChange(value: String) = _uiState.update { it.copy(pickupAddress = value, pickupError = null) }
    fun onDropoffAddressChange(value: String) = _uiState.update { it.copy(dropoffAddress = value) }
    fun onDateChange(date: LocalDate) = _uiState.update { it.copy(startDate = date) }
    fun onTimeChange(time: LocalTime) = _uiState.update { it.copy(startTime = time) }
    fun onTravelMinutesChange(value: String) = _uiState.update {
        it.copy(travelMinutesText = value.filter { ch -> ch.isDigit() }.take(3))
    }
    fun onCrewChange(value: String) = _uiState.update { it.copy(crew = value) }
    fun toggleCrewQuickPick(memberName: String) = _uiState.update { current ->
        current.copy(crew = PeopleHistoryMatcher.toggleCrewMemberInField(current.crew, memberName))
    }
    fun selectClientQuickPick(client: ClientProfileEntity) = _uiState.update { current ->
        current.copy(
            clientName = client.name,
            clientPhone = client.phone.orEmpty().ifBlank { current.clientPhone },
            pickupAddress = if (current.pickupAddress.isBlank()) {
                client.primaryAddress.orEmpty()
            } else {
                current.pickupAddress
            },
            pickupError = if (current.pickupAddress.isBlank() && !client.primaryAddress.isNullOrBlank()) null else current.pickupError
        )
    }
    fun onVehiclesChange(value: String) = _uiState.update { it.copy(vehicles = value) }
    fun onNotesChange(value: String) = _uiState.update { it.copy(notes = value) }
    fun onReminderOffsetsChange(value: String) = _uiState.update { it.copy(reminderOffsetsMinutes = value) }
    fun onStatusChange(status: JobStatus) = _uiState.update { it.copy(status = status) }

    fun save(onSaved: () -> Unit) {
        val current = _uiState.value
        val titleTrim = current.title.trim()
        val pickupTrim = current.pickupAddress.trim()

        var hasError = false
        if (titleTrim.isEmpty()) {
            _uiState.update { it.copy(titleError = "Job title is required") }
            hasError = true
        }
        if (pickupTrim.isEmpty()) {
            _uiState.update { it.copy(pickupError = "Pickup address is required") }
            hasError = true
        }
        if (hasError) return

        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            val startMillis = current.computedStartMillis
            val travelMins = current.travelMinutesInt
            val job = JobEntity(
                id = current.editingJobId ?: 0L,
                title = titleTrim,
                clientName = current.clientName.trim().ifBlank { null },
                clientPhone = current.clientPhone.trim().ifBlank { null },
                pickupAddress = pickupTrim,
                dropoffAddress = current.dropoffAddress.trim().ifBlank { null },
                startDateTime = startMillis,
                departureDateTime = startMillis - travelMins * 60_000L,
                travelMinutes = travelMins,
                crew = current.crew.trim().ifBlank { null },
                vehicles = current.vehicles.trim().ifBlank { null },
                notes = current.notes.trim().ifBlank { null },
                status = current.status,
                pickupLat = current.existingPickupLat,
                pickupLng = current.existingPickupLng,
                dropoffLat = current.existingDropoffLat,
                dropoffLng = current.existingDropoffLng,
                sourceImagePath = current.existingSourceImagePath,
                reminderOffsetsMinutes = current.reminderOffsetsMinutes.trim().ifBlank { "60,30" },
                isSample = false
            )
            jobRepository.saveJob(job)
            _uiState.update { it.copy(isSaving = false) }
            onSaved()
        }
    }

    companion object {
        fun factory(
            editingJobId: Long?,
            prefillClientName: String = "",
            prefillClientPhone: String = "",
            prefillPickupAddress: String = "",
            jobRepository: JobRepository,
            peopleRepository: PeopleRepository,
            settingsRepository: SettingsRepository
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                JobFormViewModel(
                    editingJobId = editingJobId,
                    prefillClientName = prefillClientName,
                    prefillClientPhone = prefillClientPhone,
                    prefillPickupAddress = prefillPickupAddress,
                    jobRepository = jobRepository,
                    peopleRepository = peopleRepository,
                    settingsRepository = settingsRepository
                ) as T
        }
    }
}
