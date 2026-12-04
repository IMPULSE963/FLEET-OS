package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CrewMemberDao {
    @Query("SELECT * FROM crew_members ORDER BY name COLLATE NOCASE ASC")
    fun observeAllCrew(): Flow<List<CrewMemberEntity>>

    @Query("SELECT * FROM crew_members ORDER BY name COLLATE NOCASE ASC")
    suspend fun getAllCrewOnce(): List<CrewMemberEntity>

    @Query("SELECT * FROM crew_members WHERE id = :id LIMIT 1")
    suspend fun getCrewById(id: Long): CrewMemberEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCrew(member: CrewMemberEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllCrew(members: List<CrewMemberEntity>): List<Long>

    @Update
    suspend fun updateCrew(member: CrewMemberEntity)

    @Query("UPDATE crew_members SET availability = :availability, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateAvailability(
        id: Long,
        availability: CrewAvailability,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM crew_members WHERE id = :id")
    suspend fun deleteCrewById(id: Long)

    @Query("SELECT COUNT(*) FROM crew_members")
    suspend fun countCrew(): Int
}

@Dao
interface ClientProfileDao {
    @Query("SELECT * FROM client_profiles ORDER BY name COLLATE NOCASE ASC")
    fun observeAllClients(): Flow<List<ClientProfileEntity>>

    @Query("SELECT * FROM client_profiles ORDER BY name COLLATE NOCASE ASC")
    suspend fun getAllClientsOnce(): List<ClientProfileEntity>

    @Query("SELECT * FROM client_profiles WHERE id = :id LIMIT 1")
    suspend fun getClientById(id: Long): ClientProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertClient(client: ClientProfileEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllClients(clients: List<ClientProfileEntity>): List<Long>

    @Update
    suspend fun updateClient(client: ClientProfileEntity)

    @Query("DELETE FROM client_profiles WHERE id = :id")
    suspend fun deleteClientById(id: Long)

    @Query("SELECT COUNT(*) FROM client_profiles")
    suspend fun countClients(): Int
}

@Dao
interface CrewAvailabilityDayDao {
    @Query("SELECT * FROM crew_availability_days ORDER BY epochDay ASC")
    fun observeAllOverrides(): Flow<List<CrewDayOverrideEntity>>

    @Query("SELECT * FROM crew_availability_days WHERE crewMemberId = :crewMemberId ORDER BY epochDay ASC")
    fun observeOverridesForCrew(crewMemberId: Long): Flow<List<CrewDayOverrideEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOverride(overrideEntry: CrewDayOverrideEntity)

    @Query("DELETE FROM crew_availability_days WHERE crewMemberId = :crewMemberId AND epochDay = :epochDay")
    suspend fun deleteOverride(crewMemberId: Long, epochDay: Long)

    @Query("DELETE FROM crew_availability_days WHERE crewMemberId = :crewMemberId")
    suspend fun deleteOverridesForCrew(crewMemberId: Long)
}
