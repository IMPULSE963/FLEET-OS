package com.example.util

import com.example.data.db.ClientProfileEntity
import com.example.data.db.CrewMemberEntity
import com.example.data.db.JobEntity
import com.example.data.db.JobStatus

enum class RemovalHistoryFilter(val label: String) {
    ALL("All Moves"),
    COMPLETED("Completed"),
    CANCELLED("Cancelled")
}

data class CrewProfileWithHistory(
    val member: CrewMemberEntity,
    val jobs: List<JobEntity>
) {
    val totalMoves: Int get() = jobs.size
    val completedMoves: Int get() = jobs.count { it.status == JobStatus.DONE }
    val activeMoves: Int get() = jobs.count { it.status.isActive }
    val cancelledMoves: Int get() = jobs.count { it.status == JobStatus.CANCELLED }
    val lastMoveMillis: Long? get() = jobs.maxOfOrNull { it.startDateTime }
}

data class ClientProfileWithHistory(
    val client: ClientProfileEntity,
    val jobs: List<JobEntity>
) {
    val totalMoves: Int get() = jobs.size
    val completedMoves: Int get() = jobs.count { it.status == JobStatus.DONE }
    val activeMoves: Int get() = jobs.count { it.status.isActive }
    val lastMoveMillis: Long? get() = jobs.maxOfOrNull { it.startDateTime }
}

data class DiscoveredClientCandidate(
    val name: String,
    val phone: String?,
    val address: String?,
    val moveCount: Int
)

data class RemovalHistorySummary(
    val completedCount: Int = 0,
    val activeCount: Int = 0,
    val cancelledCount: Int = 0,
    val uniqueClientsCount: Int = 0
)

/**
 * Pure Kotlin matching and analytics helper linking Crew Profiles and Client Profiles
 * with Room [JobEntity] removal history records.
 */
object PeopleHistoryMatcher {

    private val crewSplitRegex = Regex("[,+/&;|]+")

    fun parseCrewTokens(crewField: String?): List<String> {
        if (crewField.isNullOrBlank()) return emptyList()
        return crewField
            .split(crewSplitRegex)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
    }

    fun normalizePhoneDigits(phone: String?): String =
        phone.orEmpty().filter { it.isDigit() }

    fun crewMatchesJob(memberName: String, job: JobEntity): Boolean {
        val target = memberName.trim().lowercase()
        if (target.isEmpty()) return false
        val targetFirst = target.substringBefore(" ")
        val tokens = parseCrewTokens(job.crew)
        return tokens.any { token ->
            val lower = token.lowercase()
            lower == target ||
                (targetFirst.length >= 2 && lower == targetFirst) ||
                (lower.length >= 2 && lower == target.substringBefore(" "))
        }
    }

    fun clientMatchesJob(client: ClientProfileEntity, job: JobEntity): Boolean {
        val clientNameNorm = client.name.trim().lowercase()
        val jobClientNorm = job.clientName?.trim()?.lowercase().orEmpty()
        if (clientNameNorm.isNotEmpty() && jobClientNorm.isNotEmpty() && clientNameNorm == jobClientNorm) {
            return true
        }

        val clientDigits = normalizePhoneDigits(client.phone)
        val jobDigits = normalizePhoneDigits(job.clientPhone)
        if (clientDigits.length >= 7 && jobDigits.length >= 7 && clientDigits == jobDigits) {
            return true
        }

        return false
    }

    fun buildCrewProfilesWithHistory(
        crewMembers: List<CrewMemberEntity>,
        allJobs: List<JobEntity>,
        query: String = ""
    ): List<CrewProfileWithHistory> {
        val q = query.trim().lowercase()
        return crewMembers
            .map { member ->
                val matchedJobs = allJobs
                    .filter { crewMatchesJob(member.name, it) }
                    .sortedByDescending { it.startDateTime }
                CrewProfileWithHistory(member = member, jobs = matchedJobs)
            }
            .filter { item ->
                if (q.isEmpty()) true
                else {
                    item.member.name.lowercase().contains(q) ||
                        item.member.role.lowercase().contains(q) ||
                        item.member.phone.orEmpty().lowercase().contains(q) ||
                        item.member.licenseClass.orEmpty().lowercase().contains(q) ||
                        item.member.certifications.orEmpty().lowercase().contains(q)
                }
            }
    }

