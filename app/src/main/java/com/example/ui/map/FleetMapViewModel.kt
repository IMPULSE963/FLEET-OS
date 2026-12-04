package com.example.ui.map

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.JobRepository
import com.example.data.db.JobEntity
import com.example.data.map.OfflineCacheStats
import com.example.data.map.OfflineDetailPreset
import com.example.data.map.OfflineDownloadProgress
import com.example.data.map.OfflineDownloadResult
import com.example.data.map.OfflineMapBounds
import com.example.data.map.OfflineMapRegion
import com.example.data.map.OfflineTileMath
import com.example.data.map.OfflineTileRepository
import com.example.data.settings.SettingsRepository
import com.example.data.traffic.OptimizedRouteStore
import com.example.data.traffic.TrafficRoutingRepository
import com.example.data.weather.RainViewerWeatherService
import com.example.data.weather.WeatherRadarMetadata
import com.example.reminders.RouteArrivalAlertCalculator
import com.example.reminders.RouteArrivalAlertWorker
import com.example.util.DateTimeUtils
import com.example.util.NetworkMonitor
import com.example.util.OptimizedRouteResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class MapDateFilter(val label: String) {
    TODAY("Today"),
    THIS_WEEK("This Week"),
    ALL("All")
}

data class SelectedMapPin(
    val job: JobEntity,
    val isDropoff: Boolean
)

data class FleetMapUiState(
    val filter: MapDateFilter = MapDateFilter.ALL,
    val filteredJobs: List<JobEntity> = emptyList(),
    val optimizedRoute: OptimizedRouteResult? = null,
    val isOptimizing: Boolean = false,
    val isApplyingBuffers: Boolean = false,
    val hasTomTomKey: Boolean = false,
    val isOnline: Boolean = true,
    val isWeatherOverlayEnabled: Boolean = false,
    val isWeatherLoading: Boolean = false,
    val weatherRadarMetadata: WeatherRadarMetadata? = null,
    val weatherOpacity: Float = 0.65f,
    val weatherError: String? = null,
    val nextArrivalAlertSummary: String? = null,
    val offlineRegions: List<OfflineMapRegion> = emptyList(),
    val offlineCacheStats: OfflineCacheStats = OfflineCacheStats(),
    val offlineDownloadProgress: OfflineDownloadProgress = OfflineDownloadProgress(),
    val forceOfflineMapMode: Boolean = false,
    val showOfflineRegionOutlines: Boolean = true,
    val transientMessage: String? = null
) {
    val geocodedJobs: List<JobEntity>
        get() = filteredJobs.filter {
            (it.pickupLat != null && it.pickupLng != null) ||
                (it.dropoffLat != null && it.dropoffLng != null)
        }

    val isRouteOptimized: Boolean
        get() = optimizedRoute != null && optimizedRoute.orderedStops.isNotEmpty()

    val effectiveUseDataConnection: Boolean
        get() = isOnline && !forceOfflineMapMode
}

private data class MapTransientState(
    val optimizedRoute: OptimizedRouteResult? = null,
    val isOptimizing: Boolean = false,
    val isApplyingBuffers: Boolean = false,
    val isWeatherOverlayEnabled: Boolean = false,
    val isWeatherLoading: Boolean = false,
    val weatherRadarMetadata: WeatherRadarMetadata? = null,
    val weatherFetchedAtMillis: Long = 0L,
    val weatherOpacity: Float = 0.65f,
    val weatherError: String? = null,
    val forceOfflineMapMode: Boolean = false,
    val showOfflineRegionOutlines: Boolean = true,
    val message: String? = null
)

