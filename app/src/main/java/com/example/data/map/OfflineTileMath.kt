package com.example.data.map

import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tan

@Serializable
data class OfflineMapBounds(
    val north: Double,
    val south: Double,
    val east: Double,
    val west: Double
) {
    fun normalized(): OfflineMapBounds {
        val clampedNorth = max(north, south).coerceIn(-MAX_MERCATOR_LAT, MAX_MERCATOR_LAT)
        val clampedSouth = min(north, south).coerceIn(-MAX_MERCATOR_LAT, MAX_MERCATOR_LAT)
        val clampedEast = max(east, west).coerceIn(-180.0, 180.0)
        val clampedWest = min(east, west).coerceIn(-180.0, 180.0)
        return OfflineMapBounds(
            north = clampedNorth,
            south = clampedSouth,
            east = clampedEast,
            west = clampedWest
        )
    }

    val centerLat: Double get() = (north + south) / 2.0
    val centerLon: Double get() = (east + west) / 2.0

    companion object {
        const val MAX_MERCATOR_LAT = 85.05112878
    }
}

@Serializable
data class OfflineMapRegion(
    val id: String,
    val name: String,
    val bounds: OfflineMapBounds,
    val minZoom: Int,
    val maxZoom: Int,
    val tileCount: Int,
    val estimatedSizeBytes: Long,
    val downloadedAtMillis: Long
)

enum class OfflineDetailPreset(
    val label: String,
    val subtitle: String,
    val minZoom: Int,
    val maxZoom: Int
) {
    OVERVIEW(
        label = "Overview",
        subtitle = "Z9–Z13 • City & trunk roads",
        minZoom = 9,
        maxZoom = 13
    ),
    NAVIGATION(
        label = "Navigation",
        subtitle = "Z10–Z15 • Street-level routes",
        minZoom = 10,
        maxZoom = 15
    ),
    STREET_HD(
        label = "Street HD",
        subtitle = "Z11–Z16 • High-detail estates",
        minZoom = 11,
        maxZoom = 16
    )
}

data class TileCoordinate(
    val zoom: Int,
    val x: Int,
    val y: Int
)

/**
 * Pure Kotlin Web Mercator (EPSG:3857) tile math, region estimation, and cache sizing utilities
 * aligned with osmdroid's Slippy Map tile indexing.
 */
object OfflineTileMath {

    /**
     * Conservative cap per region download to keep OSM tile server usage respectful
     * and avoid multi-hundred-megabyte accidental downloads on mobile data.
     */
    const val MAX_TILES_PER_REGION = 2_500

    /**
     * Average compressed PNG size of an OpenStreetMap Mapnik tile (~22 KB).
     */
    const val AVG_TILE_SIZE_BYTES = 22L * 1024L

