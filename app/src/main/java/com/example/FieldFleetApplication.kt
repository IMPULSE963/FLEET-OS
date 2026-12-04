package com.example

import android.app.Application
import android.content.Context
import com.example.ai.GeminiJobPhotoInspector
import com.example.ai.GeminiScheduleAnalyzer
import com.example.ai.ImageStorageHelper
import com.example.data.JobRepository
import com.example.data.PeopleRepository
import com.example.data.db.AppDatabase
import com.example.data.geocoding.GeocodingService
import com.example.data.map.OfflineTileRepository
import com.example.data.settings.SettingsRepository
import com.example.data.traffic.OptimizedRouteStore
import com.example.data.traffic.TomTomTrafficService
import com.example.data.traffic.TrafficRoutingRepository
import com.example.data.weather.RainViewerWeatherService
import com.example.reminders.HousekeepingWorker
import com.example.reminders.ReminderScheduler
import com.example.reminders.RouteArrivalAlertWorker
import com.example.util.NetworkMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import java.io.File

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: AppDatabase by lazy { AppDatabase.build(appContext) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(appContext) }
    val networkMonitor: NetworkMonitor by lazy { NetworkMonitor(appContext) }
    val geocodingService: GeocodingService by lazy {
        GeocodingService(appContext, database.geocodeCacheDao())
    }
    val reminderScheduler: ReminderScheduler by lazy { ReminderScheduler(appContext) }
    val imageStorageHelper: ImageStorageHelper by lazy { ImageStorageHelper(appContext) }
    val geminiScheduleAnalyzer: GeminiScheduleAnalyzer by lazy {
        GeminiScheduleAnalyzer(settingsRepository, networkMonitor)
    }
    val geminiJobPhotoInspector: GeminiJobPhotoInspector by lazy {
        GeminiJobPhotoInspector(settingsRepository, networkMonitor)
    }
    val tomTomTrafficService: TomTomTrafficService by lazy { TomTomTrafficService() }
    val trafficRoutingRepository: TrafficRoutingRepository by lazy {
        TrafficRoutingRepository(tomTomTrafficService, settingsRepository, networkMonitor)
    }
    val optimizedRouteStore: OptimizedRouteStore by lazy { OptimizedRouteStore(appContext) }
    val rainViewerWeatherService: RainViewerWeatherService by lazy { RainViewerWeatherService() }
    val offlineTileRepository: OfflineTileRepository by lazy {
        OfflineTileRepository(appContext, networkMonitor)
    }
    val peopleRepository: PeopleRepository by lazy {
        PeopleRepository(
            crewMemberDao = database.crewMemberDao(),
            clientProfileDao = database.clientProfileDao(),
            crewAvailabilityDayDao = database.crewAvailabilityDayDao()
        )
    }
    val jobRepository: JobRepository by lazy {
        JobRepository(
            jobDao = database.jobDao(),
            geocodingService = geocodingService,
            reminderScheduler = reminderScheduler,
            settingsRepository = settingsRepository,
            backgroundScope = applicationScope,
            onJobsMutated = {
                val snapshot = optimizedRouteStore.getSnapshotOnce()
                if (snapshot != null) {
                    val latestJobs = database.jobDao().getAllJobsOnce()
                    RouteArrivalAlertWorker.syncWithCurrentRoute(appContext, snapshot, latestJobs)
                }
            }
        )
    }
}

class FieldFleetApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)

        // Configure osmdroid user agent and persistent app-private tile cache for offline navigation
        val osmConfig = Configuration.getInstance()
        osmConfig.userAgentValue = packageName
        val osmBase = File(filesDir, "osmdroid").apply { mkdirs() }
        osmConfig.osmdroidBasePath = osmBase
        osmConfig.osmdroidTileCache = File(osmBase, "tiles").apply { mkdirs() }
        osmConfig.tileFileSystemCacheMaxBytes = 250L * 1024L * 1024L // 250 MB offline tile cache
        osmConfig.tileFileSystemCacheTrimBytes = 200L * 1024L * 1024L
        osmConfig.expirationExtendedDuration = 30L * 24L * 60L * 60L * 1000L // 30 days offline retention

        container.reminderScheduler.ensureNotificationChannel()
        HousekeepingWorker.enqueue(this)

        container.applicationScope.launch {
            container.jobRepository.seedSampleJobsIfFirstLaunch()
            container.peopleRepository.seedInitialDirectoryIfEmpty()
        }
    }
}