class FleetMapViewModel(
    private val appContext: Context,
    private val jobRepository: JobRepository,
    private val trafficRoutingRepository: TrafficRoutingRepository,
    private val optimizedRouteStore: OptimizedRouteStore,
    private val weatherService: RainViewerWeatherService,
    private val offlineTileRepository: OfflineTileRepository,
    settingsRepository: SettingsRepository,
    private val networkMonitor: NetworkMonitor
) : ViewModel() {

    private val filterFlow = MutableStateFlow(MapDateFilter.ALL)
    private val transientFlow = MutableStateFlow(MapTransientState())

    private val baseMapStateFlow = combine(
        jobRepository.allJobs,
        filterFlow,
        transientFlow,
        settingsRepository.settingsFlow,
        networkMonitor.isOnline
    ) { jobs, filter, transient, settings, isOnline ->
        val now = System.currentTimeMillis()
        val matching = when (filter) {
            MapDateFilter.TODAY -> jobs.filter { DateTimeUtils.isToday(it.startDateTime, now) }
            MapDateFilter.THIS_WEEK -> jobs.filter { DateTimeUtils.isWithinNextDays(it.startDateTime, 7, now) }
            MapDateFilter.ALL -> jobs
        }

        FleetMapUiState(
            filter = filter,
            filteredJobs = matching,
            optimizedRoute = if (filter == MapDateFilter.TODAY) transient.optimizedRoute else null,
            isOptimizing = transient.isOptimizing,
            isApplyingBuffers = transient.isApplyingBuffers,
            hasTomTomKey = settings.tomTomApiKey.isNotBlank(),
            isOnline = isOnline,
            isWeatherOverlayEnabled = transient.isWeatherOverlayEnabled,
            isWeatherLoading = transient.isWeatherLoading,
            weatherRadarMetadata = transient.weatherRadarMetadata,
            weatherOpacity = transient.weatherOpacity,
            weatherError = transient.weatherError,
            forceOfflineMapMode = transient.forceOfflineMapMode,
            showOfflineRegionOutlines = transient.showOfflineRegionOutlines,
            transientMessage = transient.message
        ) to jobs
    }

    private val offlineBundleFlow = combine(
        offlineTileRepository.regionsFlow,
        offlineTileRepository.cacheStats,
        offlineTileRepository.downloadProgress
    ) { regions, stats, progress ->
        Triple(regions, stats, progress)
    }

    val uiState: StateFlow<FleetMapUiState> = combine(
        baseMapStateFlow,
        optimizedRouteStore.snapshotFlow,
        offlineBundleFlow
    ) { (baseState, allJobs), snapshot, (regions, stats, progress) ->
        val alertSummary = if (baseState.isRouteOptimized && snapshot != null) {
            val decision = RouteArrivalAlertCalculator.evaluateNextAlert(
                snapshot = snapshot,
                liveJobs = allJobs,
                nowMillis = System.currentTimeMillis()
            )
            RouteArrivalAlertCalculator.formatArmedSummary(decision)
        } else {
            null
        }
        baseState.copy(
            nextArrivalAlertSummary = alertSummary,
            offlineRegions = regions,
            offlineCacheStats = stats,
            offlineDownloadProgress = progress
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = FleetMapUiState()
    )

    fun selectFilter(filter: MapDateFilter) {
        filterFlow.value = filter
        if (filter != MapDateFilter.TODAY) {
            transientFlow.update { it.copy(optimizedRoute = null, isOptimizing = false) }
        }
    }

    fun toggleWeatherOverlay() {
        val current = transientFlow.value
        if (current.isWeatherOverlayEnabled) {
            transientFlow.update {
                it.copy(
                    isWeatherOverlayEnabled = false,
                    isWeatherLoading = false,
                    weatherError = null
                )
            }
            return
        }

        val isFresh = current.weatherRadarMetadata != null &&
            (System.currentTimeMillis() - current.weatherFetchedAtMillis) < RADAR_CACHE_TTL_MS

        if (isFresh) {
            transientFlow.update {
                it.copy(
                    isWeatherOverlayEnabled = true,
                    weatherError = null
                )
            }
            return
        }

        if (!networkMonitor.isOnlineNow()) {
            transientFlow.update {
                it.copy(
                    isWeatherOverlayEnabled = false,
                    message = "Connect to the internet to load live precipitation radar."
                )
            }
            return
        }

        transientFlow.update {
            it.copy(
                isWeatherOverlayEnabled = true,
                isWeatherLoading = true,
                weatherError = null
            )
        }
        fetchWeatherRadarInternal()
    }

    fun refreshWeatherRadar() {
        if (!networkMonitor.isOnlineNow()) {
            transientFlow.update {
                it.copy(message = "Offline — cannot refresh precipitation radar.")
            }
            return
        }
        transientFlow.update {
            it.copy(
                isWeatherOverlayEnabled = true,
                isWeatherLoading = true,
                weatherError = null
            )
        }
        fetchWeatherRadarInternal()
    }

    fun cycleWeatherOpacity() {
        val next = when {
            transientFlow.value.weatherOpacity < 0.55f -> 0.65f
            transientFlow.value.weatherOpacity < 0.75f -> 0.85f
            else -> 0.45f
        }
        transientFlow.update { it.copy(weatherOpacity = next) }
    }

    private fun fetchWeatherRadarInternal() {
        viewModelScope.launch {
            val result = weatherService.fetchLatestRadar()
            result.fold(
                onSuccess = { metadata ->
                    transientFlow.update {
                        it.copy(
                            isWeatherLoading = false,
                            weatherRadarMetadata = metadata,
                            weatherFetchedAtMillis = System.currentTimeMillis(),
                            weatherError = null
                        )
                    }
                },
                onFailure = { err ->
                    val reason = err.message ?: "Could not load precipitation radar."
                    transientFlow.update {
                        it.copy(
                            isWeatherLoading = false,
                            isWeatherOverlayEnabled = it.weatherRadarMetadata != null,
                            weatherError = reason,
                            message = reason
                        )
                    }
                }
            )
        }
    }

    fun optimizeTodayRoute(startLat: Double?, startLng: Double?) {
        filterFlow.value = MapDateFilter.TODAY
        transientFlow.update { it.copy(isOptimizing = true, message = null) }

        viewModelScope.launch {
            val nowMillis = System.currentTimeMillis()
            val latestJobs = jobRepository.allJobs.first()
            val result = trafficRoutingRepository.optimizeTodayRoute(
                allJobs = latestJobs,
                nowMillis = nowMillis,
                startLat = startLat,
                startLng = startLng
            )
            if (result.orderedStops.isEmpty()) {
                optimizedRouteStore.clearSnapshot()
                RouteArrivalAlertWorker.cancel(appContext)
                transientFlow.update {
                    it.copy(
                        isOptimizing = false,
                        optimizedRoute = null,
                        message = "No geocoded jobs scheduled for today to optimize."
                    )
                }
            } else {
                val snapshot = RouteArrivalAlertCalculator.buildSnapshot(result, nowMillis)
                optimizedRouteStore.saveSnapshot(snapshot)
                val decision = RouteArrivalAlertWorker.syncWithCurrentRoute(
                    context = appContext,
                    snapshot = snapshot,
                    liveJobs = latestJobs,
                    nowMillis = nowMillis
                )
                val alertBanner = RouteArrivalAlertCalculator.formatArmedSummary(decision)
                transientFlow.update {
                    it.copy(
                        isOptimizing = false,
                        optimizedRoute = result,
                        message = alertBanner
                    )
                }
            }
        }
    }

    fun applyTrafficBuffersToTodayJobs() {
        val route = transientFlow.value.optimizedRoute ?: return
        val updates = route.orderedStops.mapNotNull { stop ->
            val rec = stop.recommendedTravelMinutes ?: return@mapNotNull null
            stop.job.id to rec
        }.toMap()

        if (updates.isEmpty()) {
            transientFlow.update {
                it.copy(message = "Add a TomTom API key in Settings to compute live traffic buffers.")
            }
            return
        }

        transientFlow.update { it.copy(isApplyingBuffers = true) }
        viewModelScope.launch {
            val count = jobRepository.updateTravelBuffers(updates)
            transientFlow.update {
                it.copy(
                    isApplyingBuffers = false,
                    message = "Updated travel buffers & rescheduled departure alarms for $count job(s)."
                )
            }
        }
    }

    fun clearOptimizedRoute() {
        transientFlow.update { it.copy(optimizedRoute = null, isOptimizing = false) }
        viewModelScope.launch {
            optimizedRouteStore.clearSnapshot()
            RouteArrivalAlertWorker.cancel(appContext)
        }
    }

    fun refreshOfflineCacheStats() {
        offlineTileRepository.refreshCacheStats()
    }

    fun toggleForceOfflineMapMode() {
        val next = !transientFlow.value.forceOfflineMapMode
        transientFlow.update {
            it.copy(
                forceOfflineMapMode = next,
                message = if (next) {
                    "Offline-only map mode enabled — using cached tiles."
                } else {
                    "Live map tile loading restored."
                }
            )
        }
    }

    fun toggleOfflineRegionOutlines() {
        transientFlow.update { it.copy(showOfflineRegionOutlines = !it.showOfflineRegionOutlines) }
    }

    fun downloadOfflineRegion(
        name: String,
        bounds: OfflineMapBounds,
        preset: OfflineDetailPreset
    ) {
        viewModelScope.launch {
            val result = offlineTileRepository.downloadRegion(
                name = name,
                bounds = bounds,
                minZoom = preset.minZoom,
                maxZoom = preset.maxZoom
            )
            val feedback = when (result) {
                is OfflineDownloadResult.Success -> {
                    val sizeLabel = OfflineTileMath.formatStorageSize(result.region.estimatedSizeBytes)
                    val failedSuffix = if (result.failedTiles > 0) " (${result.failedTiles} skipped)" else ""
                    "Cached '${result.region.name}' (${result.region.tileCount} tiles • $sizeLabel)$failedSuffix."
                }
                OfflineDownloadResult.Cancelled -> "Offline map download cancelled."
                is OfflineDownloadResult.Error -> result.message
            }
            transientFlow.update { it.copy(message = feedback) }
        }
    }

    fun cancelOfflineDownload() {
        offlineTileRepository.cancelDownload()
        transientFlow.update { it.copy(message = "Offline map download cancelled.") }
    }

    fun deleteOfflineRegion(region: OfflineMapRegion) {
        viewModelScope.launch {
            val deleted = offlineTileRepository.deleteRegion(region.id)
            if (deleted) {
                transientFlow.update {
                    it.copy(message = "Removed offline region '${region.name}'.")
                }
            }
        }
    }

    fun clearAllOfflineCache() {
        viewModelScope.launch {
            offlineTileRepository.clearAllCache()
            transientFlow.update {
                it.copy(message = "Cleared all cached offline map tiles.")
            }
        }
    }

    fun consumeMessage() {
        transientFlow.update { it.copy(message = null) }
    }

    companion object {
        private const val RADAR_CACHE_TTL_MS = 5 * 60 * 1000L

        fun factory(
            appContext: Context,
            jobRepository: JobRepository,
            trafficRoutingRepository: TrafficRoutingRepository,
            optimizedRouteStore: OptimizedRouteStore,
            weatherService: RainViewerWeatherService,
            offlineTileRepository: OfflineTileRepository,
            settingsRepository: SettingsRepository,
            networkMonitor: NetworkMonitor
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                FleetMapViewModel(
                    appContext = appContext.applicationContext,
                    jobRepository = jobRepository,
                    trafficRoutingRepository = trafficRoutingRepository,
                    optimizedRouteStore = optimizedRouteStore,
                    weatherService = weatherService,
                    offlineTileRepository = offlineTileRepository,
                    settingsRepository = settingsRepository,
                    networkMonitor = networkMonitor
                ) as T
        }
    }
}
