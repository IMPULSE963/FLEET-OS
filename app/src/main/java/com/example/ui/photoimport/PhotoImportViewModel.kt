package com.example.ui.photoimport

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.ai.GeminiScheduleAnalyzer
import com.example.ai.ImageStorageHelper
import com.example.ai.ParsedExtractedJob
import com.example.ai.ScheduleAnalysisOutcome
import com.example.data.JobRepository
import com.example.data.db.JobEntity
import com.example.data.db.JobStatus
import com.example.data.settings.SettingsRepository
import com.example.util.DateTimeUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

data class ReviewableJobDraft(
    val localKey: String = UUID.randomUUID().toString(),
    val selected: Boolean = true,
    val title: String,
    val clientName: String,
    val clientPhone: String,
    val pickupAddress: String,
    val dropoffAddress: String,
    val startDate: LocalDate,
    val startTime: LocalTime,
    val travelMinutesText: String,
    val crew: String,
    val vehicles: String,
    val notes: String,
    val reminderOffsetsMinutes: String,
    val confidence: Double,
    val uncertainFields: Set<String>
) {
    val isLowConfidence: Boolean
        get() = confidence < 0.75 || uncertainFields.isNotEmpty()

    fun isFieldUncertain(vararg keys: String): Boolean =
        keys.any { key -> uncertainFields.any { it.equals(key, ignoreCase = true) } }
}

sealed interface PhotoImportError {
    data object MissingApiKey : PhotoImportError
    data object Offline : PhotoImportError
    data class InvalidJson(val rawText: String, val reason: String) : PhotoImportError
    data class Generic(val message: String) : PhotoImportError
}

data class PhotoImportUiState(
    val savedPrivateImagePath: String? = null,
    val isPreparingImage: Boolean = false,
    val isAnalyzing: Boolean = false,
    val isSaving: Boolean = false,
    val extractedDrafts: List<ReviewableJobDraft> = emptyList(),
    val hasCompletedAnalysis: Boolean = false,
    val error: PhotoImportError? = null,
    val validationWarning: String? = null
) {
    val selectedCount: Int get() = extractedDrafts.count { it.selected }
}

