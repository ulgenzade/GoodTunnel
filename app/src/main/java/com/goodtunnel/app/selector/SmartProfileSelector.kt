package com.goodtunnel.app.selector

import com.goodtunnel.app.diagnostics.DiagnosticCategory
import com.goodtunnel.app.diagnostics.DiagnosticLevel
import com.goodtunnel.app.dns.DohPreset
import com.goodtunnel.app.dns.DohResolver
import com.goodtunnel.app.nativebridge.NativeEngineBridge
import com.goodtunnel.app.nativebridge.SocketProtector
import com.goodtunnel.app.profile.DpiProfile
import com.goodtunnel.app.profile.DpiRoutingMode
import com.goodtunnel.app.profile.ProfileRepository
import com.goodtunnel.app.vpn.DpiEngineConfigBuilder
import com.goodtunnel.app.vpn.GoodTunnelVpnService
import com.goodtunnel.app.vpn.VpnStateHolder
import java.io.BufferedReader
import java.io.EOFException
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

enum class TargetCategory(val label: String) {
    ROBLOX_R1("Roblox Web/API (R1)"),
    ROBLOX_R2("Roblox CDN/Asset (R2)"),
    ROBLOX_R3("Roblox Oyun Oturumu (R3)"),
    DISCORD_WEB("Discord Web/API"),
    DISCORD_CDN("Discord CDN"),
    DISCORD_VOICE("Discord Ses"),
    GENERAL("Genel Erişim"),
    BTK_BLOCKED("BTK Engelli"),
    CUSTOM("Özel Hedef")
}

data class ProbeTarget(
    val host: String,
    val port: Int = 443,
    val category: TargetCategory,
    val requiresUdp: Boolean = false
)

data class TargetProbeResult(
    val target: ProbeTarget,
    val reachable: Boolean,
    val latencyMs: Long,
    val httpStatusCode: Int? = null,
    val errorSummary: String? = null,
    val errorCode: String? = null,
    val errorDetail: String? = null
)

data class ProfileEvaluation(
    val profile: DpiProfile,
    val passedCount: Int,
    val totalCount: Int,
    val averageLatencyMs: Long,
    val targetResults: List<TargetProbeResult>
) {
    val allPassed: Boolean get() = totalCount > 0 && passedCount == totalCount
    val successPercent: Int get() = if (totalCount == 0) 0 else (passedCount * 100) / totalCount
}

data class StrategyScanProgress(
    val currentProfileIndex: Int,
    val totalProfiles: Int,
    val currentProfileName: String,
    val completedEvaluations: List<ProfileEvaluation>
)

data class SelectionResult(
    val selectedProfile: DpiProfile?,
    val networkKeyHash: String,
    val evaluations: List<ProfileEvaluation>,
    val isLikelyIpOrUdpBlocked: Boolean,
    val summaryMessage: String
)

