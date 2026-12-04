package com.example.ui.map

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.graphics.DashPathEffect
import android.graphics.Paint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AltRoute
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Traffic
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.map.OfflineMapBounds
import com.example.data.map.OfflineTileMath
import com.example.ui.components.OfflineStatusBanner
import com.example.ui.components.PermissionRationaleDialog
import com.example.ui.components.StatusPill
import com.example.ui.theme.FleetNavy
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RouteEmerald
import com.example.ui.theme.SafetyOrange
import com.example.ui.theme.TrafficClear
import com.example.ui.theme.TrafficHeavy
import com.example.ui.theme.TrafficModerate
import com.example.util.DateTimeUtils
import com.example.util.ExternalIntents
import com.example.util.OptimizedJobStop
import com.example.util.RouteSegmentType
import com.example.util.TrafficSeverity
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FleetMapScreen(
    viewModel: FleetMapViewModel,
    onOpenJobDetail: (Long) -> Unit,
    onOpenSettings: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedPin by remember { mutableStateOf<SelectedMapPin?>(null) }
    var showRouteListSheet by remember { mutableStateOf(false) }
    var showOfflineMapsSheet by remember { mutableStateOf(false) }
    var capturedViewportBounds by remember {
        mutableStateOf(OfflineMapBounds(north = 51.62, south = 51.38, east = 0.08, west = -0.32))
    }
    var showLocationRationale by remember { mutableStateOf(false) }
    var recenterTrigger by remember { mutableIntStateOf(0) }
    var followMyLocationTrigger by remember { mutableIntStateOf(0) }

    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        hasLocationPermission = granted
        if (granted) followMyLocationTrigger++
    }

    val mapView = remember {
        MapView(context).apply {
            // Keep MapViewRepository intact across transient AndroidView window detachments
            // (e.g. Compose navigation transitions); explicit cleanup happens in DisposableEffect(mapView).
            setDestroyMode(false)
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            setUseDataConnection(true)
            controller.setZoom(9.0)
            controller.setCenter(GeoPoint(51.5074, -0.1278))
        }
    }

    var isMapDetached by remember(mapView) { mutableStateOf(false) }

    val myLocationOverlay = remember(mapView) {
        MyLocationNewOverlay(GpsMyLocationProvider(context), mapView)
    }

    // Track the live RainViewer transparent radar TilesOverlay independently from job markers
    // so toggling or adjusting opacity never re-zooms the map camera.
    var weatherHandle by remember { mutableStateOf<WeatherOverlayHandle?>(null) }

    // Track downloaded offline region bounding footprints separately so toggling or managing
    // cached regions never interrupts or re-zooms the user's map camera.
    var offlineRegionPolygons by remember(mapView) { mutableStateOf<List<Polygon>>(emptyList()) }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            if (isMapDetached) return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(mapView) {
        onDispose {
            isMapDetached = true
            weatherHandle?.let { handle ->
                mapView.overlays.remove(handle.overlay)
                handle.detach()
            }
            weatherHandle = null
            offlineRegionPolygons = emptyList()
            myLocationOverlay.disableMyLocation()
            mapView.onPause()
            mapView.onDetach()
        }
    }

    LaunchedEffect(state.effectiveUseDataConnection) {
        if (isMapDetached) return@LaunchedEffect
        mapView.setUseDataConnection(state.effectiveUseDataConnection)
        mapView.invalidate()
    }

    LaunchedEffect(state.transientMessage) {
        state.transientMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeMessage()
        }
    }

    // Attach, update opacity, or detach transparent precipitation heatmap overlay at index 0
    LaunchedEffect(state.isWeatherOverlayEnabled, state.weatherRadarMetadata, state.weatherOpacity) {
        if (isMapDetached) return@LaunchedEffect
        val metadata = state.weatherRadarMetadata
        val latestFrame = metadata?.latestFrame
        if (!state.isWeatherOverlayEnabled || metadata == null || latestFrame == null) {
            weatherHandle?.let { existing ->
                mapView.overlays.remove(existing.overlay)
                existing.detach()
                weatherHandle = null
                mapView.invalidate()
            }
        } else {
            val current = weatherHandle
            if (current != null && current.frameTimestampSeconds == latestFrame.timestampSeconds) {
                current.applyOpacity(state.weatherOpacity)
                if (!mapView.overlays.contains(current.overlay)) {
                    mapView.overlays.add(0, current.overlay)
                }
                mapView.invalidate()
            } else {
                current?.let { old ->
                    mapView.overlays.remove(old.overlay)
                    old.detach()
                }
                val newHandle = WeatherOverlayHelper.createRadarOverlay(
                    context = context,
                    metadata = metadata,
                    frame = latestFrame,
                    opacity = state.weatherOpacity
                )
                weatherHandle = newHandle
                mapView.overlays.add(0, newHandle.overlay)
                mapView.invalidate()
            }
        }
    }

    // Render or clear cached offline region footprint polygons without moving camera
    LaunchedEffect(state.offlineRegions, state.showOfflineRegionOutlines) {
        if (isMapDetached) return@LaunchedEffect
        offlineRegionPolygons.forEach { mapView.overlays.remove(it) }
        if (!state.showOfflineRegionOutlines || state.offlineRegions.isEmpty()) {
            offlineRegionPolygons = emptyList()
            mapView.invalidate()
        } else {
            val polygons = state.offlineRegions.map { region ->
                val b = region.bounds
                Polygon().apply {
                    points = listOf(
                        GeoPoint(b.north, b.west),
                        GeoPoint(b.north, b.east),
                        GeoPoint(b.south, b.east),
                        GeoPoint(b.south, b.west)
                    )
                    fillPaint.color = AndroidColor.argb(26, 14, 138, 95)
                    outlinePaint.color = AndroidColor.argb(190, 14, 138, 95)
                    outlinePaint.strokeWidth = 3.5f
                    outlinePaint.pathEffect = DashPathEffect(floatArrayOf(16f, 10f), 0f)
                }
            }
            val insertIndex = if (weatherHandle != null && state.isWeatherOverlayEnabled && mapView.overlays.isNotEmpty()) 1 else 0
            mapView.overlays.addAll(insertIndex.coerceAtMost(mapView.overlays.size), polygons)
            offlineRegionPolygons = polygons
            mapView.invalidate()
        }
    }

    // Rebuild markers, traffic-colored road polylines, directional arrows, & bounding box
    LaunchedEffect(state.geocodedJobs, state.optimizedRoute, hasLocationPermission, recenterTrigger) {
        if (isMapDetached) return@LaunchedEffect
        val activeWeatherOverlay = weatherHandle?.overlay
        val activeRegionOutlines = offlineRegionPolygons
        mapView.overlays.clear()
        if (activeWeatherOverlay != null && state.isWeatherOverlayEnabled) {
            mapView.overlays.add(activeWeatherOverlay)
        }
        if (state.showOfflineRegionOutlines && activeRegionOutlines.isNotEmpty()) {
            mapView.overlays.addAll(activeRegionOutlines)
        }

        val pickupIcon = ContextCompat.getDrawable(context, R.drawable.ic_pin_pickup)
        val dropoffIcon = ContextCompat.getDrawable(context, R.drawable.ic_pin_dropoff)
        val allPoints = mutableListOf<GeoPoint>()
        val optimized = state.optimizedRoute?.takeIf { it.orderedStops.isNotEmpty() }
        val sequenceMap = optimized?.sequenceByJobId.orEmpty()

        // 1. Polylines: road-following traffic-colored segments when optimized, or simple legs
        if (optimized != null) {
            val arrowCache = mutableMapOf<Pair<Boolean, TrafficSeverity>, android.graphics.drawable.Drawable>()

            optimized.geometrySegments.forEach { segment ->
                if (segment.points.size < 2) return@forEach
                val geoPoints = segment.points.map { GeoPoint(it.lat, it.lng) }
                allPoints.add(geoPoints.first())
                allPoints.add(geoPoints.last())

                val isJobLeg = segment.type == RouteSegmentType.JOB_LEG
                val fgColor = MapMarkerHelper.polylineColorFor(isJobLeg, segment.severity)

                val casingLine = Polyline().apply {
                    setPoints(geoPoints)
                    outlinePaint.color = if (isJobLeg) {
                        AndroidColor.argb(215, 16, 42, 67)
                    } else {
                        AndroidColor.argb(220, 255, 255, 255)
                    }
                    outlinePaint.strokeWidth = if (isJobLeg) 13f else 10f
                    outlinePaint.strokeCap = Paint.Cap.ROUND
                    outlinePaint.strokeJoin = Paint.Join.ROUND
                }

                val routeLine = Polyline().apply {
                    setPoints(geoPoints)
                    outlinePaint.color = fgColor
                    outlinePaint.strokeWidth = if (isJobLeg) 7.5f else 6f
                    outlinePaint.strokeCap = Paint.Cap.ROUND
                    outlinePaint.strokeJoin = Paint.Join.ROUND
                    if (!isJobLeg) {
                        outlinePaint.pathEffect = DashPathEffect(floatArrayOf(22f, 14f), 0f)
                    }
                }

                mapView.overlays.add(casingLine)
                mapView.overlays.add(routeLine)

                val mid = segment.midPoint
                if (mid != null && segment.approxLengthKm >= 0.4) {
                    val arrowIcon = arrowCache.getOrPut(isJobLeg to segment.severity) {
                        MapMarkerHelper.createDirectionArrowDrawable(context, isJobLeg, segment.severity)
                    }
                    val arrowMarker = Marker(mapView).apply {
                        position = GeoPoint(mid.lat, mid.lng)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        isFlat = true
                        rotation = -segment.midBearingDegrees
                        icon = arrowIcon
                        infoWindow = null
                        setOnMarkerClickListener { _, _ -> false }
                    }
                    mapView.overlays.add(arrowMarker)
                }
            }
        } else {
            state.geocodedJobs.forEach { job ->
                val pickupPt = if (job.pickupLat != null && job.pickupLng != null) {
                    GeoPoint(job.pickupLat, job.pickupLng)
                } else null
                val dropoffPt = if (job.dropoffLat != null && job.dropoffLng != null) {
                    GeoPoint(job.dropoffLat, job.dropoffLng)
                } else null

                if (pickupPt != null && dropoffPt != null) {
                    val line = Polyline().apply {
                        setPoints(listOf(pickupPt, dropoffPt))
                        outlinePaint.color = AndroidColor.argb(140, 16, 42, 67)
                        outlinePaint.strokeWidth = 5f
                        outlinePaint.strokeCap = Paint.Cap.ROUND
                    }
                    mapView.overlays.add(line)
                }
            }
        }

        // 2. Numbered sequence pins or standard pins
        state.geocodedJobs.forEach { job ->
            val seq = sequenceMap[job.id]
            val pickupPt = if (job.pickupLat != null && job.pickupLng != null) {
                GeoPoint(job.pickupLat, job.pickupLng)
            } else null
            val dropoffPt = if (job.dropoffLat != null && job.dropoffLng != null) {
                GeoPoint(job.dropoffLat, job.dropoffLng)
            } else null

            if (pickupPt != null) {
                allPoints.add(pickupPt)
                val marker = Marker(mapView).apply {
                    position = pickupPt
                    title = if (seq != null) "#$seq Pickup: ${job.title}" else "Pickup: ${job.title}"
                    snippet = job.pickupAddress
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    icon = if (seq != null) {
                        MapMarkerHelper.createNumberedPinDrawable(context, seq, isDropoff = false)
                    } else {
                        pickupIcon
                    }
                    setOnMarkerClickListener { _, _ ->
                        selectedPin = SelectedMapPin(job = job, isDropoff = false)
                        true
                    }
                }
                mapView.overlays.add(marker)
            }

            if (dropoffPt != null) {
                allPoints.add(dropoffPt)
                val marker = Marker(mapView).apply {
                    position = dropoffPt
                    title = if (seq != null) "#$seq Drop-off: ${job.title}" else "Drop-off: ${job.title}"
                    snippet = job.dropoffAddress
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    icon = if (seq != null) {
                        MapMarkerHelper.createNumberedPinDrawable(context, seq, isDropoff = true)
                    } else {
                        dropoffIcon
                    }
                    setOnMarkerClickListener { _, _ ->
                        selectedPin = SelectedMapPin(job = job, isDropoff = true)
                        true
                    }
                }
                mapView.overlays.add(marker)
            }
        }

        if (hasLocationPermission) {
            myLocationOverlay.enableMyLocation()
            mapView.overlays.add(myLocationOverlay)
        } else {
            myLocationOverlay.disableMyLocation()
        }

        mapView.invalidate()

        if (allPoints.size == 1) {
            mapView.controller.animateTo(allPoints.first(), 13.5, 500L)
        } else if (allPoints.size > 1) {
            val box = BoundingBox.fromGeoPointsSafe(allPoints)
            mapView.post {
                if (!isMapDetached) {
                    runCatching {
                        mapView.zoomToBoundingBox(box.increaseByScale(1.25f), true, 120)
                    }
                }
            }
        }
    }

    LaunchedEffect(followMyLocationTrigger) {
        if (isMapDetached) return@LaunchedEffect
        if (followMyLocationTrigger > 0 && hasLocationPermission) {
            myLocationOverlay.enableMyLocation()
            myLocationOverlay.myLocation?.let { loc ->
                mapView.controller.animateTo(loc, 14.0, 500L)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(stringResource(R.string.map_title))
                        Surface(
                            color = if (state.hasTomTomKey && state.isOnline) {
                                MaterialTheme.colorScheme.tertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Traffic,
                                    contentDescription = null,
                                    tint = if (state.hasTomTomKey && state.isOnline) {
                                        MaterialTheme.colorScheme.onTertiaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (state.hasTomTomKey && state.isOnline) "Live Traffic" else "Direct Mode",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (state.hasTomTomKey && state.isOnline) {
                                        MaterialTheme.colorScheme.onTertiaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                },
                actions = {
                    val dlProgress = state.offlineDownloadProgress
                    val offlineActive = state.forceOfflineMapMode || dlProgress.isDownloading || state.offlineRegions.isNotEmpty()
                    Surface(
                        onClick = {
                            val box = runCatching { mapView.boundingBox }.getOrNull()
                            capturedViewportBounds = if (box != null && box.latNorth != box.latSouth && box.lonEast != box.lonWest) {
                                OfflineMapBounds(
                                    north = box.latNorth,
                                    south = box.latSouth,
                                    east = box.lonEast,
                                    west = box.lonWest
                                ).normalized()
                            } else {
                                val center = mapView.mapCenter
                                OfflineMapBounds(
                                    north = center.latitude + 0.12,
                                    south = center.latitude - 0.12,
                                    east = center.longitude + 0.16,
                                    west = center.longitude - 0.16
                                ).normalized()
                            }
                            viewModel.refreshOfflineCacheStats()
                            showOfflineMapsSheet = true
                        },
                        color = when {
                            dlProgress.isDownloading -> SafetyOrange
                            state.forceOfflineMapMode -> RouteEmerald
                            state.offlineRegions.isNotEmpty() -> RouteEmerald.copy(alpha = 0.15f)
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        },
                        contentColor = when {
                            dlProgress.isDownloading || state.forceOfflineMapMode -> Color.White
                            state.offlineRegions.isNotEmpty() -> RouteEmerald
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            width = 1.dp,
                            color = when {
                                dlProgress.isDownloading -> SafetyOrange
                                offlineActive -> RouteEmerald.copy(alpha = 0.65f)
                                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                            }
                        ),
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .heightIn(min = 48.dp)
                            .testTag("map_offline_regions_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            if (dlProgress.isDownloading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White
                                )
                            } else {
                                Icon(
                                    imageVector = when {
                                        state.forceOfflineMapMode -> Icons.Filled.CloudOff
                                        state.offlineRegions.isNotEmpty() -> Icons.Filled.CloudDone
                                        else -> Icons.Filled.CloudDownload
                                    },
                                    contentDescription = stringResource(R.string.map_offline_button_cd),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = when {
                                    dlProgress.isDownloading -> "${dlProgress.progressPercent}%"
                                    state.offlineRegions.isNotEmpty() -> "${state.offlineRegions.size}"
                                    else -> stringResource(R.string.map_offline_button)
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontFamily = if (dlProgress.isDownloading || state.offlineRegions.isNotEmpty()) {
                                    JetBrainsMonoFontFamily
                                } else {
                                    MaterialTheme.typography.labelLarge.fontFamily
                                },
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    val radarActive = state.isWeatherOverlayEnabled
                    Surface(
                        onClick = { viewModel.toggleWeatherOverlay() },
                        color = if (radarActive) Color(0xFF0284C7) else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = if (radarActive) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (radarActive) Color(0xFF38BDF8) else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .heightIn(min = 48.dp)
                            .testTag("map_weather_toggle_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            if (state.isWeatherLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = if (radarActive) Color.White else MaterialTheme.colorScheme.primary
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.WaterDrop,
                                    contentDescription = stringResource(R.string.map_weather_toggle_cd),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = stringResource(R.string.map_weather_toggle),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AndroidView(
                factory = { mapView },
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("osmdroid_map_view")
            )

            // Top Dispatch HUD overlay
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                    shadowElevation = 4.dp
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            MapDateFilter.entries.forEach { filter ->
                                FilterChip(
                                    selected = state.filter == filter,
                                    onClick = { viewModel.selectFilter(filter) },
                                    label = { Text(filter.label) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("map_filter_${filter.name.lowercase()}")
                                )
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PinLegendDot(color = SafetyOrange, label = "Pickup")
                            PinLegendDot(color = RouteEmerald, label = "Drop-off")
                            Spacer(modifier = Modifier.weight(1f))
                            Text(
                                text = "${state.geocodedJobs.size} pinned",
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Live traffic fetching indicator
                AnimatedVisibility(visible = state.isOptimizing) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shape = RoundedCornerShape(14.dp),
                        shadowElevation = 4.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Calculating optimal route with live TomTom traffic…",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }

                // Optimized Route Telemetry HUD Card
                state.optimizedRoute?.takeIf { it.orderedStops.isNotEmpty() && !state.isOptimizing }?.let { route ->
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.5.dp, if (route.isLiveTraffic) TrafficClear else SafetyOrange),
                        shadowElevation = 5.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("map_optimized_summary_banner")
                    ) {
                        Column(
                            modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (route.isLiveTraffic) Icons.Filled.Traffic else Icons.Filled.AltRoute,
                                    contentDescription = null,
                                    tint = if (route.isLiveTraffic) TrafficClear else SafetyOrange,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (route.isLiveTraffic) {
                                            "Live Traffic Route • ${route.orderedStops.size} stop${if (route.orderedStops.size == 1) "" else "s"}"
                                        } else {
                                            "Optimal Direct Path • ${route.orderedStops.size} stop${if (route.orderedStops.size == 1) "" else "s"}"
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    val milesText = String.format(Locale.UK, "%.1f mi", route.totalMiles)
                                    val timeText = route.totalTravelMinutes?.let { " • ${it}m drive" }.orEmpty()
                                    val delayText = if (route.totalTrafficDelayMinutes > 0) {
                                        " (+${route.totalTrafficDelayMinutes}m traffic)"
                                    } else if (route.isLiveTraffic) {
                                        " (clear)"
                                    } else ""
                                    Text(
                                        text = "$milesText$timeText$delayText",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        color = if (route.totalTrafficDelayMinutes >= 10) TrafficHeavy else MaterialTheme.colorScheme.primary
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val userLoc = if (hasLocationPermission) myLocationOverlay.myLocation else null
                                        viewModel.optimizeTodayRoute(userLoc?.latitude, userLoc?.longitude)
                                    },
                                    modifier = Modifier.testTag("map_refresh_traffic_button")
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh traffic")
                                }
                                IconButton(
                                    onClick = { viewModel.clearOptimizedRoute() },
                                    modifier = Modifier.testTag("map_clear_route_button")
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.map_clear_route))
                                }
                            }

                            // Traffic / Polyline legend row
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (route.isLiveTraffic) {
                                    RouteLineLegend(color = TrafficClear, dashed = false, label = "Clear")
                                    RouteLineLegend(color = TrafficModerate, dashed = false, label = "Moderate")
                                    RouteLineLegend(color = TrafficHeavy, dashed = false, label = "Heavy")
                                } else {
                                    RouteLineLegend(color = SafetyOrange, dashed = false, label = "Job leg")
                                }
                                RouteLineLegend(color = FleetNavy, dashed = true, label = "Transit")
                            }

                            state.nextArrivalAlertSummary?.let { alertText ->
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(end = 6.dp)
                                        .testTag("map_next_arrival_alert_badge")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.NotificationsActive,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = alertText,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                            }

                            route.fallbackNotice?.let { notice ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = notice,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (!state.hasTomTomKey) {
                                        TextButton(
                                            onClick = onOpenSettings,
                                            modifier = Modifier.testTag("map_add_tomtom_key_button")
                                        ) {
                                            Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(15.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Key")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Transparent Precipitation Intensity Heatmap Legend HUD
                AnimatedVisibility(visible = state.isWeatherOverlayEnabled) {
                    PrecipitationRadarHudCard(
                        radarTimestampSeconds = state.weatherRadarMetadata?.latestFrame?.timestampSeconds,
                        isLoading = state.isWeatherLoading,
                        opacity = state.weatherOpacity,
                        onCycleOpacity = { viewModel.cycleWeatherOpacity() },
                        onRefresh = { viewModel.refreshWeatherRadar() },
                        onClose = { viewModel.toggleWeatherOverlay() }
                    )
                }

                // Background Offline Tile Download HUD Card
                AnimatedVisibility(visible = state.offlineDownloadProgress.isDownloading) {
                    val dl = state.offlineDownloadProgress
                    Surface(
                        onClick = { showOfflineMapsSheet = true },
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.5.dp, SafetyOrange),
                        shadowElevation = 5.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("map_offline_download_hud")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CloudDownload,
                                        contentDescription = null,
                                        tint = SafetyOrange,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Caching '${dl.regionName}' • ${dl.completedTiles}/${dl.totalTiles}",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                TextButton(
                                    onClick = { viewModel.cancelOfflineDownload() },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Cancel")
                                }
                            }
                            LinearProgressIndicator(
                                progress = { dl.progressFraction },
                                color = SafetyOrange,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(999.dp))
                            )
                        }
                    }
                }

                if (!state.isOnline || state.forceOfflineMapMode) {
                    OfflineStatusBanner(
                        message = if (!state.isOnline) {
                            stringResource(R.string.map_offline_banner)
                        } else {
                            stringResource(R.string.map_offline_only_banner)
                        }
                    )
                }
            }

            if (state.geocodedJobs.isEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                    shape = RoundedCornerShape(16.dp),
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 24.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.LocationOn,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.map_empty_pins),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            // Bottom-left Route Optimization CTA
            ExtendedFloatingActionButton(
                onClick = {
                    if (state.isRouteOptimized) {
                        showRouteListSheet = true
                    } else if (!state.isOptimizing) {
                        val userLoc = if (hasLocationPermission) myLocationOverlay.myLocation else null
                        viewModel.optimizeTodayRoute(
                            startLat = userLoc?.latitude,
                            startLng = userLoc?.longitude
                        )
                    }
                },
                icon = {
                    Icon(
                        imageVector = if (state.isRouteOptimized) Icons.Filled.FormatListNumbered else Icons.Filled.AltRoute,
                        contentDescription = null
                    )
                },
                text = {
                    Text(
                        text = if (state.isRouteOptimized) {
                            "Route Order (${state.optimizedRoute?.orderedStops?.size ?: 0})"
                        } else {
                            stringResource(R.string.map_optimize_today)
                        }
                    )
                },
                containerColor = SafetyOrange,
                contentColor = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(16.dp)
                    .heightIn(min = 56.dp)
                    .testTag("map_optimize_route_button")
            )

            // Bottom-right map utility controls
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.End
            ) {
                SmallFloatingActionButton(
                    onClick = {
                        if (hasLocationPermission) followMyLocationTrigger++
                        else showLocationRationale = true
                    },
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("map_my_location_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.MyLocation,
                        contentDescription = stringResource(R.string.map_my_location)
                    )
                }

                FloatingActionButton(
                    onClick = { recenterTrigger++ },
                    modifier = Modifier
                        .size(56.dp)
                        .testTag("map_fit_jobs_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.CenterFocusStrong,
                        contentDescription = stringResource(R.string.map_center_jobs)
                    )
                }
            }
        }
    }

    // Route Order & Apply Travel Buffers bottom sheet
    val currentOptimized = state.optimizedRoute
    if (showRouteListSheet && currentOptimized != null && currentOptimized.orderedStops.isNotEmpty()) {
        val routeSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showRouteListSheet = false },
            sheetState = routeSheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.map_route_sequence_title),
                            style = MaterialTheme.typography.titleLarge
                        )
                        val subtitle = buildString {
                            append(String.format(Locale.UK, "%d stop(s) • %.1f mi", currentOptimized.orderedStops.size, currentOptimized.totalMiles))
                            currentOptimized.totalTravelMinutes?.let { append(" • ${it}m drive") }
                            if (currentOptimized.totalTrafficDelayMinutes > 0) {
                                append(" (+${currentOptimized.totalTrafficDelayMinutes}m traffic)")
                            }
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            showRouteListSheet = false
                            viewModel.clearOptimizedRoute()
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Clear")
                    }
                }

                if (currentOptimized.isLiveTraffic) {
                    Button(
                        onClick = {
                            viewModel.applyTrafficBuffersToTodayJobs()
                            showRouteListSheet = false
                        },
                        enabled = !state.isApplyingBuffers,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("map_apply_traffic_buffers_button")
                    ) {
                        Icon(Icons.Filled.Schedule, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            if (state.isApplyingBuffers) "Updating Job Buffers…"
                            else "Apply Live Traffic Buffers to Today's Jobs"
                        )
                    }
                }

                LazyColumn(
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.heightIn(max = 400.dp)
                ) {
                    items(currentOptimized.orderedStops, key = { it.job.id }) { stop ->
                        OptimizedStopRow(
                            stop = stop,
                            onFocusOnMap = {
                                showRouteListSheet = false
                                val lat = stop.job.pickupLat
                                val lng = stop.job.pickupLng
                                if (lat != null && lng != null) {
                                    mapView.controller.animateTo(GeoPoint(lat, lng), 14.0, 500L)
                                }
                                selectedPin = SelectedMapPin(job = stop.job, isDropoff = false)
                            },
                            onNavigate = {
                                ExternalIntents.launchNavigation(
                                    context,
                                    stop.job.pickupAddress,
                                    stop.job.pickupLat,
                                    stop.job.pickupLng
                                )
                            }
                        )
                    }
                }
            }
        }
    }

    // Pin details bottom sheet
    selectedPin?.let { pin ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val targetAddress = if (pin.isDropoff) pin.job.dropoffAddress ?: pin.job.pickupAddress else pin.job.pickupAddress
        val targetLat = if (pin.isDropoff) pin.job.dropoffLat else pin.job.pickupLat
        val targetLng = if (pin.isDropoff) pin.job.dropoffLng else pin.job.pickupLng
        val stopInfo = state.optimizedRoute?.orderedStops?.firstOrNull { it.job.id == pin.job.id }

        ModalBottomSheet(
            onDismissRequest = { selectedPin = null },
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (stopInfo != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = "STOP #${stopInfo.sequenceNumber}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Surface(
                            color = if (pin.isDropoff) RouteEmerald else SafetyOrange,
                            contentColor = Color.White,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = if (pin.isDropoff) "DROP-OFF PIN" else "PICKUP PIN",
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    StatusPill(status = pin.job.status)
                }

                Text(text = pin.job.title, style = MaterialTheme.typography.titleLarge)
                Text(
                    text = DateTimeUtils.formatDateTimeUk(pin.job.startDateTime),
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = MaterialTheme.colorScheme.primary
                )

                if (stopInfo != null && (stopInfo.liveTransitSeconds != null || stopInfo.liveLegSeconds != null)) {
                    val liveSummary = buildString {
                        stopInfo.liveTransitSeconds?.let { append("Transit: ${(it + 59) / 60}m") }
                        stopInfo.liveLegSeconds?.let {
                            if (isNotEmpty()) append(" • ")
                            append("Job haul: ${(it + 59) / 60}m")
                        }
                        if (stopInfo.trafficDelaySeconds >= 60) {
                            append(" (+${(stopInfo.trafficDelaySeconds + 30) / 60}m traffic)")
                        }
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = liveSummary,
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                Text(
                    text = targetAddress,
                    style = MaterialTheme.typography.bodyLarge,
                    fontFamily = JetBrainsMonoFontFamily
                )

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val id = pin.job.id
                            selectedPin = null
                            onOpenJobDetail(id)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .testTag("map_sheet_open_details")
                    ) {
                        Icon(Icons.Filled.Info, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.map_open_details))
                    }
                    Button(
                        onClick = {
                            ExternalIntents.launchNavigation(context, targetAddress, targetLat, targetLng)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .testTag("map_sheet_navigate")
                    ) {
                        Icon(Icons.Filled.Navigation, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.map_navigate))
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showOfflineMapsSheet) {
        val offlineSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val jobsAreaBounds = remember(state.geocodedJobs) {
            val coords = buildList {
                state.geocodedJobs.forEach { job ->
                    if (job.pickupLat != null && job.pickupLng != null) {
                        add(job.pickupLat to job.pickupLng)
                    }
                    if (job.dropoffLat != null && job.dropoffLng != null) {
                        add(job.dropoffLat to job.dropoffLng)
                    }
                }
            }
            OfflineTileMath.boundsFromCoordinates(coords)
        }

        ModalBottomSheet(
            onDismissRequest = { showOfflineMapsSheet = false },
            sheetState = offlineSheetState
        ) {
            OfflineMapsSheetContent(
                currentViewportBounds = capturedViewportBounds,
                jobsAreaBounds = jobsAreaBounds,
                pinnedJobCount = state.geocodedJobs.size,
                regions = state.offlineRegions,
                cacheStats = state.offlineCacheStats,
                downloadProgress = state.offlineDownloadProgress,
                isOnline = state.isOnline,
                forceOfflineMapMode = state.forceOfflineMapMode,
                showOfflineRegionOutlines = state.showOfflineRegionOutlines,
                onToggleForceOfflineMode = { viewModel.toggleForceOfflineMapMode() },
                onToggleRegionOutlines = { viewModel.toggleOfflineRegionOutlines() },
                onStartDownload = { name, bounds, preset ->
                    viewModel.downloadOfflineRegion(name = name, bounds = bounds, preset = preset)
                },
                onCancelDownload = { viewModel.cancelOfflineDownload() },
                onFocusRegion = { region ->
                    showOfflineMapsSheet = false
                    val b = region.bounds
                    val box = BoundingBox(b.north, b.east, b.south, b.west)
                    mapView.post {
                        if (!isMapDetached) {
                            runCatching {
                                mapView.zoomToBoundingBox(box, true, 80)
                            }
                        }
                    }
                },
                onDeleteRegion = { region -> viewModel.deleteOfflineRegion(region) },
                onClearAllCache = { viewModel.clearAllOfflineCache() }
            )
        }
    }

    if (showLocationRationale) {
        PermissionRationaleDialog(
            title = "Show Your Location on Map",
            message = "Location access is optional and only used to display your blue location dot on the OpenStreetMap view and anchor Today's route optimization.",
            confirmLabel = "Allow Location",
            onConfirm = {
                showLocationRationale = false
                locationPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            },
            onDismiss = { showLocationRationale = false }
        )
    }
}

@Composable
private fun OptimizedStopRow(
    stop: OptimizedJobStop,
    onFocusOnMap: () -> Unit,
    onNavigate: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onFocusOnMap)
            .testTag("optimized_stop_${stop.sequenceNumber}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(14.dp)
        ) {
            Surface(
                color = SafetyOrange,
                contentColor = Color.White,
                shape = CircleShape,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = stop.sequenceNumber.toString(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stop.job.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = DateTimeUtils.formatRouteShort(stop.job.pickupAddress, stop.job.dropoffAddress),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = MaterialTheme.colorScheme.primary
                )
                val meta = buildString {
                    append(DateTimeUtils.formatTime24(stop.job.startDateTime))
                    stop.liveTransitSeconds?.let { sec ->
                        append(" • ${(sec + 59) / 60}m transit")
                    } ?: run {
                        if (stop.transitDistanceFromPreviousKm > 0.05) {
                            append(String.format(Locale.UK, " • %.1f mi from prev", stop.transitDistanceFromPreviousKm * 0.621371))
                        }
                    }
                    if (stop.trafficDelaySeconds >= 60) {
                        append(" (+${(stop.trafficDelaySeconds + 30) / 60}m delay)")
                    }
                    stop.recommendedTravelMinutes?.let { rec ->
                        append(" • rec. ${rec}m buffer")
                    }
                }
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (stop.trafficDelaySeconds >= 300) TrafficHeavy else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onNavigate,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Navigation,
                    contentDescription = "Navigate to Stop ${stop.sequenceNumber}",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun PinLegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(color = color, shape = CircleShape, modifier = Modifier.size(10.dp)) {}
        Spacer(modifier = Modifier.width(5.dp))
        Text(text = label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun RouteLineLegend(color: Color, dashed: Boolean, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (dashed) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                repeat(3) {
                    Surface(
                        color = color,
                        shape = RoundedCornerShape(1.dp),
                        modifier = Modifier
                            .width(4.dp)
                            .height(3.dp)
                    ) {}
                }
            }
        } else {
            Surface(
                color = color,
                shape = RoundedCornerShape(2.dp),
                modifier = Modifier
                    .width(14.dp)
                    .height(3.5.dp)
            ) {}
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun PrecipitationRadarHudCard(
    radarTimestampSeconds: Long?,
    isLoading: Boolean,
    opacity: Float,
    onCycleOpacity: () -> Unit,
    onRefresh: () -> Unit,
    onClose: () -> Unit
) {
    val opacityPercent = (opacity * 100).toInt()
    val timestampLabel = radarTimestampSeconds?.let { ts ->
        DateTimeUtils.formatTime24(ts * 1000L)
    }

    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.25.dp, Color(0xFF0284C7).copy(alpha = 0.65f)),
        shadowElevation = 5.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("map_weather_legend_card")
    ) {
        Column(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Filled.WaterDrop,
                    contentDescription = null,
                    tint = Color(0xFF0284C7),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.map_weather_legend_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = when {
                            isLoading -> "Fetching live RainViewer radar…"
                            timestampLabel != null -> "LIVE RADAR • $timestampLabel"
                            else -> "Live precipitation heatmap"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    onClick = onCycleOpacity,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("map_weather_opacity_button")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "$opacityPercent%",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("map_weather_refresh_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.map_weather_refresh_cd)
                    )
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("map_weather_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Hide precipitation radar"
                    )
                }
            }

            // RainViewer Universal Blue precipitation intensity heatmap gradient scale
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0xFF7DD3FC), // Light drizzle
                                    Color(0xFF2563EB), // Moderate rain
                                    Color(0xFF1E3A8A), // Heavy rain
                                    Color(0xFFF59E0B), // Intense squall
                                    Color(0xFFDC2626)  // Storm / hail core
                                )
                            )
                        )
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "LIGHT",
                        fontSize = 9.5.sp,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "MODERATE",
                        fontSize = 9.5.sp,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "HEAVY",
                        fontSize = 9.5.sp,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "STORM",
                        fontSize = 9.5.sp,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = TrafficHeavy
                    )
                }
            }
        }
    }
}

