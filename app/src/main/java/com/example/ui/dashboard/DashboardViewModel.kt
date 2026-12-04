package com.example.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.JobRepository
import com.example.data.db.JobEntity
import com.example.data.db.JobStatus
import com.example.util.DateTimeUtils
import com.example.util.DispatchAnalyticsCalculator
import com.example.util.DispatchOperationalInsights
import com.example.util.NetworkMonitor
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DashboardUiState(
    val searchQuery: String = "",
    val selectedStatusFilter: JobStatus? = null,
    val todayJobs: List<JobEntity> = emptyList(),
    val upcomingJobs: List<JobEntity> = emptyList(),
    val doneJobs: List<JobEntity> = emptyList(),
    val totalJobCount: Int = 0,
    val insights: DispatchOperationalInsights = DispatchOperationalInsights(),
    val nowMillis: Long = System.currentTimeMillis(),
    val isOnline: Boolean = true
) {
    val hasAnyVisibleJobs: Boolean
        get() = todayJobs.isNotEmpty() || upcomingJobs.isNotEmpty() || doneJobs.isNotEmpty()
}

class DashboardViewModel(
    private val jobRepository: JobRepository,
    networkMonitor: NetworkMonitor
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val statusFilter = MutableStateFlow<JobStatus?>(null)

    private val tickerFlow = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(30_000L)
        }
    }

    val uiState: StateFlow<DashboardUiState> = combine(
        jobRepository.allJobs,
        searchQuery,
        statusFilter,
        tickerFlow,
        networkMonitor.isOnline
    ) { allJobs, query, filter, nowMillis, isOnline ->
        val trimmedQuery = query.trim().lowercase()
        val filtered = allJobs.filter { job ->
            val matchesStatus = filter == null || job.status == filter
            val matchesQuery = trimmedQuery.isEmpty() || listOfNotNull(
                job.title,
                job.clientName,
                job.clientPhone,
                job.pickupAddress,
                job.dropoffAddress,
                job.crew,
                job.vehicles,
                job.notes
            ).any { it.lowercase().contains(trimmedQuery) }
            matchesStatus && matchesQuery
        }

        val today = mutableListOf<JobEntity>()
        val upcoming = mutableListOf<JobEntity>()
        val done = mutableListOf<JobEntity>()

        val todayDate = DateTimeUtils.toLocalDate(nowMillis)
        filtered.forEach { job ->
            when {
                job.status == JobStatus.DONE || job.status == JobStatus.CANCELLED -> done.add(job)
                DateTimeUtils.toLocalDate(job.startDateTime) <= todayDate -> today.add(job)
                else -> upcoming.add(job)
            }
        }

        val insights = DispatchAnalyticsCalculator.compute(
            allJobs = allJobs,
            nowMillis = nowMillis
        )

        DashboardUiState(
            searchQuery = query,
            selectedStatusFilter = filter,
            todayJobs = today.sortedBy { it.startDateTime },
            upcomingJobs = upcoming.sortedBy { it.startDateTime },
            doneJobs = done.sortedByDescending { it.startDateTime },
            totalJobCount = allJobs.size,
            insights = insights,
            nowMillis = nowMillis,
            isOnline = isOnline
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DashboardUiState()
    )

    fun onSearchQueryChanged(query: String) {
        searchQuery.value = query
    }

    fun onStatusFilterSelected(status: JobStatus?) {
        statusFilter.value = status
    }

    fun updateJobStatus(jobId: Long, newStatus: JobStatus) {
        viewModelScope.launch {
            jobRepository.updateStatus(jobId, newStatus)
        }
    }

    companion object {
        fun factory(
            jobRepository: JobRepository,
            networkMonitor: NetworkMonitor
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                DashboardViewModel(jobRepository, networkMonitor) as T
        }
    }
}
