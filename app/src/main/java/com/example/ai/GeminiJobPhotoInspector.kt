package com.example.ai

import android.graphics.Bitmap
import com.example.data.settings.SettingsRepository
import com.example.util.NetworkMonitor
import com.google.ai.client.generativeai.GenerativeModel
import com.google.ai.client.generativeai.type.content
import com.google.ai.client.generativeai.type.generationConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Locale

enum class EquipmentConditionLevel(val label: String) {
    OPERATIONAL("Operational"),
    ATTENTION("Attention Needed"),
    CRITICAL("Safety / Repair Issue"),
    NOT_VISIBLE("Not Visible")
}

data class ParsedJobPhotoInspection(
    val debrisTypes: List<String>,
    val equipmentStatus: String?,
    val equipmentConditionLevel: EquipmentConditionLevel,
    val hazards: List<String>,
    val summary: String
) {
    val debrisTypesCsv: String?
        get() = debrisTypes.takeIf { it.isNotEmpty() }?.joinToString(", ")

    val formattedEquipmentStatus: String?
        get() = when {
            !equipmentStatus.isNullOrBlank() -> "${equipmentConditionLevel.label}: $equipmentStatus"
            equipmentConditionLevel != EquipmentConditionLevel.NOT_VISIBLE -> equipmentConditionLevel.label
            else -> null
        }

    val formattedSummary: String?
        get() = buildString {
            if (summary.isNotBlank()) append(summary.trim())
            if (hazards.isNotEmpty()) {
                if (isNotEmpty()) append("\n")
                append("Hazards: ${hazards.joinToString(", ")}")
            }
        }.ifBlank { null }
}

sealed interface JobPhotoParseResult {
    data class Success(val inspection: ParsedJobPhotoInspection) : JobPhotoParseResult
    data class Failure(val reason: String) : JobPhotoParseResult
}

@Serializable
private data class GeminiInspectionResponseDto(
    val debrisTypes: List<String> = emptyList(),
    val equipmentStatus: String? = null,
    val equipmentCondition: String? = null,
    val hazards: List<String> = emptyList(),
    val summary: String = ""
)

object JobPhotoInspectionParser {

    const val SYSTEM_INSTRUCTION = """
You are a field-fleet and removals site inspection assistant analyzing photos uploaded by field crews.
Inspect the image carefully and return ONLY a single valid JSON object with this exact schema:
{
  "debrisTypes": ["string"],
  "equipmentCondition": "OPERATIONAL" | "ATTENTION" | "CRITICAL" | "NOT_VISIBLE",
  "equipmentStatus": "short concise status of any visible vans, tail lifts, trolleys, ramps, straps, tools, or site equipment (or null if none visible)",
  "hazards": ["short safety hazard strings if any, otherwise []"],
  "summary": "1-2 concise sentences summarizing waste/debris volume, disposal or handling notes, and equipment readiness."
}
Rules:
- debrisTypes: concise 1-3 word material labels visible in the photo (e.g., "Timber", "Cardboard", "Mixed Household", "Green Waste", "Rubble / Masonry", "Scrap Metal", "Electronics / WEEE", "Furniture", "Plasterboard", "Packaging"). Return [] if no debris/waste is visible.
- equipmentCondition: use "OPERATIONAL" if equipment/vehicles look ready and intact, "ATTENTION" if minor wear/misalignment/securing is needed, "CRITICAL" if damaged/unsafe, or "NOT_VISIBLE" if no equipment is in frame.
- Never invent items not visible in the photo. Output pure JSON only with no markdown fences or commentary.
"""

    const val RETRY_JSON_REMINDER =
        "Return ONLY valid JSON matching the exact schema without markdown fences or extra text."

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    fun parse(rawText: String): JobPhotoParseResult {
        val cleaned = stripMarkdownFences(rawText).trim()
        if (cleaned.isEmpty()) {
            return JobPhotoParseResult.Failure("Gemini returned an empty response.")
        }

        val jsonBody = extractJsonObject(cleaned) ?: cleaned
        return try {
            val dto = json.decodeFromString(GeminiInspectionResponseDto.serializer(), jsonBody)
            val normalizedDebris = dto.debrisTypes
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase(Locale.UK) }

            val normalizedHazards = dto.hazards
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase(Locale.UK) }

            val condition = parseConditionLevel(dto.equipmentCondition, dto.equipmentStatus)
            val cleanEquipStatus = dto.equipmentStatus?.trim()?.takeIf {
                it.isNotEmpty() && !it.equals("null", ignoreCase = true) && !it.equals("none", ignoreCase = true)
            }
            val cleanSummary = dto.summary.trim()

            if (normalizedDebris.isEmpty() && cleanEquipStatus == null && cleanSummary.isEmpty()) {
                return JobPhotoParseResult.Failure("Could not identify debris, equipment, or inspection details.")
            }

