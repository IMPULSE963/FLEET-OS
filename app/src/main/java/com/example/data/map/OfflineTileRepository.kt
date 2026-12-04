package com.example.data.map

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.util.NetworkMonitor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.modules.SqlTileWriter
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.MapTileIndex
import java.io.ByteArrayInputStream
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

private val Context.offlineMapRegionsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "offline_map_regions_store"
)

data class OfflineDownloadProgress(
    val isDownloading: Boolean = false,
    val regionName: String = "",
    val completedTiles: Int = 0,
    val downloadedTiles: Int = 0,
    val skippedCachedTiles: Int = 0,
    val failedTiles: Int = 0,
    val totalTiles: Int = 0,
    val bytesWritten: Long = 0L
) {
    val progressFraction: Float
        get() = if (totalTiles <= 0) 0f else (completedTiles.toFloat() / totalTiles.toFloat()).coerceIn(0f, 1f)

    val progressPercent: Int
        get() = (progressFraction * 100f).toInt().coerceIn(0, 100)
}

data class OfflineCacheStats(
    val cachedTileCount: Long = 0L,
    val cacheSizeBytes: Long = 0L,
    val maxCacheBytes: Long = DEFAULT_MAX_CACHE_BYTES
) {
    val usageFraction: Float
        get() = if (maxCacheBytes <= 0L) 0f else (cacheSizeBytes.toFloat() / maxCacheBytes.toFloat()).coerceIn(0f, 1f)

    companion object {
        const val DEFAULT_MAX_CACHE_BYTES = 250L * 1024L * 1024L
    }
}

sealed interface OfflineDownloadResult {
    data class Success(
        val region: OfflineMapRegion,
        val downloadedTiles: Int,
        val skippedCachedTiles: Int,
        val failedTiles: Int
    ) : OfflineDownloadResult

    data object Cancelled : OfflineDownloadResult
    data class Error(val message: String) : OfflineDownloadResult
}

/**
 * Manages persistent offline osmdroid map tile caching in app-private storage (`filesDir/osmdroid`)
 * via osmdroid's native [SqlTileWriter], alongside saved region metadata in DataStore.
 */
