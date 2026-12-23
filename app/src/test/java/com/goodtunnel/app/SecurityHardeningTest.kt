package com.goodtunnel.app

import com.goodtunnel.app.diagnostics.DiagnosticSanitizer
import com.goodtunnel.app.dns.DohResolver
import com.goodtunnel.app.dns.LocalDohProxy
import com.goodtunnel.app.profile.DpiProfile
import com.goodtunnel.app.profile.EncryptedStorage
import com.goodtunnel.app.profile.ProfileRepository
import com.goodtunnel.app.update.AppUpdateManager
import com.goodtunnel.app.update.ReleaseAsset
import com.goodtunnel.app.vpn.GoodTunnelVpnService
import com.goodtunnel.app.vpn.PacketFilter
import java.io.ByteArrayInputStream
import java.io.File
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.KeyGenerator
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SecurityHardeningTest {

    @Test
    fun sanitizeCiadpiArgs_stripsBindIpAndPortFlags_preservesBypassFlags() {
        val rawArgs = listOf(
            "-i", "0.0.0.0",
            "--ip=0.0.0.0",
            "-p", "9999",
            "--port", "8080",
            "--split", "1+s",
            "--disorder", "1"
        )

        val sanitized = ProfileRepository.sanitizeCiadpiArgs(rawArgs)

        assertEquals(listOf("--split", "1+s", "--disorder", "1"), sanitized)
    }

    @Test
    fun readBoundedBytes_allowsUpTo65536Bytes_throwsAboveLimit() {
        val underLimit = ByteArray(1024) { (it and 0xFF).toByte() }
        val atLimit = ByteArray(65536) { (it and 0xFF).toByte() }
        val overLimit = ByteArray(65537) { 0x2A }

        assertArrayEquals(
            underLimit,
            DohResolver.readBoundedBytes(ByteArrayInputStream(underLimit))
        )
        assertArrayEquals(
            atLimit,
            DohResolver.readBoundedBytes(ByteArrayInputStream(atLimit))
        )

        try {
            DohResolver.readBoundedBytes(ByteArrayInputStream(overLimit))
            fail("65537 baytlık DoH yanıtı sınır aşımı hatası fırlatmalıydı")
        } catch (expected: IllegalStateException) {
            assertTrue(expected.message.orEmpty().contains("65536"))
        }
    }

    @Test
    fun packetFilter_ipv6FragmentHeader_marksFragmentedAndRejectsDnsQuery() {
        val packet = ByteArray(56)
        packet[0] = 0x60.toByte() // IPv6
        packet[4] = 0x00
        packet[5] = 16.toByte()   // 8B Fragment header + 8B UDP
        packet[6] = 44.toByte()   // IPv6 Fragment Extension Header
        packet[7] = 64.toByte()

        // Fragment Extension Header (offset 40, 8 bayt) -> nextHeader = 17 (UDP)
        packet[40] = 17.toByte()

        // UDP header (offset 48)
        writeUint16(packet, 48, 54321)
        writeUint16(packet, 50, 53)
        writeUint16(packet, 52, 8)

        val header = PacketFilter.parseHeader(packet, packet.size)
        assertNotNull(header)
        header!!
        assertTrue(header.isFragmented)
        assertEquals(17, header.protocol)
        assertEquals(48, header.transportOffset)
        assertNull(PacketFilter.parseUdpDnsQuery(packet, packet.size))
    }

    @Test
    fun packetFilter_buildDnsUdpResponse_wraps1600ByteEdns0Response() {
        val ednsPayload = ByteArray(1600) { (it and 0xFF).toByte() }

        val ipv4Query = PacketFilter.DnsUdpQuery(
            ipVersion = 4,
            srcIp = byteArrayOf(10, 8, 0, 2),
            dstIp = byteArrayOf(1, 1, 1, 1),
            srcPort = 55123,
            dstPort = 53,
            payload = ByteArray(20)
        )
        val ipv4Packet = PacketFilter.buildDnsUdpResponse(ipv4Query, ednsPayload)
        assertNotNull(ipv4Packet)
        ipv4Packet!!
        assertEquals(20 + 8 + 1600, ipv4Packet.size)
        assertTrue(PacketFilter.isDnsPacket(ipv4Packet, ipv4Packet.size))
        assertArrayEquals(ednsPayload, ipv4Packet.copyOfRange(28, ipv4Packet.size))

        val ipv6Query = PacketFilter.DnsUdpQuery(
            ipVersion = 6,
            srcIp = byteArrayOf(0xFD.toByte(), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 2),
            dstIp = byteArrayOf(0x26, 0x06, 0x47, 0x00, 0x47, 0x00, 0, 0, 0, 0, 0, 0, 0, 0, 0x11, 0x11),
            srcPort = 55124,
            dstPort = 53,
            payload = ByteArray(20)
        )
        val ipv6Packet = PacketFilter.buildDnsUdpResponse(ipv6Query, ednsPayload)
        assertNotNull(ipv6Packet)
        ipv6Packet!!
        assertEquals(40 + 8 + 1600, ipv6Packet.size)
        assertTrue(PacketFilter.isDnsPacket(ipv6Packet, ipv6Packet.size))
        assertArrayEquals(ednsPayload, ipv6Packet.copyOfRange(48, ipv6Packet.size))
    }

    @Test
    fun diagnosticSanitizer_masksAuthHeaderTokenAndSsid() {
        val authSanitized = DiagnosticSanitizer.sanitize("Authorization: Bearer secret123")
        assertFalse(authSanitized.contains("secret123"))
        assertTrue(authSanitized.contains("[REDACTED]"))

        val paramsSanitized = DiagnosticSanitizer.sanitize("token=abc&ssid=MyWifi")
        assertFalse(paramsSanitized.contains("abc"))
        assertFalse(paramsSanitized.contains("MyWifi"))
        assertTrue(paramsSanitized.contains("token=[REDACTED]"))
        assertTrue(paramsSanitized.contains("ssid=[REDACTED]"))
    }

    @Test
    fun sanitizeCiadpiArgs_rejectsDangerousAndUnknownFlags_preservesAllowedDesyncFlags() {
        val rawArgs = listOf(
            "-D",
            "--daemon",
            "-w", "/tmp/pid",
            "--pidfile=/tmp/pid",
            "-y", "/tmp/cache",
            "-l", "/etc/passwd",
            "-H", "/etc/hosts",
            "-j", "/tmp/ipset",
            "-P", "/tmp/sock",
            "-i", "0.0.0.0",
            "--ip=0.0.0.0",
            "-p", "8080",
            "--unknown-flag", "foo",
            "--split", "1+s",
            "--disorder", "3+s",
            "--tlsrec=1+s",
            "-S",
            "--udp-fake", "1"
        )

        val sanitized = ProfileRepository.sanitizeCiadpiArgs(rawArgs)

        assertEquals(
            listOf(
                "--split", "1+s",
                "--disorder", "3+s",
                "--tlsrec=1+s",
                "-S",
                "--udp-fake", "1"
            ),
            sanitized
        )
    }

    @Test
    fun encryptedStorage_aes256GcmRoundTrip_andDetectsCiphertextTampering() {
        val keyGenerator = KeyGenerator.getInstance("AES").apply { init(256) }
        val secretKey = keyGenerator.generateKey()
        val plainText = """{"id":"p1","token":"top-secret-value","bypass":["example.com"]}"""

        val encrypted = EncryptedStorage.encryptWithKey(plainText, secretKey)
        assertTrue(encrypted.startsWith("GTENC1:"))
        assertEquals(plainText, EncryptedStorage.decryptWithKey(encrypted, secretKey))

        val payloadBytes = Base64.getDecoder().decode(encrypted.removePrefix("GTENC1:"))
        // Ciphertext/GCM tag bölümündeki tek bir baytı bozarak bütünlük doğrulamasını tetikle
        payloadBytes[payloadBytes.lastIndex] = (payloadBytes.last().toInt() xor 0x01).toByte()
        val tampered = "GTENC1:" + Base64.getEncoder().encodeToString(payloadBytes)

        try {
            EncryptedStorage.decryptWithKey(tampered, secretKey)
            fail("Değiştirilmiş ciphertext AEAD bütünlük hatası fırlatmalıydı")
        } catch (_: AEADBadTagException) {
            // Beklenen AES-GCM doğrulama hatası
        }
    }

    @Test
    fun sanitizeDomainRule_rejectsHostlistInjection_normalizesValidUrl() {
        assertNull(ProfileRepository.sanitizeDomainRule("../etc/passwd"))
        assertNull(ProfileRepository.sanitizeDomainRule("banka.com\nevil.com"))
        assertNull(ProfileRepository.sanitizeDomainRule("banka.com;rm -rf"))
        assertNull(ProfileRepository.sanitizeDomainRule(""))
        assertNull(ProfileRepository.sanitizeDomainRule("localhost"))

        assertEquals(
            "www.garantibbva.com.tr",
            ProfileRepository.sanitizeDomainRule("https://www.garantibbva.com.tr:443/giris")
        )
    }

    @Test
    fun profileShareUri_roundTripAndSecurityValidation() {
        val validProfile = DpiProfile(
            id = "turktelekom-v1",
            name = "Türk Telekom Güvenli",
            description = "Test profili",
            ciadpiArgs = listOf("--split", "1+s", "-S")
        )
        val encodedUri = ProfileRepository.encodeProfileShareUri(validProfile)
        val decodedResult = ProfileRepository.decodeProfileShareUri(encodedUri)
        assertTrue(decodedResult.isSuccess)
        assertEquals(validProfile, decodedResult.getOrNull())

        // Dış kaynaklı URI'de tehlikeli argümanlar decode sırasında temizlenmeli
        val maliciousJson = """
            {
              "schemaVersion": 1,
              "id": "injected-1",
              "name": "Enjekte Profil",
              "ciadpiArgs": ["-H", "/etc/passwd", "-i", "0.0.0.0", "--split", "1+s"]
            }
        """.trimIndent()
        val maliciousEncoded = Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(maliciousJson.toByteArray(Charsets.UTF_8))
        val maliciousResult = ProfileRepository.decodeProfileShareUri(
            "goodtunnel://profile/v1?data=$maliciousEncoded"
        )
        assertTrue(maliciousResult.isSuccess)
        assertEquals(listOf("--split", "1+s"), maliciousResult.getOrThrow().ciadpiArgs)

        // Yanlış şema reddedilmeli
        assertTrue(ProfileRepository.decodeProfileShareUri("https://evil.com").isFailure)

        // 8192 bayt sınırını aşan payload reddedilmeli
        val oversizedPayload = ByteArray(ProfileRepository.MAX_SHARE_PAYLOAD_BYTES + 1) { 'A'.code.toByte() }
        val oversizedEncoded = Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(oversizedPayload)
        assertTrue(
            ProfileRepository.decodeProfileShareUri(
                "goodtunnel://profile/v1?data=$oversizedEncoded"
            ).isFailure
        )
    }

    @Test
    fun parseQueryDomain_extractsValidDomain_rejectsPointerLoopAndShortPackets() {
        val validDnsQuery = buildDnsQueryPacket("www.discord.com")
        assertEquals("www.discord.com", LocalDohProxy.parseQueryDomain(validDnsQuery))

        // 12 bayt başlık + offset 12'de kendi üzerine işaret eden sıkıştırma pointer döngüsü (0xC0 0x0C)
        val pointerLoopPacket = ByteArray(18).apply {
            this[0] = 0x12
            this[1] = 0x34
            this[2] = 0x01
            this[5] = 0x01 // QDCOUNT = 1
            this[12] = 0xC0.toByte()
            this[13] = 0x0C.toByte()
            this[15] = 0x01 // QTYPE = A
            this[17] = 0x01 // QCLASS = IN
        }
        assertNull(LocalDohProxy.parseQueryDomain(pointerLoopPacket))

        // 12 bayttan kısa paketler çökmeden null dönmeli
        assertNull(LocalDohProxy.parseQueryDomain(ByteArray(0)))
        assertNull(LocalDohProxy.parseQueryDomain(ByteArray(11)))
    }

    @Test
    fun sanitizeCiadpiArgs_preservesAutoTorstAndNegativeFakeOffset() {
        val rawArgs = listOf(
            "--split", "1",
            "--disorder", "3+s",
            "--mod-http", "h,d",
            "--auto", "torst",
            "--tlsrec", "1+s",
            "--fake", "-1",
            "--ttl", "4",
            "-H", "/etc/passwd",
            "--daemon"
        )

        val sanitized = ProfileRepository.sanitizeCiadpiArgs(rawArgs)

        assertEquals(
            listOf(
                "--split", "1",
                "--disorder", "3+s",
                "--mod-http", "h,d",
                "--auto", "torst",
                "--tlsrec", "1+s",
                "--fake", "-1",
                "--ttl", "4"
            ),
            sanitized
        )
        assertFalse(sanitized.contains("-H"))
        assertFalse(sanitized.contains("/etc/passwd"))
        assertFalse(sanitized.contains("--daemon"))
    }

    @Test
    fun presetBypassAndTargetDomains_allPassDomainRuleSanitizer() {
        val domainLists = listOf(
            ProfileRepository.TR_BANKING_GOV_BYPASS_DOMAINS,
            ProfileRepository.TR_GAMES_SHOPPING_BYPASS_DOMAINS,
            ProfileRepository.DEFAULT_TARGET_DPI_DOMAINS
        )

        domainLists.forEach { domains ->
            assertTrue("Preset domain listesi boş olmamalı", domains.isNotEmpty())
            domains.forEach { domain ->
                assertNotNull(
                    "Preset domain temizleyici tarafından reddedildi: $domain",
                    ProfileRepository.sanitizeDomainRule(domain)
                )
            }
        }
    }

    @Test
    fun defaultProfiles_includeAutoTorstAndMobileTtlWithValidArgs() {
        val candidatePaths = listOf(
            File("src/main/assets/profiles/default_profiles.json"),
            File("app/src/main/assets/profiles/default_profiles.json")
        )
        val profilesFile = candidatePaths.firstOrNull { it.exists() }
        assertNotNull("default_profiles.json bulunamadı", profilesFile)

        val parser = Json { ignoreUnknownKeys = true }
        val profiles = parser.decodeFromString<List<DpiProfile>>(
            profilesFile!!.readText(Charsets.UTF_8)
        )

        val autoTorst = profiles.find { it.id == "tr-auto-torst" }
        assertNotNull("tr-auto-torst profili bulunamadı", autoTorst)
        assertTrue(autoTorst!!.ciadpiArgs.isNotEmpty())
        assertEquals(
            autoTorst.ciadpiArgs,
            ProfileRepository.sanitizeCiadpiArgs(autoTorst.ciadpiArgs)
        )

        val mobilTtl = profiles.find { it.id == "tr-mobil-ttl" }
        assertNotNull("tr-mobil-ttl profili bulunamadı", mobilTtl)
        assertTrue(mobilTtl!!.ciadpiArgs.isNotEmpty())
        assertEquals(
            mobilTtl.ciadpiArgs,
            ProfileRepository.sanitizeCiadpiArgs(mobilTtl.ciadpiArgs)
        )
    }

    @Test
    fun appUpdateManager_isNewerVersion_handlesSemverProperly() {
        assertTrue(AppUpdateManager.isNewerVersion(latest = "1.1.0", current = "1.0.0"))
        assertTrue(AppUpdateManager.isNewerVersion(latest = "1.0.10", current = "1.0.2"))
        assertTrue(AppUpdateManager.isNewerVersion(latest = "v2.0.0", current = "1.9.9"))

        assertFalse(AppUpdateManager.isNewerVersion(latest = "1.0.0", current = "1.0.0"))
        assertFalse(AppUpdateManager.isNewerVersion(latest = "0.9.9", current = "1.0.0"))
        assertFalse(AppUpdateManager.isNewerVersion(latest = "1.0.0", current = "1.0.0-beta"))
        assertFalse(AppUpdateManager.isNewerVersion(latest = "1.0.0-beta", current = "1.0.0"))
        assertTrue(AppUpdateManager.isNewerVersion(latest = "1.0.1-beta", current = "1.0.0"))
    }

    @Test
    fun appUpdateManager_isTrustedGithubUrl_blocksSpoofedAndCleartextHosts() {
        assertTrue(
            AppUpdateManager.isTrustedGithubUrl(
                "https://api.github.com/repos/ulgenzade/GoodTunnel/releases/latest"
            )
        )
        assertTrue(
            AppUpdateManager.isTrustedGithubUrl(
                "https://github.com/ulgenzade/GoodTunnel/releases/tag/v1.0.0"
            )
        )
        assertTrue(
            AppUpdateManager.isTrustedGithubUrl(
                AppUpdateManager.GITHUB_CHANGELOG_WEB_URL
            )
        )
        assertTrue(
            AppUpdateManager.isTrustedGithubUrl(
                "https://objects.githubusercontent.com/some/file.apk"
            )
        )

        assertFalse(
            AppUpdateManager.isTrustedGithubUrl(
                "http://github.com/ulgenzade/GoodTunnel/releases/tag/v1.0.0"
            )
        )
        assertFalse(
            AppUpdateManager.isTrustedGithubUrl(
                "https://github.com.evil.com/ulgenzade/GoodTunnel/releases/latest"
            )
        )
        assertFalse(AppUpdateManager.isTrustedGithubUrl("https://evil.com/app.apk"))
        assertFalse(
            AppUpdateManager.isTrustedGithubUrl(
                "https://user@github.com/ulgenzade/GoodTunnel/releases/latest"
            )
        )
        assertFalse(
            AppUpdateManager.isTrustedGithubUrl(
                "https://github.com:8443/ulgenzade/GoodTunnel/releases/latest"
            )
        )
    }

    @Test
    fun appUpdateManager_pickBestApkAsset_prefersDeviceAbiAndFallsBackToUniversal() {
        val arm64Asset = ReleaseAsset(
            name = "GoodTunnel-arm64-v8a.apk",
            downloadUrl = "https://github.com/ulgenzade/GoodTunnel/releases/download/v1.0.0/GoodTunnel-arm64-v8a.apk",
            sizeBytes = 10_000_000L
        )
        val armeabiAsset = ReleaseAsset(
            name = "GoodTunnel-armeabi-v7a.apk",
            downloadUrl = "https://github.com/ulgenzade/GoodTunnel/releases/download/v1.0.0/GoodTunnel-armeabi-v7a.apk",
            sizeBytes = 9_500_000L
        )
        val x8664Asset = ReleaseAsset(
            name = "GoodTunnel-x86_64.apk",
            downloadUrl = "https://github.com/ulgenzade/GoodTunnel/releases/download/v1.0.0/GoodTunnel-x86_64.apk",
            sizeBytes = 10_500_000L
        )
        val universalAsset = ReleaseAsset(
            name = "GoodTunnel-universal.apk",
            downloadUrl = "https://github.com/ulgenzade/GoodTunnel/releases/download/v1.0.0/GoodTunnel-universal.apk",
            sizeBytes = 25_000_000L
        )
        val assets = listOf(arm64Asset, armeabiAsset, x8664Asset, universalAsset)

        val preferred = AppUpdateManager.pickBestApkAsset(
            assets = assets,
            supportedAbis = listOf("arm64-v8a", "armeabi-v7a")
        )
        assertEquals(arm64Asset, preferred)

        val fallback = AppUpdateManager.pickBestApkAsset(
            assets = assets,
            supportedAbis = listOf("riscv64")
        )
        assertEquals(universalAsset, fallback)
    }

    @Test
    fun allocateRandomLoopbackPort_returnsUnprivilegedEphemeralPortAndRespectsExclusion() {
        assertNull(GoodTunnelVpnService.currentActiveSocksPortOrNull())

        val firstPort = GoodTunnelVpnService.allocateRandomLoopbackPort(excludePort = 1080)
        assertTrue("Dinamik port 20000..65535 aralığında olmalı", firstPort in 20_000..65_535)
        assertFalse(firstPort == 1080)

        val secondPort = GoodTunnelVpnService.allocateRandomLoopbackPort(excludePort = firstPort)
        assertTrue(secondPort in 20_000..65_535)
        assertFalse(secondPort == firstPort)
    }

    @Test
    fun appUpdateManager_verifyArchiveIdentity_acceptsMatchingCertAndRejectsTamperedOrForeignApk() {
        val validCert = setOf(AppUpdateManager.sha256Hex("valid-release-signing-cert".toByteArray()))
        val foreignCert = setOf(AppUpdateManager.sha256Hex("attacker-signing-cert".toByteArray()))

        assertTrue(
            AppUpdateManager.verifyArchiveIdentity(
                expectedPackageName = "com.goodtunnel.app",
                archivePackageName = "com.goodtunnel.app",
                installedCertSha256 = validCert,
                archiveCertSha256 = validCert
            ).isSuccess
        )

        val foreignPkgResult = AppUpdateManager.verifyArchiveIdentity(
            expectedPackageName = "com.goodtunnel.app",
            archivePackageName = "com.evil.clone",
            installedCertSha256 = validCert,
            archiveCertSha256 = validCert
        )
        assertTrue(foreignPkgResult.isFailure)
        assertTrue(foreignPkgResult.exceptionOrNull() is SecurityException)

        val mismatchedCertResult = AppUpdateManager.verifyArchiveIdentity(
            expectedPackageName = "com.goodtunnel.app",
            archivePackageName = "com.goodtunnel.app",
            installedCertSha256 = validCert,
            archiveCertSha256 = foreignCert
        )
        assertTrue(mismatchedCertResult.isFailure)
        assertTrue(mismatchedCertResult.exceptionOrNull() is SecurityException)

        val emptyCertResult = AppUpdateManager.verifyArchiveIdentity(
            expectedPackageName = "com.goodtunnel.app",
            archivePackageName = "com.goodtunnel.app",
            installedCertSha256 = validCert,
            archiveCertSha256 = emptySet()
        )
        assertTrue(emptyCertResult.isFailure)
        assertTrue(emptyCertResult.exceptionOrNull() is SecurityException)

        val invalidArchiveResult = AppUpdateManager.verifyArchiveIdentity(
            expectedPackageName = "com.goodtunnel.app",
            archivePackageName = null,
            installedCertSha256 = validCert,
            archiveCertSha256 = validCert
        )
        assertTrue(invalidArchiveResult.isFailure)
        assertTrue(invalidArchiveResult.exceptionOrNull() is SecurityException)
    }

    private fun buildDnsQueryPacket(domain: String): ByteArray {
        val labels = domain.split('.')
        val qnameSize = labels.sumOf { 1 + it.length } + 1
        val packet = ByteArray(12 + qnameSize + 4)
        packet[0] = 0x12
        packet[1] = 0x34
        packet[2] = 0x01 // RD = 1
        packet[5] = 0x01 // QDCOUNT = 1

        var offset = 12
        for (label in labels) {
            packet[offset++] = label.length.toByte()
            for (ch in label) {
                packet[offset++] = ch.code.toByte()
            }
        }
        packet[offset++] = 0x00
        packet[offset + 1] = 0x01 // QTYPE = A
        packet[offset + 3] = 0x01 // QCLASS = IN
        return packet
    }

    private fun writeUint16(data: ByteArray, offset: Int, value: Int) {
        data[offset] = ((value ushr 8) and 0xFF).toByte()
        data[offset + 1] = (value and 0xFF).toByte()
    }
}
