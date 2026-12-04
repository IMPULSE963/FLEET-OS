package com.example.ui.people

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.JobRepository
import com.example.data.PeopleRepository
import com.example.data.db.ClientProfileEntity
import com.example.data.db.ClientType
import com.example.data.db.CrewAvailability
import com.example.data.db.CrewDayOverrideEntity
import com.example.data.db.CrewDayStatus
import com.example.data.db.CrewMemberEntity
import com.example.data.db.JobEntity
import com.example.util.ClientProfileWithHistory
import com.example.util.CrewCalendarCalculator
import com.example.util.CrewProfileWithHistory
import com.example.util.DiscoveredClientCandidate
import com.example.util.PeopleHistoryMatcher
import com.example.util.RemovalHistoryFilter
import com.example.util.RemovalHistorySummary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

enum class PeopleTab(val label: String) {
    CREW("Crew"),
    CLIENTS("Clients"),
    HISTORY("History")
}

data class PeopleUiState(
    val selectedTab: PeopleTab = PeopleTab.CREW,
    val searchQuery: String = "",
    val historyFilter: RemovalHistoryFilter = RemovalHistoryFilter.ALL,
    val crewProfiles: List<CrewProfileWithHistory> = emptyList(),
    val clientProfiles: List<ClientProfileWithHistory> = emptyList(),
    val unprofiledCrewNames: List<String> = emptyList(),
    val unprofiledClients: List<DiscoveredClientCandidate> = emptyList(),
    val historyJobs: List<JobEntity> = emptyList(),
    val allJobs: List<JobEntity> = emptyList(),
    val assignableJobs: List<JobEntity> = emptyList(),
    val allCrewMembers: List<CrewMemberEntity> = emptyList(),
    val dayOverrides: List<CrewDayOverrideEntity> = emptyList(),
    val historySummary: RemovalHistorySummary = RemovalHistorySummary(),
    val totalCrewCount: Int = 0,
    val availableCrewCount: Int = 0,
    val totalClientCount: Int = 0,
    val transientMessage: String? = null
)