class OfflineTileRepository(
    context: Context,
    private val networkMonitor: NetworkMonitor,
    private val tileSource: OnlineTileSourceBase = TileSourceFactory.MAPNIK
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _downloadProgress = MutableStateFlow(OfflineDownloadProgress())
    val downloadProgress: StateFlow<OfflineDownloadProgress> = _downloadProgress.asStateFlow()

    private val _cacheStats = MutableStateFlow(OfflineCacheStats())
    val cacheStats: StateFlow<OfflineCacheStats> = _cacheStats.asStateFlow()

    @Volatile
    private var activeDownloadJob: Job? = null

    val regionsFlow: Flow<List<OfflineMapRegion>> = appContext.offlineMapRegionsDataStore.data.map { prefs ->
        val raw = prefs[KEY_REGIONS_JSON] ?: return@map emptyList()
        runCatching { json.decodeFromString<List<OfflineMapRegion>>(raw) }
            .getOrDefault(emptyList())
            .sortedByDescending { it.downloadedAtMillis }
    }

    init {
        refreshCacheStats()
    }

    fun refreshCacheStats() {
        scope.launch {
            val stats = readCacheStatsSync()
            _cacheStats.value = stats
        }
    }

    /**
     * Downloads all missing tiles for [bounds] across [minZoom]..[maxZoom] directly into
     * osmdroid's SQLite tile cache so [org.osmdroid.views.MapView] serves them offline.
     */
    suspend fun downloadRegion(
        name: String,
        bounds: OfflineMapBounds,
        minZoom: Int,
        maxZoom: Int
    ): OfflineDownloadResult {
        if (!networkMonitor.isOnlineNow()) {
            return OfflineDownloadResult.Error("Connect to mobile data or Wi-Fi to download an offline map region.")
        }

        val normalizedBounds = bounds.normalized()
        val totalCount = OfflineTileMath.countTiles(normalizedBounds, minZoom, maxZoom)
        if (totalCount <= 0) {
            return OfflineDownloadResult.Error("Select a valid map area to download.")
        }
        if (totalCount > OfflineTileMath.MAX_TILES_PER_REGION) {
            return OfflineDownloadResult.Error(
                "Area requires $totalCount tiles (limit ${OfflineTileMath.MAX_TILES_PER_REGION}). Zoom in or pick Overview detail."
            )
        }

        // Cancel any previous in-flight download before starting a new one
        activeDownloadJob?.cancel()

        val cleanName = name.trim().ifBlank { "Field Sector" }
        val tiles = OfflineTileMath.enumerateTiles(normalizedBounds, minZoom, maxZoom)

        val deferredResult = scope.async {
            executeDownload(
                regionName = cleanName,
                bounds = normalizedBounds,
                minZoom = minZoom,
                maxZoom = maxZoom,
                tiles = tiles
            )
        }
        activeDownloadJob = deferredResult

        return try {
            deferredResult.await()
        } catch (_: CancellationException) {
            _downloadProgress.value = OfflineDownloadProgress()
            refreshCacheStats()
            OfflineDownloadResult.Cancelled
        } finally {
            if (activeDownloadJob === deferredResult) {
                activeDownloadJob = null
            }
        }
    }

    fun cancelDownload() {
        activeDownloadJob?.cancel()
        activeDownloadJob = null
        _downloadProgress.value = OfflineDownloadProgress()
        refreshCacheStats()
    }

    suspend fun deleteRegion(regionId: String): Boolean = withContext(Dispatchers.IO) {
        val current = regionsFlow.first()
        val target = current.firstOrNull { it.id == regionId } ?: return@withContext false
        val remaining = current.filterNot { it.id == regionId }

        // Remove region metadata first so UI reflects deletion immediately
        saveRegions(remaining)

        // Purge only tiles that are not shared with any remaining downloaded region
        val tilesToRemove = OfflineTileMath.exclusiveTilesForDeletion(target, remaining)
        if (tilesToRemove.isNotEmpty()) {
            val writer = runCatching { SqlTileWriter() }.getOrNull()
            try {
                if (writer != null) {
                    for (tile in tilesToRemove) {
                        val idx = MapTileIndex.getTileIndex(tile.zoom, tile.x, tile.y)
                        runCatching { writer.remove(tileSource, idx) }
                    }
                }
            } finally {
                runCatching { writer?.onDetach() }
            }
        }

        _cacheStats.value = readCacheStatsSync()
        true
    }

    suspend fun clearAllCache() = withContext(Dispatchers.IO) {
        cancelDownload()
        saveRegions(emptyList())
        val writer = runCatching { SqlTileWriter() }.getOrNull()
        try {
            runCatching { writer?.purgeCache() }
        } finally {
            runCatching { writer?.onDetach() }
        }
        _cacheStats.value = readCacheStatsSync()
    }

    private suspend fun executeDownload(
        regionName: String,
        bounds: OfflineMapBounds,
        minZoom: Int,
        maxZoom: Int,
        tiles: List<TileCoordinate>
    ): OfflineDownloadResult {
        val total = tiles.size
        _downloadProgress.value = OfflineDownloadProgress(
            isDownloading = true,
            regionName = regionName,
            completedTiles = 0,
            totalTiles = total
        )

        val writer = runCatching { SqlTileWriter() }.getOrElse { err ->
            _downloadProgress.value = OfflineDownloadProgress()
            return OfflineDownloadResult.Error("Could not open local tile cache: ${err.message ?: "storage error"}")
        }

        val completedCounter = AtomicInteger(0)
        val downloadedCounter = AtomicInteger(0)
        val skippedCounter = AtomicInteger(0)
        val failedCounter = AtomicInteger(0)
        val bytesCounter = AtomicLong(0L)
        val expirationMillis = System.currentTimeMillis() + TILE_EXPIRATION_MS
        val userAgent = Configuration.getInstance().userAgentValue.ifBlank { appContext.packageName }
        val semaphore = Semaphore(MAX_CONCURRENT_TILE_FETCHES)

        try {
            coroutineScope {
                tiles.map { tile ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            ensureActive()
                            val tileIndex = MapTileIndex.getTileIndex(tile.zoom, tile.x, tile.y)
                            val alreadyCached = runCatching { writer.exists(tileSource, tileIndex) }.getOrDefault(false)
                            if (alreadyCached) {
                                skippedCounter.incrementAndGet()
                            } else {
                                val bytes = fetchTileBytes(tileIndex, userAgent)
                                if (bytes != null && bytes.isNotEmpty()) {
                                    val saved = runCatching {
                                        ByteArrayInputStream(bytes).use { stream ->
                                            writer.saveFile(tileSource, tileIndex, stream, expirationMillis)
                                        }
                                    }.getOrDefault(false)
                                    if (saved) {
                                        downloadedCounter.incrementAndGet()
                                        bytesCounter.addAndGet(bytes.size.toLong())
                                    } else {
                                        failedCounter.incrementAndGet()
                                    }
                                } else {
                                    failedCounter.incrementAndGet()
                                }
                            }

                            val done = completedCounter.incrementAndGet()
                            if (done == total || done % 3 == 0) {
                                _downloadProgress.update {
                                    it.copy(
                                        completedTiles = done,
                                        downloadedTiles = downloadedCounter.get(),
                                        skippedCachedTiles = skippedCounter.get(),
                                        failedTiles = failedCounter.get(),
                                        bytesWritten = bytesCounter.get()
                                    )
                                }
                            }
                        }
                    }
                }.awaitAll()
            }

            val downloaded = downloadedCounter.get()
            val skipped = skippedCounter.get()
            val failed = failedCounter.get()
            val usableCount = downloaded + skipped

            if (usableCount == 0) {
                return OfflineDownloadResult.Error("Unable to download map tiles. Check your connection and try again.")
            }

            val bytesActualOrEstimated = if (bytesCounter.get() > 0L) {
                bytesCounter.get() + (skipped * OfflineTileMath.AVG_TILE_SIZE_BYTES)
            } else {
                OfflineTileMath.estimateDownloadBytes(usableCount)
            }

            val region = OfflineMapRegion(
                id = UUID.randomUUID().toString(),
                name = regionName,
                bounds = bounds,
                minZoom = minZoom,
                maxZoom = maxZoom,
                tileCount = usableCount,
                estimatedSizeBytes = bytesActualOrEstimated,
                downloadedAtMillis = System.currentTimeMillis()
            )

            val existing = regionsFlow.first()
            saveRegions(listOf(region) + existing)

            return OfflineDownloadResult.Success(
                region = region,
                downloadedTiles = downloaded,
                skippedCachedTiles = skipped,
                failedTiles = failed
            )
        } finally {
            runCatching { writer.onDetach() }
            _downloadProgress.value = OfflineDownloadProgress()
            _cacheStats.value = readCacheStatsSync()
        }
    }

    private fun fetchTileBytes(tileIndex: Long, userAgent: String): ByteArray? {
        val url = runCatching { tileSource.getTileURLString(tileIndex) }.getOrNull() ?: return null
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Accept", "image/png,image/*;q=0.8")
            .build()

        return runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                response.body?.bytes()
            }
        }.getOrNull()
    }

    private fun readCacheStatsSync(): OfflineCacheStats {
        val maxBytes = Configuration.getInstance().tileFileSystemCacheMaxBytes
            .takeIf { it > 0L } ?: OfflineCacheStats.DEFAULT_MAX_CACHE_BYTES
        val writer = runCatching { SqlTileWriter() }.getOrNull() ?: return OfflineCacheStats(maxCacheBytes = maxBytes)
        return try {
            val size = runCatching { writer.size }.getOrDefault(0L).coerceAtLeast(0L)
            val rows = runCatching { writer.getRowCount(tileSource.name()) }.getOrDefault(0L).coerceAtLeast(0L)
            OfflineCacheStats(
                cachedTileCount = rows,
                cacheSizeBytes = size,
                maxCacheBytes = maxBytes
            )
        } finally {
            runCatching { writer.onDetach() }
        }
    }

    private suspend fun saveRegions(regions: List<OfflineMapRegion>) {
        appContext.offlineMapRegionsDataStore.edit { prefs ->
            prefs[KEY_REGIONS_JSON] = json.encodeToString(regions)
        }
    }

    companion object {
        private val KEY_REGIONS_JSON = stringPreferencesKey("saved_offline_regions_json")
        private const val MAX_CONCURRENT_TILE_FETCHES = 2
        private const val TILE_EXPIRATION_MS = 30L * 24L * 60L * 60L * 1000L // 30 days
    }
}