class SmartProfileSelector(
    private val profileRepository: ProfileRepository? = null
) {
    private val resultCache = ConcurrentHashMap<String, CachedSelection>()

    data class ProbeResult(
        val group: String,
        val domain: String,
        val success: Boolean,
        val latencyMs: Long,
        val note: String = ""
    )

    data class CachedSelection(
        val profileId: String,
        val timestampMs: Long,
        val passedCount: Int,
        val totalCount: Int
    )

    suspend fun probeTcpTls(
        target: ProbeTarget,
        timeoutMs: Int = DEFAULT_TIMEOUT_MS,
        socksProxyPort: Int? = null,
        dohPreset: DohPreset = DohPreset.CLOUDFLARE,
        customDohUrl: String? = null
    ): TargetProbeResult = withContext(Dispatchers.IO) {
        val startedNs = System.nanoTime()
        var resolvedIp: String? = null
        try {
            val endpoint = if (socksProxyPort != null) {
                resolvedIp = DohResolver.resolveHost(
                    hostname = target.host,
                    preset = dohPreset,
                    recordType = 1,
                    timeoutMs = minOf(timeoutMs, 2000),
                    customEndpointUrl = customDohUrl
                ).getOrNull()?.firstOrNull()
                if (resolvedIp != null) {
                    InetSocketAddress(resolvedIp, target.port)
                } else {
                    // DoH başarısız olursa SOCKS5 proxy içinde uzaktan çözümleme için unresolved adres kullanılır.
                    InetSocketAddress.createUnresolved(target.host, target.port)
                }
            } else {
                val ipv4 = runCatching {
                    InetAddress.getAllByName(target.host).firstOrNull { it is Inet4Address }
                }.getOrNull()
                resolvedIp = ipv4?.hostAddress
                if (ipv4 != null) {
                    InetSocketAddress(ipv4, target.port)
                } else {
                    InetSocketAddress(target.host, target.port).also { addr ->
                        if (resolvedIp == null) {
                            resolvedIp = addr.address?.hostAddress
                        }
                    }
                }
            }

            val rawSocket = if (socksProxyPort != null) {
                val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", socksProxyPort))
                Socket(proxy)
            } else {
                Socket()
            }

            val httpStatusCode = rawSocket.use { socket ->
                socket.connect(endpoint, timeoutMs)
                socket.soTimeout = timeoutMs

                val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
                (sslFactory.createSocket(socket, target.host, target.port, true) as SSLSocket).use { ssl ->
                    ssl.soTimeout = timeoutMs
                    ssl.sslParameters = ssl.sslParameters.apply {
                        endpointIdentificationAlgorithm = "HTTPS"
                    }
                    ssl.startHandshake()

                    val request = "HEAD / HTTP/1.1\r\n" +
                        "Host: ${target.host}\r\n" +
                        "User-Agent: GoodTunnel/1.0\r\n" +
                        "Connection: close\r\n\r\n"
                    val out = ssl.outputStream
                    out.write(request.toByteArray(Charsets.US_ASCII))
                    out.flush()

                    val reader = BufferedReader(InputStreamReader(ssl.inputStream, Charsets.US_ASCII))
                    val statusLine = reader.readLine()
                    parseHttpStatusCode(statusLine)
                }
            }

            val latencyMs = ((System.nanoTime() - startedNs) / 1_000_000L).coerceAtLeast(0L)
            if (httpStatusCode == null) {
                val code = "ERR_HTTP_EOF"
                TargetProbeResult(
                    target = target,
                    reachable = false,
                    latencyMs = latencyMs,
                    errorSummary = "DPI/HTTP sıfırlama (EOF)",
                    errorCode = code,
                    errorDetail = buildErrorDetail(
                        target = target,
                        socksProxyPort = socksProxyPort,
                        resolvedIp = resolvedIp,
                        code = code,
                        errorText = "Empty HTTP status line",
                        latencyMs = latencyMs
                    )
                )
            } else {
                TargetProbeResult(
                    target = target,
                    reachable = true,
                    latencyMs = latencyMs,
                    httpStatusCode = httpStatusCode
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (error: Throwable) {
            val latencyMs = ((System.nanoTime() - startedNs) / 1_000_000L).coerceAtLeast(0L)
            val code = classifyProbeErrorCode(error)
            val errMsg = error.message?.replace('\r', ' ')?.replace('\n', ' ') ?: "-"
            TargetProbeResult(
                target = target,
                reachable = false,
                latencyMs = latencyMs,
                errorSummary = classifyProbeError(error),
                errorCode = code,
                errorDetail = buildErrorDetail(
                    target = target,
                    socksProxyPort = socksProxyPort,
                    resolvedIp = resolvedIp,
                    code = code,
                    errorText = "${error.javaClass.simpleName}: $errMsg",
                    latencyMs = latencyMs
                )
            )
        }
    }

    /**
     * Belirli bir profil altında R1/R2/R3 + Discord + Genel + BTK hedeflerini test eder ve
     * UI uyumlu [ProbeResult] listesi döndürür.
     */
    suspend fun testProfile(
        profile: DpiProfile,
        targets: List<ProbeTarget> = defaultTargets(),
        timeoutMs: Int = DEFAULT_TIMEOUT_MS,
        dohPreset: DohPreset = DohPreset.CLOUDFLARE
    ): List<ProbeResult> {
        val rawResults = runTargetSuite(targets, timeoutMs, dohPreset = dohPreset)
        val mapped = rawResults.map { item ->
            val note = when {
                item.reachable && item.httpStatusCode != null ->
                    "TCP/TLS + HTTP ${item.httpStatusCode} başarılı"
                item.reachable -> "TCP/TLS el sıkışması başarılı"
                item.target.requiresUdp ->
                    "Ulaşılamadı (${item.errorSummary ?: "Timeout"}). IP veya UDP seviyesinde engelli olabilir."
                else ->
                    "Ulaşılamadı (${item.errorSummary ?: "Bağlantı hatası"}). Bu alan adı IP seviyesinde engelli olabilir."
            }
            ProbeResult(
                group = item.target.category.label,
                domain = item.target.host,
                success = item.reachable,
                latencyMs = item.latencyMs,
                note = note
            )
        }
        val passed = mapped.count { it.success }
        val networkHash = profileRepository?.getCurrentNetworkKeyHash() ?: "active"
        if (passed > 0) {
            resultCache[networkHash] = CachedSelection(
                profileId = profile.id,
                timestampMs = System.currentTimeMillis(),
                passedCount = passed,
                totalCount = mapped.size
            )
            profileRepository?.saveProfileForNetwork(networkHash, profile.id)
        }
        VpnStateHolder.logEvent(
            level = if (passed == mapped.size) DiagnosticLevel.INFO else DiagnosticLevel.WARN,
            category = DiagnosticCategory.SMART_SELECTOR,
            code = "PROFILE_TESTED",
            message = "${profile.name}: $passed/${mapped.size} hedef erişilebilir",
            metadata = mapOf("profileId" to profile.id, "networkKey" to networkHash)
        )
        return mapped
    }

    /**
     * Mevcut bağlantı (veya opsiyonel yerel SOCKS5 test proxy) altında tüm seçili hedefleri
     * en fazla [MAX_CONCURRENT_PROBES] eşzamanlı bağlantıyla test eder ve orijinal sırayı korur.
     */
    suspend fun runTargetSuite(
        targets: List<ProbeTarget> = defaultTargets(),
        timeoutMs: Int = DEFAULT_TIMEOUT_MS,
        socksProxyPort: Int? = null,
        dohPreset: DohPreset = DohPreset.CLOUDFLARE,
        customDohUrl: String? = null
    ): List<TargetProbeResult> = coroutineScope {
        val semaphore = Semaphore(MAX_CONCURRENT_PROBES)
        targets.map { target ->
            async {
                semaphore.withPermit {
                    probeTcpTls(target, timeoutMs, socksProxyPort, dohPreset, customDohUrl)
                }
            }
        }.awaitAll()
    }

    /**
     * Tekil bir profili [proxyTestMutex] koruması altında geçici yerel SOCKS5 proxy ([DEFAULT_TEST_PROXY_PORT])
     * başlatarak gerçek hedeflere karşı değerlendirir ve `finally` bloğunda temizce durdurur.
     */
    suspend fun evaluateProfileWithTemporaryProxy(
        profile: DpiProfile,
        targets: List<ProbeTarget> = defaultTargets(),
        dohPreset: DohPreset = DohPreset.CLOUDFLARE,
        timeoutMs: Int = DEFAULT_TIMEOUT_MS,
        testProxyPort: Int = DEFAULT_TEST_PROXY_PORT,
        customDohUrl: String? = null
    ): ProfileEvaluation {
        val networkKeyHash = profileRepository?.getCurrentNetworkKeyHash() ?: "active"
        if (!NativeEngineBridge.isNativeLoaded()) {
            VpnStateHolder.logEvent(
                level = DiagnosticLevel.ERROR,
                category = DiagnosticCategory.SMART_SELECTOR,
                code = "PROFILE_TEST_NATIVE_UNAVAILABLE",
                message = "Yerel DPI motoru yüklenemediği için profil testi başlatılamadı.",
                metadata = mapOf("profileId" to profile.id, "networkKey" to networkKeyHash)
            )
            return ProfileEvaluation(
                profile = profile,
                passedCount = 0,
                totalCount = targets.size,
                averageLatencyMs = Long.MAX_VALUE,
                targetResults = emptyList()
            )
        }

        return proxyTestMutex.withLock {
            evaluateProfileOnTemporaryProxyLocked(
                profile = profile,
                targets = targets,
                timeoutMs = timeoutMs,
                testProxyPort = testProxyPort,
                dohPreset = dohPreset,
                networkKeyHash = networkKeyHash,
                customDohUrl = customDohUrl
            )
        }
    }

    /**
     * Tüm aday strateji/profilleri izole yerel SOCKS5 proxy üzerinde sırayla başlatıp
     * hedeflere karşı ölçer ve en başarılı profili seçer.
     */
    suspend fun runStrategyScan(
        profiles: List<DpiProfile>,
        targets: List<ProbeTarget> = defaultTargets(),
        timeoutMs: Int = DEFAULT_TIMEOUT_MS,
        testProxyPort: Int = DEFAULT_TEST_PROXY_PORT,
        dohPreset: DohPreset = DohPreset.CLOUDFLARE,
        customDohUrl: String? = null,
        onProgress: (StrategyScanProgress) -> Unit = {}
    ): SelectionResult {
        val networkKeyHash = profileRepository?.getCurrentNetworkKeyHash() ?: "active"
        if (!NativeEngineBridge.isNativeLoaded()) {
            val errorMsg = "Yerel DPI motoru yüklenemediği için strateji taraması başlatılamadı."
            VpnStateHolder.logEvent(
                level = DiagnosticLevel.ERROR,
                category = DiagnosticCategory.SMART_SELECTOR,
                code = "STRATEGY_SCAN_NATIVE_UNAVAILABLE",
                message = errorMsg,
                metadata = mapOf("networkKey" to networkKeyHash)
            )
            return SelectionResult(
                selectedProfile = null,
                networkKeyHash = networkKeyHash,
                evaluations = emptyList(),
                isLikelyIpOrUdpBlocked = false,
                summaryMessage = errorMsg
            )
        }

        val evaluations = mutableListOf<ProfileEvaluation>()
        proxyTestMutex.withLock {
            profiles.forEachIndexed { index, profile ->
                val evaluation = evaluateProfileOnTemporaryProxyLocked(
                    profile = profile,
                    targets = targets,
                    timeoutMs = timeoutMs,
                    testProxyPort = testProxyPort,
                    dohPreset = dohPreset,
                    networkKeyHash = networkKeyHash,
                    customDohUrl = customDohUrl
                )
                evaluations.add(evaluation)
                onProgress(
                    StrategyScanProgress(
                        currentProfileIndex = index + 1,
                        totalProfiles = profiles.size,
                        currentProfileName = profile.name,
                        completedEvaluations = evaluations.toList()
                    )
                )
            }
        }

        return finalizeSelection(networkKeyHash, evaluations)
    }

    /**
     * Ağ anahtarına göre önbellekli veya sınırlı profil değerlendirmesi yapar.
     * Opsiyonel [activateProfileAndWait] callback'i verilirse her aday profili aktif edip test eder;
     * aksi halde mevcut aktif tünel/ağ üzerinde (veya VPN kapalıysa geçici yerel proxy ile) doğrulama yapar.
     */
    suspend fun selectBestProfile(
        profiles: List<DpiProfile>,
        networkKeyHash: String = profileRepository?.getCurrentNetworkKeyHash() ?: "active",
        targets: List<ProbeTarget> = defaultTargets(),
        maxProfilesToTry: Int = MAX_PROFILES_TO_TRY,
        socksProxyPort: Int? = null,
        dohPreset: DohPreset = DohPreset.CLOUDFLARE,
        customDohUrl: String? = null,
        activateProfileAndWait: (suspend (DpiProfile) -> Boolean)? = null
    ): SelectionResult {
        val orderedProfiles = prioritizeCachedProfile(profiles, networkKeyHash)
            .take(maxProfilesToTry.coerceAtLeast(1))

        val evaluations = mutableListOf<ProfileEvaluation>()

        for (profile in orderedProfiles) {
            if (activateProfileAndWait != null) {
                val activated = activateProfileAndWait(profile)
                if (!activated) {
                    VpnStateHolder.logEvent(
                        level = DiagnosticLevel.WARN,
                        category = DiagnosticCategory.SMART_SELECTOR,
                        code = "PROFILE_ACTIVATION_SKIPPED",
                        message = "Profil testi atlandı: ${profile.id}"
                    )
                    continue
                }
            }

            val eval = if (activateProfileAndWait == null &&
                socksProxyPort == null &&
                NativeEngineBridge.isNativeLoaded()
            ) {
                evaluateProfileWithTemporaryProxy(
                    profile = profile,
                    targets = targets,
                    dohPreset = dohPreset,
                    customDohUrl = customDohUrl
                )
            } else {
                val results = runTargetSuite(
                    targets = targets,
                    socksProxyPort = socksProxyPort,
                    dohPreset = dohPreset,
                    customDohUrl = customDohUrl
                )
                buildEvaluation(profile, results, networkKeyHash)
            }
            evaluations.add(eval)

            // Tüm hedefler geçtiyse daha fazla profil deneyip kullanıcıyı bekletme.
            if (eval.allPassed) break
            // Aktif profil değiştirici sağlanmadıysa mevcut oturumu bir kez test etmek yeterlidir.
            if (activateProfileAndWait == null) break
        }

        return finalizeSelection(networkKeyHash, evaluations)
    }

    private suspend fun evaluateProfileOnTemporaryProxyLocked(
        profile: DpiProfile,
        targets: List<ProbeTarget>,
        timeoutMs: Int,
        testProxyPort: Int,
        dohPreset: DohPreset,
        networkKeyHash: String,
        customDohUrl: String? = null
    ): ProfileEvaluation {
        val effectivePort = if (testProxyPort in 1..65535) {
            testProxyPort
        } else {
            DpiEngineConfigBuilder.allocateRandomLoopbackPort(
                excludePort = GoodTunnelVpnService.activeSocksPort
            )
        }
        val args = buildTestProxyArgs(profile, effectivePort)
        val rc = NativeEngineBridge.startProxy(
            args = args,
            protector = SocketProtector { true },
            requireSocketProtect = false
        )
        if (rc != 0) {
            VpnStateHolder.logEvent(
                level = DiagnosticLevel.WARN,
                category = DiagnosticCategory.SMART_SELECTOR,
                code = "STRATEGY_SCAN_PROXY_START_FAILED",
                message = "${profile.name} test proxy başlatılamadı (rc=$rc)",
                metadata = mapOf("profileId" to profile.id, "rc" to rc.toString())
            )
            return ProfileEvaluation(
                profile = profile,
                passedCount = 0,
                totalCount = targets.size,
                averageLatencyMs = Long.MAX_VALUE,
                targetResults = emptyList()
            )
        }

        return try {
            val ready = DpiEngineConfigBuilder.awaitSocks5Ready(
                host = DpiEngineConfigBuilder.SOCKS_HOST,
                port = effectivePort,
                maxWaitMs = 1200L
            )
            if (!ready) {
                VpnStateHolder.logEvent(
                    level = DiagnosticLevel.WARN,
                    category = DiagnosticCategory.SMART_SELECTOR,
                    code = "STRATEGY_SCAN_PROXY_TIMEOUT",
                    message = "${profile.name} test portu açılmadı ($effectivePort)",
                    metadata = mapOf("profileId" to profile.id)
                )
                ProfileEvaluation(
                    profile = profile,
                    passedCount = 0,
                    totalCount = targets.size,
                    averageLatencyMs = Long.MAX_VALUE,
                    targetResults = emptyList()
                )
            } else {
                val results = runTargetSuite(
                    targets = targets,
                    timeoutMs = timeoutMs,
                    socksProxyPort = effectivePort,
                    dohPreset = dohPreset,
                    customDohUrl = customDohUrl
                )
                buildEvaluation(profile, results, networkKeyHash)
            }
        } finally {
            withContext(Dispatchers.IO + NonCancellable) {
                NativeEngineBridge.stopProxy()
                delay(180L)
            }
        }
    }

    private fun buildEvaluation(
        profile: DpiProfile,
        results: List<TargetProbeResult>,
        networkKeyHash: String
    ): ProfileEvaluation {
        val passed = results.count { it.reachable }
        val avgLatency = results.filter { it.reachable }
            .takeIf { it.isNotEmpty() }
            ?.map { it.latencyMs }
            ?.average()
            ?.toLong() ?: Long.MAX_VALUE

        val eval = ProfileEvaluation(
            profile = profile,
            passedCount = passed,
            totalCount = results.size,
            averageLatencyMs = avgLatency,
            targetResults = results
        )

        VpnStateHolder.logEvent(
            level = DiagnosticLevel.INFO,
            category = DiagnosticCategory.SMART_SELECTOR,
            code = "PROFILE_PROBED",
            message = "${profile.name}: $passed/${results.size} hedef erişilebilir",
            metadata = mapOf(
                "profileId" to profile.id,
                "passed" to passed.toString(),
                "total" to results.size.toString(),
                "networkKey" to networkKeyHash
            )
        )
        return eval
    }

    private suspend fun finalizeSelection(
        networkKeyHash: String,
        evaluations: List<ProfileEvaluation>
    ): SelectionResult {
        val best = evaluations
            .filter { it.passedCount > 0 }
            .sortedWith(
                compareByDescending<ProfileEvaluation> { it.passedCount }
                    .thenBy { it.averageLatencyMs }
            )
            .firstOrNull()

        if (best != null) {
            resultCache[networkKeyHash] = CachedSelection(
                profileId = best.profile.id,
                timestampMs = System.currentTimeMillis(),
                passedCount = best.passedCount,
                totalCount = best.totalCount
            )
            profileRepository?.saveProfileForNetwork(networkKeyHash, best.profile.id)

            val udpDependentFails = best.targetResults.any { !it.reachable && it.target.requiresUdp }
            val summary = if (best.allPassed) {
                "Önerilen profil: ${best.profile.name} (${best.passedCount}/${best.totalCount} hedef başarılı, ort. ${best.averageLatencyMs} ms)."
            } else if (udpDependentFails) {
                "Kısmi erişim (${best.passedCount}/${best.totalCount}): Web/TCP açıldı ancak oyun veya ses hedefleri IP/UDP seviyesinde engelli olabilir."
            } else {
                "Kısmi erişim (${best.passedCount}/${best.totalCount}): ${best.profile.name} seçildi, bazı alan adlarına ulaşılamadı."
            }

            return SelectionResult(
                selectedProfile = best.profile,
                networkKeyHash = networkKeyHash,
                evaluations = evaluations,
                isLikelyIpOrUdpBlocked = udpDependentFails,
                summaryMessage = summary
            )
        }

        val blockMessage = "Test edilen hedeflere ulaşılamadı. Bu alan adı veya hizmet IP/UDP seviyesinde engelli olabilir; yerel DPI manipülasyonu tek başına erişim açamayabilir."
        VpnStateHolder.logEvent(
            level = DiagnosticLevel.WARN,
            category = DiagnosticCategory.SMART_SELECTOR,
            code = "ALL_PROFILES_FAILED",
            message = blockMessage,
            metadata = mapOf("networkKey" to networkKeyHash)
        )

        return SelectionResult(
            selectedProfile = null,
            networkKeyHash = networkKeyHash,
            evaluations = evaluations,
            isLikelyIpOrUdpBlocked = true,
            summaryMessage = blockMessage
        )
    }

    private fun buildTestProxyArgs(profile: DpiProfile, testProxyPort: Int): Array<String> =
        DpiEngineConfigBuilder.buildProxyArgs(
            rawProfileArgs = profile.ciadpiArgs,
            socksHost = DpiEngineConfigBuilder.SOCKS_HOST,
            socksPort = testProxyPort,
            routingMode = DpiRoutingMode.ALL_EXCEPT_BYPASS,
            hostsFilePath = null,
            dropQuic = true,
            includeAutoFallback = true
        )

    private fun parseHttpStatusCode(statusLine: String?): Int? {
        if (statusLine.isNullOrBlank() || !statusLine.startsWith("HTTP/")) return null
        return statusLine.trim().split(WHITESPACE_REGEX).getOrNull(1)?.toIntOrNull()
    }

    private fun buildErrorDetail(
        target: ProbeTarget,
        socksProxyPort: Int?,
        resolvedIp: String?,
        code: String,
        errorText: String,
        latencyMs: Long
    ): String {
        val mode = if (socksProxyPort != null) "SOCKS5:$socksProxyPort" else "DIRECT"
        val ip = resolvedIp ?: "unresolved"
        return "host=${target.host}:${target.port} | mode=$mode | ip=$ip | code=$code | err=$errorText | latency=${latencyMs}ms"
    }

    private fun classifyProbeErrorCode(error: Throwable): String = when (error) {
        is SocketTimeoutException -> "ERR_TIMEOUT"
        is UnknownHostException -> "ERR_DNS"
        is SSLHandshakeException, is SSLException -> "ERR_TLS_RST"
        is EOFException -> "ERR_CONN_RESET"
        is SocketException -> {
            val msg = error.message
            when {
                msg?.contains("reset", ignoreCase = true) == true -> "ERR_CONN_RESET"
                msg?.contains("refused", ignoreCase = true) == true -> "ERR_CONN_REFUSED"
                msg?.contains("SOCKS", ignoreCase = true) == true -> "ERR_SOCKS"
                else -> "ERR_NET"
            }
        }
        else -> "ERR_NET"
    }

    private fun classifyProbeError(error: Throwable): String = when (error) {
        is SocketTimeoutException -> "Zaman aşımı"
        is UnknownHostException -> "DNS engeli/çözülemedi"
        is SSLHandshakeException, is SSLException -> "DPI/TLS engeli (RST)"
        is EOFException -> "Bağlantı sıfırlandı (RST)"
        is SocketException -> {
            val msg = error.message
            when {
                msg?.contains("reset", ignoreCase = true) == true -> "Bağlantı sıfırlandı (RST)"
                msg?.contains("refused", ignoreCase = true) == true -> "Bağlantı reddedildi"
                msg?.contains("SOCKS", ignoreCase = true) == true -> "Proxy hatası: ${msg.take(40)}"
                else -> "Ağ hatası: ${msg?.take(40) ?: "SocketException"}"
            }
        }
        else -> error.javaClass.simpleName.ifBlank { "Bilinmeyen hata" }
    }

    fun getCachedSelection(networkKeyHash: String): CachedSelection? {
        val cached = resultCache[networkKeyHash] ?: return null
        if (System.currentTimeMillis() - cached.timestampMs > CACHE_TTL_MS) {
            resultCache.remove(networkKeyHash)
            return null
        }
        return cached
    }

    fun clearCache() {
        resultCache.clear()
    }

    private suspend fun prioritizeCachedProfile(
        profiles: List<DpiProfile>,
        networkKeyHash: String
    ): List<DpiProfile> {
        val cachedId = getCachedSelection(networkKeyHash)?.profileId
            ?: profileRepository?.getProfileForNetwork(networkKeyHash)
            ?: return profiles

        val preferred = profiles.firstOrNull { it.id == cachedId } ?: return profiles
        return listOf(preferred) + profiles.filterNot { it.id == cachedId }
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 3500
        const val DEFAULT_TEST_PROXY_PORT = 0
        private const val MAX_PROFILES_TO_TRY = 9
        private const val MAX_CONCURRENT_PROBES = 4
        private const val CACHE_TTL_MS = 30 * 60 * 1000L
        private val proxyTestMutex = Mutex()
        private val DOMAIN_REGEX = Regex("^[a-z0-9.-]+\\.[a-z]{2,}$")
        private val WHITESPACE_REGEX = Regex("\\s+")

        fun normalizeDomain(raw: String): String? {
            val cleaned = raw
                .trim()
                .lowercase(Locale.ROOT)
                .removePrefix("https://")
                .removePrefix("http://")
                .substringBefore('/')
                .trimEnd('.')
            if (cleaned.isEmpty() || cleaned.contains("..")) return null
            if (cleaned.startsWith('.') || cleaned.startsWith('-') || cleaned.endsWith('-')) return null
            return cleaned.takeIf { DOMAIN_REGEX.matches(it) }
        }

        fun defaultTargets(customDomains: List<String> = emptyList()): List<ProbeTarget> {
            val baseTargets = listOf(
                ProbeTarget(host = "www.roblox.com", port = 443, category = TargetCategory.ROBLOX_R1),
                ProbeTarget(host = "apis.roblox.com", port = 443, category = TargetCategory.ROBLOX_R1),
                ProbeTarget(host = "devforum.roblox.com", port = 443, category = TargetCategory.ROBLOX_R1),
                ProbeTarget(host = "arkoselabs.com", port = 443, category = TargetCategory.ROBLOX_R1),
                ProbeTarget(host = "tr.rbxcdn.com", port = 443, category = TargetCategory.ROBLOX_R2),
                ProbeTarget(host = "gamejoin.roblox.com", port = 443, category = TargetCategory.ROBLOX_R3, requiresUdp = true),
                ProbeTarget(host = "discord.com", port = 443, category = TargetCategory.DISCORD_WEB),
                ProbeTarget(host = "discord.gg", port = 443, category = TargetCategory.DISCORD_WEB),
                ProbeTarget(host = "cdn.discordapp.com", port = 443, category = TargetCategory.DISCORD_CDN),
                ProbeTarget(host = "latency.discord.media", port = 443, category = TargetCategory.DISCORD_VOICE, requiresUdp = true),
                ProbeTarget(host = "www.wattpad.com", port = 443, category = TargetCategory.BTK_BLOCKED),
                ProbeTarget(host = "pastebin.com", port = 443, category = TargetCategory.BTK_BLOCKED),
                ProbeTarget(host = "imgur.com", port = 443, category = TargetCategory.BTK_BLOCKED),
                ProbeTarget(host = "onlyfans.com", port = 443, category = TargetCategory.BTK_BLOCKED),
                ProbeTarget(host = "archive.org", port = 443, category = TargetCategory.BTK_BLOCKED),
                ProbeTarget(host = "eksisozluk.com", port = 443, category = TargetCategory.BTK_BLOCKED)
            )
            val customTargets = customDomains
                .mapNotNull(::normalizeDomain)
                .distinct()
                .map { host -> ProbeTarget(host = host, port = 443, category = TargetCategory.CUSTOM) }
            return baseTargets + customTargets
        }
    }
}
