package com.example.data.traffic

import com.example.util.RouteSegmentType
import com.example.util.TrafficSeverity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TomTomResponseParserTest {

    @Test
    fun `parseMatrixResponse extracts valid origin-destination cells and ignores empty summaries`() {
        val rawJson = """
            {
              "data": [
                {
                  "originIndex": 0,
                  "destinationIndex": 1,
                  "routeSummary": {
                    "lengthInMeters": 12450,
                    "travelTimeInSeconds": 1320,
                    "trafficDelayInSeconds": 240
                  }
                },
                {
                  "originIndex": 0,
                  "destinationIndex": 0,
                  "routeSummary": {
                    "lengthInMeters": 0,
                    "travelTimeInSeconds": 0,
                    "trafficDelayInSeconds": 0
                  }
                },
                {
                  "originIndex": 1,
                  "destinationIndex": 0
                }
              ]
            }
        """.trimIndent()

        val result = TomTomResponseParser.parseMatrixResponse(rawJson)
        assertTrue(result.isSuccess)
        val matrix = result.getOrThrow()
        assertEquals(1, matrix.size)

        val cell = matrix[0 to 1]!!
        assertEquals(12450, cell.lengthInMeters)
        assertEquals(1320, cell.travelTimeInSeconds)
        assertEquals(240, cell.trafficDelayInSeconds)
    }

    @Test
    fun `parseMatrixResponse returns failure on malformed json`() {
        val result = TomTomResponseParser.parseMatrixResponse("{ not valid json")
        assertTrue(result.isFailure)
    }

    @Test
    fun `parseCalculateRouteResponse parses summary, legs, and traffic sections only`() {
        val rawJson = """
            {
              "routes": [
                {
                  "summary": {
                    "lengthInMeters": 18500,
                    "travelTimeInSeconds": 1950,
                    "trafficDelayInSeconds": 480
                  },
                  "legs": [
                    {
                      "summary": {
                        "lengthInMeters": 5000,
                        "travelTimeInSeconds": 420,
                        "trafficDelayInSeconds": 30
                      },
                      "points": [
                        { "latitude": 51.500, "longitude": -0.100 },
                        { "latitude": 51.505, "longitude": -0.105 },
                        { "latitude": 51.510, "longitude": -0.110 }
                      ]
                    },
                    {
                      "summary": {
                        "lengthInMeters": 13500,
                        "travelTimeInSeconds": 1530,
                        "trafficDelayInSeconds": 450
                      },
                      "points": [
                        { "latitude": 51.510, "longitude": -0.110 },
                        { "latitude": 51.520, "longitude": -0.120 },
                        { "latitude": 51.530, "longitude": -0.130 },
                        { "latitude": 51.540, "longitude": -0.140 },
                        { "latitude": 51.550, "longitude": -0.150 }
                      ]
                    }
                  ],
                  "sections": [
                    {
                      "startPointIndex": 0,
                      "endPointIndex": 7,
                      "sectionType": "COUNTRY"
                    },
                    {
                      "startPointIndex": 4,
                      "endPointIndex": 6,
                      "sectionType": "TRAFFIC",
                      "magnitudeOfDelay": "MAJOR",
                      "delay": 420
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val result = TomTomResponseParser.parseCalculateRouteResponse(rawJson)
        assertTrue(result.isSuccess)
        val parsed = result.getOrThrow()

        assertEquals(18500, parsed.totalLengthInMeters)
        assertEquals(1950, parsed.totalTravelTimeInSeconds)
        assertEquals(480, parsed.totalTrafficDelayInSeconds)
        assertEquals(2, parsed.legs.size)
        assertEquals(3, parsed.legs[0].points.size)
        assertEquals(5, parsed.legs[1].points.size)
        assertEquals(1, parsed.trafficSections.size)
        assertEquals(TrafficSeverity.HEAVY, parsed.trafficSections.single().severity)
        assertEquals(4, parsed.trafficSections.single().startPointIndex)
        assertEquals(6, parsed.trafficSections.single().endPointIndex)
    }

    @Test
    fun `parseCalculateRouteResponse fails when routes list is empty`() {
        val result = TomTomResponseParser.parseCalculateRouteResponse("""{"routes":[]}""")
        assertTrue(result.isFailure)
    }

    @Test
    fun `buildTrafficGeometrySegments slices global TRAFFIC indices across TRANSIT and JOB_LEG legs`() {
        val rawJson = """
            {
              "routes": [
                {
                  "summary": {
                    "lengthInMeters": 20000,
                    "travelTimeInSeconds": 2100,
                    "trafficDelayInSeconds": 540
                  },
                  "legs": [
                    {
                      "summary": {
                        "lengthInMeters": 6000,
                        "travelTimeInSeconds": 480,
                        "trafficDelayInSeconds": 20
                      },
                      "points": [
                        { "latitude": 51.500, "longitude": -0.100 },
                        { "latitude": 51.505, "longitude": -0.105 },
                        { "latitude": 51.510, "longitude": -0.110 }
                      ]
                    },
                    {
                      "summary": {
                        "lengthInMeters": 14000,
                        "travelTimeInSeconds": 1620,
                        "trafficDelayInSeconds": 520
                      },
                      "points": [
                        { "latitude": 51.510, "longitude": -0.110 },
                        { "latitude": 51.520, "longitude": -0.120 },
                        { "latitude": 51.530, "longitude": -0.130 },
                        { "latitude": 51.540, "longitude": -0.140 },
                        { "latitude": 51.550, "longitude": -0.150 }
                      ]
                    }
                  ],
                  "sections": [
                    {
                      "startPointIndex": 4,
                      "endPointIndex": 5,
                      "sectionType": "TRAFFIC",
                      "magnitudeOfDelay": "MODERATE",
                      "delay": 150
                    },
                    {
                      "startPointIndex": 5,
                      "endPointIndex": 6,
                      "sectionType": "TRAFFIC",
                      "magnitudeOfDelay": "MAJOR",
                      "delay": 370
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val parsed = TomTomResponseParser.parseCalculateRouteResponse(rawJson).getOrThrow()
        val segments = TomTomResponseParser.buildTrafficGeometrySegments(
            route = parsed,
            legDescriptors = listOf(
                LegDescriptor(RouteSegmentType.TRANSIT, 1),
                LegDescriptor(RouteSegmentType.JOB_LEG, 1)
            )
        )

        // Leg 0 (global 0..2) -> 1 TRANSIT segment (FREE_FLOW)
        // Leg 1 (global 3..7):
        //   local 0..1 (global 3..4) -> FREE_FLOW
        //   local 1..2 (global 4..5) -> MODERATE
        //   local 2..3 (global 5..6) -> HEAVY
        //   local 3..4 (global 6..7) -> FREE_FLOW
        assertEquals(5, segments.size)

        assertEquals(RouteSegmentType.TRANSIT, segments[0].type)
        assertEquals(TrafficSeverity.FREE_FLOW, segments[0].severity)
        assertEquals(3, segments[0].points.size)

        assertEquals(RouteSegmentType.JOB_LEG, segments[1].type)
        assertEquals(TrafficSeverity.FREE_FLOW, segments[1].severity)
        assertEquals(2, segments[1].points.size)

        assertEquals(RouteSegmentType.JOB_LEG, segments[2].type)
        assertEquals(TrafficSeverity.MODERATE, segments[2].severity)
        assertEquals(150, segments[2].trafficDelaySeconds)

        assertEquals(RouteSegmentType.JOB_LEG, segments[3].type)
        assertEquals(TrafficSeverity.HEAVY, segments[3].severity)
        assertEquals(370, segments[3].trafficDelaySeconds)

        assertEquals(RouteSegmentType.JOB_LEG, segments[4].type)
        assertEquals(TrafficSeverity.FREE_FLOW, segments[4].severity)
        assertEquals(2, segments[4].points.size)
    }
}
