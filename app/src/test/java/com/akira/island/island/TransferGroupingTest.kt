package com.akira.island.island

import com.akira.island.core.*
import com.akira.island.data.IslandSettings
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class TransferGroupingTest {
    @Test fun eachOperationKeepsItsOwnSpeedAndEta() {
        val a = ProgressInfo("a", "test.a", "File", null, 50, 100, false, 1, TransferDetails(1000.0, etaSeconds = 40))
        val b = a.copy(key = "b", progress = 100, transferDetails = TransferDetails(100000.0, etaSeconds = 10))
        val activities = progressActivities(listOf(a, b))
        assertEquals(2, activities.size)
        assertEquals(a, activities[0].p)
        assertEquals(b, activities[1].p)
        assertEquals(TransferDetails(1000.0, etaSeconds = 40), activities[0].p.transferDetails)
        assertEquals(TransferDetails(100000.0, etaSeconds = 10), activities[1].p.transferDetails)
        assertTrue(progressActivities(listOf(a, b.copy(indeterminate = true)))[1].p.indeterminate)
    }
    @Test fun oldSettingsDoNotEnablePollingAndAllExistingChoicesSurvive() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val old = json.decodeFromString<IslandSettings>("""{"width":142,"backdropBlur":true,"showPlayerBattery":true,"cardProgress":true}""")
        assertFalse(old.showNetworkRate)
        assertTrue(old.backdropBlur); assertTrue(old.showPlayerBattery); assertEquals(142, old.width)
        val enabled = old.copy(showNetworkRate = true)
        assertEquals(enabled, json.decodeFromString<IslandSettings>(json.encodeToString(enabled)))
    }
}
