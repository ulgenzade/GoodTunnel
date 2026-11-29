package com.goodtunnel.app

import com.goodtunnel.app.profile.DnsConfig
import com.goodtunnel.app.profile.DpiProfile
import com.goodtunnel.app.profile.ProfileRepository
import com.goodtunnel.app.profile.UdpConfig
import com.goodtunnel.app.profile.VerificationEntry
import java.io.File
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
        assertTrue(profiles.any { it.id == "tr-genel-1" })
        assertTrue(profiles.any { it.id == "tr-superonline" })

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
}
