package com.example.ai

import android.graphics.Bitmap
import com.example.data.settings.SettingsRepository
import com.example.util.NetworkMonitor
import com.google.ai.client.generativeai.GenerativeModel
import com.google.ai.client.generativeai.type.content
import com.google.ai.client.generativeai.type.generationConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

sealed interface ScheduleAnalysisOutcome {
    data class Success(val jobs: List<ParsedExtractedJob>) : ScheduleAnalysisOutcome
    data object MissingApiKey : ScheduleAnalysisOutcome
    data object Offline : ScheduleAnalysisOutcome
    data class InvalidJson(val rawText: String, val errorMessage: String) : ScheduleAnalysisOutcome
    data class Error(val message: String) : ScheduleAnalysisOutcome
}

class GeminiScheduleAnalyzer(
    private val settingsRepository: SettingsRepository,
    private val networkMonitor: NetworkMonitor
) {
    suspend fun analyzeScheduleImage(
        bitmap: Bitmap,
        today: LocalDate = LocalDate.now()
    ): ScheduleAnalysisOutcome = withContext(Dispatchers.IO) {
        val settings = settingsRepository.getSettingsOnce()
        val apiKey = settings.geminiApiKey.trim()
        if (apiKey.isEmpty()) {
            return@withContext ScheduleAnalysisOutcome.MissingApiKey
        }
        if (!networkMonitor.isOnlineNow()) {
            return@withContext ScheduleAnalysisOutcome.Offline
        }

        val systemPrompt = GeminiJobParser.buildSystemInstruction(today)
        val model = GenerativeModel(
            modelName = settings.geminiModelName.trim(),
            apiKey = apiKey,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                temperature = 0.1f
            },
            systemInstruction = content {
                text(systemPrompt)
            }
        )

        try {
            val firstResponse = model.generateContent(
                content {
                    image(bitmap)
                    text("Extract all removals/field jobs from this schedule photo into the JSON format specified.")
                }
            )
            val firstRaw = firstResponse.text.orEmpty()
            when (val firstParsed = GeminiJobParser.parse(firstRaw)) {
                is GeminiParseResult.Success -> return@withContext ScheduleAnalysisOutcome.Success(firstParsed.jobs)
                is GeminiParseResult.Failure -> {
                    // Retry once with an explicit reminder to return only valid JSON
                    val retryResponse = model.generateContent(
                        content {
                            image(bitmap)
                            text(
                                "Extract all jobs from this schedule photo. ${GeminiJobParser.RETRY_JSON_REMINDER}"
                            )
                        }
                    )
                    val retryRaw = retryResponse.text.orEmpty().ifBlank { firstRaw }
                    when (val retryParsed = GeminiJobParser.parse(retryRaw)) {
                        is GeminiParseResult.Success ->
                            ScheduleAnalysisOutcome.Success(retryParsed.jobs)
                        is GeminiParseResult.Failure ->
                            ScheduleAnalysisOutcome.InvalidJson(
                                rawText = retryRaw,
                                errorMessage = retryParsed.reason
                            )
                    }
                }
            }
        } catch (e: Exception) {
            val message = e.localizedMessage?.takeIf { it.isNotBlank() }
                ?: "Gemini request failed. Check your API key, model name, and internet connection."
            ScheduleAnalysisOutcome.Error(message)
        }
    }

    suspend fun testApiKey(apiKey: String, modelName: String): Result<String> =
        withContext(Dispatchers.IO) {
            val trimmedKey = apiKey.trim()
            if (trimmedKey.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Enter an API key first."))
            }
            if (!networkMonitor.isOnlineNow()) {
                return@withContext Result.failure(IllegalStateException("Device is offline. Connect to test the key."))
            }
            runCatching {
                val model = GenerativeModel(
                    modelName = modelName.trim().ifBlank { "gemini-2.5-flash" },
                    apiKey = trimmedKey
                )
                val response = model.generateContent("Reply with OK")
                val reply = response.text?.trim().orEmpty()
                if (reply.isBlank()) {
                    "Connected to $modelName"
                } else {
                    "Connected to $modelName (reply: ${reply.take(24)})"
                }
            }
        }
}
