package com.example.data.backup

import com.example.data.db.JobEntity
import com.example.data.db.JobStatus
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class JobBackupBundle(
    val schemaVersion: Int = 1,
    val exportedAtMillis: Long = System.currentTimeMillis(),
    val jobs: List<JobBackupDto>
)

@Serializable
data class JobBackupDto(
    val title: String,
    val clientName: String? = null,
    val clientPhone: String? = null,
    val pickupAddress: String,
    val dropoffAddress: String? = null,
    val startDateTime: Long,
    val departureDateTime: Long? = null,
    val travelMinutes: Int = 45,
    val crew: String? = null,
    val vehicles: String? = null,
    val notes: String? = null,
    val status: String = JobStatus.PLANNED.name,
    val pickupLat: Double? = null,
    val pickupLng: Double? = null,
    val dropoffLat: Double? = null,
    val dropoffLng: Double? = null,
    val reminderOffsetsMinutes: String = "60,30",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

object JobBackupSerializer {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun exportToJson(jobs: List<JobEntity>): String {
        val bundle = JobBackupBundle(
            exportedAtMillis = System.currentTimeMillis(),
            jobs = jobs.map { it.toBackupDto() }
        )
        return json.encodeToString(JobBackupBundle.serializer(), bundle)
    }

    fun importFromJson(rawJson: String): Result<List<JobEntity>> = runCatching {
        val trimmed = rawJson.trim()
        require(trimmed.isNotEmpty()) { "Backup file is empty." }
        val bundle = json.decodeFromString(JobBackupBundle.serializer(), trimmed)
        bundle.jobs.mapNotNull { dto ->
            if (dto.title.isBlank() || dto.pickupAddress.isBlank()) return@mapNotNull null
            JobEntity(
                id = 0L,
                title = dto.title.trim(),
                clientName = dto.clientName?.trim()?.ifBlank { null },
                clientPhone = dto.clientPhone?.trim()?.ifBlank { null },
                pickupAddress = dto.pickupAddress.trim(),
                dropoffAddress = dto.dropoffAddress?.trim()?.ifBlank { null },
                startDateTime = dto.startDateTime,
                departureDateTime = dto.departureDateTime,
                travelMinutes = dto.travelMinutes.coerceIn(0, 600),
                crew = dto.crew?.trim()?.ifBlank { null },
                vehicles = dto.vehicles?.trim()?.ifBlank { null },
                notes = dto.notes?.trim()?.ifBlank { null },
                status = runCatching { JobStatus.valueOf(dto.status) }.getOrDefault(JobStatus.PLANNED),
                pickupLat = dto.pickupLat,
                pickupLng = dto.pickupLng,
                dropoffLat = dto.dropoffLat,
                dropoffLng = dto.dropoffLng,
                sourceImagePath = null,
                reminderOffsetsMinutes = dto.reminderOffsetsMinutes.ifBlank { "60,30" },
                isSample = false,
                createdAt = dto.createdAt,
                updatedAt = System.currentTimeMillis()
            )
        }
    }

    private fun JobEntity.toBackupDto(): JobBackupDto = JobBackupDto(
        title = title,
        clientName = clientName,
        clientPhone = clientPhone,
        pickupAddress = pickupAddress,
        dropoffAddress = dropoffAddress,
        startDateTime = startDateTime,
        departureDateTime = departureDateTime,
        travelMinutes = travelMinutes,
        crew = crew,
        vehicles = vehicles,
        notes = notes,
        status = status.name,
        pickupLat = pickupLat,
        pickupLng = pickupLng,
        dropoffLat = dropoffLat,
        dropoffLng = dropoffLng,
        reminderOffsetsMinutes = reminderOffsetsMinutes,
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}
