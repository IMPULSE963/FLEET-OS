package com.example.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class GeminiJobParserTest {

    @Test
    fun `parses multi-job weekly schedule with English and Polish notes and preserves UK postcodes`() {
        val raw = """
            {
              "jobs": [
                {
                  "title": "Paul + Ross",
                  "clientName": "Ross Bennett",
                  "clientPhone": "07700 900412",
                  "pickupAddress": "14 Green Lane, Northwood, HA6 3QU",
                  "dropoffAddress": "28 Sea Road, Rustington, BN16 2TW",
                  "date": "2026-12-03",
                  "time": "08:00",
                  "crew": "Grzes, Paul",
                  "vehicles": "2x Luton",
                  "notes": "Pianino na parterze / heavy piano",
                  "confidence": 0.94,
                  "uncertainFields": []
                },
                {
                  "title": "Kowalski Przeprowadzka",
                  "clientName": "Marek Kowalski",
                  "clientPhone": null,
                  "pickupAddress": "GU1 4UT",
                  "dropoffAddress": "RG1 1LZ",
                  "date": "2026-12-04",
                  "time": "09:30",
                  "crew": "Grzes, Tomek",
                  "vehicles": "1x Luton",
                  "notes": "2 pietro bez windy",
                  "confidence": 0.62,
                  "uncertainFields": ["clientPhone", "time"]
                }
              ]
            }
        """.trimIndent()

        val result = GeminiJobParser.parse(raw)
        assertTrue(result is GeminiParseResult.Success)
        val jobs = (result as GeminiParseResult.Success).jobs
        assertEquals(2, jobs.size)

        val first = jobs[0]
        assertEquals("Paul + Ross", first.title)
        assertEquals("14 Green Lane, Northwood, HA6 3QU", first.pickupAddress)
        assertEquals("28 Sea Road, Rustington, BN16 2TW", first.dropoffAddress)
        assertEquals(LocalDate.of(2026, 12, 3), first.date)
        assertEquals(LocalTime.of(8, 0), first.time)
        assertEquals("Grzes, Paul", first.crew)
        assertEquals("2x Luton", first.vehicles)
        assertFalse(first.isLowConfidence)

        val second = jobs[1]
        assertEquals("Kowalski Przeprowadzka", second.title)
        assertEquals("", second.clientPhone)
        assertEquals("GU1 4UT", second.pickupAddress)
        assertTrue(second.isLowConfidence)
        assertTrue("clientphone" in second.uncertainFields)
        assertTrue("time" in second.uncertainFields)
    }

    @Test
    fun `strips markdown json fences cleanly`() {
        val wrapped = """
            ```json
            {"jobs":[{"title":"Storage Run","clientName":null,"clientPhone":null,"pickupAddress":"WD17 1ET","dropoffAddress":null,"date":"2026-12-05","time":"07:15","crew":"Grzes","vehicles":"1x Luton","notes":null,"confidence":0.88,"uncertainFields":[]}]}
            ```
        """.trimIndent()

        val result = GeminiJobParser.parse(wrapped)
        assertTrue(result is GeminiParseResult.Success)
        val jobs = (result as GeminiParseResult.Success).jobs
        assertEquals(1, jobs.size)
        assertEquals("Storage Run", jobs[0].title)
        assertEquals(LocalTime.of(7, 15), jobs[0].time)
    }

    @Test
    fun `flags invalid date and missing pickup as uncertain without crashing`() {
        val raw = """
            {"jobs":[{"title":"Mystery Job","pickupAddress":null,"date":"not-a-date","time":"99:99","confidence":0.9,"uncertainFields":[]}]}
        """.trimIndent()

        val result = GeminiJobParser.parse(raw)
        assertTrue(result is GeminiParseResult.Success)
        val job = (result as GeminiParseResult.Success).jobs.single()
        assertNull(job.date)
        assertNull(job.time)
        assertTrue("date" in job.uncertainFields)
        assertTrue("time" in job.uncertainFields)
        assertTrue("pickupaddress" in job.uncertainFields)
        assertTrue(job.isLowConfidence)
    }

    @Test
    fun `returns Failure with raw text on malformed JSON`() {
        val malformed = """{"jobs": [ { "title": "Broken", """
        val result = GeminiJobParser.parse(malformed)
        assertTrue(result is GeminiParseResult.Failure)
        val failure = result as GeminiParseResult.Failure
        assertEquals(malformed, failure.rawText)
    }

    @Test
    fun `returns Failure on empty string`() {
        val result = GeminiJobParser.parse("   ")
        assertTrue(result is GeminiParseResult.Failure)
    }

    @Test
    fun `system instruction embeds today ISO date`() {
        val prompt = GeminiJobParser.buildSystemInstruction(LocalDate.of(2026, 12, 1))
        assertTrue(prompt.contains("TODAY=2026-12-01"))
        assertTrue(prompt.contains("HA6 3QU"))
        assertTrue(prompt.contains("English and Polish"))
    }
}
