package com.goodtunnel.app

import com.goodtunnel.app.profile.DpiProfile
import com.goodtunnel.app.selector.ProfileEvaluation
import com.goodtunnel.app.selector.SmartProfileSelector
import com.goodtunnel.app.selector.TargetCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartProfileSelectorTest {

    @Test
    fun normalizeDomain_validInputs_returnsNormalizedDomain() {
        assertEquals(
            "eksisozluk.com",
            SmartProfileSelector.normalizeDomain("https://eksisozluk.com/baslik")
        )
        assertEquals(
            "discord.com",
            SmartProfileSelector.normalizeDomain("  DISCORD.COM  ")
        )
    }

    @Test
    fun normalizeDomain_invalidInputs_returnsNull() {
        assertNull(SmartProfileSelector.normalizeDomain(""))
        assertNull(SmartProfileSelector.normalizeDomain("http://"))
        assertNull(SmartProfileSelector.normalizeDomain("gecersiz bosluk.com"))
        assertNull(SmartProfileSelector.normalizeDomain("localhost"))
    }

    @Test
    fun defaultTargets_withCustomDomain_containsBtkBlockedAndCustomTargets() {
        val targets = SmartProfileSelector.defaultTargets(listOf("vsco.co"))

        assertFalse(targets.any { it.host == "www.wikipedia.org" })
        assertTrue(targets.any { it.host == "devforum.roblox.com" && it.category == TargetCategory.ROBLOX_R1 })

        val btkHosts = targets
            .filter { it.category == TargetCategory.BTK_BLOCKED }
            .map { it.host }
        assertTrue(
            btkHosts.containsAll(
                listOf(
                    "www.wattpad.com",
                    "pastebin.com",
                    "imgur.com",
                    "onlyfans.com",
                    "archive.org",
                    "eksisozluk.com"
                )
            )
        )

        val customHosts = targets
            .filter { it.category == TargetCategory.CUSTOM }
            .map { it.host }
        assertEquals(listOf("vsco.co"), customHosts)
    }

    @Test
    fun profileEvaluation_successPercent_computesExpectedPercentages() {
        val dummyProfile = DpiProfile(
            id = "test-profile",
            name = "Test Profile",
            ciadpiArgs = listOf("-s1")
        )

        val zeroEval = ProfileEvaluation(
            profile = dummyProfile,
            passedCount = 0,
            totalCount = 0,
            averageLatencyMs = 0L,
            targetResults = emptyList()
        )
        val halfEval = ProfileEvaluation(
            profile = dummyProfile,
            passedCount = 5,
            totalCount = 10,
            averageLatencyMs = 120L,
            targetResults = emptyList()
        )
        val fullEval = ProfileEvaluation(
            profile = dummyProfile,
            passedCount = 11,
            totalCount = 11,
            averageLatencyMs = 85L,
            targetResults = emptyList()
        )

        assertEquals(0, zeroEval.successPercent)
        assertEquals(50, halfEval.successPercent)
        assertEquals(100, fullEval.successPercent)
    }
}
