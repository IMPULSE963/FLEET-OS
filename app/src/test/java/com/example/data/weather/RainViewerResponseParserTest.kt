package com.example.data.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RainViewerResponseParserTest {

    @Test
    fun `parseWeatherMapsResponse extracts host, sorted past frames, and builds valid clamped tile URL`() {
        val rawJson = """
            {
              "version": "2.0",
              "generated": 1733170200,
              "host": "https://tilecache.rainviewer.com",
              "radar": {
                "past": [
                  { "time": 1733169000, "path": "/v2/radar/1733169000" },
                  { "time": 1733169600, "path": "/v2/radar/1733169600" },
                  { "time": 1733168400, "path": "/v2/radar/1733168400" }
                ]
              }
            }
        """.trimIndent()

        val result = RainViewerResponseParser.parseWeatherMapsResponse(rawJson)
        assertTrue(result.isSuccess)
        val metadata = result.getOrThrow()

        assertEquals("https://tilecache.rainviewer.com", metadata.host)
        assertEquals(3, metadata.frames.size)
        val latest = metadata.latestFrame!!
        assertEquals(1733169600L, latest.timestampSeconds)

        // Zoom 6 passes through; zoom 12 clamps to free-tier max zoom 7
        assertEquals(
            "https://tilecache.rainviewer.com/v2/radar/1733169600/256/6/31/21/2/1_1.png",
            metadata.buildTileUrl(latest, zoom = 6, x = 31, y = 21)
        )
        assertEquals(
            "https://tilecache.rainviewer.com/v2/radar/1733169600/256/7/63/42/2/1_1.png",
            metadata.buildTileUrl(latest, zoom = 12, x = 63, y = 42)
        )
    }

    @Test
    fun `parseWeatherMapsResponse fails when host or radar frames are missing`() {
        val missingHost = RainViewerResponseParser.parseWeatherMapsResponse("""{"radar":{"past":[]}}""")
        assertTrue(missingHost.isFailure)

        val emptyPast = RainViewerResponseParser.parseWeatherMapsResponse(
            """{"host":"https://tilecache.rainviewer.com","radar":{"past":[]}}"""
        )
        assertTrue(emptyPast.isFailure)

        val malformed = RainViewerResponseParser.parseWeatherMapsResponse("{ invalid json")
        assertTrue(malformed.isFailure)
    }
}
