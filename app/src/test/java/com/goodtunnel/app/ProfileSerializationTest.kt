package com.goodtunnel.app

import com.goodtunnel.app.profile.DnsConfig
import com.goodtunnel.app.profile.DpiProfile
import com.goodtunnel.app.profile.DpiRoutingMode
import com.goodtunnel.app.profile.ProfilePreferencesSnapshot
import com.goodtunnel.app.profile.ProfileRepository
import com.goodtunnel.app.profile.UdpConfig
import com.goodtunnel.app.profile.VerificationEntry
import com.goodtunnel.app.vpn.GoodTunnelVpnService
import java.io.File
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileSerializationTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun defaultProfilesJson_deserializesSuccessfully() {
        val assetFile = listOf(
            File("src/main/assets/profiles/default_profiles.json"),
            File("app/src/main/assets/profiles/default_profiles.json")
        ).firstOrNull { it.exists() }
            ?: error("default_profiles.json bulunamadı")

        val profiles = json.decodeFromString<List<DpiProfile>>(assetFile.readText())
        assertTrue("Varsayılan profil listesi boş olmamalı", profiles.isNotEmpty())
        assertFalse(profiles.any { it.id == "tr-omni-bypass" })
        assertTrue(profiles.any { it.id == "tr-genel-1" })
        assertTrue(profiles.any { it.id == "tr-superonline" })
        assertEquals("tr-genel-1", ProfilePreferencesSnapshot().selectedProfileId)

        val quicProfile = profiles.firstOrNull { it.id == "tr-alt-4" }
        assertTrue(quicProfile != null && quicProfile.udp.dropQuic)

        profiles.forEach { profile ->
            assertTrue("Profil id boş olmamalı", profile.id.isNotBlank())
            assertTrue("Profil name boş olmamalı", profile.name.isNotBlank())
            assertTrue("ciadpiArgs boş olmamalı: ${profile.id}", profile.ciadpiArgs.isNotEmpty())
        }
    }

    @Test
    fun dpiProfile_roundTripSerializationPreservesFields() {
        val original = DpiProfile(
            schemaVersion = 1,
            id = "custom-test",
            name = "Test Profili",
            description = "Birim test profili",
            ciadpiArgs = listOf("--split", "1+s", "--tlsrec", "3+s"),
            udp = UdpConfig(mode = "udp", dropQuic = true),
            dns = DnsConfig(
                type = "doh",
                server = "quad9",
                endpoint = "https://9.9.9.9/dns-query",
                bootstrapIp = "9.9.9.9"
            ),
            tags = listOf("TR", "Test"),
            verifiedOn = listOf(
                VerificationEntry(
                    isp = "TestISP",
                    connectionType = "Fiber",
                    date = "2026-11-27",
                    result = "ok",
                    note = "Başarılı"
                )
            )
        )

        val encoded = json.encodeToString(original)
        val decoded = json.decodeFromString<DpiProfile>(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun computeNetworkKey_isDeterministicAndDoesNotLeakPlainSsid() {
        val rawSsid = "EvInternetim_Gizli_5G"
        val key1 = ProfileRepository.computeNetworkKey("wifi", rawSsid)
        val key2 = ProfileRepository.computeNetworkKey("wifi", rawSsid)
        val differentSsidKey = ProfileRepository.computeNetworkKey("wifi", "KomsuAg_24G")
        val differentTransportKey = ProfileRepository.computeNetworkKey("cellular", rawSsid)

        assertEquals(key1, key2)
        assertNotEquals(key1, differentSsidKey)
        assertNotEquals(key1, differentTransportKey)

        assertFalse(key1.contains(rawSsid, ignoreCase = true))
        assertFalse(key1.contains("EvInternetim", ignoreCase = true))
        assertFalse(key1.contains("Gizli", ignoreCase = true))
        assertTrue(Regex("^wifi-[0-9a-f]{16}$").matches(key1))
    }

    @Test
    fun sanitizeWifiSsid_stripsQuotesAndRejectsUnknownPlaceholders() {
        assertEquals("Ev_WiFi_5G", ProfileRepository.sanitizeWifiSsid("\"Ev_WiFi_5G\""))
        assertEquals("Ofis Net", ProfileRepository.sanitizeWifiSsid("  \"Ofis Net\"  "))
        assertNull(ProfileRepository.sanitizeWifiSsid("<unknown ssid>"))
        assertNull(ProfileRepository.sanitizeWifiSsid("\"<unknown ssid>\""))
        assertNull(ProfileRepository.sanitizeWifiSsid("0x"))
        assertNull(ProfileRepository.sanitizeWifiSsid("   "))
        assertNull(ProfileRepository.sanitizeWifiSsid(null))
        assertEquals(32, ProfileRepository.sanitizeWifiSsid("\"" + "A".repeat(48) + "\"")?.length)
    }

    @Test
    fun formatCellularNetworkLabel_formatsOperatorNameAndFallsBack() {
        assertEquals("Mobil Ağ (Türk Telekom)", ProfileRepository.formatCellularNetworkLabel("Türk Telekom"))
        assertEquals("Mobil Ağ (Turkcell)", ProfileRepository.formatCellularNetworkLabel("  Turkcell "))
        assertEquals("Mobil Veri", ProfileRepository.formatCellularNetworkLabel(null))
        assertEquals("Mobil Veri", ProfileRepository.formatCellularNetworkLabel("   "))
    }

    @Test
    fun isGenericNetworkLabel_detectsGenericVsCustomLabels() {
        assertTrue(ProfileRepository.isGenericNetworkLabel(null))
        assertTrue(ProfileRepository.isGenericNetworkLabel(""))
        assertTrue(ProfileRepository.isGenericNetworkLabel("Wi-Fi Ağı"))
        assertTrue(ProfileRepository.isGenericNetworkLabel("Mobil Veri"))
        assertTrue(ProfileRepository.isGenericNetworkLabel("Kayıtlı Ağ #2"))
        assertFalse(ProfileRepository.isGenericNetworkLabel("Ev_WiFi_5G"))
        assertFalse(ProfileRepository.isGenericNetworkLabel("Mobil Ağ (Turkcell)"))
    }

    @Test
    fun preferencesSnapshot_defaultsLastSeenChangelogVersionAndRoundTrips() {
        val legacyJson = """{"selectedProfileId":"tr-genel-1"}"""
        val decodedLegacy = json.decodeFromString<ProfilePreferencesSnapshot>(legacyJson)
        assertEquals("", decodedLegacy.lastSeenChangelogVersion)

        val updated = decodedLegacy.copy(lastSeenChangelogVersion = "2.0.0")
        val encoded = json.encodeToString(updated)
        val roundTripped = json.decodeFromString<ProfilePreferencesSnapshot>(encoded)
        assertEquals("2.0.0", roundTripped.lastSeenChangelogVersion)
    }

    @Test
    fun buildEngineProxyArgs_appendsCleanTorstFallbackWithoutAggressiveFlags() {
        val superonlineArgs = listOf("--disorder", "3+s", "--tlsrec", "3+s", "-L", "s")
        val built = GoodTunnelVpnService.buildEngineProxyArgs(
            rawProfileArgs = superonlineArgs,
            socksHost = "127.0.0.1",
            socksPort = 1080,
            routingMode = DpiRoutingMode.ALL_EXCEPT_BYPASS,
            hostsFilePath = null
        ).toList()

        assertEquals(
            listOf(
                "-i", "127.0.0.1",
                "-p", "1080",
                "-T", "2.5:2048",
                "--disorder", "3+s", "--tlsrec", "3+s",
                "-A", "torst,redirect",
                "-u", "600",
                "--split", "1", "--split", "1+s", "--tlsrec", "1+s", "--mod-http", "h,d",
                "-A", "torst,redirect",
                "-u", "600",
                "--fake", "-1", "--ttl", "5", "--split", "1+s", "--tlsrec", "1+s", "--mod-http", "h,d"
            ),
            built
        )
        assertFalse(built.contains("-/"))
        assertFalse(built.contains("-W"))
        assertFalse(built.contains("ssl_err"))
        assertFalse(built.contains("--oob"))
        assertFalse(built.contains("-L"))
        assertFalse(built.contains("--cache-ttl"))
    }

    @Test
    fun buildEngineProxyArgs_selectsLightDisorderFallbackAndPreservesExplicitAutoProfiles() {
        val alt5Args = listOf("--split", "1+s", "--tlsrec", "1+s", "--mod-http", "h,d")
        val builtBypass = GoodTunnelVpnService.buildEngineProxyArgs(
            rawProfileArgs = alt5Args,
            routingMode = DpiRoutingMode.ALL_EXCEPT_BYPASS,
            hostsFilePath = "/data/bypass.txt"
        ).toList()

        assertEquals(
            listOf(
                "-i", "127.0.0.1",
                "-p", "10808",
                "-T", "2.5:2048",
                "-H", "/data/bypass.txt", "-A", "n",
                "--split", "1+s", "--tlsrec", "1+s", "--mod-http", "h,d",
                "-A", "torst,redirect",
                "-u", "600",
                "--disorder", "1+s", "--tlsrec", "1+s", "--mod-http", "h,d",
                "-A", "torst,redirect",
                "-u", "600",
                "--fake", "-1", "--ttl", "5", "--split", "1+s", "--tlsrec", "1+s", "--mod-http", "h,d"
            ),
            builtBypass
        )

        val autoTorstArgs = listOf(
            "--split", "1", "--disorder", "3+s", "--mod-http", "h,d",
            "--auto", "torst", "--tlsrec", "1+s"
        )
        val builtAuto = GoodTunnelVpnService.buildEngineProxyArgs(
            rawProfileArgs = autoTorstArgs,
            routingMode = DpiRoutingMode.ALL_EXCEPT_BYPASS,
            hostsFilePath = null
        ).toList()

        assertEquals(
            listOf(
                "-i", "127.0.0.1",
                "-p", "10808",
                "-T", "2.5:2048",
                "--split", "1", "--disorder", "3+s", "--mod-http", "h,d",
                "-A", "torst",
                "--tlsrec", "1+s"
            ),
            builtAuto
        )

        val superonlineArgs = listOf("--disorder", "3+s", "--tlsrec", "3+s")
        val builtTargetOnly = GoodTunnelVpnService.buildEngineProxyArgs(
            rawProfileArgs = superonlineArgs,
            routingMode = DpiRoutingMode.ONLY_TARGET_DOMAINS,
            hostsFilePath = "/data/targets.txt"
        ).toList()

        assertEquals(3, builtTargetOnly.count { it == "/data/targets.txt" })
        assertTrue(
            builtTargetOnly.windowed(3).any {
                it == listOf("torst,redirect", "-H", "/data/targets.txt")
            }
        )
    }
}