    fun buildClientProfilesWithHistory(
        clients: List<ClientProfileEntity>,
        allJobs: List<JobEntity>,
        query: String = ""
    ): List<ClientProfileWithHistory> {
        val q = query.trim().lowercase()
        return clients
            .map { client ->
                val matchedJobs = allJobs
                    .filter { clientMatchesJob(client, it) }
                    .sortedByDescending { it.startDateTime }
                ClientProfileWithHistory(client = client, jobs = matchedJobs)
            }
            .filter { item ->
                if (q.isEmpty()) true
                else {
                    item.client.name.lowercase().contains(q) ||
                        item.client.companyName.orEmpty().lowercase().contains(q) ||
                        item.client.phone.orEmpty().lowercase().contains(q) ||
                        item.client.primaryAddress.orEmpty().lowercase().contains(q) ||
                        item.client.email.orEmpty().lowercase().contains(q)
                }
            }
    }

    /**
     * Finds crew names mentioned in existing jobs that don't yet have a saved [CrewMemberEntity].
     */
    fun findUnprofiledCrewNames(
        crewMembers: List<CrewMemberEntity>,
        allJobs: List<JobEntity>
    ): List<String> {
        val existingKeys = crewMembers.flatMap { member ->
            val full = member.name.trim().lowercase()
            val first = full.substringBefore(" ")
            listOf(full, first)
        }.filter { it.isNotEmpty() }.toSet()

        val seen = linkedMapOf<String, String>()
        allJobs.forEach { job ->
            parseCrewTokens(job.crew).forEach { token ->
                val key = token.lowercase()
                if (key !in existingKeys && key !in seen) {
                    seen[key] = token
                }
            }
        }
        return seen.values.toList()
    }

    /**
     * Finds clients referenced in existing jobs that don't yet have a saved [ClientProfileEntity].
     */
    fun findUnprofiledClients(
        clients: List<ClientProfileEntity>,
        allJobs: List<JobEntity>
    ): List<DiscoveredClientCandidate> {
        val grouped = linkedMapOf<String, MutableList<JobEntity>>()
        for (job in allJobs) {
            val rawName = job.clientName?.trim().orEmpty()
            if (rawName.isEmpty()) continue
            val alreadyProfiled = clients.any { clientMatchesJob(it, job) }
            if (alreadyProfiled) continue
            grouped.getOrPut(rawName.lowercase()) { mutableListOf() }.add(job)
        }

        return grouped.values.map { jobs ->
            val newest = jobs.maxBy { it.startDateTime }
            DiscoveredClientCandidate(
                name = newest.clientName!!.trim(),
                phone = jobs.firstNotNullOfOrNull { it.clientPhone?.trim()?.ifBlank { null } },
                address = newest.pickupAddress,
                moveCount = jobs.size
            )
        }
    }

    fun filterRemovalHistory(
        allJobs: List<JobEntity>,
        filter: RemovalHistoryFilter,
        query: String = ""
    ): List<JobEntity> {
        val q = query.trim().lowercase()
        return allJobs
            .filter { job ->
                when (filter) {
                    RemovalHistoryFilter.ALL -> true
                    RemovalHistoryFilter.COMPLETED -> job.status == JobStatus.DONE
                    RemovalHistoryFilter.CANCELLED -> job.status == JobStatus.CANCELLED
                }
            }
            .filter { job ->
                if (q.isEmpty()) true
                else {
                    job.title.lowercase().contains(q) ||
                        job.clientName.orEmpty().lowercase().contains(q) ||
                        job.crew.orEmpty().lowercase().contains(q) ||
                        job.pickupAddress.lowercase().contains(q) ||
                        job.dropoffAddress.orEmpty().lowercase().contains(q) ||
                        job.vehicles.orEmpty().lowercase().contains(q) ||
                        job.debrisTypes.orEmpty().lowercase().contains(q)
                }
            }
            .sortedByDescending { it.startDateTime }
    }

    fun computeHistorySummary(allJobs: List<JobEntity>): RemovalHistorySummary {
        val uniqueClients = allJobs
            .mapNotNull { it.clientName?.trim()?.lowercase()?.ifBlank { null } }
            .toSet()
            .size
        return RemovalHistorySummary(
            completedCount = allJobs.count { it.status == JobStatus.DONE },
            activeCount = allJobs.count { it.status.isActive },
            cancelledCount = allJobs.count { it.status == JobStatus.CANCELLED },
            uniqueClientsCount = uniqueClients
        )
    }

    /**
     * Toggles [memberName] cleanly inside a comma-separated Job `crew` text field.
     */
    fun toggleCrewMemberInField(currentCrewField: String, memberName: String): String {
        val target = memberName.trim()
        if (target.isEmpty()) return currentCrewField
        val tokens = parseCrewTokens(currentCrewField).toMutableList()
        val existingIndex = tokens.indexOfFirst { it.equals(target, ignoreCase = true) }
        if (existingIndex >= 0) {
            tokens.removeAt(existingIndex)
        } else {
            tokens.add(target)
        }
        return tokens.joinToString(", ")
    }
}
