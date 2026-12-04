package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface JobDao {
    @Query("SELECT * FROM jobs ORDER BY startDateTime ASC")
    fun observeAllJobs(): Flow<List<JobEntity>>

    @Query("SELECT * FROM jobs WHERE id = :id LIMIT 1")
    fun observeJobById(id: Long): Flow<JobEntity?>

    @Query("SELECT * FROM jobs ORDER BY startDateTime ASC")
    suspend fun getAllJobsOnce(): List<JobEntity>

    @Query("SELECT * FROM jobs WHERE id = :id LIMIT 1")
    suspend fun getJobById(id: Long): JobEntity?

    @Query("SELECT * FROM jobs WHERE status IN ('PLANNED', 'IN_PROGRESS') ORDER BY startDateTime ASC")
    suspend fun getActiveJobsOnce(): List<JobEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertJob(job: JobEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertJobs(jobs: List<JobEntity>): List<Long>

    @Update
    suspend fun updateJob(job: JobEntity)

    @Query("UPDATE jobs SET status = :status, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateStatus(id: Long, status: JobStatus, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE jobs SET crew = :crew, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateCrew(id: Long, crew: String?, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE jobs SET pickupLat = :lat, pickupLng = :lng, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updatePickupCoords(id: Long, lat: Double, lng: Double, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE jobs SET dropoffLat = :lat, dropoffLng = :lng, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateDropoffCoords(id: Long, lat: Double, lng: Double, updatedAt: Long = System.currentTimeMillis())

    @Query(
        """
        UPDATE jobs
        SET debrisTypes = :debrisTypes,
            equipmentStatus = :equipmentStatus,
            inspectionSummary = :inspectionSummary,
            inspectionPhotoPath = :inspectionPhotoPath,
            lastInspectedAt = :lastInspectedAt,
            updatedAt = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun updateInspectionMetadata(
        id: Long,
        debrisTypes: String?,
        equipmentStatus: String?,
        inspectionSummary: String?,
        inspectionPhotoPath: String?,
        lastInspectedAt: Long,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM jobs WHERE id = :id")
    suspend fun deleteJobById(id: Long)

    @Query("DELETE FROM jobs WHERE isSample = 1")
    suspend fun deleteSampleJobs(): Int

    @Query("SELECT COUNT(*) FROM jobs")
    suspend fun countJobs(): Int

    @Query("SELECT COUNT(*) FROM jobs WHERE isSample = 1")
    fun observeSampleJobCount(): Flow<Int>
}

@Dao
interface GeocodeCacheDao {
    @Query("SELECT * FROM geocode_cache WHERE normalizedAddress = :normalizedAddress LIMIT 1")
    suspend fun getByAddress(normalizedAddress: String): GeocodeCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: GeocodeCacheEntity)
}
