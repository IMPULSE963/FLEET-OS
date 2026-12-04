package com.example.data.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineTileMathTest {

    @Test
    fun latLonToTileMatchesStandardSlippyMapCoordinates() {
        // Zoom 0 always maps to (0, 0)
        assertEquals(0 to 0, OfflineTileMath.latLonToTile(51.5074, -0.1278, 0))

        // London (51.5074, -0.1278) at zoom 10 -> x = 511, y = 340
        val (x10, y10) = OfflineTileMath.latLonToTile(51.5074, -0.1278, 10)
        assertEquals(511, x10)
        assertEquals(340, y10)

        // Equator & Prime Meridian at zoom 2 -> x = 2, y = 2
        val (x2, y2) = OfflineTileMath.latLonToTile(0.0, 0.0, 2)
        assertEquals(2, x2)
        assertEquals(2, y2)
    }

    @Test
    fun countAndEnumerateTilesOrderCoarseToFineAndRespectLimit() {
        val centralLondon = OfflineMapBounds(
            north = 51.53,
            south = 51.49,
            east = -0.08,
            west = -0.16
        )

        val count = OfflineTileMath.countTiles(centralLondon, minZoom = 10, maxZoom = 13)
        val tiles = OfflineTileMath.enumerateTiles(centralLondon, minZoom = 10, maxZoom = 13)

        assertTrue(count > 0)
        assertEquals(count, tiles.size)
        // Must be ordered from lowest zoom to highest zoom so partial caches are still navigable
        assertEquals(10, tiles.first().zoom)
        assertEquals(13, tiles.last().zoom)
        assertEquals(tiles.size, tiles.toSet().size)

        // Limit enforcement
        val capped = OfflineTileMath.enumerateTiles(centralLondon, minZoom = 10, maxZoom = 15, maxLimit = 10)
        assertEquals(10, capped.size)
    }

    @Test
    fun exclusiveTilesForDeletionPreservesOverlappingRegions() {
        val regionA = OfflineMapRegion(
            id = "a",
            name = "West Sector",
            bounds = OfflineMapBounds(north = 51.53, south = 51.49, east = -0.10, west = -0.20),
            minZoom = 11,
            maxZoom = 12,
            tileCount = 0,
            estimatedSizeBytes = 0L,
            downloadedAtMillis = 1L
        )
        val regionB = OfflineMapRegion(
            id = "b",
            name = "East Sector",
            bounds = OfflineMapBounds(north = 51.53, south = 51.49, east = 0.00, west = -0.14),
            minZoom = 11,
            maxZoom = 12,
            tileCount = 0,
            estimatedSizeBytes = 0L,
            downloadedAtMillis = 2L
        )

        val allA = OfflineTileMath.enumerateTiles(regionA.bounds, regionA.minZoom, regionA.maxZoom).toSet()
        val allB = OfflineTileMath.enumerateTiles(regionB.bounds, regionB.minZoom, regionB.maxZoom).toSet()
        val shared = allA.intersect(allB)
        assertTrue(shared.isNotEmpty())

        val exclusiveToA = OfflineTileMath.exclusiveTilesForDeletion(regionA, listOf(regionB)).toSet()
        assertTrue(exclusiveToA.intersect(allB).isEmpty())
        assertEquals(allA - allB, exclusiveToA)
    }

    @Test
    fun boundsFromCoordinatesHandlesEmptySingleAndMultiplePins() {
        assertNull(OfflineTileMath.boundsFromCoordinates(emptyList()))

        val single = OfflineTileMath.boundsFromCoordinates(listOf(51.5074 to -0.1278))
        assertNotNull(single)
        assertTrue(single!!.north > 51.5074)
        assertTrue(single.south < 51.5074)
        assertTrue(single.east > -0.1278)
        assertTrue(single.west < -0.1278)

        val multi = OfflineTileMath.boundsFromCoordinates(
            listOf(51.50 to -0.12, 51.60 to 0.02)
        )
        assertNotNull(multi)
        assertTrue(multi!!.north > 51.60)
        assertTrue(multi.south < 51.50)
        assertTrue(multi.east > 0.02)
        assertTrue(multi.west < -0.12)
    }

    @Test
    fun formatStorageSizeAndNormalizationWorkAcrossScales() {
        assertEquals("512 B", OfflineTileMath.formatStorageSize(512L))
        assertEquals("22 KB", OfflineTileMath.formatStorageSize(22L * 1024L))
        assertEquals("12.5 MB", OfflineTileMath.formatStorageSize((12.5 * 1024.0 * 1024.0).toLong()))

        // Reversed bounds get normalized properly
        val reversed = OfflineMapBounds(north = 50.0, south = 52.0, east = -1.0, west = 1.0).normalized()
        assertEquals(52.0, reversed.north, 1e-6)
        assertEquals(50.0, reversed.south, 1e-6)
        assertEquals(1.0, reversed.east, 1e-6)
        assertEquals(-1.0, reversed.west, 1e-6)
    }
}
