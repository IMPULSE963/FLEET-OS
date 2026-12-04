package com.example.ui.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.ai.GeminiScheduleAnalyzer
import com.example.data.JobRepository
import com.example.data.backup.JobBackupSerializer
import com.example.data.settings.AppSettings
import com.example.data.settings.SettingsRepository
import com.example.data.settings.ThemePreference
import com.example.data.traffic.TrafficRoutingRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val sampleJobCount: Int = 0,
    val isTestingKey: Boolean = false,
    val keyTestResult: String? = null,
    val keyTestSuccess: Boolean? = null,
    val isTestingTomTomKey: Boolean = false,
    val tomTomTestResult: String? = null,
    val tomTomTestSuccess: Boolean? = null,
    val statusMessage: String? = null
)

class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val jobRepository: JobRepository,
    private val geminiScheduleAnalyzer: GeminiScheduleAnalyzer,
    private val trafficRoutingRepository: TrafficRoutingRepository
) : ViewModel() {

    private val transientState = MutableStateFlow(TransientState())

    private data class TransientState(
        val isTestingKey: Boolean = false,
        val keyTestResult: String? = null,
        val keyTestSuccess: Boolean? = null,
        val isTestingTomTomKey: Boolean = false,
        val tomTomTestResult: String? = null,
        val tomTomTestSuccess: Boolean? = null,
        val statusMessage: String? = null
    )

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsRepository.settingsFlow,
        jobRepository.sampleJobCount,
        transientState
    ) { settings, sampleCount, transient ->
        SettingsUiState(
            settings = settings,
            sampleJobCount = sampleCount,
            isTestingKey = transient.isTestingKey,
            keyTestResult = transient.keyTestResult,
            keyTestSuccess = transient.keyTestSuccess,
            isTestingTomTomKey = transient.isTestingTomTomKey,
            tomTomTestResult = transient.tomTomTestResult,
            tomTomTestSuccess = transient.tomTomTestSuccess,
            statusMessage = transient.statusMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState()
    )

    fun saveApiKey(apiKey: String) {
        viewModelScope.launch {
            settingsRepository.setGeminiApiKey(apiKey)
            transientState.update {
                it.copy(
                    statusMessage = if (apiKey.isBlank()) "Gemini API key cleared." else "Gemini API key saved locally.",
                    keyTestResult = null,
                    keyTestSuccess = null
                )
            }
        }
    }

    fun testApiKey(apiKey: String, modelName: String) {
        transientState.update {
            it.copy(isTestingKey = true, keyTestResult = null, keyTestSuccess = null)
        }
        viewModelScope.launch {
            settingsRepository.setGeminiApiKey(apiKey)
            settingsRepository.setGeminiModelName(modelName)
            val result = geminiScheduleAnalyzer.testApiKey(apiKey, modelName)
            result.onSuccess { message ->
                transientState.update {
                    it.copy(isTestingKey = false, keyTestResult = message, keyTestSuccess = true)
                }
            }.onFailure { err ->
                transientState.update {
                    it.copy(
                        isTestingKey = false,
                        keyTestResult = err.localizedMessage ?: "Key test failed.",
                        keyTestSuccess = false
                    )
                }
            }
        }
    }

    fun saveTomTomConfig(apiKey: String, paddingMinutes: Int) {
        viewModelScope.launch {
            settingsRepository.setTomTomApiKey(apiKey)
            settingsRepository.setTrafficBufferPaddingMinutes(paddingMinutes)
            transientState.update {
                it.copy(
                    statusMessage = if (apiKey.isBlank()) "TomTom key cleared." else "TomTom traffic settings saved locally.",
                    tomTomTestResult = null,
                    tomTomTestSuccess = null
                )
            }
        }
    }

    fun testTomTomKey(apiKey: String, paddingMinutes: Int) {
        transientState.update {
            it.copy(isTestingTomTomKey = true, tomTomTestResult = null, tomTomTestSuccess = null)
        }
        viewModelScope.launch {
            settingsRepository.setTomTomApiKey(apiKey)
            settingsRepository.setTrafficBufferPaddingMinutes(paddingMinutes)
            val result = trafficRoutingRepository.testTomTomKey(apiKey)
            result.onSuccess { msg ->
                transientState.update {
                    it.copy(isTestingTomTomKey = false, tomTomTestResult = msg, tomTomTestSuccess = true)
                }
            }.onFailure { err ->
                transientState.update {
                    it.copy(
                        isTestingTomTomKey = false,
                        tomTomTestResult = err.localizedMessage ?: "TomTom key test failed.",
                        tomTomTestSuccess = false
                    )
                }
            }
        }
    }

    fun saveModelName(modelName: String) {
        viewModelScope.launch {
            settingsRepository.setGeminiModelName(modelName)
            transientState.update { it.copy(statusMessage = "Gemini model updated.") }
        }
    }

    fun saveDefaults(travelMinutes: Int, reminderOffsets: String) {
        viewModelScope.launch {
            settingsRepository.setDefaultTravelMinutes(travelMinutes)
            settingsRepository.setDefaultReminderOffsets(reminderOffsets)
            transientState.update { it.copy(statusMessage = "Job defaults saved.") }
        }
    }

    fun setThemePreference(theme: ThemePreference) {
        viewModelScope.launch {
            settingsRepository.setThemePreference(theme)
        }
    }

    fun exportJobsToUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val jobs = jobRepository.getAllJobsOnce()
                    val json = JobBackupSerializer.exportToJson(jobs)
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(json.toByteArray(Charsets.UTF_8))
                    } ?: error("Could not open export file.")
                    jobs.size
                }
            }
            result.onSuccess { count ->
                transientState.update { it.copy(statusMessage = "Exported $count job(s) to JSON backup.") }
            }.onFailure { err ->
                transientState.update { it.copy(statusMessage = "Export failed: ${err.localizedMessage}") }
            }
        }
    }

    fun importJobsFromUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                        stream.readBytes().toString(Charsets.UTF_8)
                    } ?: error("Could not read selected file.")
                    val imported = JobBackupSerializer.importFromJson(raw).getOrThrow()
                    jobRepository.saveMultipleJobs(imported)
                    imported.size
                }
            }
            result.onSuccess { count ->
                transientState.update { it.copy(statusMessage = "Imported $count job(s) and scheduled reminders.") }
            }.onFailure { err ->
                transientState.update { it.copy(statusMessage = "Import failed: ${err.localizedMessage}") }
            }
        }
    }

    fun clearSampleData() {
        viewModelScope.launch {
            val deleted = jobRepository.clearSampleJobs()
            transientState.update { it.copy(statusMessage = "Cleared $deleted sample job(s).") }
        }
    }

    fun consumeStatusMessage() {
        transientState.update { it.copy(statusMessage = null) }
    }

    companion object {
        fun factory(
            settingsRepository: SettingsRepository,
            jobRepository: JobRepository,
            geminiScheduleAnalyzer: GeminiScheduleAnalyzer,
            trafficRoutingRepository: TrafficRoutingRepository
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                SettingsViewModel(
                    settingsRepository = settingsRepository,
                    jobRepository = jobRepository,
                    geminiScheduleAnalyzer = geminiScheduleAnalyzer,
                    trafficRoutingRepository = trafficRoutingRepository
                ) as T
        }
    }
}