            JobPhotoParseResult.Success(
                ParsedJobPhotoInspection(
                    debrisTypes = normalizedDebris,
                    equipmentStatus = cleanEquipStatus,
                    equipmentConditionLevel = condition,
                    hazards = normalizedHazards,
                    summary = cleanSummary
                )
            )
        } catch (e: Exception) {
            JobPhotoParseResult.Failure(e.localizedMessage ?: "Malformed JSON response from Gemini.")
        }
    }

    private fun parseConditionLevel(rawCondition: String?, statusText: String?): EquipmentConditionLevel {
        val norm = rawCondition?.trim()?.uppercase(Locale.UK).orEmpty()
        return when {
            norm.contains("CRITICAL") || norm.contains("DAMAGED") || norm.contains("UNSAFE") ->
                EquipmentConditionLevel.CRITICAL
            norm.contains("ATTENTION") || norm.contains("WARN") || norm.contains("ISSUE") ->
                EquipmentConditionLevel.ATTENTION
            norm.contains("OPERATIONAL") || norm.contains("GOOD") || norm.contains("OK") || norm.contains("READY") ->
                EquipmentConditionLevel.OPERATIONAL
            norm.contains("NOT_VISIBLE") || norm.contains("NONE") ->
                EquipmentConditionLevel.NOT_VISIBLE
            !statusText.isNullOrBlank() -> EquipmentConditionLevel.OPERATIONAL
            else -> EquipmentConditionLevel.NOT_VISIBLE
        }
    }

    private fun stripMarkdownFences(raw: String): String {
        var text = raw.trim()
        if (text.startsWith("```")) {
            val firstNewline = text.indexOf('\n')
            if (firstNewline != -1) {
                text = text.substring(firstNewline + 1)
            }
            if (text.endsWith("```")) {
                text = text.dropLast(3)
            }
        }
        return text.trim()
    }

    private fun extractJsonObject(text: String): String? {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        return if (start >= 0 && end > start) text.substring(start, end + 1) else null
    }
}

sealed interface JobPhotoInspectionOutcome {
    data class Success(val inspection: ParsedJobPhotoInspection) : JobPhotoInspectionOutcome
    data object MissingApiKey : JobPhotoInspectionOutcome
    data object Offline : JobPhotoInspectionOutcome
    data class InvalidJson(val rawText: String, val errorMessage: String) : JobPhotoInspectionOutcome
    data class Error(val message: String) : JobPhotoInspectionOutcome
}

class GeminiJobPhotoInspector(
    private val settingsRepository: SettingsRepository,
    private val networkMonitor: NetworkMonitor
) {
    suspend fun inspectJobPhoto(
        bitmap: Bitmap,
        jobTitle: String
    ): JobPhotoInspectionOutcome = withContext(Dispatchers.IO) {
        val settings = settingsRepository.getSettingsOnce()
        val apiKey = settings.geminiApiKey.trim()
        if (apiKey.isEmpty()) {
            return@withContext JobPhotoInspectionOutcome.MissingApiKey
        }
        if (!networkMonitor.isOnlineNow()) {
            return@withContext JobPhotoInspectionOutcome.Offline
        }

        val model = GenerativeModel(
            modelName = settings.geminiModelName.trim().ifBlank { "gemini-2.5-flash" },
            apiKey = apiKey,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                temperature = 0.15f
            },
            systemInstruction = content {
                text(JobPhotoInspectionParser.SYSTEM_INSTRUCTION)
            }
        )

        val userPrompt = "Analyze this field photo uploaded for job \"$jobTitle\". " +
            "Identify any visible debris/waste types, equipment or vehicle status, safety hazards, and a brief field summary."

        try {
            val firstResponse = model.generateContent(
                content {
                    image(bitmap)
                    text(userPrompt)
                }
            )
            val firstRaw = firstResponse.text.orEmpty()
            when (val parsed = JobPhotoInspectionParser.parse(firstRaw)) {
                is JobPhotoParseResult.Success -> JobPhotoInspectionOutcome.Success(parsed.inspection)
                is JobPhotoParseResult.Failure -> {
                    val retryResponse = model.generateContent(
                        content {
                            image(bitmap)
                            text("$userPrompt ${JobPhotoInspectionParser.RETRY_JSON_REMINDER}")
                        }
                    )
                    val retryRaw = retryResponse.text.orEmpty().ifBlank { firstRaw }
                    when (val retryParsed = JobPhotoInspectionParser.parse(retryRaw)) {
                        is JobPhotoParseResult.Success ->
                            JobPhotoInspectionOutcome.Success(retryParsed.inspection)
                        is JobPhotoParseResult.Failure ->
                            JobPhotoInspectionOutcome.InvalidJson(
                                rawText = retryRaw,
                                errorMessage = retryParsed.reason
                            )
                    }
                }
            }
        } catch (e: Exception) {
            val message = e.localizedMessage?.takeIf { it.isNotBlank() }
                ?: "Gemini photo inspection failed. Check your API key, model name, and internet connection."
            JobPhotoInspectionOutcome.Error(message)
        }
    }
}