class PhotoImportViewModel(
    private val imageStorageHelper: ImageStorageHelper,
    private val geminiScheduleAnalyzer: GeminiScheduleAnalyzer,
    private val jobRepository: JobRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(PhotoImportUiState())
    val uiState: StateFlow<PhotoImportUiState> = _uiState.asStateFlow()

    fun onImageSelected(uri: Uri) {
        _uiState.update {
            it.copy(
                isPreparingImage = true,
                error = null,
                extractedDrafts = emptyList(),
                hasCompletedAnalysis = false,
                validationWarning = null
            )
        }
        viewModelScope.launch {
            val result = imageStorageHelper.prepareAndStorePrivateImage(uri)
            result.onSuccess { prepared ->
                prepared.bitmap.recycle()
                _uiState.update {
                    it.copy(
                        isPreparingImage = false,
                        savedPrivateImagePath = prepared.privateFilePath
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isPreparingImage = false,
                        error = PhotoImportError.Generic(err.localizedMessage ?: "Failed to read image.")
                    )
                }
            }
        }
    }

    fun analyzeCurrentImage() {
        val imagePath = _uiState.value.savedPrivateImagePath ?: return
        _uiState.update {
            it.copy(
                isAnalyzing = true,
                error = null,
                validationWarning = null
            )
        }
        viewModelScope.launch {
            val bitmapResult = imageStorageHelper.loadDownscaledBitmapFromPath(imagePath)
            val bitmap = bitmapResult.getOrElse { err ->
                _uiState.update {
                    it.copy(
                        isAnalyzing = false,
                        error = PhotoImportError.Generic(err.localizedMessage ?: "Unable to load image.")
                    )
                }
                return@launch
            }

            try {
                val settings = settingsRepository.getSettingsOnce()
                when (val outcome = geminiScheduleAnalyzer.analyzeScheduleImage(bitmap)) {
                    is ScheduleAnalysisOutcome.Success -> {
                        val drafts = outcome.jobs.map { parsed ->
                            parsed.toReviewDraft(
                                defaultTravel = settings.defaultTravelMinutes,
                                defaultOffsets = settings.defaultReminderOffsets
                            )
                        }
                        _uiState.update {
                            it.copy(
                                isAnalyzing = false,
                                extractedDrafts = drafts,
                                hasCompletedAnalysis = true,
                                error = null
                            )
                        }
                    }

                    ScheduleAnalysisOutcome.MissingApiKey -> {
                        _uiState.update {
                            it.copy(isAnalyzing = false, error = PhotoImportError.MissingApiKey)
                        }
                    }

                    ScheduleAnalysisOutcome.Offline -> {
                        _uiState.update {
                            it.copy(isAnalyzing = false, error = PhotoImportError.Offline)
                        }
                    }

                    is ScheduleAnalysisOutcome.InvalidJson -> {
                        _uiState.update {
                            it.copy(
                                isAnalyzing = false,
                                error = PhotoImportError.InvalidJson(
                                    rawText = outcome.rawText,
                                    reason = outcome.errorMessage
                                )
                            )
                        }
                    }

                    is ScheduleAnalysisOutcome.Error -> {
                        _uiState.update {
                            it.copy(
                                isAnalyzing = false,
                                error = PhotoImportError.Generic(outcome.message)
                            )
                        }
                    }
                }
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }
    }

    fun updateDraft(localKey: String, transform: (ReviewableJobDraft) -> ReviewableJobDraft) {
        _uiState.update { state ->
            state.copy(
                validationWarning = null,
                extractedDrafts = state.extractedDrafts.map { draft ->
                    if (draft.localKey == localKey) transform(draft) else draft
                }
            )
        }
    }

    fun saveSelectedJobs(onSaved: () -> Unit) {
        val current = _uiState.value
        val selected = current.extractedDrafts.filter { it.selected }
        if (selected.isEmpty()) {
            _uiState.update { it.copy(validationWarning = "Select at least one job to save.") }
            return
        }

        val invalid = selected.firstOrNull { it.title.isBlank() || it.pickupAddress.isBlank() }
        if (invalid != null) {
            _uiState.update {
                it.copy(
                    validationWarning = "Each selected job needs a title and pickup address before saving."
                )
            }
            return
        }

        _uiState.update { it.copy(isSaving = true, validationWarning = null) }
        viewModelScope.launch {
            val entities = selected.map { draft ->
                val startMillis = DateTimeUtils.combineDateAndTime(draft.startDate, draft.startTime)
                val travelMins = draft.travelMinutesText.toIntOrNull()?.coerceIn(0, 600) ?: 45
                JobEntity(
                    title = draft.title.trim(),
                    clientName = draft.clientName.trim().ifBlank { null },
                    clientPhone = draft.clientPhone.trim().ifBlank { null },
                    pickupAddress = draft.pickupAddress.trim(),
                    dropoffAddress = draft.dropoffAddress.trim().ifBlank { null },
                    startDateTime = startMillis,
                    departureDateTime = startMillis - travelMins * 60_000L,
                    travelMinutes = travelMins,
                    crew = draft.crew.trim().ifBlank { null },
                    vehicles = draft.vehicles.trim().ifBlank { null },
                    notes = draft.notes.trim().ifBlank { null },
                    status = JobStatus.PLANNED,
                    sourceImagePath = current.savedPrivateImagePath,
                    reminderOffsetsMinutes = draft.reminderOffsetsMinutes.trim().ifBlank { "60,30" },
                    isSample = false
                )
            }
            jobRepository.saveMultipleJobs(entities)
            _uiState.update { it.copy(isSaving = false) }
            onSaved()
        }
    }

    private fun ParsedExtractedJob.toReviewDraft(
        defaultTravel: Int,
        defaultOffsets: String
    ): ReviewableJobDraft = ReviewableJobDraft(
        selected = true,
        title = title,
        clientName = clientName,
        clientPhone = clientPhone,
        pickupAddress = pickupAddress,
        dropoffAddress = dropoffAddress,
        startDate = date ?: LocalDate.now().plusDays(1),
        startTime = time ?: LocalTime.of(8, 30),
        travelMinutesText = defaultTravel.toString(),
        crew = crew,
        vehicles = vehicles,
        notes = notes,
        reminderOffsetsMinutes = defaultOffsets,
        confidence = confidence,
        uncertainFields = uncertainFields
    )

    companion object {
        fun factory(
            imageStorageHelper: ImageStorageHelper,
            geminiScheduleAnalyzer: GeminiScheduleAnalyzer,
            jobRepository: JobRepository,
            settingsRepository: SettingsRepository
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                PhotoImportViewModel(
                    imageStorageHelper = imageStorageHelper,
                    geminiScheduleAnalyzer = geminiScheduleAnalyzer,
                    jobRepository = jobRepository,
                    settingsRepository = settingsRepository
                ) as T
        }
    }
}
