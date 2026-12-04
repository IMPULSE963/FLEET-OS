package com.example.util

import com.example.data.db.ClientProfileEntity
import com.example.data.db.CrewMemberEntity
import com.example.data.db.JobEntity
import com.example.data.db.JobStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PeopleHistoryMatcherTest {

    private val sampleJobs = listOf(
        JobEntity(
            id = 1L,
            title = "3 Bed House Move",
            clientName = "Ross Bennett",
            clientPhone = "07700 900412",
            pickupAddress = "14 Green Lane, Northwood, HA6 3QU",
            dropoffAddress = "28 Sea Road, Rustington, BN16 2TW",
            startDateTime = 3_000L,
            crew = "Grzes, Paul",
            status = JobStatus.PLANNED
        ),
        JobEntity(
            id = 2L,
            title = "Office Relocation",
            clientName = "Claire Hughes",
            clientPhone = "07700-900-199",
            pickupAddress = "22 Clarendon Road, Watford, WD17 1ET",
            dropoffAddress = "5 Cornmarket Street, Oxford, OX1 1DP",
            startDateTime = 2_000L,
            crew = "Grzes + Paul / Dan",
            status = JobStatus.DONE
        ),
        JobEntity(
            id = 3L,
            title = "Cancelled Studio Clear",
            clientName = "Adam Nowak",
            clientPhone = "07700 900777",
            pickupAddress = "10 High St, London, SW1A 1AA",
            startDateTime = 1_000L,
            crew = "Tomek, Lukasz",
            status = JobStatus.CANCELLED
        )
    )

    @Test
    fun parseCrewTokensHandlesDelimitersAndDeduplicates() {
        val tokens = PeopleHistoryMatcher.parseCrewTokens("Grzes, Paul + Dan / grzes & Tomek")
        assertEquals(listOf("Grzes", "Paul", "Dan", "Tomek"), tokens)
    }

    @Test
    fun crewProfileLinksMatchingJobsAndComputesStats() {
        val grzes = CrewMemberEntity(id = 1L, name = "Grzes", role = "Lead Driver")
        val dan = CrewMemberEntity(id = 2L, name = "Dan", role = "Porter")

        val profiles = PeopleHistoryMatcher.buildCrewProfilesWithHistory(listOf(grzes, dan), sampleJobs)
        val grzesProfile = profiles.first { it.member.id == 1L }
        val danProfile = profiles.first { it.member.id == 2L }

        assertEquals(2, grzesProfile.totalMoves)
        assertEquals(1, grzesProfile.completedMoves)
        assertEquals(1, grzesProfile.activeMoves)
        assertEquals(listOf(1L, 2L), grzesProfile.jobs.map { it.id }) // newest first

        assertEquals(1, danProfile.totalMoves)
        assertEquals(1, danProfile.completedMoves)
        assertEquals(0, danProfile.activeMoves)
    }

    @Test
    fun clientMatchingWorksByNameOrNormalizedPhoneDigits() {
        val claireByPhoneOnly = ClientProfileEntity(
            id = 10L,
            name = "Clarendon Consulting",
            phone = "07700900199"
        )
        val rossByName = ClientProfileEntity(
            id = 11L,
            name = "ross bennett",
            phone = null
        )

        val profiles = PeopleHistoryMatcher.buildClientProfilesWithHistory(
            clients = listOf(claireByPhoneOnly, rossByName),
            allJobs = sampleJobs
        )

        assertEquals(1, profiles.first { it.client.id == 10L }.totalMoves)
        assertEquals(1, profiles.first { it.client.id == 11L }.totalMoves)
        assertFalse(PeopleHistoryMatcher.clientMatchesJob(rossByName, sampleJobs[2]))
    }

    @Test
    fun discoveryFindsUnprofiledCrewAndClientsFromJobs() {
        val savedCrew = listOf(CrewMemberEntity(id = 1L, name = "Grzes"), CrewMemberEntity(id = 2L, name = "Paul"))
        val unprofiledCrew = PeopleHistoryMatcher.findUnprofiledCrewNames(savedCrew, sampleJobs)
        assertEquals(listOf("Dan", "Tomek", "Lukasz"), unprofiledCrew)

        val savedClients = listOf(ClientProfileEntity(id = 1L, name = "Ross Bennett"))
        val unprofiledClients = PeopleHistoryMatcher.findUnprofiledClients(savedClients, sampleJobs)
        assertEquals(listOf("Claire Hughes", "Adam Nowak"), unprofiledClients.map { it.name })
    }

    @Test
    fun filterRemovalHistoryAndToggleCrewFieldWorkCorrectly() {
        val completed = PeopleHistoryMatcher.filterRemovalHistory(sampleJobs, RemovalHistoryFilter.COMPLETED)
        assertEquals(listOf(2L), completed.map { it.id })

        val searched = PeopleHistoryMatcher.filterRemovalHistory(sampleJobs, RemovalHistoryFilter.ALL, query = "watford")
        assertEquals(listOf(2L), searched.map { it.id })

        val summary = PeopleHistoryMatcher.computeHistorySummary(sampleJobs)
        assertEquals(1, summary.completedCount)
        assertEquals(1, summary.activeCount)
        assertEquals(1, summary.cancelledCount)
        assertEquals(3, summary.uniqueClientsCount)

        val added = PeopleHistoryMatcher.toggleCrewMemberInField("Grzes, Paul", "Tomek")
        assertEquals("Grzes, Paul, Tomek", added)
        val removed = PeopleHistoryMatcher.toggleCrewMemberInField(added, "paul")
        assertEquals("Grzes, Tomek", removed)
        assertTrue(PeopleHistoryMatcher.crewMatchesJob("Tomek", sampleJobs[2]))
    }
}
