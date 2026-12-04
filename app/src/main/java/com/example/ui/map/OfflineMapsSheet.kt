package com.example.ui.map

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.map.OfflineCacheStats
import com.example.data.map.OfflineDetailPreset
import com.example.data.map.OfflineDownloadProgress
import com.example.data.map.OfflineMapBounds
import com.example.data.map.OfflineMapRegion
import com.example.data.map.OfflineTileMath
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RouteEmerald
import com.example.ui.theme.SafetyOrange
import com.example.ui.theme.TrafficModerate
import com.example.util.DateTimeUtils

private enum class RegionBoundsSource {
    CURRENT_VIEW,
    PINNED_JOBS
}

@Composable
fun OfflineMapsSheetContent(
    currentViewportBounds: OfflineMapBounds,
    jobsAreaBounds: OfflineMapBounds?,
    pinnedJobCount: Int,
    regions: List<OfflineMapRegion>,
    cacheStats: OfflineCacheStats,
    downloadProgress: OfflineDownloadProgress,
    isOnline: Boolean,
    forceOfflineMapMode: Boolean,
    showOfflineRegionOutlines: Boolean,
    onToggleForceOfflineMode: () -> Unit,
    onToggleRegionOutlines: () -> Unit,
    onStartDownload: (name: String, bounds: OfflineMapBounds, preset: OfflineDetailPreset) -> Unit,
    onCancelDownload: () -> Unit,
    onFocusRegion: (OfflineMapRegion) -> Unit,
    onDeleteRegion: (OfflineMapRegion) -> Unit,
    onClearAllCache: () -> Unit
) {
    var source by remember(jobsAreaBounds != null) {
        mutableStateOf(
            if (jobsAreaBounds != null) RegionBoundsSource.CURRENT_VIEW else RegionBoundsSource.CURRENT_VIEW
        )
    }
    var selectedPreset by remember { mutableStateOf(OfflineDetailPreset.NAVIGATION) }
    var regionName by remember { mutableStateOf("Current Map Sector") }
    var showClearConfirmDialog by remember { mutableStateOf(false) }

    val activeBounds = remember(source, currentViewportBounds, jobsAreaBounds) {
        when (source) {
            RegionBoundsSource.CURRENT_VIEW -> currentViewportBounds
            RegionBoundsSource.PINNED_JOBS -> jobsAreaBounds ?: currentViewportBounds
        }
    }

    val estimatedTileCount = remember(activeBounds, selectedPreset) {
        OfflineTileMath.countTiles(activeBounds, selectedPreset.minZoom, selectedPreset.maxZoom)
    }
    val estimatedBytes = remember(estimatedTileCount) {
        OfflineTileMath.estimateDownloadBytes(estimatedTileCount)
    }
    val exceedsTileCap = estimatedTileCount > OfflineTileMath.MAX_TILES_PER_REGION

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .testTag("offline_maps_sheet")
    ) {
        // Header
        item(key = "header") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    color = RouteEmerald.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.CloudDownload,
                            contentDescription = null,
                            tint = RouteEmerald,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.map_offline_sheet_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.map_offline_sheet_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Storage Telemetry & Offline Controls Card
        item(key = "storage_card") {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Storage,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.map_offline_storage_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            text = "${OfflineTileMath.formatStorageSize(cacheStats.cacheSizeBytes)} / ${
                                OfflineTileMath.formatStorageSize(cacheStats.maxCacheBytes)
                            }",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    LinearProgressIndicator(
                        progress = { cacheStats.usageFraction },
                        color = if (cacheStats.usageFraction > 0.85f) SafetyOrange else RouteEmerald,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(999.dp))
                    )

                    Text(
                        text = "${cacheStats.cachedTileCount} cached map tile(s) stored in app-private storage",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CloudOff,
                                contentDescription = null,
                                tint = if (forceOfflineMapMode) SafetyOrange else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Column {
                                Text(
                                    text = stringResource(R.string.map_offline_only_mode),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "Serve only cached tiles to save mobile data",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = forceOfflineMapMode,
                            onCheckedChange = { onToggleForceOfflineMode() },
                            modifier = Modifier.testTag("offline_only_mode_switch")
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Layers,
                                contentDescription = null,
                                tint = if (showOfflineRegionOutlines) RouteEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.map_offline_show_outlines),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Switch(
                            checked = showOfflineRegionOutlines,
                            onCheckedChange = { onToggleRegionOutlines() },
                            modifier = Modifier.testTag("offline_outlines_switch")
                        )
                    }
                }
            }
        }

        // Download New Region Bento Card (or Live Progress)
        item(key = "download_card") {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(
                    width = 1.2.dp,
                    color = if (downloadProgress.isDownloading) SafetyOrange else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                ),
                shadowElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.map_offline_download_section),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    if (downloadProgress.isDownloading) {
                        ActiveDownloadProgressPanel(
                            progress = downloadProgress,
                            onCancel = onCancelDownload
                        )
                    } else {
                        // Source area selector
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            FilterChip(
                                selected = source == RegionBoundsSource.CURRENT_VIEW,
                                onClick = {
                                    source = RegionBoundsSource.CURRENT_VIEW
                                    if (regionName == "Pinned Jobs Sector") {
                                        regionName = "Current Map Sector"
                                    }
                                },
                                label = { Text("Current Map View") },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("offline_source_viewport")
                            )
                            FilterChip(
                                selected = source == RegionBoundsSource.PINNED_JOBS,
                                onClick = {
                                    if (jobsAreaBounds != null) {
                                        source = RegionBoundsSource.PINNED_JOBS
                                        if (regionName == "Current Map Sector") {
                                            regionName = "Pinned Jobs Sector"
                                        }
                                    }
                                },
                                enabled = jobsAreaBounds != null,
                                label = {
                                    Text(
                                        text = if (pinnedJobCount > 0) "Pinned Jobs ($pinnedJobCount)" else "No Pinned Jobs",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("offline_source_jobs")
                            )
                        }

                        OutlinedTextField(
                            value = regionName,
                            onValueChange = { regionName = it },
                            label = { Text("Region Name") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("offline_region_name_input")
                        )

                        // Detail level presets
                        Text(
                            text = "Map Detail Level",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OfflineDetailPreset.entries.forEach { preset ->
                                val presetTiles = OfflineTileMath.countTiles(activeBounds, preset.minZoom, preset.maxZoom)
                                val presetBytes = OfflineTileMath.estimateDownloadBytes(presetTiles)
                                val isSelected = selectedPreset == preset
                                val presetTooBig = presetTiles > OfflineTileMath.MAX_TILES_PER_REGION

                                Surface(
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLowest
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(
                                        width = if (isSelected) 1.5.dp else 1.dp,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { selectedPreset = preset }
                                        .testTag("offline_preset_${preset.name.lowercase()}")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = preset.label,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = preset.subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = if (presetTiles >= Int.MAX_VALUE) ">100k tiles" else "$presetTiles tiles",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                color = if (presetTooBig) TrafficModerate else MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = "~${OfflineTileMath.formatStorageSize(presetBytes)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        AnimatedVisibility(visible = exceedsTileCap) {
                            Surface(
                                color = TrafficModerate.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, TrafficModerate.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Warning,
                                        contentDescription = null,
                                        tint = TrafficModerate,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Selected area exceeds ${OfflineTileMath.MAX_TILES_PER_REGION} tiles. Zoom in closer on the map or select Overview detail.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = {
                                onStartDownload(
                                    regionName.ifBlank { "Field Sector" },
                                    activeBounds,
                                    selectedPreset
                                )
                            },
                            enabled = isOnline && !exceedsTileCap && estimatedTileCount > 0,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SafetyOrange,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("offline_start_download_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Download,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when {
                                    !isOnline -> "Offline — Connect to Download"
                                    exceedsTileCap -> "Zoom In to Download Region"
                                    else -> "Download Region (~${OfflineTileMath.formatStorageSize(estimatedBytes)})"
                                },
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Saved Regions Header
        item(key = "saved_header") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Downloaded Regions (${regions.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                if (regions.isNotEmpty() || cacheStats.cachedTileCount > 0L) {
                    TextButton(
                        onClick = { showClearConfirmDialog = true },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("offline_clear_all_button")
                    ) {
                        Text(
                            text = "Clear Cache",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        if (regions.isEmpty()) {
            item(key = "empty_regions") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(20.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CloudDownload,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                            modifier = Modifier.size(34.dp)
                        )
                        Text(
                            text = stringResource(R.string.map_offline_empty_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.map_offline_empty_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(regions, key = { it.id }) { region ->
                SavedOfflineRegionCard(
                    region = region,
                    onFocus = { onFocusRegion(region) },
                    onDelete = { onDeleteRegion(region) }
                )
            }
        }
    }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            title = { Text("Clear Offline Map Cache?") },
            text = {
                Text(
                    "This deletes all ${cacheStats.cachedTileCount} cached tiles (${
                        OfflineTileMath.formatStorageSize(cacheStats.cacheSizeBytes)
                    }) and saved offline regions from this device."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirmDialog = false
                        onClearAllCache()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Clear All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ActiveDownloadProgressPanel(
    progress: OfflineDownloadProgress,
    onCancel: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Caching '${progress.regionName}'",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${progress.completedTiles} / ${progress.totalTiles} tiles • ${progress.progressPercent}%",
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = SafetyOrange
                )
            }
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("offline_cancel_download_button")
            ) {
                Text("Cancel")
            }
        }

        LinearProgressIndicator(
            progress = { progress.progressFraction },
            color = SafetyOrange,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(999.dp))
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Fetched: ${progress.downloadedTiles}",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = JetBrainsMonoFontFamily,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (progress.skippedCachedTiles > 0) {
                Text(
                    text = "Reused: ${progress.skippedCachedTiles}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = RouteEmerald
                )
            }
            if (progress.bytesWritten > 0L) {
                Text(
                    text = OfflineTileMath.formatStorageSize(progress.bytesWritten),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SavedOfflineRegionCard(
    region: OfflineMapRegion,
    onFocus: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("offline_region_card_${region.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                        imageVector = Icons.Filled.CloudDone,
                        contentDescription = null,
                        tint = RouteEmerald,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = region.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Surface(
                    color = RouteEmerald.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = "Z${region.minZoom}–Z${region.maxZoom}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = RouteEmerald,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Text(
                text = "${region.tileCount} tiles • ~${OfflineTileMath.formatStorageSize(region.estimatedSizeBytes)} • Saved ${
                    DateTimeUtils.formatDateTimeUk(region.downloadedAtMillis)
                }",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = JetBrainsMonoFontFamily,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = onFocus,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("offline_focus_region_${region.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.MyLocation,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("View on Map")
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f))
                        .testTag("offline_delete_region_${region.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = "Delete offline region ${region.name}",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}
