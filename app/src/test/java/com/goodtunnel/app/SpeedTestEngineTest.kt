package com.goodtunnel.app

import com.goodtunnel.app.diagnostics.SpeedTestEngine
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeedTestEngineTest {

    @Test
    fun calculateMbps_zeroOrNegativeInputs_returnsZero() {
        assertEquals(0.0, SpeedTestEngine.calculateMbps(0L, 1_000_000_000L), 0.0)
        assertEquals(0.0, SpeedTestEngine.calculateMbps(1_250_000L, 0L), 0.0)
        assertEquals(0.0, SpeedTestEngine.calculateMbps(0L, 0L), 0.0)
        assertEquals(0.0, SpeedTestEngine.calculateMbps(-100L, 1_000_000_000L), 0.0)
        assertEquals(0.0, SpeedTestEngine.calculateMbps(1_000L, -1L), 0.0)
    }

    @Test
    fun calculateMbps_validInputs_returnsExpectedMbps() {
        assertEquals(
            10.0,
            SpeedTestEngine.calculateMbps(1_250_000L, 1_000_000_000L),
            0.01
        )
        assertEquals(
            40.0,
            SpeedTestEngine.calculateMbps(10_000_000L, 2_000_000_000L),
            0.01
        )
    }

    @Test
    fun calculateJitterMs_emptyOrSingleSample_returnsZero() {
        assertEquals(0L, SpeedTestEngine.calculateJitterMs(emptyList()))
        assertEquals(0L, SpeedTestEngine.calculateJitterMs(listOf(25L)))
    }

    @Test
    fun calculateJitterMs_multipleSamples_returnsAverageConsecutiveDiff() {
        val samples = listOf(20L, 30L, 24L, 34L)
        assertEquals(8L, SpeedTestEngine.calculateJitterMs(samples))
    }
}