class PeopleViewModel(
    private val peopleRepository: PeopleRepository,
    private val jobRepository: JobRepository
) : ViewModel() {

    private val selectedTabFlow = MutableStateFlow(PeopleTab.CREW)
    private val searchQueryFlow = MutableStateFlow("")
    private val historyFilterFlow = MutableStateFlow(RemovalHistoryFilter.ALL)
    private val messageFlow = MutableStateFlow<String?>(null)

    private val controlsFlow = combine(
        selectedTabFlow,
        searchQueryFlow,
        historyFilterFlow,
        messageFlow
    ) { tab, query, historyFilter, msg ->
        ControlsState(tab, query, historyFilter, msg)
    }

    val uiState: StateFlow<PeopleUiState> = combine(
        peopleRepository.allCrewMembers,
        peopleRepository.allClients,
        peopleRepository.allDayOverrides,
        jobRepository.allJobs,
        controlsFlow
    ) { crewMembers, clients, overrides, allJobs, controls ->
        val crewWithHistory = PeopleHistoryMatcher.buildCrewProfilesWithHistory(
            crewMembers = crewMembers,
            allJobs = allJobs,
            query = controls.query
        )
        val clientsWithHistory = PeopleHistoryMatcher.buildClientProfilesWithHistory(
            clients = clients,
            allJobs = allJobs,
            query = controls.query
        )
        val unprofiledCrew = PeopleHistoryMatcher.findUnprofiledCrewNames(crewMembers, allJobs)
        val unprofiledClients = PeopleHistoryMatcher.findUnprofiledClients(clients, allJobs)
        val historyJobs = PeopleHistoryMatcher.filterRemovalHistory(
            allJobs = allJobs,
            filter = controls.historyFilter,
            query = controls.query
        )
        val assignable = allJobs.sortedWith(
            compareByDescending<JobEntity> { it.status.isActive }
                .thenBy { it.startDateTime }
        )
        val summary = PeopleHistoryMatcher.computeHistorySummary(allJobs)

        PeopleUiState(
            selectedTab = controls.tab,
            searchQuery = controls.query,
            historyFilter = controls.historyFilter,
            crewProfiles = crewWithHistory,
            clientProfiles = clientsWithHistory,
            unprofiledCrewNames = unprofiledCrew,
            unprofiledClients = unprofiledClients,
            historyJobs = historyJobs,
            allJobs = allJobs,
            assignableJobs = assignable,
            allCrewMembers = crewMembers,
            dayOverrides = overrides,
            historySummary = summary,
            totalCrewCount = crewMembers.size,
            availableCrewCount = crewMembers.count { it.availability == CrewAvailability.AVAILABLE },
            totalClientCount = clients.size,
            transientMessage = controls.message
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PeopleUiState()
    )

    fun selectTab(tab: PeopleTab) {
        selectedTabFlow.value = tab
    }

    fun updateSearch(query: String) {
        searchQueryFlow.value = query
    }

    fun selectHistoryFilter(filter: RemovalHistoryFilter) {
        historyFilterFlow.value = filter
    }

    fun saveCrewMember(
        id: Long = 0L,
        name: String,
        role: String,
        phone: String,
        email: String,
        licenseClass: String,
        certifications: String,
        availability: CrewAvailability,
        notes: String
    ) {
        if (name.trim().isEmpty()) return
        viewModelScope.launch {
            peopleRepository.saveCrewMember(
                CrewMemberEntity(
                    id = id,
                    name = name,
                    role = role,
                    phone = phone,
                    email = email,
                    licenseClass = licenseClass,
                    certifications = certifications,
                    availability = availability,
                    notes = notes,
                    isSample = false
                )
            )
            messageFlow.value = if (id == 0L) "Added crew member '${name.trim()}'." else "Updated '${name.trim()}'."
        }
    }

    fun quickAddCrewFromJobName(name: String) {
        saveCrewMember(
            name = name,
            role = "Field Mover",
            phone = "",
            email = "",
            licenseClass = "Cat B (3.5t Luton)",
            certifications = "",
            availability = CrewAvailability.AVAILABLE,
            notes = "Created from existing job assignment."
        )
    }

    fun updateCrewAvailability(crewId: Long, availability: CrewAvailability) {
        viewModelScope.launch {
            peopleRepository.updateCrewAvailability(crewId, availability)
        }
    }

    fun setCrewDayOverride(
        crewMemberId: Long,
        date: LocalDate,
        status: CrewDayStatus,
        note: String? = null
    ) {
        viewModelScope.launch {
            peopleRepository.setCrewDayOverride(crewMemberId, date, status, note)
            messageFlow.value = "Updated calendar for ${date.dayOfMonth}/${date.monthValue}: ${status.displayName}."
        }
    }

    fun clearCrewDayOverride(crewMemberId: Long, date: LocalDate) {
        viewModelScope.launch {
            peopleRepository.clearCrewDayOverride(crewMemberId, date)
            messageFlow.value = "Reset ${date.dayOfMonth}/${date.monthValue} to automatic schedule."
        }
    }

    fun assignCrewToJob(job: JobEntity, selectedCrewNames: List<String>) {
        viewModelScope.launch {
            val formatted = CrewCalendarCalculator.formatAssignedCrewNames(selectedCrewNames)
            jobRepository.updateJobCrew(job.id, formatted)
            val count = selectedCrewNames.distinctBy { it.trim().lowercase() }.count { it.isNotBlank() }
            messageFlow.value = if (count == 0) {
                "Cleared crew assignment for '${job.title}'."
            } else {
                "Assigned $count crew member${if (count == 1) "" else "s"} to '${job.title}'."
            }
        }
    }

    fun deleteCrewMember(member: CrewMemberEntity) {
        viewModelScope.launch {
            peopleRepository.deleteCrewMember(member.id)
            messageFlow.value = "Removed crew profile '${member.name}'."
        }
    }

    fun saveClientProfile(
        id: Long = 0L,
        name: String,
        companyName: String,
        phone: String,
        email: String,
        primaryAddress: String,
        accessNotes: String,
        clientType: ClientType,
        notes: String
    ) {
        if (name.trim().isEmpty()) return
        viewModelScope.launch {
            peopleRepository.saveClientProfile(
                ClientProfileEntity(
                    id = id,
                    name = name,
                    companyName = companyName,
                    phone = phone,
                    email = email,
                    primaryAddress = primaryAddress,
                    accessNotes = accessNotes,
                    clientType = clientType,
                    notes = notes,
                    isSample = false
                )
            )
            messageFlow.value = if (id == 0L) "Added client '${name.trim()}'." else "Updated '${name.trim()}'."
        }
    }

    fun quickAddClientFromJob(candidate: DiscoveredClientCandidate) {
        saveClientProfile(
            name = candidate.name,
            companyName = "",
            phone = candidate.phone.orEmpty(),
            email = "",
            primaryAddress = candidate.address.orEmpty(),
            accessNotes = "",
            clientType = if (candidate.moveCount >= 2) ClientType.VIP_REPEAT else ClientType.RESIDENTIAL,
            notes = "Imported from removal history (${candidate.moveCount} move${if (candidate.moveCount == 1) "" else "s"})."
        )
    }

    fun deleteClientProfile(client: ClientProfileEntity) {
        viewModelScope.launch {
            peopleRepository.deleteClientProfile(client.id)
            messageFlow.value = "Removed client '${client.name}'."
        }
    }

    fun consumeMessage() {
        messageFlow.value = null
    }

    private data class ControlsState(
        val tab: PeopleTab,
        val query: String,
        val historyFilter: RemovalHistoryFilter,
        val message: String?
    )

    companion object {
        fun factory(
            peopleRepository: PeopleRepository,
            jobRepository: JobRepository
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                PeopleViewModel(peopleRepository, jobRepository) as T
        }
    }
}
