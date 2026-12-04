package com.example.ai

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

@Serializable
data class ExtractedScheduleResponse(
    val jobs: List<ExtractedJobDto> = emptyList()
)

@Serializable
data class ExtractedJobDto(
    val title: String? = null,
    val clientName: String? = null,
    val clientPhone: String? = null,
    val pickupAddress: String? = null,
    val dropoffAddress: String? = null,
    val date: String? = null,
    val time: String? = null,
    val crew: String? = null,
    val vehicles: String? = null,
    val notes: String? = null,
    val confidence: Double = 1.0,
    @SerialName("uncertainFields")
    val uncertainFields: List<String> = emptyList()
)

data class ParsedExtractedJob(
    val title: String,
    val clientName: String,
    val clientPhone: String,
    val pickupAddress: String,
    val dropoffAddress: String,
    val date: LocalDate?,
    val time: LocalTime?,
    val crew: String,
    val vehicles: String,
    val notes: String,
    val confidence: Double,
    val uncertainFields: Set<String>
) {
    val isLowConfidence: Boolean
        get() = confidence < 0.75 || uncertainFields.isNotEmpty()
}

sealed interface GeminiParseResult {
    data class Success(val jobs: List<ParsedExtractedJob>) : GeminiParseResult
    data class Failure(val reason: String, val rawText: String) : GeminiParseResult
}

object GeminiJobParser {

    const val SYSTEM_INSTRUCTION_TEMPLATE: String =
        "You extract work jobs from a photo of a handwritten or printed schedule (UK removals/field work; text may mix English and Polish). Return ONLY JSON: {\"jobs\":[{\"title\":string,\"clientName\":string|null,\"clientPhone\":string|null,\"pickupAddress\":string|null,\"dropoffAddress\":string|null,\"date\":\"YYYY-MM-DD\"|null,\"time\":\"HH:mm\"|null,\"crew\":string|null,\"vehicles\":string|null,\"notes\":string|null,\"confidence\":number,\"uncertainFields\":[string]}]}. Preserve UK postcodes exactly (e.g. HA6 3QU). If the year is missing, assume the nearest upcoming date relative to TODAY={today}. Never invent data; use null when unreadable."

    const val RETRY_JSON_REMINDER: String =
        "Return ONLY valid JSON matching the exact schema {\"jobs\":[...]} with no markdown, prose, or trailing commas."

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = false
        coerceInputValues = true
    }

    private val isoDateFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    private val timeFormatter = DateTimeFormatter.ofPattern("H:mm")

    fun buildSystemInstruction(today: LocalDate = LocalDate.now()): String =
        SYSTEM_INSTRUCTION_TEMPLATE.replace("{today}", today.format(isoDateFormatter))

    fun parse(rawText: String): GeminiParseResult {
        val cleaned = stripCodeFences(rawText).trim()
        if (cleaned.isEmpty()) {
            return GeminiParseResult.Failure("Empty response from Gemini.", rawText)
        }

        return try {
            val response = json.decodeFromString(ExtractedScheduleResponse.serializer(), cleaned)
            val parsedJobs = response.jobs.mapIndexed { index, dto ->
                val parsedDate = dto.date?.trim()?.takeIf { it.isNotEmpty() }?.let { rawDate ->
                    runCatching { LocalDate.parse(rawDate, isoDateFormatter) }.getOrNull()
                }
                val parsedTime = dto.time?.trim()?.takeIf { it.isNotEmpty() }?.let { rawTime ->
                    runCatching { LocalTime.parse(rawTime, timeFormatter) }.getOrNull()
                }
                val uncertain = dto.uncertainFields
                    .map { it.trim().lowercase() }
                    .filter { it.isNotEmpty() }
                    .toMutableSet()

                if (dto.date != null && parsedDate == null) uncertain.add("date")
                if (dto.time != null && parsedTime == null) uncertain.add("time")
                if (dto.pickupAddress.isNullOrBlank()) uncertain.add("pickupaddress")
                if (dto.title.isNullOrBlank()) uncertain.add("title")

                ParsedExtractedJob(
                    title = dto.title?.trim().orEmpty().ifBlank { "Job #${index + 1}" },
                    clientName = dto.clientName?.trim().orEmpty(),
                    clientPhone = dto.clientPhone?.trim().orEmpty(),
                    pickupAddress = dto.pickupAddress?.trim().orEmpty(),
                    dropoffAddress = dto.dropoffAddress?.trim().orEmpty(),
                    date = parsedDate,
                    time = parsedTime,
                    crew = dto.crew?.trim().orEmpty(),
                    vehicles = dto.vehicles?.trim().orEmpty(),
                    notes = dto.notes?.trim().orEmpty(),
                    confidence = dto.confidence.coerceIn(0.0, 1.0),
                    uncertainFields = uncertain
                )
            }
            GeminiParseResult.Success(parsedJobs)
        } catch (e: Exception) {
            GeminiParseResult.Failure(
                reason = e.message ?: "Malformed JSON response",
                rawText = rawText
            )
        }
    }

    internal fun stripCodeFences(raw: String): String {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("```")) return trimmed
        val withoutStart = trimmed
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .trimStart('\r', '\n', ' ')
        return if (withoutStart.endsWith("```")) {
            withoutStart.removeSuffix("```").trim()
        } else {
            withoutStart.trim()
        }
    }
}
