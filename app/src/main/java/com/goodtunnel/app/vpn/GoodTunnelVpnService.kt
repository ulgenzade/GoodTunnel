package com.goodtunnel.app.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import com.goodtunnel.app.MainActivity
import com.goodtunnel.app.R
import com.goodtunnel.app.adblock.AdBlockEngine
import com.goodtunnel.app.diagnostics.DiagnosticCategory
import com.goodtunnel.app.diagnostics.DiagnosticLevel
import com.goodtunnel.app.dns.DohPreset
import com.goodtunnel.app.dns.DohResolver
import com.goodtunnel.app.dns.LocalDohProxy
import java.net.URI
import com.goodtunnel.app.nativebridge.NativeEngineBridge
import com.goodtunnel.app.nativebridge.SocketProtector
import com.goodtunnel.app.profile.DpiProfile
import com.goodtunnel.app.profile.DpiRoutingMode
import com.goodtunnel.app.profile.ProfileRepository
import com.goodtunnel.app.profile.SplitTunnelMode
import com.goodtunnel.app.widget.GoodTunnelWidgetProvider
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class GoodTunnelVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val isRunning = AtomicBoolean(false)
    private val isDestroyed = AtomicBoolean(false)

    private lateinit var profileRepository: ProfileRepository
    private val localDohProxy = LocalDohProxy()

    private var tunInterface: ParcelFileDescriptor? = null
    private var statsJob: Job? = null
    private var roamingJob: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    private data class EffectiveDnsConfig(
        val preset: DohPreset,
        val customEndpointUrl: String?,
        val bootstrapIp: String?,
        val enableDoh: Boolean,
        val displayLabel: String
    )

    private val socketProtector = object : SocketProtector {
        override fun protect(fd: Int): Boolean {
            return this@GoodTunnelVpnService.protect(fd)
        }
    }

    override fun onCreate() {
        super.onCreate()
        profileRepository = ProfileRepository(applicationContext)
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                serviceScope.launch {
                    stopVpnInternal(reason = "Kullanıcı isteğiyle durduruldu")
                    stopSelf()
                }
                return START_NOT_STICKY
            }

            ACTION_START, SERVICE_INTERFACE, null -> {
                val profileId = intent?.getStringExtra(EXTRA_PROFILE_ID)
                val dnsServerId = intent?.getStringExtra(EXTRA_DNS_SERVER_ID)
                val dropQuicExtra = if (intent?.hasExtra(EXTRA_DROP_QUIC) == true) {
                    intent.getBooleanExtra(EXTRA_DROP_QUIC, false)
                } else {
                    null
                }
                val excludedExtra = intent?.getStringArrayListExtra(EXTRA_EXCLUDED_PACKAGES)?.toSet()

                promoteToForeground(
                    title = getString(R.string.vpn_notification_title_connecting),
                    text = getString(R.string.vpn_notification_title_connecting)
                )

                serviceScope.launch {
                    startVpnInternal(
                        requestedProfileId = profileId,
                        requestedDnsId = dnsServerId,
                        requestedDropQuic = dropQuicExtra,
                        requestedExcludedPackages = excludedExtra
                    )
                }
                return START_STICKY
            }

            else -> return START_NOT_STICKY
        }
    }

    override fun onRevoke() {
        VpnStateHolder.logEvent(
            level = DiagnosticLevel.WARN,
            category = DiagnosticCategory.VPN_LIFECYCLE,
            code = "VPN_REVOKED",
            message = "VPN izni sistem veya başka bir uygulama tarafından iptal edildi."
        )
        serviceScope.launch {
            stopVpnInternal(reason = "Sistem onRevoke çağrısı")
            stopSelf()
        }
        super.onRevoke()
    }

    override fun onDestroy() {
        isDestroyed.set(true)
        runCatching { unregisterNetworkWatcher() }
        statsJob?.cancel()
        statsJob = null
        roamingJob?.cancel()
        roamingJob = null
        serviceScope.cancel()

        // Ana thread'de bloklayıcı pthread_join/close çağrısından kaçınmak için
        // bağımsız bir IO coroutine'i içinde globalLifecycleMutex ile güvenli temizlik yapılır.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            globalLifecycleMutex.withLock {
                val wasRunning = isRunning.getAndSet(false)
                if (activeServiceInstance === this@GoodTunnelVpnService || activeServiceInstance == null) {
                    runCatching { closeTunnelResources() }
                    activeServiceInstance = null
                    if (wasRunning) {
                        VpnStateHolder.logEvent(
                            level = DiagnosticLevel.INFO,
                            category = DiagnosticCategory.VPN_LIFECYCLE,
                            code = "VPN_DISCONNECTED",
                            message = "Servis sonlandırıldı"
                        )
                    }
                    val current = VpnStateHolder.state.value
                    if (current is VpnState.Connecting || current is VpnState.Connected || wasRunning) {
                        updateVpnState(VpnState.Disconnected)
                    }
                } else {
                    runCatching { localDohProxy.stop() }
                    runCatching { tunInterface?.close() }
                    tunInterface = null
                }
            }
        }
        super.onDestroy()
    }

    private suspend fun startVpnInternal(
        requestedProfileId: String?,
        requestedDnsId: String?,
        requestedDropQuic: Boolean?,
        requestedExcludedPackages: Set<String>?
    ) = globalLifecycleMutex.withLock {
        if (!currentCoroutineContext().isActive || isDestroyed.get()) {
            abortStartLocked()
            return@withLock
        }

        val wasOurVpnRunning = isRunning.get() || activeServiceInstance != null || tunInterface != null
        if (wasOurVpnRunning) {
            stopVpnLocked(reason = "Yeni profil ile yeniden başlatılıyor", emitDisconnected = false)
        }
        activeServiceInstance = this@GoodTunnelVpnService

        updateVpnState(VpnState.Connecting)

        val recentlyStoppedOurVpn = wasOurVpnRunning ||
            (System.currentTimeMillis() - lastOurDisconnectAtMs) < 1_500L
        if (isExternalVpnActive() && recentlyStoppedOurVpn) {
            var attempts = 0
            while (isExternalVpnActive() && attempts < 12) {
                delay(80L)
                attempts++
            }
        }

        val externalVpnDetected = isExternalVpnActive() &&
            (VpnService.prepare(this) != null || (System.currentTimeMillis() - lastOurDisconnectAtMs) >= 1_500L)
        if (externalVpnDetected) {
            VpnStateHolder.setAnotherVpnActive(true)
            val errMsg = getString(R.string.vpn_error_another_vpn_active)
            VpnStateHolder.logEvent(
                level = DiagnosticLevel.ERROR,
                category = DiagnosticCategory.VPN_LIFECYCLE,
                code = "ANOTHER_VPN_ACTIVE",
                message = errMsg
            )
            updateVpnState(VpnState.Error("ANOTHER_VPN_ACTIVE", errMsg))
            stopForegroundCompat()
            stopSelf()
            return@withLock
        }
        VpnStateHolder.setAnotherVpnActive(false)

        if (!NativeEngineBridge.isNativeLoaded()) {
            val errMsg = getString(R.string.vpn_error_native_not_loaded)
            VpnStateHolder.logEvent(
                level = DiagnosticLevel.ERROR,
                category = DiagnosticCategory.PROXY_ENGINE,
                code = "NATIVE_NOT_LOADED",
                message = errMsg
            )
            updateVpnState(VpnState.Error("NATIVE_NOT_LOADED", errMsg))
            stopForegroundCompat()
            stopSelf()
            return@withLock
        }

        val profiles = profileRepository.initialize()
        if (!currentCoroutineContext().isActive || isDestroyed.get()) {
            abortStartLocked()
            return@withLock
        }

        AdBlockEngine.initialize(
            context = applicationContext,
            enabled = profileRepository.adBlockEnabled.value,
            enabledListIds = profileRepository.enabledAdBlockListIds.value,
            whitelist = profileRepository.adBlockWhitelist.value,
            customBlocklist = profileRepository.adBlockCustomBlocklist.value,
            customLists = profileRepository.customAdBlockLists.value
        )

        val targetProfileId = requestedProfileId ?: profileRepository.selectedProfileId.value
        val profile = profiles.firstOrNull { it.id == targetProfileId } ?: profiles.firstOrNull()
        if (profile == null) {
            val errMsg = getString(R.string.vpn_error_profile_not_found)
            updateVpnState(VpnState.Error("PROFILE_NOT_FOUND", errMsg))
            stopForegroundCompat()
            stopSelf()
            return@withLock
        }

        val dnsConfig = resolveEffectiveDns(profile, requestedDnsId)
        val dropQuic = requestedDropQuic
            ?: profileRepository.dropQuicOverride.value
            ?: profile.udp.dropQuic
        val excludedPackages = requestedExcludedPackages ?: profileRepository.excludedPackages.value
        val splitTunnelMode = profileRepository.splitTunnelMode.value

        val tunPfd = establishTunInterface(dnsConfig, excludedPackages, splitTunnelMode)
        if (tunPfd == null) {
            val errMsg = getString(R.string.vpn_error_tun_establish_failed)
            VpnStateHolder.logEvent(
                level = DiagnosticLevel.ERROR,
                category = DiagnosticCategory.VPN_LIFECYCLE,
                code = "TUN_ESTABLISH_FAILED",
                message = errMsg
            )
            updateVpnState(VpnState.Error("TUN_ESTABLISH_FAILED", errMsg))
            stopForegroundCompat()
            stopSelf()
            return@withLock
        }
        tunInterface = tunPfd

        if (!currentCoroutineContext().isActive || isDestroyed.get()) {
            abortStartLocked()
            return@withLock
        }

        activeSocksPort = 0
        var boundSocksPort = 0
        var lastProxyCode = -99
        val requireSocketProtect = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isLockdownEnabled

        for (attempt in 1..MAX_PROXY_BIND_ATTEMPTS) {
            val candidatePort = DpiEngineConfigBuilder.allocateRandomLoopbackPort()
            val proxyArgs = buildProxyArgs(profile, candidatePort, dropQuic)
            val proxyCode = NativeEngineBridge.startProxy(
                args = proxyArgs,
                protector = socketProtector,
                requireSocketProtect = requireSocketProtect
            )
            if (proxyCode != 0) {
                lastProxyCode = proxyCode
                break
            }
            if (DpiEngineConfigBuilder.awaitSocks5Ready(SOCKS_HOST, candidatePort, maxWaitMs = 1500L)) {
                boundSocksPort = candidatePort
                break
            }
            lastProxyCode = -99
            runCatching { NativeEngineBridge.stopProxy() }
            if (attempt < MAX_PROXY_BIND_ATTEMPTS) {
                delay(80L)
            }
        }

        if (boundSocksPort <= 0) {
            val errMsg = getString(R.string.vpn_error_proxy_start_failed, lastProxyCode)
            VpnStateHolder.logEvent(
                level = DiagnosticLevel.ERROR,
                category = DiagnosticCategory.PROXY_ENGINE,
                code = "PROXY_START_FAILED",
                message = errMsg,
                metadata = mapOf("exitCode" to lastProxyCode.toString(), "profileId" to profile.id)
            )
            closeTunnelResources()
            updateVpnState(VpnState.Error("PROXY_START_FAILED", errMsg))
            stopForegroundCompat()
            stopSelf()
            return@withLock
        }

        activeSocksPort = boundSocksPort

        if (!currentCoroutineContext().isActive || isDestroyed.get()) {
            abortStartLocked()
            return@withLock
        }

        if (dnsConfig.enableDoh) {
            val dohSocketProtector = if (requireSocketProtect) {
                { sock: java.net.Socket -> this@GoodTunnelVpnService.protect(sock) }
            } else {
                null
            }
            val dohPort = runCatching {
                localDohProxy.start(
                    preset = dnsConfig.preset,
                    customEndpointUrl = dnsConfig.customEndpointUrl,
                    dropQuic = dropQuic,
                    socketProtector = dohSocketProtector
                )
            }.getOrElse { error ->
                VpnStateHolder.logEvent(
                    level = DiagnosticLevel.WARN,
                    category = DiagnosticCategory.DNS_LEAK,
                    code = "DOH_PROXY_START_FAILED",
                    message = "Yerel DoH proxy başlatılamadı: ${error.javaClass.simpleName}"
                )
                0
            }
            NativeEngineBridge.setDohPort(dohPort)
        } else {
            localDohProxy.stop()
            NativeEngineBridge.setDohPort(0)
        }

        // hev-socks5-tunnel gerçek TUN fd gerektirir; AF_UNIX socketpair köprüsü TCP_SYN_SENT tıkanmasına yol açar.
        val tunnelFdForNative = tunPfd.fd

        NativeEngineBridge.setDropQuic(dropQuic)
        val tunnelCode = NativeEngineBridge.startTunnel(
            tunFd = tunnelFdForNative,
            socksHost = SOCKS_HOST,
            socksPort = boundSocksPort,
            udpMode = profile.udp.mode,
            mtu = DEFAULT_MTU
        )
        if (tunnelCode != 0) {
            val errMsg = getString(R.string.vpn_error_tunnel_start_failed, tunnelCode)
            VpnStateHolder.logEvent(
                level = DiagnosticLevel.ERROR,
                category = DiagnosticCategory.PROXY_ENGINE,
                code = "TUNNEL_START_FAILED",
                message = errMsg,
                metadata = mapOf("exitCode" to tunnelCode.toString())
            )
            closeTunnelResources()
            updateVpnState(VpnState.Error("TUNNEL_START_FAILED", errMsg))
            stopForegroundCompat()
            stopSelf()
            return@withLock
        }

        if (!currentCoroutineContext().isActive || isDestroyed.get()) {
            abortStartLocked()
            return@withLock
        }

        isRunning.set(true)
        registerNetworkWatcher()

        val networkHash = profileRepository.getCurrentNetworkKeyHash()
        profileRepository.saveProfileForNetwork(networkHash, profile.id)

        val initialStats = NativeEngineBridge.getTunnelStats()
        val connectedState = VpnState.Connected(
            profileId = profile.id,
            profileName = profile.name,
            activeDns = dnsConfig.displayLabel,
            dropQuic = dropQuic,
            startedAtMs = System.currentTimeMillis(),
            txBytes = initialStats.txBytes,
            rxBytes = initialStats.rxBytes,
            txSpeedBps = 0L,
            rxSpeedBps = 0L
        )
        updateVpnState(connectedState)
        promoteToForeground(
            title = getString(R.string.vpn_notification_title_connected),
            text = getString(R.string.vpn_notification_text_connected, profile.name, dnsConfig.displayLabel)
        )
        startTrafficStatsLoop(initialStats)
        VpnStateHolder.logEvent(
            level = DiagnosticLevel.INFO,
            category = DiagnosticCategory.VPN_LIFECYCLE,
            code = "VPN_CONNECTED",
            message = "Tünel bağlandı: ${profile.name}",
            metadata = mapOf(
                "profileId" to profile.id,
                "dns" to dnsConfig.preset.id,
                "dropQuic" to dropQuic.toString(),
                "networkKey" to networkHash
            )
        )
    }

    private fun abortStartLocked() {
        isRunning.set(false)
        closeTunnelResources()
        if (activeServiceInstance === this) {
            activeServiceInstance = null
        }
        if (VpnStateHolder.state.value !is VpnState.Error) {
            updateVpnState(VpnState.Disconnected)
        }
        stopForegroundCompat()
        stopSelf()
    }

    private suspend fun stopVpnInternal(reason: String) = globalLifecycleMutex.withLock {
        stopVpnLocked(reason = reason, emitDisconnected = true)
    }

    private fun stopVpnLocked(reason: String, emitDisconnected: Boolean) {
        val wasRunning = isRunning.getAndSet(false)
        lastOurDisconnectAtMs = System.currentTimeMillis()
        statsJob?.cancel()
        statsJob = null
        roamingJob?.cancel()
        roamingJob = null
        unregisterNetworkWatcher()
        closeTunnelResources()
        if (activeServiceInstance === this) {
            activeServiceInstance = null
        }

        if (wasRunning) {
            VpnStateHolder.logEvent(
                level = DiagnosticLevel.INFO,
                category = DiagnosticCategory.VPN_LIFECYCLE,
                code = "VPN_DISCONNECTED",
                message = reason
            )
        }
        if (emitDisconnected) {
            updateVpnState(VpnState.Disconnected)
            stopForegroundCompat()
        }
    }

    private fun updateVpnState(newState: VpnState) {
        VpnStateHolder.updateState(newState)
        runCatching { GoodTunnelWidgetProvider.requestUpdate(this) }
    }

    private fun resolveEffectiveDns(profile: DpiProfile, requestedDnsId: String?): EffectiveDnsConfig {
        if (!requestedDnsId.isNullOrBlank()) {
            val preset = DohPreset.fromId(requestedDnsId)
            return buildPresetDnsConfig(preset)
        }

        if (profileRepository.useProfileDns.value) {
            val matchedPreset = DohPreset.entries.firstOrNull {
                it.id.equals(profile.dns.server, ignoreCase = true) ||
                    (it.dohUrl.isNotBlank() && it.dohUrl.equals(profile.dns.endpoint, ignoreCase = true))
            } ?: DohPreset.fromId(profile.dns.server)

            val endpoint = profile.dns.endpoint.trim()
            val customEndpoint = endpoint.takeIf {
                it.startsWith("https://", ignoreCase = true) &&
                    !it.equals(matchedPreset.dohUrl, ignoreCase = true)
            }
            val bootstrapIp = profile.dns.bootstrapIp.trim().takeIf { it.isNotEmpty() }
            val enableDoh = profile.dns.type.equals("doh", ignoreCase = true)
            val label = if (customEndpoint != null) {
                profile.dns.server.ifBlank { bootstrapIp ?: matchedPreset.displayName }
            } else {
                matchedPreset.displayName
            }
            return EffectiveDnsConfig(
                preset = matchedPreset,
                customEndpointUrl = customEndpoint,
                bootstrapIp = bootstrapIp,
                enableDoh = enableDoh,
                displayLabel = label
            )
        }

        val globalPreset = DohPreset.fromId(
            profileRepository.selectedDnsPresetId.value.takeIf { it.isNotBlank() }
                ?: profile.dns.server
        )
        return buildPresetDnsConfig(globalPreset)
    }

    private fun buildPresetDnsConfig(preset: DohPreset): EffectiveDnsConfig {
        if (preset == DohPreset.CUSTOM) {
            val validUrl = DohResolver.validateCustomDohUrl(profileRepository.customDohUrl.value).getOrNull()
            if (validUrl != null) {
                val bootstrapIp = DohResolver.validateBootstrapIp(profileRepository.customDohBootstrapIp.value)
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
                val host = runCatching { URI(validUrl).host }.getOrNull().orEmpty().ifBlank { "Özel DoH" }
                return EffectiveDnsConfig(
                    preset = DohPreset.CUSTOM,
                    customEndpointUrl = validUrl,
                    bootstrapIp = bootstrapIp,
                    enableDoh = true,
                    displayLabel = "Özel DNS ($host)"
                )
            }
            return EffectiveDnsConfig(
                preset = DohPreset.CLOUDFLARE,
                customEndpointUrl = null,
                bootstrapIp = null,
                enableDoh = true,
                displayLabel = DohPreset.CLOUDFLARE.displayName
            )
        }
        return EffectiveDnsConfig(
            preset = preset,
            customEndpointUrl = null,
            bootstrapIp = null,
            enableDoh = true,
            displayLabel = preset.displayName
        )
    }

    private fun startTrafficStatsLoop(initialStats: com.goodtunnel.app.nativebridge.TunnelStats) {
        statsJob?.cancel()
        statsJob = serviceScope.launch {
            val pm = getSystemService(PowerManager::class.java)
            var prevStats = initialStats
            var prevTimeMs = System.currentTimeMillis()
            while (isActive && isRunning.get() && !isDestroyed.get()) {
                val interval = if (pm?.isInteractive != false) {
                    STATS_POLL_INTERVAL_MS
                } else {
                    STATS_POLL_SCREEN_OFF_MS
                }
                delay(interval)
                if (!isActive || !isRunning.get() || isDestroyed.get()) break

                val nowMs = System.currentTimeMillis()
                val currentStats = NativeEngineBridge.getTunnelStats()
                val elapsedMs = (nowMs - prevTimeMs).coerceAtLeast(1L)
                val deltaTx = (currentStats.txBytes - prevStats.txBytes).coerceAtLeast(0L)
                val deltaRx = (currentStats.rxBytes - prevStats.rxBytes).coerceAtLeast(0L)
                val txSpeedBps = (deltaTx * 1000L) / elapsedMs
                val rxSpeedBps = (deltaRx * 1000L) / elapsedMs

                val currentState = VpnStateHolder.state.value
                if (currentState is VpnState.Connected && isRunning.get()) {
                    VpnStateHolder.updateState(
                        currentState.copy(
                            txBytes = currentStats.txBytes,
                            rxBytes = currentStats.rxBytes,
                            txSpeedBps = txSpeedBps,
                            rxSpeedBps = rxSpeedBps
                        )
                    )
                }

                prevStats = currentStats
                prevTimeMs = nowMs
            }
        }
    }

    private fun establishTunInterface(
        dnsConfig: EffectiveDnsConfig,
        excludedPackages: Set<String>,
        splitTunnelMode: SplitTunnelMode
    ): ParcelFileDescriptor? {
        val builder = Builder()
            .setSession("GoodTunnel")
            .setMtu(DEFAULT_MTU)
            .addAddress(TUN_IPV4_ADDRESS, TUN_IPV4_PREFIX)
            .addRoute("0.0.0.0", 0)

        // IPv6 sızıntı önleme: cihaz destekliyorsa tüm IPv6 trafiğini de TUN üzerinden yakala.
        runCatching {
            builder.addAddress(TUN_IPV6_ADDRESS, TUN_IPV6_PREFIX)
            builder.addRoute("::", 0)
        }

        val dnsServers = LinkedHashSet<String>()
        dnsConfig.bootstrapIp
            ?.takeIf { it.isNotBlank() && !it.contains(':') }
            ?.let { dnsServers.add(it) }
        dnsServers.add(dnsConfig.preset.primaryIpv4)
        dnsServers.add(dnsConfig.preset.secondaryIpv4)
        dnsServers.forEach { server ->
            runCatching { builder.addDnsServer(server) }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }

        // Split tunneling: INCLUDE ve EXCLUDE Android Builder üzerinde aynı anda kullanılamaz.
        // Kendi paketimiz (GoodTunnel) döngü koruması için daima tünel dışında tutulur.
        val cleanPackages = excludedPackages
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != packageName }
            .distinct()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isLockdownEnabled) {
            runCatching {
                applySplitTunneling(builder, cleanPackages, splitTunnelMode)
            }
        } else {
            applySplitTunneling(builder, cleanPackages, splitTunnelMode)
        }

        return runCatching { builder.establish() }.getOrNull()
    }

    private fun applySplitTunneling(
        builder: Builder,
        cleanPackages: List<String>,
        splitTunnelMode: SplitTunnelMode
    ) {
        if (splitTunnelMode == SplitTunnelMode.INCLUDE && cleanPackages.isNotEmpty()) {
            var allowedCount = 0
            cleanPackages.forEach { pkg ->
                if (applyAllowedApp(builder, pkg)) {
                    allowedCount++
                }
            }
            if (allowedCount == 0) {
                applyDisallowedApp(builder, packageName)
            }
        } else {
            applyDisallowedApp(builder, packageName)
            if (splitTunnelMode == SplitTunnelMode.EXCLUDE) {
                cleanPackages.forEach { pkg -> applyDisallowedApp(builder, pkg) }
            }
        }
    }

    private fun applyDisallowedApp(builder: Builder, pkg: String) {
        try {
            builder.addDisallowedApplication(pkg)
        } catch (_: PackageManager.NameNotFoundException) {
            VpnStateHolder.logEvent(
                level = DiagnosticLevel.WARN,
                category = DiagnosticCategory.VPN_LIFECYCLE,
                code = "SPLIT_TUNNEL_PKG_MISSING",
                message = "Dışlanan paket bulunamadı: $pkg"
            )
        }
    }

    private fun applyAllowedApp(builder: Builder, pkg: String): Boolean {
        return try {
            builder.addAllowedApplication(pkg)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            VpnStateHolder.logEvent(
                level = DiagnosticLevel.WARN,
                category = DiagnosticCategory.VPN_LIFECYCLE,
                code = "SPLIT_TUNNEL_PKG_MISSING",
                message = "İzin verilen paket bulunamadı: $pkg"
            )
            false
        }
    }

    private fun writeHostsFile(filename: String, domains: List<String>): File? {
        if (domains.isEmpty()) return null
        val hostsFile = File(noBackupFilesDir, filename)
        val written = runCatching {
            hostsFile.writeText(
                domains.joinToString(separator = "\n", postfix = "\n"),
                Charsets.UTF_8
            )
            true
        }.getOrDefault(false)
        return if (written) hostsFile else null
    }

    private fun buildProxyArgs(profile: DpiProfile, socksPort: Int, dropQuic: Boolean): Array<String> {
        val routingMode = profileRepository.dpiRoutingMode.value
        val hostsFilePath = when (routingMode) {
            DpiRoutingMode.ONLY_TARGET_DOMAINS -> {
                val targetDomains = (
                    ProfileRepository.DEFAULT_TARGET_DPI_DOMAINS +
                        profileRepository.customTestDomains.value
                    )
                    .mapNotNull { ProfileRepository.sanitizeDomainRule(it) }
                    .distinct()
                writeHostsFile(TARGET_HOSTS_FILENAME, targetDomains)?.absolutePath
            }

            DpiRoutingMode.ALL_EXCEPT_BYPASS -> {
                val bypassDomains = (
                    DEFAULT_MEDIA_BYPASS_DOMAINS +
                        profileRepository.bypassDomains.value
                    )
                    .mapNotNull { ProfileRepository.sanitizeDomainRule(it) }
                    .distinct()
                writeHostsFile(BYPASS_HOSTS_FILENAME, bypassDomains)?.absolutePath
            }
        }
        return DpiEngineConfigBuilder.buildProxyArgs(
            rawProfileArgs = profile.ciadpiArgs,
            socksHost = SOCKS_HOST,
            socksPort = socksPort,
            routingMode = routingMode,
            hostsFilePath = hostsFilePath,
            dropQuic = dropQuic
        )
    }

    private fun isExternalVpnActive(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        @Suppress("DEPRECATION")
        return cm.allNetworks.any { network ->
            val caps = cm.getNetworkCapabilities(network)
            caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        }
    }

    private fun computeNetworkHash(cm: ConnectivityManager, network: Network): String =
        profileRepository.getCurrentPhysicalNetworkSnapshot().keyHash

    private fun registerNetworkWatcher() {
        unregisterNetworkWatcher()
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val hash = computeNetworkHash(cm, network)
                VpnStateHolder.logEvent(
                    level = DiagnosticLevel.INFO,
                    category = DiagnosticCategory.NETWORK_CHANGE,
                    code = "NETWORK_AVAILABLE",
                    message = "Fiziksel ağ değişimi algılandı",
                    metadata = mapOf("networkKey" to hash)
                )

                if (!isRunning.get() || isDestroyed.get()) return
                roamingJob?.cancel()
                roamingJob = serviceScope.launch {
                    delay(ROAMING_DEBOUNCE_MS)
                    if (!isActive || !isRunning.get() || isDestroyed.get()) return@launch
                    if (!profileRepository.autoSwitchOnNetworkChange.value) return@launch

                    val currentState = VpnStateHolder.state.value as? VpnState.Connected ?: return@launch
                    val cachedProfileId = profileRepository.getProfileForNetwork(hash) ?: return@launch
                    if (cachedProfileId == currentState.profileId) return@launch

                    val targetProfile = profileRepository.getProfileById(cachedProfileId) ?: return@launch
                    VpnStateHolder.logEvent(
                        level = DiagnosticLevel.INFO,
                        category = DiagnosticCategory.NETWORK_CHANGE,
                        code = "SMART_ROAMING_SWITCH",
                        message = "Yeni ağ için kayıtlı profile otomatik geçiliyor: ${targetProfile.name}",
                        metadata = mapOf(
                            "networkKey" to hash,
                            "fromProfileId" to currentState.profileId,
                            "toProfileId" to targetProfile.id
                        )
                    )
                    profileRepository.selectProfile(targetProfile.id)
                    startVpnInternal(
                        requestedProfileId = targetProfile.id,
                        requestedDnsId = null,
                        requestedDropQuic = null,
                        requestedExcludedPackages = null
                    )
                }
            }

            override fun onLost(network: Network) {
                VpnStateHolder.logEvent(
                    level = DiagnosticLevel.WARN,
                    category = DiagnosticCategory.NETWORK_CHANGE,
                    code = "NETWORK_LOST",
                    message = "Aktif fiziksel ağ bağlantısı kesildi"
                )
            }
        }
        networkCallback = callback
        runCatching { cm.registerNetworkCallback(request, callback) }
    }

    private fun unregisterNetworkWatcher() {
        roamingJob?.cancel()
        roamingJob = null
        val callback = networkCallback ?: return
        networkCallback = null
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        runCatching { cm.unregisterNetworkCallback(callback) }
    }

    private fun closeTunnelResources() {
        lastOurDisconnectAtMs = System.currentTimeMillis()
        activeSocksPort = 0
        statsJob?.cancel()
        statsJob = null
        runCatching { NativeEngineBridge.stopTunnel() }
        runCatching { NativeEngineBridge.stopProxy() }
        runCatching { localDohProxy.stop() }
        runCatching { NativeEngineBridge.setDohPort(0) }
        runCatching { tunInterface?.close() }
        tunInterface = null
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.vpn_notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.vpn_notification_channel_desc)
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun promoteToForeground(title: String, text: String) {
        val contentIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            0,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, GoodTunnelVpnService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        val notification = builder
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(contentPendingIntent)
            .setSmallIcon(R.drawable.ic_stat_goodtunnel)
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(
                    null,
                    getString(R.string.vpn_notification_action_stop),
                    stopPendingIntent
                ).build()
            )
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    companion object {
        const val ACTION_START = "com.goodtunnel.app.vpn.ACTION_START"
        const val ACTION_STOP = "com.goodtunnel.app.vpn.ACTION_STOP"

        const val EXTRA_PROFILE_ID = "extra_profile_id"
        const val EXTRA_DNS_SERVER_ID = "extra_dns_server_id"
        const val EXTRA_DROP_QUIC = "extra_drop_quic"
        const val EXTRA_EXCLUDED_PACKAGES = "extra_excluded_packages"

        private const val CHANNEL_ID = "goodtunnel_vpn_channel"
        private const val NOTIFICATION_ID = 1001

        private const val SOCKS_HOST = DpiEngineConfigBuilder.SOCKS_HOST
        internal const val DEFAULT_SOCKS_PORT = DpiEngineConfigBuilder.DEFAULT_SOCKS_PORT
        private const val MAX_PROXY_BIND_ATTEMPTS = 3

        @Volatile
        var activeSocksPort: Int = 0
            private set

        fun currentActiveSocksPortOrNull(): Int? =
            activeSocksPort.takeIf { it in 1..65535 }

        internal fun allocateRandomLoopbackPort(excludePort: Int = 0): Int =
            DpiEngineConfigBuilder.allocateRandomLoopbackPort(excludePort)

        private const val DEFAULT_MTU = DpiEngineConfigBuilder.DEFAULT_TUN_MTU
        private const val STATS_POLL_INTERVAL_MS = 1000L
        private const val STATS_POLL_SCREEN_OFF_MS = 10_000L
        private const val ROAMING_DEBOUNCE_MS = 1500L
        private const val BYPASS_HOSTS_FILENAME = "goodtunnel_bypass_hosts.txt"
        private const val TARGET_HOSTS_FILENAME = "goodtunnel_target_hosts.txt"

        internal val DEFAULT_MEDIA_BYPASS_DOMAINS: List<String> = listOf(
            "youtube.com",
            "youtu.be",
            "googlevideo.com",
            "youtubei.googleapis.com",
            "ytimg.com",
            "ggpht.com"
        )
        private const val TUN_IPV4_ADDRESS = "10.0.0.2"
        private const val TUN_IPV4_PREFIX = 32
        private const val TUN_IPV6_ADDRESS = "fd00:10:0:2::2"
        private const val TUN_IPV6_PREFIX = 128

        private val globalLifecycleMutex = Mutex()

        @Volatile
        private var activeServiceInstance: GoodTunnelVpnService? = null

        @Volatile
        private var lastOurDisconnectAtMs: Long = 0L

        fun start(
            context: Context,
            profileId: String? = null,
            dnsServerId: String? = null,
            dropQuic: Boolean? = null,
            excludedPackages: Collection<String>? = null
        ) {
            val intent = Intent(context, GoodTunnelVpnService::class.java).apply {
                action = ACTION_START
                profileId?.let { putExtra(EXTRA_PROFILE_ID, it) }
                dnsServerId?.let { putExtra(EXTRA_DNS_SERVER_ID, it) }
                dropQuic?.let { putExtra(EXTRA_DROP_QUIC, it) }
                excludedPackages?.let { putStringArrayListExtra(EXTRA_EXCLUDED_PACKAGES, ArrayList(it)) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            if (VpnStateHolder.state.value is VpnState.Disconnected) return
            val intent = Intent(context, GoodTunnelVpnService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.startService(intent)
            } catch (_: IllegalStateException) {
                // Android 8+ arka plan servis kısıtlaması durumunda güvenli şekilde yoksay.
            }
        }

        fun updateActiveDnsIfRunning(
            preset: DohPreset,
            customEndpointUrl: String? = null,
            displayLabel: String? = null
        ) {
            val instance = activeServiceInstance ?: return
            instance.localDohProxy.updateConfig(preset, customEndpointUrl)

            val resolvedLabel = displayLabel?.takeIf { it.isNotBlank() }
                ?: if (preset == DohPreset.CUSTOM && !customEndpointUrl.isNullOrBlank()) {
                    val host = runCatching { URI(customEndpointUrl).host }.getOrNull().orEmpty()
                    if (host.isNotBlank()) "Özel DNS ($host)" else preset.displayName
                } else {
                    preset.displayName
                }

            val current = VpnStateHolder.state.value as? VpnState.Connected ?: return
            instance.updateVpnState(current.copy(activeDns = resolvedLabel))
            instance.promoteToForeground(
                title = instance.getString(R.string.vpn_notification_title_connected),
                text = instance.getString(R.string.vpn_notification_text_connected, current.profileName, resolvedLabel)
            )
        }

        fun updateActiveDropQuicIfRunning(enabled: Boolean) {
            activeServiceInstance?.localDohProxy?.setDropQuic(enabled)
        }

        internal fun buildEngineProxyArgs(
            rawProfileArgs: List<String>,
            socksHost: String = SOCKS_HOST,
            socksPort: Int = DEFAULT_SOCKS_PORT,
            routingMode: DpiRoutingMode = DpiRoutingMode.ALL_EXCEPT_BYPASS,
            hostsFilePath: String? = null,
            dropQuic: Boolean = true
        ): Array<String> = DpiEngineConfigBuilder.buildProxyArgs(
            rawProfileArgs = rawProfileArgs,
            socksHost = socksHost,
            socksPort = socksPort,
            routingMode = routingMode,
            hostsFilePath = hostsFilePath,
            dropQuic = dropQuic
        )

        fun clearActiveDnsCache() {
            activeServiceInstance?.localDohProxy?.clearCache()
        }
    }
}
