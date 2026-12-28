package com.goodtunnel.app

import com.goodtunnel.app.adblock.AdBlockCategory
import com.goodtunnel.app.adblock.AdBlockEngine
import com.goodtunnel.app.adblock.AdBlockFilterPresets
import com.goodtunnel.app.adblock.AdBlockProtectionLevel
import com.goodtunnel.app.adblock.AdBlockRuleParser
import com.goodtunnel.app.dns.DohPreset
import com.goodtunnel.app.dns.DohResolver
import com.goodtunnel.app.dns.LocalDohProxy
import com.goodtunnel.app.profile.ProfilePreferencesSnapshot
import com.goodtunnel.app.profile.ProfileRepository
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdBlockAndDnsTest {

    @After
    fun tearDown() {
        AdBlockEngine.applyInMemoryForTest(enabled = false)
    }

    @Test
    fun dohPresetIncludesGoogleAndExtendedProviders() {
        assertEquals(DohPreset.GOOGLE, DohPreset.fromId("google"))
        assertEquals("https://8.8.8.8/dns-query", DohPreset.GOOGLE.dohUrl)
        assertEquals(DohPreset.CUSTOM, DohPreset.fromId("custom"))
        assertTrue(DohPreset.entries.size >= 11)
        assertEquals(DohPreset.CLOUDFLARE, DohPreset.fromId("bilinmeyen-preset"))
    }

    @Test
    fun validateCustomDohUrlAcceptsHttpsAndRejectsInsecureOrLoopback() {
        val valid = DohResolver.validateCustomDohUrl("  https://dns.ornek.com/dns-query  ")
        assertTrue(valid.isSuccess)
        assertEquals("https://dns.ornek.com/dns-query", valid.getOrNull())

        assertTrue(DohResolver.validateCustomDohUrl("").isFailure)
        assertTrue(DohResolver.validateCustomDohUrl("http://dns.google/dns-query").isFailure)
        assertTrue(DohResolver.validateCustomDohUrl("https://localhost/dns-query").isFailure)
        assertTrue(DohResolver.validateCustomDohUrl("https://127.0.0.1/dns-query").isFailure)
        assertTrue(DohResolver.validateCustomDohUrl("https://192.168.1.1/dns-query").isFailure)
        assertTrue(DohResolver.validateCustomDohUrl("https://10.0.0.1/dns-query").isFailure)
        assertTrue(DohResolver.validateCustomDohUrl("https://172.16.0.1/dns-query").isFailure)
        assertTrue(DohResolver.validateCustomDohUrl("https://169.254.169.254/dns-query").isFailure)
        assertTrue(DohResolver.validateCustomDohUrl("https://router.local/dns-query").isFailure)
        assertTrue(DohResolver.validateCustomDohUrl("https://dns.google/dns-query\nbad").isFailure)

        assertTrue(DohPreset.CLOUDFLARE.isNumericIpEndpoint)
        assertFalse(DohPreset.CLOUDFLARE.isAdFilteringServer)
        assertTrue(DohPreset.ADGUARD.isAdFilteringServer)
        assertFalse(DohPreset.MULLVAD.isNumericIpEndpoint)
    }

    @Test
    fun validateBootstrapIpAcceptsEmptyIpv4AndIpv6AndRejectsInvalid() {
        assertEquals("", DohResolver.validateBootstrapIp("  ").getOrNull())
        assertEquals("8.8.8.8", DohResolver.validateBootstrapIp("8.8.8.8").getOrNull())
        assertEquals("2001:4860:4860::8888", DohResolver.validateBootstrapIp("2001:4860:4860::8888").getOrNull())
        assertTrue(DohResolver.validateBootstrapIp("not-an-ip").isFailure)
        assertTrue(DohResolver.validateBootstrapIp("999.999.1.1").isFailure)
    }

    @Test
    fun adBlockRuleParserParsesHostsAdblockWildcardAndIgnoresPathsAndComments() {
        val sampleLines = sequenceOf(
            "# Yorum satırı",
            "! AdGuard başlığı",
            "[Adblock Plus 2.0]",
            "0.0.0.0 ads.example.com # satır içi yorum",
            "127.0.0.1 localhost",
            "127.0.0.1 tracker.example.net",
            "||telemetry.sample.org^",
            "||banner.sample.org^${'$'}important",
            "||thirdparty.sample.org^${'$'}third-party",
            "||site.com^${'$'}script,domain=news.com", // siteye özel modifier -> DNS aşamasında atlanmalı
            "||site.com/ads/banner.js", // path içerdiği için DNS motorunda atlanmalı
            "@@||safe.telemetry.sample.org^",
            "*.popup.badsite.com",
            "plain.analytics.test"
        )

        val parsed = AdBlockRuleParser.parse(sampleLines)
        assertTrue("ads.example.com" in parsed.blockedDomains)
        assertTrue("tracker.example.net" in parsed.blockedDomains)
        assertTrue("telemetry.sample.org" in parsed.blockedDomains)
        assertTrue("banner.sample.org" in parsed.blockedDomains)
        assertTrue("thirdparty.sample.org" in parsed.blockedDomains)
        assertTrue("popup.badsite.com" in parsed.blockedDomains)
        assertTrue("plain.analytics.test" in parsed.blockedDomains)
        assertFalse("localhost" in parsed.blockedDomains)
        assertFalse("site.com" in parsed.blockedDomains)
        assertTrue("safe.telemetry.sample.org" in parsed.exceptionDomains)
    }

    @Test
    fun adBlockEngineRespectsSubdomainsExceptionsWhitelistAndToggle() {
        AdBlockEngine.applyInMemoryForTest(
            enabled = true,
            blockedDomains = setOf("doubleclick.net", "ads.example.com"),
            exceptionDomains = setOf("allow.ads.example.com"),
            userWhitelist = setOf("whitelist.doubleclick.net"),
            userBlacklist = setOf("custom-ad.ornek.com")
        )

        assertTrue(AdBlockEngine.shouldBlock("doubleclick.net"))
        assertTrue(AdBlockEngine.shouldBlock("pubads.g.doubleclick.net"))
        assertFalse(AdBlockEngine.shouldBlock("whitelist.doubleclick.net"))
        assertFalse(AdBlockEngine.shouldBlock("allow.ads.example.com"))
        assertTrue(AdBlockEngine.shouldBlock("sub.custom-ad.ornek.com"))
        assertFalse(AdBlockEngine.shouldBlock("wikipedia.org"))

        // Devre dışı bırakıldığında hiçbir alan adını engellemez
        AdBlockEngine.applyInMemoryForTest(
            enabled = false,
            blockedDomains = setOf("doubleclick.net")
        )
        assertFalse(AdBlockEngine.shouldBlock("doubleclick.net"))
    }

    @Test
    fun localDohProxyBuildsValidNullIpAndNxdomainResponses() {
        val aQuery = DohResolver.buildDnsQuery("ads.example.com", recordType = 1)
        val aReply = LocalDohProxy.buildBlockedDnsResponse(aQuery)
        assertNotNull(aReply)
        requireNotNull(aReply)
        // Transaction ID korunmalı
        assertEquals(aQuery[0], aReply[0])
        assertEquals(aQuery[1], aReply[1])
        // QR = 1, RCODE = 0
        assertEquals(0x80, aReply[2].toInt() and 0x80)
        assertEquals(0, aReply[3].toInt() and 0x0F)
        // ANCOUNT = 1 ve son 4 bayt 0.0.0.0
        val anCountA = ((aReply[6].toInt() and 0xFF) shl 8) or (aReply[7].toInt() and 0xFF)
        assertEquals(1, anCountA)
        assertArrayEquals(byteArrayOf(0, 0, 0, 0), aReply.copyOfRange(aReply.size - 4, aReply.size))

        val aaaaQuery = DohResolver.buildDnsQuery("ads.example.com", recordType = 28)
        val aaaaReply = LocalDohProxy.buildBlockedDnsResponse(aaaaQuery)
        assertNotNull(aaaaReply)
        requireNotNull(aaaaReply)
        assertArrayEquals(ByteArray(16), aaaaReply.copyOfRange(aaaaReply.size - 16, aaaaReply.size))

        val txtQuery = DohResolver.buildDnsQuery("ads.example.com", recordType = 16)
        val txtReply = LocalDohProxy.buildBlockedDnsResponse(txtQuery)
        assertNotNull(txtReply)
        requireNotNull(txtReply)
        // RCODE = 3 (NXDOMAIN), ANCOUNT = 0
        assertEquals(3, txtReply[3].toInt() and 0x0F)
        assertEquals(0, txtReply[7].toInt() and 0xFF)

        assertNull(LocalDohProxy.buildBlockedDnsResponse(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun profilePreferencesSnapshotIsBackwardCompatibleWithOlderJson() {
        val legacyJson = """
            {
              "selectedProfileId": "tr-genel-1",
              "selectedDnsPresetId": "cloudflare",
              "autoStartOnBoot": true
            }
        """.trimIndent()

        val json = Json { ignoreUnknownKeys = true }
        val decoded = json.decodeFromString<ProfilePreferencesSnapshot>(legacyJson)
        assertEquals("tr-genel-1", decoded.selectedProfileId)
        assertEquals("cloudflare", decoded.selectedDnsPresetId)
        assertTrue(decoded.autoStartOnBoot)
        assertEquals("", decoded.customDohUrl)
        assertEquals("", decoded.customDohBootstrapIp)
        assertFalse(decoded.adBlockEnabled)
        assertTrue(decoded.adBlockAutoUpdate)
        assertTrue(decoded.customAdBlockLists.isEmpty())
        assertEquals(AdBlockFilterPresets.DEFAULT_ENABLED_IDS, decoded.enabledAdBlockListIds)
    }

    @Test
    fun adBlockPresetsCoverBuiltInAdGuardUblockEasyListAndMigrationWorks() {
        val categories = AdBlockFilterPresets.ALL.map { it.category }.toSet()
        assertTrue(AdBlockCategory.BUILT_IN in categories)
        assertTrue(AdBlockCategory.ADGUARD in categories)
        assertTrue(AdBlockCategory.UBLOCK in categories)
        assertTrue(AdBlockCategory.EASYLIST in categories)

        // 5 yerleşik modül + 8 resmi uzak liste
        assertEquals(5, AdBlockFilterPresets.BUILT_IN_MODULES.size)
        assertNotNull(AdBlockFilterPresets.findById("adguard_dns"))
        assertNotNull(AdBlockFilterPresets.findById("adguard_turkish"))
        assertNotNull(AdBlockFilterPresets.findById("ublock_filters"))
        assertNotNull(AdBlockFilterPresets.findById("easylist"))
        assertNotNull(AdBlockFilterPresets.findById("easyprivacy"))
        assertTrue(AdBlockFilterPresets.builtInDomainsFor("core_mobile_ads").isNotEmpty())

        val migrated = AdBlockFilterPresets.migrateLegacyEnabledIds(listOf("core", "turkish_ads", "oisd_small"))
        assertTrue("core_mobile_ads" in migrated)
        assertTrue("core_telemetry" in migrated)
        assertTrue("adguard_turkish" in migrated)
        assertFalse("oisd_small" in migrated)

        assertTrue(AdBlockEngine.validateCustomListUrl("https://raw.githubusercontent.com/user/repo/main/hosts.txt").isSuccess)
        assertTrue(AdBlockEngine.validateCustomListUrl("http://example.com/hosts.txt").isFailure)
        assertTrue(AdBlockEngine.validateCustomListUrl("https://127.0.0.1/hosts.txt").isFailure)
        assertTrue(AdBlockEngine.validateCustomListUrl("https://192.168.0.1/hosts.txt").isFailure)
        assertTrue(AdBlockEngine.validateCustomListUrl("https://10.0.0.5/hosts.txt").isFailure)
        assertTrue(AdBlockEngine.validateCustomListUrl("https://169.254.169.254/latest").isFailure)

        assertTrue(AdBlockEngine.isSafeListId("adguard_dns"))
        assertTrue(AdBlockEngine.isSafeListId("custom-123456"))
        assertFalse(AdBlockEngine.isSafeListId("../secret"))
        assertFalse(AdBlockEngine.isSafeListId("a/b"))
        assertFalse(AdBlockEngine.isSafeListId(""))

        assertEquals(AdBlockProtectionLevel.LIGHT, AdBlockProtectionLevel.match(AdBlockProtectionLevel.LIGHT.listIds))
        assertEquals(AdBlockProtectionLevel.BALANCED, AdBlockProtectionLevel.match(AdBlockProtectionLevel.BALANCED.listIds))
        assertEquals(AdBlockProtectionLevel.MAX, AdBlockProtectionLevel.match(AdBlockProtectionLevel.MAX.listIds))

        AdBlockEngine.resetBlockedCount()
        AdBlockEngine.recordDnsQuery()
        AdBlockEngine.recordDnsQuery()
        AdBlockEngine.recordBlocked("ads.ornek.com")
        assertTrue(AdBlockEngine.recentBlocked.value.any { it.domain == "ads.ornek.com" })
        assertEquals(50, AdBlockEngine.stats.value.blockRatePercent)
        assertTrue(AdBlockEngine.stats.value.topBlockedDomains.any { it.domain == "ads.ornek.com" && it.count >= 1L })
    }

    @Test
    fun adBlockPauseAndExplainWorkCorrectly() {
        AdBlockEngine.applyInMemoryForTest(
            enabled = true,
            blockedDomains = setOf("doubleclick.net"),
            userWhitelist = setOf("allowed.doubleclick.net"),
            userBlacklist = setOf("myblocked.test")
        )

        assertTrue(AdBlockEngine.shouldBlock("ads.doubleclick.net"))
        assertFalse(AdBlockEngine.shouldBlock("allowed.doubleclick.net"))

        val blockedExplain = AdBlockEngine.explainDomain("myblocked.test")
        assertTrue(blockedExplain.blocked)
        assertTrue(blockedExplain.sourceName.contains("Özel Engelleme"))

        val allowedExplain = AdBlockEngine.explainDomain("allowed.doubleclick.net")
        assertFalse(allowedExplain.blocked)
        assertTrue(allowedExplain.sourceName.contains("İzin Verilenler"))

        AdBlockEngine.pauseForMinutes(5)
        assertTrue(AdBlockEngine.isPaused())
        assertFalse(AdBlockEngine.shouldBlock("ads.doubleclick.net"))

        AdBlockEngine.resumeNow()
        assertFalse(AdBlockEngine.isPaused())
        assertTrue(AdBlockEngine.shouldBlock("ads.doubleclick.net"))
    }

    @Test
    fun localDohProxyAnswersAaaaAndHttpsWithNoData() {
        fun buildSampleDnsQuery(txHi: Int, txLo: Int, qtype: Int): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            // Header: TxID, Flags(RD=1), QDCOUNT=1, AN/NS/AR=0
            out.write(txHi)
            out.write(txLo)
            out.write(0x01)
            out.write(0x00)
            out.write(0x00); out.write(0x01)
            out.write(0x00); out.write(0x00)
            out.write(0x00); out.write(0x00)
            out.write(0x00); out.write(0x00)
            // Question: example.com
            out.write(7); out.write("example".toByteArray(Charsets.US_ASCII))
            out.write(3); out.write("com".toByteArray(Charsets.US_ASCII))
            out.write(0)
            // QTYPE & QCLASS=IN(1)
            out.write((qtype ushr 8) and 0xFF)
            out.write(qtype and 0xFF)
            out.write(0x00); out.write(0x01)
            return out.toByteArray()
        }

        val aaaaQuery = buildSampleDnsQuery(0x12, 0x34, 28)
        assertEquals(28, LocalDohProxy.parseQueryType(aaaaQuery))
        val aaaaReply = LocalDohProxy.buildNoDataDnsResponse(aaaaQuery)
        assertNotNull(aaaaReply)
        assertEquals(0x12, aaaaReply!![0].toInt() and 0xFF)
        assertEquals(0x34, aaaaReply[1].toInt() and 0xFF)
        assertEquals(0x81, aaaaReply[2].toInt() and 0xFF) // QR=1, RD=1
        assertEquals(0x80, aaaaReply[3].toInt() and 0xFF) // RA=1, RCODE=0 (NOERROR)
        assertEquals(1, ((aaaaReply[4].toInt() and 0xFF) shl 8) or (aaaaReply[5].toInt() and 0xFF))
        assertEquals(0, ((aaaaReply[6].toInt() and 0xFF) shl 8) or (aaaaReply[7].toInt() and 0xFF))
        assertEquals(aaaaQuery.size, aaaaReply.size)

        val httpsQuery = buildSampleDnsQuery(0xAB, 0xCD, 65)
        assertEquals(65, LocalDohProxy.parseQueryType(httpsQuery))
        val httpsReply = LocalDohProxy.buildNoDataDnsResponse(httpsQuery)
        assertNotNull(httpsReply)
        assertEquals(0xAB, httpsReply!![0].toInt() and 0xFF)
        assertEquals(0xCD, httpsReply[1].toInt() and 0xFF)
        assertEquals(0x80, httpsReply[3].toInt() and 0xFF)
        assertEquals(0, ((httpsReply[6].toInt() and 0xFF) shl 8) or (httpsReply[7].toInt() and 0xFF))
    }

    @Test
    fun sanitizerPreservesMultiStageAutoFallbackAndTimeoutFlags() {
        val fallbackArgs = listOf(
            "--split", "1+s", "--tlsrec", "1+s", "--mod-http", "h,d", "--auto", "torst,redirect,ssl_err",
            "--disorder", "3+s", "--tlsrec", "3+s", "--mod-http", "h,d", "--auto", "torst,redirect,ssl_err",
            "--oob", "1+s", "--tlsrec", "1+s", "--mod-http", "h,d", "--auto", "torst,redirect,ssl_err",
            "--fake", "-1", "--ttl", "5", "--split", "1+s", "--tlsrec", "1+s",
            "-/", "24", "-W", "3:1:1", "--tcp-timeout", "5000"
        )
        val sanitized = ProfileRepository.sanitizeCiadpiArgs(fallbackArgs)
        assertEquals(fallbackArgs, sanitized)
    }

    @Test
    fun localDohProxySelectsSecondaryFailoverPreset() {
        assertEquals(DohPreset.GOOGLE, LocalDohProxy.fallbackPresetFor(DohPreset.CLOUDFLARE))
        assertEquals(DohPreset.CLOUDFLARE, LocalDohProxy.fallbackPresetFor(DohPreset.GOOGLE))
        assertNull(LocalDohProxy.fallbackPresetFor(DohPreset.QUAD9))
        assertNull(LocalDohProxy.fallbackPresetFor(DohPreset.MULLVAD))
        assertNull(
            LocalDohProxy.fallbackPresetFor(
                DohPreset.CLOUDFLARE,
                customEndpointUrl = "https://dns.example.org/dns-query"
            )
        )
    }

    @Test
    fun localDohProxyClampsExtractedDnsAnswerTtl() {
        fun buildAnswerWithTtl(ttlSeconds: Int): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            val dos = java.io.DataOutputStream(out)
            dos.writeShort(0x1234) // TxID
            dos.writeShort(0x8180) // QR=1, RD=1, RA=1
            dos.writeShort(1)      // QDCOUNT
            dos.writeShort(1)      // ANCOUNT
            dos.writeShort(0)      // NSCOUNT
            dos.writeShort(0)      // ARCOUNT
            // Question: example.com A IN
            dos.writeByte(7); dos.write("example".toByteArray(Charsets.US_ASCII))
            dos.writeByte(3); dos.write("com".toByteArray(Charsets.US_ASCII))
            dos.writeByte(0)
            dos.writeShort(1); dos.writeShort(1)
            // Answer: pointer to 12, A, IN, TTL, RDLENGTH=4, 93.184.216.34
            dos.writeShort(0xC00C)
            dos.writeShort(1); dos.writeShort(1)
            dos.writeInt(ttlSeconds)
            dos.writeShort(4)
            dos.write(byteArrayOf(93, 184.toByte(), 216.toByte(), 34))
            dos.flush()
            return out.toByteArray()
        }

        assertEquals(120L, LocalDohProxy.extractMinTtlSeconds(buildAnswerWithTtl(30)))
        assertEquals(300L, LocalDohProxy.extractMinTtlSeconds(buildAnswerWithTtl(300)))
        assertEquals(1800L, LocalDohProxy.extractMinTtlSeconds(buildAnswerWithTtl(7200)))
    }

    @Test
    fun localDohProxyDetectsDdrDiscoveryDomainForNoData() {
        assertTrue(LocalDohProxy.isDdrDiscoveryDomain("_dns.resolver.arpa"))
        assertTrue(LocalDohProxy.isDdrDiscoveryDomain("_dns.resolver.arpa."))
        assertTrue(LocalDohProxy.isDdrDiscoveryDomain("foo._dns.resolver.arpa"))
        assertFalse(LocalDohProxy.isDdrDiscoveryDomain("youtube.com"))
        assertFalse(LocalDohProxy.isDdrDiscoveryDomain("resolver.arpa"))
    }
}
