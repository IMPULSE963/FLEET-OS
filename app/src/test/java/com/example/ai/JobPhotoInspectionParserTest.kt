package com.example.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JobPhotoInspectionParserTest {

    @Test
    fun `parses valid JSON with debris types, equipment status, hazards, and summary`() {
        val raw = """
            ```json
            {
              "debrisTypes": ["Timber", "Cardboard", "timber", "Scrap Metal"],
              "equipmentCondition": "ATTENTION",
              "equipmentStatus": "Tail lift operational; rear ratchet strap appears frayed",
              "hazards": ["Exposed nails", "Sharp metal edges"],
              "summary": "Approx. half-Luton load of mixed renovation timber and cardboard. Replace frayed strap before transit."
            }
            ```
        """.trimIndent()

        val result = JobPhotoInspectionParser.parse(raw)
        assertTrue(result is JobPhotoParseResult.Success)
        val parsed = (result as JobPhotoParseResult.Success).inspection

        assertEquals(listOf("Timber", "Cardboard", "Scrap Metal"), parsed.debrisTypes)
        assertEquals("Timber, Cardboard, Scrap Metal", parsed.debrisTypesCsv)
        assertEquals(EquipmentConditionLevel.ATTENTION, parsed.equipmentConditionLevel)
        assertEquals(
            "Attention Needed: Tail lift operational; rear ratchet strap appears frayed",
            parsed.formattedEquipmentStatus
        )
        assertTrue(parsed.formattedSummary!!.contains("Hazards: Exposed nails, Sharp metal edges"))
    }

    @Test
    fun `handles photo with equipment only and no debris`() {
        val raw = """
            {
              "debrisTypes": [],
              "equipmentCondition": "OPERATIONAL",
              "equipmentStatus": "Luton van loaded cleanly with blankets and sack barrow secured",
              "hazards": [],
              "summary": "Equipment ready for departure."
            }
        """.trimIndent()

        val result = JobPhotoInspectionParser.parse(raw)
        assertTrue(result is JobPhotoParseResult.Success)
        val parsed = (result as JobPhotoParseResult.Success).inspection

        assertNull(parsed.debrisTypesCsv)
        assertEquals(EquipmentConditionLevel.OPERATIONAL, parsed.equipmentConditionLevel)
        assertEquals(
            "Operational: Luton van loaded cleanly with blankets and sack barrow secured",
            parsed.formattedEquipmentStatus
        )
        assertEquals("Equipment ready for departure.", parsed.formattedSummary)
    }

    @Test
    fun `returns failure for malformed or empty JSON`() {
        assertTrue(JobPhotoInspectionParser.parse("") is JobPhotoParseResult.Failure)
        assertTrue(JobPhotoInspectionParser.parse("{ broken json") is JobPhotoParseResult.Failure)
        assertTrue(
            JobPhotoInspectionParser.parse("""{"debrisTypes":[],"equipmentStatus":null,"summary":""}""")
                is JobPhotoParseResult.Failure
        )
    }
}
