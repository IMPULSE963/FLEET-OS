package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.TypeConverter

enum class JobStatus(val displayName: String) {
    PLANNED("Planned"),
    IN_PROGRESS("In Progress"),
    DONE("Done"),
    CANCELLED("Cancelled");

    val isActive: Boolean
        get() = this == PLANNED || this == IN_PROGRESS

    fun nextQuickStatus(): JobStatus = when (this) {
        PLANNED -> IN_PROGRESS
        IN_PROGRESS -> DONE
        DONE -> PLANNED
        CANCELLED -> PLANNED
    }
}

@Entity(tableName = "jobs")
data class JobEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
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
    val status: JobStatus = JobStatus.PLANNED,
    val pickupLat: Double? = null,
    val pickupLng: Double? = null,
    val dropoffLat: Double? = null,
    val dropoffLng: Double? = null,
    val sourceImagePath: String? = null,
    val debrisTypes: String? = null,
    val equipmentStatus: String? = null,
    val inspectionSummary: String? = null,
    val inspectionPhotoPath: String? = null,
    val lastInspectedAt: Long? = null,
    val reminderOffsetsMinutes: String = "60,30",
    val isSample: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val effectiveDepartureMillis: Long
        get() = departureDateTime ?: (startDateTime - travelMinutes.coerceAtLeast(0) * 60_000L)
}

@Entity(tableName = "geocode_cache")
data class GeocodeCacheEntity(
    @PrimaryKey val normalizedAddress: String,
    val lat: Double,
    val lng: Double,
    val provider: String,
    val cachedAt: Long = System.currentTimeMillis()
)

class Converters {
    @TypeConverter
    fun fromJobStatus(status: JobStatus): String = status.name

    @TypeConverter
    fun toJobStatus(value: String): JobStatus =
        runCatching { JobStatus.valueOf(value) }.getOrDefault(JobStatus.PLANNED)

    @TypeConverter
    fun fromCrewAvailability(availability: CrewAvailability): String = availability.name

    @TypeConverter
    fun toCrewAvailability(value: String): CrewAvailability =
        runCatching { CrewAvailability.valueOf(value) }.getOrDefault(CrewAvailability.AVAILABLE)

    @TypeConverter
    fun fromClientType(type: ClientType): String = type.name

    @TypeConverter
    fun toClientType(value: String): ClientType =
        runCatching { ClientType.valueOf(value) }.getOrDefault(ClientType.RESIDENTIAL)

    @TypeConverter
    fun fromCrewDayStatus(status: CrewDayStatus): String = status.name

    @TypeConverter
    fun toCrewDayStatus(value: String): CrewDayStatus =
        runCatching { CrewDayStatus.valueOf(value) }.getOrDefault(CrewDayStatus.AVAILABLE)
}
