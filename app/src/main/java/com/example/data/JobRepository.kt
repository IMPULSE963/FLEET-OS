package com.example.data

import com.example.data.db.JobDao
import com.example.data.db.JobEntity
import com.example.data.db.JobStatus
import com.example.data.geocoding.GeocodingService
import com.example.data.settings.SettingsRepository
import com.example.reminders.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class JobRepository(
    private val jobDao: JobDao,
    private val geocodingService: GeocodingService,
    private val reminderScheduler: ReminderScheduler,
    private val settingsRepository: SettingsRepository,
    private val backgroundScope: CoroutineScope,
    private val onJobsMutated: (suspend () -> Unit)? = null
) {
    val allJobs: Flow<List<JobEntity>> = jobDao.observeAllJobs()
    val sampleJobCount: Flow<Int> = jobDao.observeSampleJobCount()

    fun observeJob(jobId: Long): Flow<JobEntity?> = jobDao.observeJobById(jobId)

    suspend fun getJobById(jobId: Long): JobEntity? = jobDao.getJobById(jobId)

    suspend fun getAllJobsOnce(): List<JobEntity> = jobDao.getAllJobsOnce()

    suspend fun saveJob(job: JobEntity): Long {
        val now = System.currentTimeMillis()
        val existing = if (job.id > 0L) jobDao.getJobById(job.id) else null

        val pickupChanged = existing != null &&
            existing.pickupAddress.trim() != job.pickupAddress.trim()
        val dropoffChanged = existing != null &&
            existing.dropoffAddress?.trim() != job.dropoffAddress?.trim()

        val computedDeparture = job.departureDateTime
            ?: (job.startDateTime - job.travelMinutes.coerceAtLeast(0) * 60_000L)

        val toSave = job.copy(
            departureDateTime = computedDeparture,
            pickupLat = if (pickupChanged) null else job.pickupLat,
            pickupLng = if (pickupChanged) null else job.pickupLng,
            dropoffLat = if (dropoffChanged) null else job.dropoffLat,
            dropoffLng = if (dropoffChanged) null else job.dropoffLng,
            debrisTypes = job.debrisTypes ?: existing?.debrisTypes,
            equipmentStatus = job.equipmentStatus ?: existing?.equipmentStatus,
            inspectionSummary = job.inspectionSummary ?: existing?.inspectionSummary,
            inspectionPhotoPath = job.inspectionPhotoPath ?: existing?.inspectionPhotoPath,
            lastInspectedAt = job.lastInspectedAt ?: existing?.lastInspectedAt,
            createdAt = existing?.createdAt ?: job.createdAt,
            updatedAt = now
        )

        val savedId = if (toSave.id == 0L) {
            jobDao.insertJob(toSave)
        } else {
            jobDao.updateJob(toSave)
            toSave.id
        }

        val savedJob = toSave.copy(id = savedId)
        if (savedJob.status.isActive) {
            reminderScheduler.scheduleForJob(savedJob)
        } else {
            reminderScheduler.cancelForJob(savedJob)
        }

        triggerBackgroundGeocoding(savedJob)
        onJobsMutated?.invoke()
        return savedId
    }

    suspend fun saveMultipleJobs(jobs: List<JobEntity>): List<Long> {
        val ids = mutableListOf<Long>()
        for (job in jobs) {
            ids.add(saveJob(job))
        }
        return ids
    }

    suspend fun updateStatus(jobId: Long, newStatus: JobStatus) {
        val job = jobDao.getJobById(jobId) ?: return
        jobDao.updateStatus(jobId, newStatus, System.currentTimeMillis())
        val updated = job.copy(status = newStatus)
        if (newStatus.isActive) {
            reminderScheduler.scheduleForJob(updated)
        } else {
            reminderScheduler.cancelForJob(updated)
        }
        onJobsMutated?.invoke()
    }

    suspend fun updateJobCrew(jobId: Long, crew: String?) {
        val cleaned = crew?.trim()?.ifBlank { null }
        jobDao.updateCrew(jobId, cleaned, System.currentTimeMillis())
        onJobsMutated?.invoke()
    }

    suspend fun updateTravelBuffer(jobId: Long, newTravelMinutes: Int): Boolean {
        val job = jobDao.getJobById(jobId) ?: return false
        val clamped = newTravelMinutes.coerceIn(5, 600)
        val newDeparture = job.startDateTime - clamped * 60_000L
        val updated = job.copy(
            travelMinutes = clamped,
            departureDateTime = newDeparture,
            updatedAt = System.currentTimeMillis()
        )
        jobDao.updateJob(updated)
        if (updated.status.isActive) {
            reminderScheduler.scheduleForJob(updated)
        }
        return true
    }

    suspend fun updateTravelBuffers(travelMinutesByJobId: Map<Long, Int>): Int {
        var updatedCount = 0
        for ((jobId, minutes) in travelMinutesByJobId) {
            if (updateTravelBuffer(jobId, minutes)) {
                updatedCount++
            }
        }
        return updatedCount
    }

    suspend fun updateJobInspectionMetadata(
        jobId: Long,
        debrisTypes: String?,
        equipmentStatus: String?,
        inspectionSummary: String?,
        inspectionPhotoPath: String?,
        inspectedAtMillis: Long = System.currentTimeMillis()
    ) {
        jobDao.updateInspectionMetadata(
            id = jobId,
            debrisTypes = debrisTypes?.trim()?.ifBlank { null },
            equipmentStatus = equipmentStatus?.trim()?.ifBlank { null },
            inspectionSummary = inspectionSummary?.trim()?.ifBlank { null },
            inspectionPhotoPath = inspectionPhotoPath?.trim()?.ifBlank { null },
            lastInspectedAt = inspectedAtMillis,
            updatedAt = inspectedAtMillis
        )
    }

    suspend fun deleteJob(jobId: Long) {
        val existing = jobDao.getJobById(jobId)
        reminderScheduler.cancelById(jobId, existing?.reminderOffsetsMinutes)
        jobDao.deleteJobById(jobId)
        onJobsMutated?.invoke()
    }

    suspend fun geocodeMissingForJob(jobId: Long) {
        val job = jobDao.getJobById(jobId) ?: return
        triggerBackgroundGeocoding(job)
    }

    fun triggerBackgroundGeocoding(job: JobEntity) {
        backgroundScope.launch(Dispatchers.IO) {
            if (job.pickupLat == null || job.pickupLng == null) {
                val pickup = geocodingService.geocode(job.pickupAddress)
                if (pickup != null) {
                    jobDao.updatePickupCoords(job.id, pickup.lat, pickup.lng)
                }
            }
            if (!job.dropoffAddress.isNullOrBlank() && (job.dropoffLat == null || job.dropoffLng == null)) {
                val dropoff = geocodingService.geocode(job.dropoffAddress)
                if (dropoff != null) {
                    jobDao.updateDropoffCoords(job.id, dropoff.lat, dropoff.lng)
                }
            }
        }
    }

    suspend fun seedSampleJobsIfFirstLaunch() {
        val settings = settingsRepository.getSettingsOnce()
        if (settings.hasSeededSamples) return
        if (jobDao.countJobs() > 0) {
            settingsRepository.markSamplesSeeded()
            return
        }

        val zone = ZoneId.systemDefault()
        val nowMillis = System.currentTimeMillis()
        val today = LocalDate.now(zone)

        // Job 1: Today — departure within ~90 minutes so the live countdown chip is immediately visible
        val job1Start = nowMillis + (135 * 60_000L)
        val job1Travel = 45

        // Job 2: Tomorrow morning 08:30
        val job2Start = ZonedDateTime.of(today.plusDays(1), LocalTime.of(8, 30), zone)
            .toInstant().toEpochMilli()

        // Job 3: Yesterday completed job
        val job3Start = ZonedDateTime.of(today.minusDays(1), LocalTime.of(9, 0), zone)
            .toInstant().toEpochMilli()

        val samples = listOf(
            JobEntity(
                title = "Paul + Ross — 3 Bed House Move",
                clientName = "Ross Bennett",
                clientPhone = "07700 900412",
                pickupAddress = "14 Green Lane, Northwood, HA6 3QU",
                dropoffAddress = "28 Sea Road, Rustington, BN16 2TW",
                startDateTime = job1Start,
                departureDateTime = job1Start - job1Travel * 60_000L,
                travelMinutes = job1Travel,
                crew = "Grzes, Paul",
                vehicles = "2x Luton",
                notes = "Piano on ground floor. Parking bay reserved outside pickup. Call 20 min before arrival.",
                status = JobStatus.PLANNED,
                pickupLat = 51.6012,
                pickupLng = -0.4227,
                dropoffLat = 50.8087,
                dropoffLng = -0.5063,
                reminderOffsetsMinutes = "60,30",
                isSample = true
            ),
            JobEntity(
                title = "Kowalski — Flat Clearance & Storage",
                clientName = "Marek Kowalski",
                clientPhone = "07700 900881",
                pickupAddress = "88 High Street, Guildford, GU1 4UT",
                dropoffAddress = "Unit 4, Reading Self Store, RG1 1LZ",
                startDateTime = job2Start,
                departureDateTime = job2Start - 50 * 60_000L,
                travelMinutes = 50,
                crew = "Grzes, Tomek",
                vehicles = "1x Luton + Tail Lift",
                notes = "2nd floor flat, no lift. Bring 15 extra wardrobe boxes and heavy blankets.",
                status = JobStatus.PLANNED,
                pickupLat = 51.2362,
                pickupLng = -0.5704,
                dropoffLat = 51.4543,
                dropoffLng = -0.9781,
                reminderOffsetsMinutes = "60,30",
                isSample = true
            ),
            JobEntity(
                title = "Office Relocation — Watford to Oxford",
                clientName = "Claire Hughes",
                clientPhone = "07700 900199",
                pickupAddress = "22 Clarendon Road, Watford, WD17 1ET",
                dropoffAddress = "5 Cornmarket Street, Oxford, OX1 1DP",
                startDateTime = job3Start,
                departureDateTime = job3Start - 60 * 60_000L,
                travelMinutes = 60,
                crew = "Grzes, Paul, Dan",
                vehicles = "2x Luton",
                notes = "18 desks + IT crates. Signed off by site manager.",
                status = JobStatus.DONE,
                pickupLat = 51.6589,
                pickupLng = -0.3961,
                dropoffLat = 51.7520,
                dropoffLng = -1.2577,
                reminderOffsetsMinutes = "60,30",
                isSample = true
            )
        )

        val ids = jobDao.insertJobs(samples)
        samples.zip(ids).forEach { (job, id) ->
            if (job.status.isActive) {
                reminderScheduler.scheduleForJob(job.copy(id = id))
            }
        }
        settingsRepository.markSamplesSeeded()
    }

    suspend fun clearSampleJobs(): Int {
        val all = jobDao.getAllJobsOnce()
        all.filter { it.isSample }.forEach { sample ->
            reminderScheduler.cancelForJob(sample)
        }
        return jobDao.deleteSampleJobs()
    }
}