    /**
     * Converts WGS84 latitude/longitude to Slippy Map tile (x, y) at [zoom].
     */
    fun latLonToTile(lat: Double, lon: Double, zoom: Int): Pair<Int, Int> {
        val z = zoom.coerceIn(0, 19)
        val n = 1 shl z
        val clampedLon = lon.coerceIn(-180.0, 179.999999)
        val clampedLat = lat.coerceIn(-OfflineMapBounds.MAX_MERCATOR_LAT, OfflineMapBounds.MAX_MERCATOR_LAT)

        val x = floor((clampedLon + 180.0) / 360.0 * n).toInt().coerceIn(0, n - 1)
        val latRad = Math.toRadians(clampedLat)
        val y = floor((1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n)
            .toInt()
            .coerceIn(0, n - 1)

        return x to y
    }

    /**
     * Counts the exact number of tiles required to cover [bounds] across [minZoom]..[maxZoom].
     * Caps at [Int.MAX_VALUE] to avoid overflow on huge world-wide high-zoom selections.
     */
    fun countTiles(bounds: OfflineMapBounds, minZoom: Int, maxZoom: Int): Int {
        val norm = bounds.normalized()
        val zMin = min(minZoom, maxZoom).coerceIn(0, 19)
        val zMax = max(minZoom, maxZoom).coerceIn(0, 19)

        var total = 0L
        for (z in zMin..zMax) {
            val (minX, minY) = latLonToTile(norm.north, norm.west, z)
            val (maxX, maxY) = latLonToTile(norm.south, norm.east, z)
            val width = (max(minX, maxX) - min(minX, maxX) + 1).toLong()
            val height = (max(minY, maxY) - min(minY, maxY) + 1).toLong()
            total += width * height
            if (total > Int.MAX_VALUE) return Int.MAX_VALUE
        }
        return total.toInt()
    }

    /**
     * Enumerates all [TileCoordinate]s covering [bounds] across [minZoom]..[maxZoom],
     * ordered from lowest zoom (coarse overview) to highest zoom (street detail) so even
     * partially downloaded regions remain immediately usable.
     */
    fun enumerateTiles(
        bounds: OfflineMapBounds,
        minZoom: Int,
        maxZoom: Int,
        maxLimit: Int = MAX_TILES_PER_REGION
    ): List<TileCoordinate> {
        val norm = bounds.normalized()
        val zMin = min(minZoom, maxZoom).coerceIn(0, 19)
        val zMax = max(minZoom, maxZoom).coerceIn(0, 19)
        val result = ArrayList<TileCoordinate>()

        for (z in zMin..zMax) {
            val (x1, y1) = latLonToTile(norm.north, norm.west, z)
            val (x2, y2) = latLonToTile(norm.south, norm.east, z)
            val xStart = min(x1, x2)
            val xEnd = max(x1, x2)
            val yStart = min(y1, y2)
            val yEnd = max(y1, y2)

            for (x in xStart..xEnd) {
                for (y in yStart..yEnd) {
                    if (result.size >= maxLimit) return result
                    result.add(TileCoordinate(zoom = z, x = x, y = y))
                }
            }
        }
        return result
    }

    /**
     * Computes tiles unique to [target] that are not covered by any region in [remainingRegions],
     * so deleting one offline region preserves shared tiles for overlapping regions.
     */
    fun exclusiveTilesForDeletion(
        target: OfflineMapRegion,
        remainingRegions: List<OfflineMapRegion>
    ): List<TileCoordinate> {
        val targetTiles = enumerateTiles(target.bounds, target.minZoom, target.maxZoom, maxLimit = MAX_TILES_PER_REGION * 2)
        if (remainingRegions.isEmpty()) return targetTiles

        val keptSet = HashSet<TileCoordinate>()
        for (region in remainingRegions) {
            keptSet.addAll(
                enumerateTiles(region.bounds, region.minZoom, region.maxZoom, maxLimit = MAX_TILES_PER_REGION * 2)
            )
        }
        return targetTiles.filterNot { it in keptSet }
    }

    fun estimateDownloadBytes(tileCount: Int): Long =
        tileCount.coerceAtLeast(0).toLong() * AVG_TILE_SIZE_BYTES

    fun formatStorageSize(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1024L -> "$safe B"
            safe < 1024L * 1024L -> String.format(Locale.UK, "%.0f KB", safe / 1024.0)
            safe < 1024L * 1024L * 1024L -> String.format(Locale.UK, "%.1f MB", safe / (1024.0 * 1024.0))
            else -> String.format(Locale.UK, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
        }
    }

    /**
     * Computes a padded bounding box covering a list of (lat, lon) points (e.g. pinned fleet jobs).
     * Ensures even a single job pin gets a practical surrounding navigation radius (~3.5 km).
     */
    fun boundsFromCoordinates(
        points: List<Pair<Double, Double>>,
        padDegrees: Double = 0.035
    ): OfflineMapBounds? {
        if (points.isEmpty()) return null
        var minLat = Double.POSITIVE_INFINITY
        var maxLat = Double.NEGATIVE_INFINITY
        var minLon = Double.POSITIVE_INFINITY
        var maxLon = Double.NEGATIVE_INFINITY

        for ((lat, lon) in points) {
            if (lat < minLat) minLat = lat
            if (lat > maxLat) maxLat = lat
            if (lon < minLon) minLon = lon
            if (lon > maxLon) maxLon = lon
        }

        val latSpan = maxLat - minLat
        val lonSpan = maxLon - minLon
        val effectiveLatPad = max(padDegrees, latSpan * 0.12)
        val effectiveLonPad = max(padDegrees * 1.3, lonSpan * 0.12)

        return OfflineMapBounds(
            north = maxLat + effectiveLatPad,
            south = minLat - effectiveLatPad,
            east = maxLon + effectiveLonPad,
            west = minLon - effectiveLonPad
        ).normalized()
    }
}
