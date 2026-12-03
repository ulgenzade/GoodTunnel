package com.goodtunnel.app

import com.goodtunnel.app.diagnostics.SpeedTestEngine
import com.goodtunnel.app.diagnostics.SpeedTestProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    @Test
    fun parseOoklaServersJson_parsesHttpUrlWithHttpsFunctionalAndHostField() {
        val sampleJson = """
            [
              {
                "url": "http://ankara.hizinitestet.com:8080/speedtest/upload.php",
                "name": "Ankara",
                "country": "Turkey",
                "sponsor": "Turkcell",
                "id": "73436",
                "https_functional": 1,
                "host": "ankara.hizinitestet.com:8080"
              },
              {
                "url": "http://speedtest.vodafone.com.tr:8080/speedtest/upload.php",
                "name": "Ankara",
                "country": "Turkey",
                "sponsor": "Vodafone TR",
                "id": "2097",
                "https_functional": 1,
                "host": "speedtest.vodafone.com.tr.prod.hosts.ooklaserver.net:8080"
              },
              {
                "url": "http://legacy.example.com:8080/speedtest/upload.php",
                "name": "Legacy",
                "country": "Turkey",
                "sponsor": "Disabled",
                "id": "999",
                "https_functional": 0,
                "host": "legacy.example.com:8080"
              }
            ]
        """.trimIndent()

        val servers = SpeedTestEngine.parseOoklaServersJson(sampleJson)
        assertEquals(2, servers.size)

        val first = servers[0]
        assertEquals("ookla-73436", first.id)
        assertEquals(SpeedTestProvider.OOKLA, first.provider)
        assertEquals("Turkcell", first.name)
        assertEquals("Ankara", first.location)
        assertEquals("ankara.hizinitestet.com", first.host)
        assertEquals(8080, first.port)
        assertTrue(first.useTls)
        assertEquals("/hello", first.pingPath)
        assertEquals("/download?size=25000000", first.downloadPath)
        assertEquals("/upload", first.uploadPath)
        assertEquals("Ankara • Turkcell", SpeedTestEngine.formatServerLabel(first))

        val second = servers[1]
        assertEquals("speedtest.vodafone.com.tr.prod.hosts.ooklaserver.net", second.host)
        assertEquals(8080, second.port)
    }

    @Test
    fun formatCloudflareColoLabel_mapsKnownCitiesAndUnknownCodes() {
        assertEquals("İstanbul • Cloudflare (IST)", SpeedTestEngine.formatCloudflareColoLabel("IST"))
        assertEquals("Amsterdam • Cloudflare (AMS)", SpeedTestEngine.formatCloudflareColoLabel("ams"))
        assertEquals("Cloudflare Edge (XYZ)", SpeedTestEngine.formatCloudflareColoLabel("XYZ"))
        assertEquals("Cloudflare Edge", SpeedTestEngine.formatCloudflareColoLabel(null))
    }

    @Test
    fun buildOoklaServersUrl_handlesEmptyAndEncodedSearchQueries() {
        assertEquals(
            "https://www.speedtest.net/api/js/servers?engine=js&https_functional=true&limit=12",
            SpeedTestEngine.buildOoklaServersUrl(limit = 12, searchQuery = null)
        )
        assertEquals(
            "https://www.speedtest.net/api/js/servers?engine=js&https_functional=true&limit=12",
            SpeedTestEngine.buildOoklaServersUrl(limit = 12, searchQuery = "   ")
        )
        assertEquals(
            "https://www.speedtest.net/api/js/servers?engine=js&https_functional=true&limit=8&search=Istanbul",
            SpeedTestEngine.buildOoklaServersUrl(limit = 8, searchQuery = "Istanbul")
        )
        assertEquals(
            "https://www.speedtest.net/api/js/servers?engine=js&https_functional=true&limit=20&search=New+York",
            SpeedTestEngine.buildOoklaServersUrl(limit = 20, searchQuery = " New York ")
        )
    }
}
