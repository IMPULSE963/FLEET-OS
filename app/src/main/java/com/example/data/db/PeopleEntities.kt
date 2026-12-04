package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class CrewAvailability(val displayName: String) {
    AVAILABLE("Available"),
    ON_JOB("On Job"),
    OFF_DUTY("Off Duty")
}

enum class ClientType(val displayName: String) {
    RESIDENTIAL("Residential"),
    COMMERCIAL("Commercial"),
    VIP_REPEAT("Repeat Client")
}

@Entity(tableName = "crew_members")
data class CrewMemberEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val role: String = "Mover",
    val phone: String? = null,
    val email: String? = null,
    val licenseClass: String? = null,
    val certifications: String? = null,
    val availability: CrewAvailability = CrewAvailability.AVAILABLE,
    val notes: String? = null,
    val isSample: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "client_profiles")
data class ClientProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val companyName: String? = null,
    val phone: String? = null,
    val email: String? = null,
    val primaryAddress: String? = null,
    val accessNotes: String? = null,
    val clientType: ClientType = ClientType.RESIDENTIAL,
    val notes: String? = null,
    val isSample: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

enum class CrewDayStatus(val displayName: String) {
    AVAILABLE("Available"),
    OFF_DUTY("Off Duty"),
    LEAVE("Leave / Holiday")
}

@Entity(
    tableName = "crew_availability_days",
    primaryKeys = ["crewMemberId", "epochDay"]
)
data class CrewDayOverrideEntity(
    val crewMemberId: Long,
    val epochDay: Long,
    val status: CrewDayStatus,
    val note: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)
