package com.example.data

import com.example.data.db.ClientProfileDao
import com.example.data.db.ClientProfileEntity
import com.example.data.db.ClientType
import com.example.data.db.CrewAvailability
import com.example.data.db.CrewAvailabilityDayDao
import com.example.data.db.CrewDayOverrideEntity
import com.example.data.db.CrewDayStatus
import com.example.data.db.CrewMemberDao
import com.example.data.db.CrewMemberEntity
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

class PeopleRepository(
    private val crewMemberDao: CrewMemberDao,
    private val clientProfileDao: ClientProfileDao,
    private val crewAvailabilityDayDao: CrewAvailabilityDayDao
) {
    val allCrewMembers: Flow<List<CrewMemberEntity>> = crewMemberDao.observeAllCrew()
    val allClients: Flow<List<ClientProfileEntity>> = clientProfileDao.observeAllClients()
    val allDayOverrides: Flow<List<CrewDayOverrideEntity>> = crewAvailabilityDayDao.observeAllOverrides()

    suspend fun saveCrewMember(member: CrewMemberEntity): Long {
        val now = System.currentTimeMillis()
        val existing = if (member.id > 0L) crewMemberDao.getCrewById(member.id) else null
        val sanitized = member.copy(
            name = member.name.trim(),
            role = member.role.trim().ifBlank { "Mover" },
            phone = member.phone?.trim()?.ifBlank { null },
            email = member.email?.trim()?.ifBlank { null },
            licenseClass = member.licenseClass?.trim()?.ifBlank { null },
            certifications = member.certifications?.trim()?.ifBlank { null },
            notes = member.notes?.trim()?.ifBlank { null },
            createdAt = existing?.createdAt ?: member.createdAt,
            updatedAt = now
        )
        return if (sanitized.id == 0L) {
            crewMemberDao.insertCrew(sanitized)
        } else {
            crewMemberDao.updateCrew(sanitized)
            sanitized.id
        }
    }

    suspend fun updateCrewAvailability(crewId: Long, availability: CrewAvailability) {
        crewMemberDao.updateAvailability(crewId, availability, System.currentTimeMillis())
    }

    suspend fun setCrewDayOverride(
        crewMemberId: Long,
        date: LocalDate,
        status: CrewDayStatus,
        note: String? = null
    ) {
        crewAvailabilityDayDao.upsertOverride(
            CrewDayOverrideEntity(
                crewMemberId = crewMemberId,
                epochDay = date.toEpochDay(),
                status = status,
                note = note?.trim()?.ifBlank { null },
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun clearCrewDayOverride(crewMemberId: Long, date: LocalDate) {
        crewAvailabilityDayDao.deleteOverride(crewMemberId, date.toEpochDay())
    }

    suspend fun deleteCrewMember(crewId: Long) {
        crewAvailabilityDayDao.deleteOverridesForCrew(crewId)
        crewMemberDao.deleteCrewById(crewId)
    }

    suspend fun saveClientProfile(client: ClientProfileEntity): Long {
        val now = System.currentTimeMillis()
        val existing = if (client.id > 0L) clientProfileDao.getClientById(client.id) else null
        val sanitized = client.copy(
            name = client.name.trim(),
            companyName = client.companyName?.trim()?.ifBlank { null },
            phone = client.phone?.trim()?.ifBlank { null },
            email = client.email?.trim()?.ifBlank { null },
            primaryAddress = client.primaryAddress?.trim()?.ifBlank { null },
            accessNotes = client.accessNotes?.trim()?.ifBlank { null },
            notes = client.notes?.trim()?.ifBlank { null },
            createdAt = existing?.createdAt ?: client.createdAt,
            updatedAt = now
        )
        return if (sanitized.id == 0L) {
            clientProfileDao.insertClient(sanitized)
        } else {
            clientProfileDao.updateClient(sanitized)
            sanitized.id
        }
    }

    suspend fun deleteClientProfile(clientId: Long) {
        clientProfileDao.deleteClientById(clientId)
    }

    /**
     * Populates starter crew & client profiles matching the sample jobs on first launch
     * (only when tables are completely empty) so profiles and removal history link immediately.
     */
    suspend fun seedInitialDirectoryIfEmpty() {
        if (crewMemberDao.countCrew() == 0) {
            val starterCrew = listOf(
                CrewMemberEntity(
                    name = "Grzes",
                    role = "Lead Driver & Foreman",
                    phone = "07700 900210",
                    licenseClass = "Cat C1 (7.5t)",
                    certifications = "Piano Lift, Tail Lift, First Aid",
                    availability = CrewAvailability.ON_JOB,
                    notes = "Primary team lead for long-distance house moves and fragile packing.",
                    isSample = true
                ),
                CrewMemberEntity(
                    name = "Paul",
                    role = "Senior Mover & Driver",
                    phone = "07700 900315",
                    licenseClass = "Cat B (3.5t Luton)",
                    certifications = "Heavy Furniture, Export Wrapping",
                    availability = CrewAvailability.AVAILABLE,
                    notes = "Experienced with narrow London streets and stair carries.",
                    isSample = true
                ),
                CrewMemberEntity(
                    name = "Tomek",
                    role = "Removal Specialist",
                    phone = "07700 900422",
                    licenseClass = "Cat B (3.5t Luton)",
                    certifications = "Furniture Assembly, Tail Lift",
                    availability = CrewAvailability.AVAILABLE,
                    notes = "Fast wardrobe disassembly/reassembly and storage loading.",
                    isSample = true
                ),
                CrewMemberEntity(
                    name = "Dan",
                    role = "Commercial Porter",
                    phone = "07700 900518",
                    licenseClass = "Porter (No HGV)",
                    certifications = "IT Crate Handling, Manual Handling",
                    availability = CrewAvailability.OFF_DUTY,
                    notes = "Specializes in office relocations and IT desk decommissioning.",
                    isSample = true
                )
            )
            val insertedIds = crewMemberDao.insertAllCrew(starterCrew)
            // Seed a realistic upcoming leave day for Dan so the availability calendar immediately demonstrates color states
            val danId = insertedIds.lastOrNull()
            if (danId != null && danId > 0L) {
                val today = LocalDate.now()
                crewAvailabilityDayDao.upsertOverride(
                    CrewDayOverrideEntity(
                        crewMemberId = danId,
                        epochDay = today.plusDays(2).toEpochDay(),
                        status = CrewDayStatus.LEAVE,
                        note = "Booked day off"
                    )
                )
            }
        }

        if (clientProfileDao.countClients() == 0) {
            val starterClients = listOf(
                ClientProfileEntity(
                    name = "Ross Bennett",
                    phone = "07700 900412",
                    email = "ross.bennett@example.co.uk",
                    primaryAddress = "14 Green Lane, Northwood, HA6 3QU",
                    accessNotes = "Reserved bay outside front gate. Ground floor upright piano.",
                    clientType = ClientType.RESIDENTIAL,
                    notes = "Prefers call 20 minutes before arrival.",
                    isSample = true
                ),
                ClientProfileEntity(
                    name = "Marek Kowalski",
                    phone = "07700 900881",
                    email = "m.kowalski@example.co.uk",
                    primaryAddress = "88 High Street, Guildford, GU1 4UT",
                    accessNotes = "2nd floor flat, no lift. Narrow stairwell — use protective blankets.",
                    clientType = ClientType.VIP_REPEAT,
                    notes = "Repeat storage & flat clearance client.",
                    isSample = true
                ),
                ClientProfileEntity(
                    name = "Claire Hughes",
                    companyName = "Clarendon Consulting Ltd",
                    phone = "07700 900199",
                    email = "chughes@clarendon.example.co.uk",
                    primaryAddress = "22 Clarendon Road, Watford, WD17 1ET",
                    accessNotes = "Loading bay access via rear service gate before 10:00.",
                    clientType = ClientType.COMMERCIAL,
                    notes = "Office relocation contact; signs off site manifests.",
                    isSample = true
                )
            )
            clientProfileDao.insertAllClients(starterClients)
        }
    }
}
