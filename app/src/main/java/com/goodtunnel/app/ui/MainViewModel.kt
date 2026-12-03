package com.goodtunnel.app.ui

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.net.wifi.WifiInfo
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.goodtunnel.app.BuildConfig
import com.goodtunnel.app.diagnostics.DiagnosticEvent
import com.goodtunnel.app.diagnostics.LeakTestEngine
import com.goodtunnel.app.diagnostics.LeakTestResult
import com.goodtunnel.app.diagnostics.SpeedTestEngine
import com.goodtunnel.app.diagnostics.SpeedTestPhase
import com.goodtunnel.app.diagnostics.SpeedTestProvider
import com.goodtunnel.app.diagnostics.SpeedTestResult
import com.goodtunnel.app.diagnostics.SpeedTestServer
import com.goodtunnel.app.dns.DohPreset
import com.goodtunnel.app.dns.LiveDnsEntry
import com.goodtunnel.app.dns.LiveDnsMonitor
import com.goodtunnel.app.nativebridge.NativeEngineBridge
import com.goodtunnel.app.profile.DnsConfig
import com.goodtunnel.app.profile.DpiProfile
import com.goodtunnel.app.profile.DpiRoutingMode
import com.goodtunnel.app.profile.ProfileRepository
import com.goodtunnel.app.profile.SavedNetworkEntry
import com.goodtunnel.app.profile.SplitTunnelMode
import com.goodtunnel.app.profile.UdpConfig
import com.goodtunnel.app.selector.ProfileEvaluation
import com.goodtunnel.app.selector.SmartProfileSelector
import com.goodtunnel.app.selector.TargetProbeResult
import com.goodtunnel.app.update.AppUpdateInfo
import com.goodtunnel.app.update.AppUpdateManager
import com.goodtunnel.app.update.InstallLaunchResult
import com.goodtunnel.app.vpn.GoodTunnelVpnService
import com.goodtunnel.app.vpn.VpnState
import com.goodtunnel.app.vpn.VpnStateHolder
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val isSystemApp: Boolean,
    val category: AppCategory = AppCategory.ALL
)

data class MainUiState(
    val vpnState: VpnState = VpnState.Disconnected,
    val isAnotherVpnActive: Boolean = false,
    val diagnosticEvents: List<DiagnosticEvent> = emptyList(),
    val profiles: List<DpiProfile> = emptyList(),
    val selectedProfileId: String = "",
    val dropQuicOverride: Boolean? = null,
    val disallowedPackages: Set<String> = emptySet(),
    val selectedDnsPresetId: String = DohPreset.CLOUDFLARE.id,
    val isTestingProfile: Boolean = false,
    val testingProfileId: String? = null,
    val lastTestedProfileName: String? = null,
    val probeResults: List<TargetProbeResult> = emptyList(),
    val isLikelyIpOrUdpBlocked: Boolean = false,
    val selectorSummary: String? = null,
    val customTestDomains: List<String> = emptyList(),
    val isScanningAllProfiles: Boolean = false,
    val scanProgressText: String? = null,
    val scanCurrentStep: Int = 0,
    val scanTotalSteps: Int = 0,
    val strategyEvaluations: List<ProfileEvaluation> = emptyList(),
    val recommendedProfileId: String? = null,
    val speedTestResult: SpeedTestResult = SpeedTestResult(),
    val isLeakTestRunning: Boolean = false,
    val leakTestResult: LeakTestResult? = null,
    val installedApps: List<InstalledAppInfo> = emptyList(),
    val isLoadingInstalledApps: Boolean = false,
    val splitTunnelMode: SplitTunnelMode = SplitTunnelMode.EXCLUDE,
    val autoSwitchOnNetworkChange: Boolean = true,
    val useProfileDns: Boolean = false,
    val autoStartOnBoot: Boolean = false,
    val bypassDomains: List<String> = emptyList(),
    val dpiRoutingMode: DpiRoutingMode = DpiRoutingMode.ALL_EXCEPT_BYPASS,
    val liveDnsEntries: List<LiveDnsEntry> = emptyList(),
    val exportedJsonPreview: String? = null,
    val availableUpdate: AppUpdateInfo? = null,
    val isCheckingUpdate: Boolean = false,
    val isDownloadingUpdate: Boolean = false,
    val updateDownloadProgress: Float = 0f,
    val updateErrorMessage: String? = null,
    val pendingInstallApkPath: String? = null,
    val snackbarMessage: String? = null,
    val activeNetworkLabel: String = "Bilinmiyor",
    val savedNetworkCount: Int = 0,
    val savedNetworks: List<SavedNetworkEntry> = emptyList(),
    val defaultSpeedTestProviderId: String = "cloudflare",
    val selectedSpeedTestProvider: SpeedTestProvider = SpeedTestProvider.CLOUDFLARE,
    val availableSpeedTestServers: List<SpeedTestServer> = emptyList(),
    val selectedSpeedTestServer: SpeedTestServer? = null,
    val isLoadingSpeedTestServers: Boolean = false,
    val showWhatsNewDialog: Boolean = false
) {
    val selectedProfile: DpiProfile?
        get() = profiles.firstOrNull { it.id == selectedProfileId } ?: profiles.firstOrNull()

    val effectiveDropQuic: Boolean
        get() = dropQuicOverride ?: true

    val selectedDnsPreset: DohPreset
        get() = DohPreset.fromId(selectedDnsPresetId)

    val hasProbeFailure: Boolean
        get() = probeResults.isNotEmpty() && probeResults.any { !it.reachable }

    val allProbesFailed: Boolean
        get() = probeResults.isNotEmpty() && probeResults.all { !it.reachable }

    val isRunningSpeedTest: Boolean
        get() = speedTestResult.phase in setOf(
            SpeedTestPhase.PING,
            SpeedTestPhase.DOWNLOAD,
            SpeedTestPhase.UPLOAD
        )
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = ProfileRepository(application.applicationContext)
    private val selector = SmartProfileSelector(repository)
    private val leakTestEngine = LeakTestEngine()
    private val appUpdateManager = AppUpdateManager(application.applicationContext)
    private val scanConnectMutex = Mutex()
    private val speedTestRunId = AtomicLong(0L)
    private var speedTestJob: Job? = null
    private var speedTestServerJob: Job? = null
    private var strategyScanJob: Job? = null
    private var updateDownloadJob: Job? = null
    private var isLoadingInstalledApps = false

    private data class RepoCoreBundle(
        val profiles: List<DpiProfile>,
        val selectedProfileId: String,
        val selectedDnsPresetId: String,
        val dropQuicOverride: Boolean?,
        val excludedPackages: Set<String>
    )

    private data class RepoPrefsBundle(
        val customTestDomains: List<String>,
        val splitTunnelMode: SplitTunnelMode,
        val autoSwitchOnNetworkChange: Boolean,
        val useProfileDns: Boolean,
        val autoStartOnBoot: Boolean
    )

    private data class RepoUiBundle(
        val profiles: List<DpiProfile>,
        val selectedProfileId: String,
        val selectedDnsPresetId: String,
        val dropQuicOverride: Boolean?,
        val excludedPackages: Set<String>,
        val customTestDomains: List<String>,
        val splitTunnelMode: SplitTunnelMode,
        val autoSwitchOnNetworkChange: Boolean,
        val useProfileDns: Boolean,
        val autoStartOnBoot: Boolean,
        val bypassDomains: List<String>,
        val dpiRoutingMode: DpiRoutingMode,
        val networkCacheCount: Int,
        val savedNetworks: List<SavedNetworkEntry>,
        val defaultSpeedTestProviderId: String
    )

    private data class ActionState(
        val isTestingProfile: Boolean = false,
        val testingProfileId: String? = null,
        val lastTestedProfileName: String? = null,
        val probeResults: List<TargetProbeResult> = emptyList(),
        val isLikelyIpOrUdpBlocked: Boolean = false,
        val selectorSummary: String? = null,
        val isScanningAllProfiles: Boolean = false,
        val scanProgressText: String? = null,
        val scanCurrentStep: Int = 0,
        val scanTotalSteps: Int = 0,
        val strategyEvaluations: List<ProfileEvaluation> = emptyList(),
        val recommendedProfileId: String? = null,
        val speedTestResult: SpeedTestResult = SpeedTestResult(),
        val isLeakTestRunning: Boolean = false,
        val leakTestResult: LeakTestResult? = null,
        val installedApps: List<InstalledAppInfo> = emptyList(),
        val isLoadingInstalledApps: Boolean = false,
        val exportedJsonPreview: String? = null,
        val availableUpdate: AppUpdateInfo? = null,
        val isCheckingUpdate: Boolean = false,
        val isDownloadingUpdate: Boolean = false,
        val updateDownloadProgress: Float = 0f,
        val updateErrorMessage: String? = null,
        val pendingInstallApkPath: String? = null,
        val snackbarMessage: String? = null,
        val selectedSpeedTestProvider: SpeedTestProvider = SpeedTestProvider.CLOUDFLARE,
        val availableSpeedTestServers: List<SpeedTestServer> = emptyList(),
        val selectedSpeedTestServer: SpeedTestServer? = null,
        val isLoadingSpeedTestServers: Boolean = false,
        val showWhatsNewDialog: Boolean = false
    ) {
        val isRunningSpeedTest: Boolean
            get() = speedTestResult.phase in setOf(
                SpeedTestPhase.PING,
                SpeedTestPhase.DOWNLOAD,
                SpeedTestPhase.UPLOAD
            )
    }

    private val actionState = MutableStateFlow(ActionState())
    private val activeNetworkLabelFlow = MutableStateFlow("Bilinmiyor")
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile
    private var latestWifiInfo: WifiInfo? = null

    private val repoCoreFlow = combine(
        repository.profiles,
        repository.selectedProfileId,
        repository.selectedDnsPresetId,
        repository.dropQuicOverride,
        repository.excludedPackages
    ) { profiles, selectedId, dnsPresetId, dropQuic, excluded ->
        RepoCoreBundle(
            profiles = profiles,
            selectedProfileId = selectedId,
            selectedDnsPresetId = dnsPresetId,
            dropQuicOverride = dropQuic,
            excludedPackages = excluded
        )
    }

    private val repoPrefsFlow = combine(
        repository.customTestDomains,
        repository.splitTunnelMode,
        repository.autoSwitchOnNetworkChange,
        repository.useProfileDns,
        repository.autoStartOnBoot
    ) { domains, splitMode, autoSwitch, useProfileDns, autoStartOnBoot ->
        RepoPrefsBundle(
            customTestDomains = domains,
            splitTunnelMode = splitMode,
            autoSwitchOnNetworkChange = autoSwitch,
            useProfileDns = useProfileDns,
            autoStartOnBoot = autoStartOnBoot
        )
    }

    private val repoFlow = combine(
        combine(
            repoCoreFlow,
            repoPrefsFlow,
            repository.bypassDomains,
            repository.dpiRoutingMode,
            repository.networkCacheCount
        ) { core, prefs, bypassDomains, dpiRoutingMode, cacheCount ->
            RepoUiBundle(
                profiles = core.profiles,
                selectedProfileId = core.selectedProfileId,
                selectedDnsPresetId = core.selectedDnsPresetId,
                dropQuicOverride = core.dropQuicOverride,
                excludedPackages = core.excludedPackages,
                customTestDomains = prefs.customTestDomains,
                splitTunnelMode = prefs.splitTunnelMode,
                autoSwitchOnNetworkChange = prefs.autoSwitchOnNetworkChange,
                useProfileDns = prefs.useProfileDns,
                autoStartOnBoot = prefs.autoStartOnBoot,
                bypassDomains = bypassDomains,
                dpiRoutingMode = dpiRoutingMode,
                networkCacheCount = cacheCount,
                savedNetworks = emptyList(),
                defaultSpeedTestProviderId = "cloudflare"
            )
        },
        repository.savedNetworks,
        repository.defaultSpeedTestProviderId
    ) { base, savedNetworks, defaultProviderId ->
        base.copy(
            savedNetworks = savedNetworks,
            defaultSpeedTestProviderId = defaultProviderId
        )
    }

    private val vpnRuntimeFlow = combine(
        VpnStateHolder.state,
        VpnStateHolder.isAnotherVpnActive,
        VpnStateHolder.events,
        LiveDnsMonitor.entries,
        activeNetworkLabelFlow
    ) { vpnState, anotherVpn, events, liveDnsEntries, networkLabel ->
        VpnRuntimeBundleWithNet(
            vpnState = vpnState,
            isAnotherVpnActive = anotherVpn,
            diagnosticEvents = events,
            liveDnsEntries = liveDnsEntries,
            activeNetworkLabel = networkLabel
        )
    }

    private data class VpnRuntimeBundleWithNet(
        val vpnState: VpnState,
        val isAnotherVpnActive: Boolean,
        val diagnosticEvents: List<DiagnosticEvent>,
        val liveDnsEntries: List<LiveDnsEntry>,
        val activeNetworkLabel: String
    )

    val uiState: StateFlow<MainUiState> = combine(
        vpnRuntimeFlow,
        repoFlow,
        actionState
    ) { vpn, repo, actions ->
        MainUiState(
            vpnState = vpn.vpnState,
            isAnotherVpnActive = vpn.isAnotherVpnActive,
            diagnosticEvents = vpn.diagnosticEvents,
            profiles = repo.profiles,
            selectedProfileId = repo.selectedProfileId,
            dropQuicOverride = repo.dropQuicOverride,
            disallowedPackages = repo.excludedPackages,
            selectedDnsPresetId = repo.selectedDnsPresetId,
            isTestingProfile = actions.isTestingProfile,
            testingProfileId = actions.testingProfileId,
            lastTestedProfileName = actions.lastTestedProfileName,
            probeResults = actions.probeResults,
            isLikelyIpOrUdpBlocked = actions.isLikelyIpOrUdpBlocked,
            selectorSummary = actions.selectorSummary,
            customTestDomains = repo.customTestDomains,
            isScanningAllProfiles = actions.isScanningAllProfiles,
            scanProgressText = actions.scanProgressText,
            scanCurrentStep = actions.scanCurrentStep,
            scanTotalSteps = actions.scanTotalSteps,
            strategyEvaluations = actions.strategyEvaluations,
            recommendedProfileId = actions.recommendedProfileId,
            speedTestResult = actions.speedTestResult,
            isLeakTestRunning = actions.isLeakTestRunning,
            leakTestResult = actions.leakTestResult,
            installedApps = actions.installedApps,
            isLoadingInstalledApps = actions.isLoadingInstalledApps,
            splitTunnelMode = repo.splitTunnelMode,
            autoSwitchOnNetworkChange = repo.autoSwitchOnNetworkChange,
            useProfileDns = repo.useProfileDns,
            autoStartOnBoot = repo.autoStartOnBoot,
            bypassDomains = repo.bypassDomains,
            dpiRoutingMode = repo.dpiRoutingMode,
            liveDnsEntries = vpn.liveDnsEntries,
            exportedJsonPreview = actions.exportedJsonPreview,
            availableUpdate = actions.availableUpdate,
            isCheckingUpdate = actions.isCheckingUpdate,
            isDownloadingUpdate = actions.isDownloadingUpdate,
            updateDownloadProgress = actions.updateDownloadProgress,
            updateErrorMessage = actions.updateErrorMessage,
            pendingInstallApkPath = actions.pendingInstallApkPath,
            snackbarMessage = actions.snackbarMessage,
            activeNetworkLabel = vpn.activeNetworkLabel,
            savedNetworkCount = repo.networkCacheCount,
            savedNetworks = repo.savedNetworks,
            defaultSpeedTestProviderId = repo.defaultSpeedTestProviderId,
            selectedSpeedTestProvider = actions.selectedSpeedTestProvider,
            availableSpeedTestServers = actions.availableSpeedTestServers,
            selectedSpeedTestServer = actions.selectedSpeedTestServer,
            isLoadingSpeedTestServers = actions.isLoadingSpeedTestServers,
            showWhatsNewDialog = actions.showWhatsNewDialog
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MainUiState()
    )

    init {
        registerPhysicalNetworkObserver()
        viewModelScope.launch {
            runCatching { repository.initialize() }
                .onSuccess {
                    val defProvider = SpeedTestProvider.fromId(repository.defaultSpeedTestProviderId.value)
                    actionState.update { it.copy(selectedSpeedTestProvider = defProvider) }
                    val seenVersion = repository.lastSeenChangelogVersion.value
                    val currentVersion = BuildConfig.VERSION_NAME
                    if (seenVersion != currentVersion) {
                        actionState.update { it.copy(showWhatsNewDialog = true) }
                        repository.setLastSeenChangelogVersion(currentVersion)
                    }
                    syncActiveNetworkProfileIfDisconnected()
                    checkForUpdates(manual = false)
                }
                .onFailure { error ->
                    actionState.update {
                        it.copy(
                            snackbarMessage = "Profiller yüklenemedi: ${error.localizedMessage ?: "Bilinmeyen hata"}"
                        )
                    }
                }
        }
    }

    private fun registerPhysicalNetworkObserver() {
        val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return
        connectivityManager = cm
        networkCallback?.let { oldCb ->
            runCatching { cm.unregisterNetworkCallback(oldCb) }
        }
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO
        } else {
            0
        }
        val callback = object : ConnectivityManager.NetworkCallback(flags) {
            override fun onAvailable(network: Network) {
                viewModelScope.launch { syncActiveNetworkProfileIfDisconnected() }
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val info = networkCapabilities.transportInfo as? WifiInfo
                    if (info != null) {
                        latestWifiInfo = info
                    }
                }
                viewModelScope.launch { syncActiveNetworkProfileIfDisconnected() }
            }

            override fun onLost(network: Network) {
                latestWifiInfo = null
                viewModelScope.launch { syncActiveNetworkProfileIfDisconnected() }
            }
        }
        networkCallback = callback
        runCatching { cm.registerNetworkCallback(request, callback) }
    }

    fun refreshActiveNetworkInfo() {
        registerPhysicalNetworkObserver()
        viewModelScope.launch { syncActiveNetworkProfileIfDisconnected() }
    }

    private suspend fun syncActiveNetworkProfileIfDisconnected() {
        val snapshot = repository.getCurrentPhysicalNetworkSnapshot(latestWifiInfo)
        activeNetworkLabelFlow.value = snapshot.label
        repository.refreshSavedNetworkLabelIfGeneric(snapshot.keyHash, snapshot.label)

        val vpnState = VpnStateHolder.state.value
        val isDisconnected = vpnState is VpnState.Disconnected || vpnState is VpnState.Error
        if (isDisconnected && repository.autoSwitchOnNetworkChange.value) {
            val cachedProfileId = repository.getProfileForNetwork(snapshot.keyHash)
            if (!cachedProfileId.isNullOrBlank() &&
                cachedProfileId != repository.selectedProfileId.value &&
                repository.getProfileById(cachedProfileId) != null
            ) {
                repository.selectProfile(cachedProfileId)
            }
        }
    }

    override fun onCleared() {
        networkCallback?.let { cb ->
            runCatching { connectivityManager?.unregisterNetworkCallback(cb) }
        }
        networkCallback = null
        super.onCleared()
    }

    fun selectProfile(profileId: String) {
        viewModelScope.launch {
            repository.selectProfile(profileId)
            val snapshot = repository.getCurrentPhysicalNetworkSnapshot(latestWifiInfo)
            activeNetworkLabelFlow.value = snapshot.label
            if (snapshot.label != "Çevrimdışı") {
                repository.saveProfileForNetwork(snapshot.keyHash, profileId, snapshot.label)
            }
            val profile = repository.profiles.value.firstOrNull { it.id == profileId }
            if (profile != null) {
                actionState.update {
                    it.copy(snackbarMessage = "\"${profile.name}\" profili seçildi ve bu ağ için kaydedildi.")
                }
            }
        }
    }

    fun clearProbeResults() {
        actionState.update {
            it.copy(
                probeResults = emptyList(),
                strategyEvaluations = emptyList(),
                recommendedProfileId = null,
                selectorSummary = null,
                lastTestedProfileName = null,
                isLikelyIpOrUdpBlocked = false
            )
        }
    }

    fun clearLeakTestResult() {
        actionState.update { it.copy(leakTestResult = null) }
    }

    fun clearSpeedTestResult() {
        actionState.update { it.copy(speedTestResult = SpeedTestResult()) }
    }

    fun updateSavedNetworkProfile(keyHash: String, profileId: String) {
        viewModelScope.launch {
            repository.updateNetworkProfile(keyHash, profileId)
            val snapshot = repository.getCurrentPhysicalNetworkSnapshot(latestWifiInfo)
            if (snapshot.keyHash == keyHash) {
                repository.selectProfile(profileId)
            }
            val pName = repository.getProfileById(profileId)?.name ?: profileId
            actionState.update { it.copy(snackbarMessage = "Ağ için profil \"$pName\" olarak güncellendi.") }
        }
    }

    fun renameSavedNetwork(keyHash: String, newLabel: String) {
        viewModelScope.launch {
            repository.renameSavedNetwork(keyHash, newLabel)
            actionState.update { it.copy(snackbarMessage = "Ağ adı güncellendi.") }
        }
    }

    fun removeSavedNetwork(keyHash: String) {
        viewModelScope.launch {
            repository.removeSavedNetwork(keyHash)
            actionState.update { it.copy(snackbarMessage = "Kayıtlı ağ silindi.") }
        }
    }

    fun selectSpeedTestProvider(provider: SpeedTestProvider) {
        actionState.update {
            it.copy(
                selectedSpeedTestProvider = provider,
                selectedSpeedTestServer = null,
                availableSpeedTestServers = if (provider == SpeedTestProvider.CLOUDFLARE) {
                    listOf(SpeedTestEngine.CLOUDFLARE_EDGE_SERVER)
                } else {
                    emptyList()
                }
            )
        }
        loadSpeedTestServers(provider)
    }

    fun setDefaultSpeedTestProvider(provider: SpeedTestProvider) {
        viewModelScope.launch {
            repository.setDefaultSpeedTestProvider(provider.id)
            actionState.update {
                it.copy(
                    selectedSpeedTestProvider = provider,
                    snackbarMessage = "Varsayılan hız testi altyapısı: ${provider.displayName}"
                )
            }
        }
    }

    fun selectSpeedTestServer(server: SpeedTestServer?) {
        actionState.update { it.copy(selectedSpeedTestServer = server) }
    }

    fun loadSpeedTestServers(
        provider: SpeedTestProvider = actionState.value.selectedSpeedTestProvider,
        searchQuery: String? = null
    ) {
        val viaTunnel = VpnStateHolder.state.value is VpnState.Connected
        val proxyPort = if (viaTunnel) GoodTunnelVpnService.SOCKS_PORT else null
        speedTestServerJob?.cancel()
        actionState.update { it.copy(isLoadingSpeedTestServers = true) }
        speedTestServerJob = viewModelScope.launch {
            val servers = runCatching {
                SpeedTestEngine.fetchServers(
                    provider = provider,
                    socksProxyPort = proxyPort,
                    searchQuery = searchQuery
                )
            }.getOrDefault(emptyList())
            actionState.update { state ->
                if (state.selectedSpeedTestProvider == provider) {
                    state.copy(
                        availableSpeedTestServers = servers,
                        isLoadingSpeedTestServers = false
                    )
                } else {
                    state.copy(isLoadingSpeedTestServers = false)
                }
            }
        }
    }

    fun setDropQuicEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setDropQuicOverride(enabled)
            NativeEngineBridge.setDropQuic(enabled)
            actionState.update {
                it.copy(
                    snackbarMessage = if (enabled) {
                        "QUIC (UDP/443) engelleme etkinleştirildi."
                    } else {
                        "QUIC (UDP/443) engelleme kapatıldı."
                    }
                )
            }
        }
    }

    fun selectDnsPreset(presetId: String) {
        viewModelScope.launch {
            repository.setSelectedDnsPreset(presetId)
            val preset = DohPreset.fromId(presetId)
            actionState.update {
                it.copy(snackbarMessage = "DNS tercihi güncellendi: ${preset.displayName}")
            }
        }
    }

    fun addDisallowedPackage(rawPackageName: String) {
        val pkg = rawPackageName.trim()
        if (pkg.isEmpty() || !pkg.contains('.') || pkg.contains(' ')) {
            actionState.update {
                it.copy(snackbarMessage = "Geçerli bir paket adı girin (ör. com.banka.app).")
            }
            return
        }
        viewModelScope.launch {
            val updated = repository.excludedPackages.value + pkg
            repository.setExcludedPackages(updated)
            actionState.update {
                it.copy(snackbarMessage = "$pkg tünel dışında bırakıldı (yeniden bağlanınca geçerli).")
            }
        }
    }

    fun removeDisallowedPackage(packageName: String) {
        viewModelScope.launch {
            val updated = repository.excludedPackages.value - packageName
            repository.setExcludedPackages(updated)
            actionState.update {
                it.copy(snackbarMessage = "$packageName dışlama listesinden kaldırıldı.")
            }
        }
    }

    fun addCustomTestDomain(raw: String) {
        val normalized = SmartProfileSelector.normalizeDomain(raw)
        if (normalized == null) {
            actionState.update {
                it.copy(snackbarMessage = "Geçerli bir alan adı girin (ör. eksisozluk.com).")
            }
            return
        }
        val current = repository.customTestDomains.value
        if (current.any { it.equals(normalized, ignoreCase = true) }) {
            actionState.update {
                it.copy(snackbarMessage = "$normalized zaten test listesinde.")
            }
            return
        }
        viewModelScope.launch {
            repository.addCustomTestDomain(normalized)
            actionState.update {
                it.copy(snackbarMessage = "$normalized test listesine eklendi.")
            }
        }
    }

    fun removeCustomTestDomain(domain: String) {
        viewModelScope.launch {
            repository.removeCustomTestDomain(domain)
            actionState.update {
                it.copy(snackbarMessage = "$domain test listesinden kaldırıldı.")
            }
        }
    }

    fun runSmartProfileTest(profileId: String? = null) {
        val targetProfile = if (profileId != null) {
            repository.profiles.value.firstOrNull { it.id == profileId }
        } else {
            uiState.value.selectedProfile
        }
        runSmartSelectorTest(targetProfile)
    }

    fun runSmartSelectorTest(profile: DpiProfile? = uiState.value.selectedProfile) {
        if (profile == null) {
            actionState.update { it.copy(snackbarMessage = "Test edilecek profil bulunamadı.") }
            return
        }
        if (actionState.value.isTestingProfile || actionState.value.isScanningAllProfiles) return

        val currentVpn = VpnStateHolder.state.value
        if (currentVpn is VpnState.Connecting) {
            actionState.update {
                it.copy(snackbarMessage = "VPN bağlantısı kurulurken profil testi başlatılamaz.")
            }
            return
        }

        val targets = SmartProfileSelector.defaultTargets(repository.customTestDomains.value)
        val dohPreset = DohPreset.fromId(repository.selectedDnsPresetId.value)
        val connectedVpn = currentVpn as? VpnState.Connected
        val isDifferentActiveProfile = connectedVpn != null && connectedVpn.profileId != profile.id
        val displayProfileName = if (isDifferentActiveProfile && connectedVpn != null) {
            "${connectedVpn.profileName} (Aktif VPN)"
        } else {
            profile.name
        }

        actionState.update {
            it.copy(
                isTestingProfile = true,
                testingProfileId = profile.id,
                lastTestedProfileName = displayProfileName,
                probeResults = emptyList(),
                isLikelyIpOrUdpBlocked = false,
                selectorSummary = null
            )
        }

        viewModelScope.launch {
            try {
                if (connectedVpn != null) {
                    val targetResults = withContext(Dispatchers.IO) {
                        selector.runTargetSuite(
                            targets = targets,
                            socksProxyPort = GoodTunnelVpnService.SOCKS_PORT,
                            dohPreset = dohPreset
                        )
                    }
                    val okCount = targetResults.count { it.reachable }
                    val udpBlocked = targetResults.any { !it.reachable && it.target.requiresUdp } ||
                        (targetResults.isNotEmpty() && okCount == 0)
                    val summary = if (isDifferentActiveProfile) {
                        "VPN şu anda \"${connectedVpn.profileName}\" profiliyle bağlı; test aktif tünel üzerinden çalıştırıldı ($okCount/${targetResults.size}). \"${profile.name}\" profilini izole test etmek için önce VPN bağlantısını kapatın."
                    } else {
                        buildSingleProfileSummary(
                            profileName = profile.name,
                            passedCount = okCount,
                            totalCount = targetResults.size,
                            avgLatencyMs = averageLatency(targetResults),
                            udpBlocked = udpBlocked,
                            targetResultsEmpty = targetResults.isEmpty()
                        )
                    }
                    val snackbar = if (isDifferentActiveProfile) {
                        "VPN \"${connectedVpn.profileName}\" ile açık; seçili \"${profile.name}\" yerine aktif tünel test edildi ($okCount/${targetResults.size})."
                    } else {
                        "${profile.name}: $okCount/${targetResults.size} hedef erişilebilir."
                    }
                    actionState.update {
                        it.copy(
                            isTestingProfile = false,
                            testingProfileId = null,
                            probeResults = targetResults,
                            isLikelyIpOrUdpBlocked = udpBlocked,
                            selectorSummary = summary,
                            snackbarMessage = snackbar
                        )
                    }
                } else {
                    val evaluation = scanConnectMutex.withLock {
                        withContext(Dispatchers.IO) {
                            selector.evaluateProfileWithTemporaryProxy(
                                profile = profile,
                                targets = targets,
                                dohPreset = dohPreset
                            )
                        }
                    }
                    val targetResults = evaluation.targetResults
                    val okCount = evaluation.passedCount
                    val udpBlocked = targetResults.any { !it.reachable && it.target.requiresUdp } ||
                        (targetResults.isNotEmpty() && okCount == 0)
                    val summary = buildSingleProfileSummary(
                        profileName = profile.name,
                        passedCount = okCount,
                        totalCount = evaluation.totalCount,
                        avgLatencyMs = evaluation.averageLatencyMs,
                        udpBlocked = udpBlocked,
                        targetResultsEmpty = targetResults.isEmpty()
                    )
                    val snackbar = if (targetResults.isEmpty()) {
                        "${profile.name}: Yerel test proxy'si başlatılamadı."
                    } else {
                        "${profile.name}: $okCount/${targetResults.size} hedef erişilebilir."
                    }
                    actionState.update {
                        it.copy(
                            isTestingProfile = false,
                            testingProfileId = null,
                            probeResults = targetResults,
                            isLikelyIpOrUdpBlocked = udpBlocked,
                            selectorSummary = summary,
                            snackbarMessage = snackbar
                        )
                    }
                }
            } catch (e: CancellationException) {
                actionState.update {
                    it.copy(
                        isTestingProfile = false,
                        testingProfileId = null
                    )
                }
                throw e
            } catch (error: Throwable) {
                actionState.update {
                    it.copy(
                        isTestingProfile = false,
                        testingProfileId = null,
                        snackbarMessage = "Test tamamlanamadı: ${error.localizedMessage ?: "Bilinmeyen hata"}"
                    )
                }
            }
        }
    }

    fun startSpeedTest() {
        if (actionState.value.isRunningSpeedTest || speedTestJob?.isActive == true) return
        val runId = speedTestRunId.incrementAndGet()
        val viaTunnel = VpnStateHolder.state.value is VpnState.Connected
        val proxyPort = if (viaTunnel) GoodTunnelVpnService.SOCKS_PORT else null
        val provider = actionState.value.selectedSpeedTestProvider
        val selectedServer = actionState.value.selectedSpeedTestServer
        speedTestJob = viewModelScope.launch {
            try {
                SpeedTestEngine.runSpeedTest(
                    socksProxyPort = proxyPort,
                    provider = provider,
                    selectedServer = selectedServer
                ) { update ->
                    if (speedTestRunId.get() == runId) {
                        actionState.update { it.copy(speedTestResult = update) }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    fun cancelSpeedTest() {
        speedTestRunId.incrementAndGet()
        speedTestJob?.cancel()
        speedTestJob = null
        actionState.update { it.copy(speedTestResult = SpeedTestResult()) }
    }

    fun runAllProfilesStrategyScan(
        autoConnectBest: Boolean = false,
        onStopVpnRequested: (() -> Unit)? = null,
        onConnectWithProfileRequested: ((profileId: String) -> Unit)? = null
    ) {
        if (actionState.value.isScanningAllProfiles || actionState.value.isTestingProfile || strategyScanJob?.isActive == true) {
            return
        }
        val currentVpn = VpnStateHolder.state.value
        val isVpnActive = currentVpn is VpnState.Connected || currentVpn is VpnState.Connecting
        if (isVpnActive && onStopVpnRequested == null) {
            actionState.update {
                it.copy(
                    snackbarMessage = "Otomatik strateji taraması için önce VPN bağlantısını kapatın (yerel test proxy'si kullanır)."
                )
            }
            return
        }

        val profiles = repository.profiles.value.ifEmpty { uiState.value.profiles }
        if (profiles.isEmpty()) {
            actionState.update { it.copy(snackbarMessage = "Taranacak profil bulunamadı.") }
            return
        }

        if (isVpnActive && onStopVpnRequested != null) {
            onStopVpnRequested()
        }

        val targets = SmartProfileSelector.defaultTargets(repository.customTestDomains.value)
        val dohPreset = DohPreset.fromId(repository.selectedDnsPresetId.value)
        actionState.update {
            it.copy(
                isScanningAllProfiles = true,
                scanCurrentStep = 0,
                scanTotalSteps = profiles.size,
                scanProgressText = if (isVpnActive) {
                    "VPN kapatılıyor, tüm profiller taranacak..."
                } else {
                    "0/${profiles.size}: Strateji taraması hazırlanıyor..."
                },
                strategyEvaluations = emptyList(),
                recommendedProfileId = null,
                probeResults = emptyList(),
                isLikelyIpOrUdpBlocked = false,
                selectorSummary = null,
                snackbarMessage = if (isVpnActive) {
                    "VPN kapatılıyor, tüm profiller taranacak..."
                } else {
                    it.snackbarMessage
                }
            )
        }

        strategyScanJob = viewModelScope.launch {
            var bestProfileIdToConnect: String? = null
            try {
                scanConnectMutex.withLock {
                    if (isVpnActive) {
                        val disconnected = withTimeoutOrNull(5_000L) {
                            VpnStateHolder.state.first { it is VpnState.Disconnected }
                        }
                        if (disconnected == null) {
                            actionState.update {
                                it.copy(
                                    isScanningAllProfiles = false,
                                    scanProgressText = null,
                                    snackbarMessage = "VPN bağlantısı zamanında kapanmadı, strateji taraması başlatılamadı."
                                )
                            }
                            return@withLock
                        }
                    }

                    val selection = withContext(Dispatchers.IO) {
                        selector.runStrategyScan(
                            profiles = profiles,
                            targets = targets,
                            dohPreset = dohPreset,
                            onProgress = { progress ->
                                val sorted = sortEvaluations(progress.completedEvaluations)
                                actionState.update { state ->
                                    state.copy(
                                        scanCurrentStep = progress.currentProfileIndex,
                                        scanTotalSteps = progress.totalProfiles,
                                        scanProgressText = "${progress.currentProfileIndex}/${progress.totalProfiles}: ${progress.currentProfileName} test ediliyor...",
                                        strategyEvaluations = sorted
                                    )
                                }
                            }
                        )
                    }

                    val sortedEvaluations = sortEvaluations(selection.evaluations)
                    val best = selection.selectedProfile?.let { selected ->
                        sortedEvaluations.firstOrNull { it.profile.id == selected.id }
                    } ?: sortedEvaluations.firstOrNull { it.passedCount > 0 }

                    if (best != null) {
                        bestProfileIdToConnect = best.profile.id
                        val avgLatencyText = if (best.averageLatencyMs == Long.MAX_VALUE) {
                            "-"
                        } else {
                            best.averageLatencyMs.toString()
                        }
                        actionState.update {
                            it.copy(
                                isScanningAllProfiles = false,
                                scanProgressText = null,
                                strategyEvaluations = sortedEvaluations,
                                recommendedProfileId = best.profile.id,
                                lastTestedProfileName = best.profile.name,
                                probeResults = best.targetResults,
                                isLikelyIpOrUdpBlocked = selection.isLikelyIpOrUdpBlocked,
                                selectorSummary = selection.summaryMessage,
                                snackbarMessage = "En iyi profil: ${best.profile.name} (%${best.successPercent}, $avgLatencyText ms)"
                            )
                        }
                    } else {
                        actionState.update {
                            it.copy(
                                isScanningAllProfiles = false,
                                scanProgressText = null,
                                strategyEvaluations = sortedEvaluations,
                                recommendedProfileId = null,
                                probeResults = sortedEvaluations.firstOrNull()?.targetResults.orEmpty(),
                                isLikelyIpOrUdpBlocked = selection.isLikelyIpOrUdpBlocked,
                                selectorSummary = selection.summaryMessage,
                                snackbarMessage = "Hiçbir profil hedef sitelere erişemedi."
                            )
                        }
                    }
                }

                if (autoConnectBest) {
                    bestProfileIdToConnect?.let { bestId ->
                        if (onConnectWithProfileRequested != null) {
                            repository.selectProfile(bestId)
                            onConnectWithProfileRequested(bestId)
                        } else {
                            requestConnectWithProfile(bestId)
                        }
                    }
                }
            } catch (e: CancellationException) {
                actionState.update {
                    it.copy(
                        isScanningAllProfiles = false,
                        scanProgressText = null
                    )
                }
                throw e
            } catch (error: Throwable) {
                actionState.update {
                    it.copy(
                        isScanningAllProfiles = false,
                        scanProgressText = null,
                        snackbarMessage = "Strateji taraması tamamlanamadı: ${error.localizedMessage ?: "Bilinmeyen hata"}"
                    )
                }
            } finally {
                strategyScanJob = null
            }
        }
    }

    fun cancelStrategyScan() {
        strategyScanJob?.cancel()
        strategyScanJob = null
        actionState.update {
            it.copy(
                isScanningAllProfiles = false,
                scanProgressText = null,
                snackbarMessage = "Strateji taraması iptal edildi."
            )
        }
    }

    fun requestConnectWithProfile(profileId: String) {
        viewModelScope.launch {
            scanConnectMutex.withLock {
                repository.selectProfile(profileId)
                val profile = repository.profiles.value.firstOrNull { it.id == profileId }
                val prepareIntent = VpnService.prepare(getApplication())
                if (prepareIntent == null) {
                    val dropQuic = repository.dropQuicOverride.value
                        ?: profile?.udp?.dropQuic
                        ?: false
                    GoodTunnelVpnService.start(
                        context = getApplication(),
                        profileId = profileId,
                        dnsServerId = repository.selectedDnsPresetId.value,
                        dropQuic = dropQuic
                    )
                    actionState.update {
                        it.copy(snackbarMessage = "\"${profile?.name ?: profileId}\" ile bağlanılıyor...")
                    }
                } else {
                    actionState.update {
                        it.copy(
                            snackbarMessage = "Önerilen profil seçildi (${profile?.name ?: profileId}). Bağlanmak için Bağlan düğmesine dokunun."
                        )
                    }
                }
            }
        }
    }

    fun runLeakTest() {
        if (actionState.value.isLeakTestRunning) return
        val isVpnActive = VpnStateHolder.state.value is VpnState.Connected
        val socksProxyPort = if (isVpnActive) GoodTunnelVpnService.SOCKS_PORT else null
        val dohPreset = DohPreset.fromId(repository.selectedDnsPresetId.value)

        actionState.update { it.copy(isLeakTestRunning = true) }

        viewModelScope.launch {
            try {
                val result = leakTestEngine.runLeakTest(
                    isVpnActive = isVpnActive,
                    socksProxyPort = socksProxyPort,
                    dohPreset = dohPreset
                )
                actionState.update {
                    it.copy(
                        isLeakTestRunning = false,
                        leakTestResult = result,
                        snackbarMessage = if (result.overallPassed) {
                            "DNS ve IPv6 sızıntı testi geçti."
                        } else {
                            "Sızıntı testinde uyarı tespit edildi."
                        }
                    )
                }
            } catch (e: CancellationException) {
                actionState.update { it.copy(isLeakTestRunning = false) }
                throw e
            } catch (error: Throwable) {
                actionState.update {
                    it.copy(
                        isLeakTestRunning = false,
                        snackbarMessage = "Sızıntı testi tamamlanamadı: ${error.localizedMessage ?: "Bilinmeyen hata"}"
                    )
                }
            }
        }
    }

    fun loadInstalledApps(forceRefresh: Boolean = false) {
        if ((!forceRefresh && actionState.value.installedApps.isNotEmpty()) || isLoadingInstalledApps) return
        isLoadingInstalledApps = true
        actionState.update { it.copy(isLoadingInstalledApps = true) }
        viewModelScope.launch {
            try {
                val apps = withContext(Dispatchers.IO) {
                    AppListLoader.loadInstalledApps(getApplication())
                }
                actionState.update { it.copy(installedApps = apps) }
            } catch (e: CancellationException) {
                throw e
            } catch (error: Throwable) {
                actionState.update {
                    it.copy(
                        snackbarMessage = "Uygulama listesi yüklenemedi: ${error.localizedMessage ?: "Bilinmeyen hata"}"
                    )
                }
            } finally {
                isLoadingInstalledApps = false
                actionState.update { it.copy(isLoadingInstalledApps = false) }
            }
        }
    }

    fun setSplitTunnelMode(mode: SplitTunnelMode) {
        viewModelScope.launch {
            repository.setSplitTunnelMode(mode)
            actionState.update {
                it.copy(
                    snackbarMessage = when (mode) {
                        SplitTunnelMode.EXCLUDE -> "Bölünmüş tünelleme: Seçili uygulamalar hariç tutulacak."
                        SplitTunnelMode.INCLUDE -> "Bölünmüş tünelleme: Yalnızca seçili uygulamalar tünellenecek."
                    }
                )
            }
        }
    }

    fun setAutoSwitchOnNetworkChange(enabled: Boolean) {
        viewModelScope.launch {
            repository.setAutoSwitchOnNetworkChange(enabled)
            actionState.update {
                it.copy(
                    snackbarMessage = if (enabled) {
                        "Ağ değişiminde otomatik profil geçişi açıldı."
                    } else {
                        "Ağ değişiminde otomatik profil geçişi kapatıldı."
                    }
                )
            }
        }
    }

    fun setUseProfileDns(enabled: Boolean) {
        viewModelScope.launch {
            repository.setUseProfileDns(enabled)
            actionState.update {
                it.copy(
                    snackbarMessage = if (enabled) {
                        "Profil DNS ayarları önceliklendirilecek."
                    } else {
                        "Genel DoH DNS önayarı kullanılacak."
                    }
                )
            }
        }
    }

    fun clearNetworkCache() {
        viewModelScope.launch {
            repository.clearNetworkCache()
            selector.clearCache()
            actionState.update {
                it.copy(snackbarMessage = "Ağ profil önbelleği temizlendi.")
            }
        }
    }

    fun saveCustomProfile(
        name: String,
        ciadpiArgsText: String,
        dropQuic: Boolean,
        baseProfileId: String? = null,
        editingProfileId: String? = null
    ) {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) {
            actionState.update { it.copy(snackbarMessage = "Profil adı boş olamaz.") }
            return
        }

        val rawTokens = ciadpiArgsText.trim()
            .split(WHITESPACE_REGEX)
            .filter { it.isNotBlank() }
            .dropWhile { it == "ciadpi" }
        val sanitizedArgs = ProfileRepository.sanitizeCiadpiArgs(rawTokens)
        if (sanitizedArgs.isEmpty()) {
            actionState.update {
                it.copy(snackbarMessage = "En az bir geçerli ciadpi argümanı girin (ör. --disorder 3+s --tlsrec 3+s).")
            }
            return
        }

        viewModelScope.launch {
            val currentProfiles = repository.profiles.value
            val existing = editingProfileId?.let { id -> currentProfiles.firstOrNull { it.id == id } }
            val base = baseProfileId?.let { id -> currentProfiles.firstOrNull { it.id == id } }
            val profileId = editingProfileId?.takeIf { it.isNotBlank() }
                ?: "custom-${System.currentTimeMillis()}"
            val description = existing?.description?.takeIf { it.isNotBlank() }
                ?: base?.description?.takeIf { it.isNotBlank() }?.let { "$it (Özel)" }
                ?: "Kullanıcı tarafından oluşturulan özel DPI profili."

            val profile = DpiProfile(
                schemaVersion = existing?.schemaVersion ?: base?.schemaVersion ?: 1,
                id = profileId,
                name = trimmedName,
                description = description,
                ciadpiArgs = sanitizedArgs,
                udp = (existing?.udp ?: base?.udp ?: UdpConfig()).copy(dropQuic = dropQuic),
                dns = existing?.dns ?: base?.dns ?: DnsConfig(),
                tags = ((existing?.tags ?: base?.tags).orEmpty() + "Özel").distinct(),
                verifiedOn = existing?.verifiedOn ?: emptyList()
            )
            repository.saveCustomProfile(profile)
            repository.selectProfile(profile.id)
            actionState.update {
                it.copy(snackbarMessage = "\"${profile.name}\" özel profili kaydedildi.")
            }
        }
    }

    fun deleteCustomProfile(profileId: String) {
        viewModelScope.launch {
            val targetName = repository.profiles.value.firstOrNull { it.id == profileId }?.name ?: profileId
            repository.deleteCustomProfile(profileId)
            val remaining = repository.profiles.value
            val stillExists = remaining.any { it.id == profileId }
            if (!stillExists && repository.selectedProfileId.value == profileId) {
                val fallbackId = remaining.firstOrNull()?.id
                if (!fallbackId.isNullOrBlank()) {
                    repository.selectProfile(fallbackId)
                }
            }
            actionState.update {
                it.copy(
                    snackbarMessage = if (stillExists) {
                        "\"$targetName\" varsayılan bir profil; varsa özel düzenlemesi sıfırlandı."
                    } else {
                        "\"$targetName\" özel profili silindi."
                    }
                )
            }
        }
    }

    fun setAutoStartOnBoot(enabled: Boolean) {
        viewModelScope.launch {
            repository.setAutoStartOnBoot(enabled)
            actionState.update {
                it.copy(
                    snackbarMessage = if (enabled) {
                        "Cihaz açılışında otomatik VPN başlatma açıldı."
                    } else {
                        "Cihaz açılışında otomatik VPN başlatma kapatıldı."
                    }
                )
            }
        }
    }

    fun addBypassDomain(rawDomain: String) {
        val normalized = ProfileRepository.sanitizeDomainRule(rawDomain)
        if (normalized == null) {
            actionState.update {
                it.copy(snackbarMessage = "Geçerli bir alan adı girin (ör. banka.com.tr).")
            }
            return
        }
        if (repository.bypassDomains.value.any { it.equals(normalized, ignoreCase = true) }) {
            actionState.update {
                it.copy(snackbarMessage = "$normalized zaten bypass listesinde.")
            }
            return
        }
        viewModelScope.launch {
            repository.addBypassDomain(normalized)
            actionState.update {
                it.copy(snackbarMessage = "$normalized tünel bypass listesine eklendi (yeniden bağlanınca geçerli).")
            }
        }
    }

    fun removeBypassDomain(domain: String) {
        viewModelScope.launch {
            repository.removeBypassDomain(domain)
            actionState.update {
                it.copy(snackbarMessage = "$domain bypass listesinden kaldırıldı.")
            }
        }
    }

    fun setDpiRoutingMode(mode: DpiRoutingMode) {
        viewModelScope.launch {
            repository.setDpiRoutingMode(mode)
            val currentVpn = VpnStateHolder.state.value
            val isVpnActive = currentVpn is VpnState.Connected || currentVpn is VpnState.Connecting
            val message = if (isVpnActive) {
                "DPI kural modu güncellendi. Değişiklik için bağlantıyı yenileyin."
            } else {
                when (mode) {
                    DpiRoutingMode.ALL_EXCEPT_BYPASS ->
                        "DPI kural modu güncellendi: İstisnalar hariç tüm trafik."
                    DpiRoutingMode.ONLY_TARGET_DOMAINS ->
                        "DPI kural modu güncellendi: Yalnızca hedeflenen alan adları."
                }
            }
            actionState.update { it.copy(snackbarMessage = message) }
        }
    }

    fun applyBankingGovBypassPreset() {
        applyBypassPreset(
            domains = ProfileRepository.TR_BANKING_GOV_BYPASS_DOMAINS,
            groupLabel = "banka ve e-Devlet"
        )
    }

    fun applyGamesShoppingBypassPreset() {
        applyBypassPreset(
            domains = ProfileRepository.TR_GAMES_SHOPPING_BYPASS_DOMAINS,
            groupLabel = "oyun ve alışveriş"
        )
    }

    private fun applyBypassPreset(domains: Collection<String>, groupLabel: String) {
        viewModelScope.launch {
            val added = repository.addBypassDomainsBatch(domains)
            val message = if (added > 0) {
                "$added adet $groupLabel alan adı istisnalara eklendi."
            } else {
                "Tüm $groupLabel alan adları zaten listede."
            }
            actionState.update { it.copy(snackbarMessage = message) }
        }
    }

    fun clearLiveDnsMonitor() {
        LiveDnsMonitor.clear()
    }

    fun encodeProfileShareUri(profile: DpiProfile): String {
        return ProfileRepository.encodeProfileShareUri(profile)
    }

    fun importProfileShareUri(uri: String) {
        val decoded = ProfileRepository.decodeProfileShareUri(uri)
        decoded.onSuccess { profile ->
            viewModelScope.launch {
                repository.saveCustomProfile(profile)
                actionState.update {
                    it.copy(snackbarMessage = "\"${profile.name}\" profili paylaşım bağlantısından içe aktarıldı.")
                }
            }
        }.onFailure { error ->
            actionState.update {
                it.copy(
                    snackbarMessage = "Paylaşım bağlantısı geçersiz: ${error.localizedMessage ?: "Çözümlenemedi"}"
                )
            }
        }
    }

    fun exportDiagnosticsReport(): String {
        return DiagnosticsReportBuilder.buildReport(uiState.value)
    }

    private fun buildSingleProfileSummary(
        profileName: String,
        passedCount: Int,
        totalCount: Int,
        avgLatencyMs: Long,
        udpBlocked: Boolean,
        targetResultsEmpty: Boolean
    ): String {
        if (targetResultsEmpty) {
            return "$profileName için test proxy'si başlatılamadı veya yanıt alınamadı."
        }
        return when {
            totalCount > 0 && passedCount == totalCount ->
                "$profileName tüm hedeflere erişti ($passedCount/$totalCount, ort. $avgLatencyMs ms)."
            passedCount > 0 && udpBlocked ->
                "Kısmi erişim ($passedCount/$totalCount): Web/TCP açıldı ancak oyun veya ses hedefleri IP/UDP seviyesinde engelli olabilir."
            passedCount > 0 ->
                "Kısmi erişim ($passedCount/$totalCount): Bazı alan adlarına ulaşılamadı."
            else ->
                "$profileName hiçbir hedefe erişemedi ($passedCount/$totalCount). Alan adları IP/UDP seviyesinde engelli olabilir."
        }
    }

    private fun averageLatency(results: List<TargetProbeResult>): Long {
        val reachable = results.filter { it.reachable }
        return if (reachable.isEmpty()) Long.MAX_VALUE else reachable.map { it.latencyMs }.average().toLong()
    }

    private fun sortEvaluations(evaluations: List<ProfileEvaluation>): List<ProfileEvaluation> {
        return evaluations.sortedWith(
            compareByDescending<ProfileEvaluation> { it.passedCount }
                .thenBy { it.averageLatencyMs }
        )
    }

    fun applyRecommendedProfile(profileId: String) {
        selectProfile(profileId)
    }

    fun exportProfilesJson() {
        viewModelScope.launch {
            val json = withContext(Dispatchers.IO) {
                repository.exportAllProfilesJson()
            }
            actionState.update {
                it.copy(exportedJsonPreview = json)
            }
        }
    }

    fun dismissExportPreview() {
        actionState.update { it.copy(exportedJsonPreview = null) }
    }

    fun importProfilesJson(jsonText: String) {
        val trimmed = jsonText.trim()
        if (trimmed.isEmpty()) {
            actionState.update { it.copy(snackbarMessage = "Lütfen geçerli bir JSON metni girin.") }
            return
        }
        viewModelScope.launch {
            val importResult = withContext(Dispatchers.IO) {
                repository.importProfilesJson(trimmed)
            }
            importResult.onSuccess { imported ->
                actionState.update {
                    it.copy(snackbarMessage = "${imported.size} profil başarıyla içe aktarıldı.")
                }
            }.onFailure { err ->
                actionState.update {
                    it.copy(
                        snackbarMessage = "JSON içe aktarılamadı: ${err.localizedMessage ?: "Geçersiz şema"}"
                    )
                }
            }
        }
    }

    fun showMessage(message: String) {
        actionState.update { it.copy(snackbarMessage = message) }
    }

    fun consumeSnackbarMessage() {
        actionState.update { it.copy(snackbarMessage = null) }
    }

    fun checkForUpdates(manual: Boolean = true) {
        if (actionState.value.isCheckingUpdate) return
        actionState.update {
            it.copy(
                isCheckingUpdate = true,
                updateErrorMessage = if (manual) null else it.updateErrorMessage
            )
        }
        viewModelScope.launch {
            val result = appUpdateManager.checkForUpdate()
            result.onSuccess { info ->
                if (info != null) {
                    actionState.update {
                        it.copy(
                            isCheckingUpdate = false,
                            availableUpdate = info,
                            updateErrorMessage = null,
                            pendingInstallApkPath = null
                        )
                    }
                } else {
                    actionState.update {
                        it.copy(
                            isCheckingUpdate = false,
                            availableUpdate = null,
                            snackbarMessage = if (manual) {
                                "Uygulama güncel (v${BuildConfig.VERSION_NAME})."
                            } else {
                                it.snackbarMessage
                            }
                        )
                    }
                }
            }.onFailure { error ->
                actionState.update {
                    it.copy(
                        isCheckingUpdate = false,
                        snackbarMessage = if (manual) {
                            "Güncelleme kontrol edilemedi: ${error.localizedMessage ?: "Bağlantı hatası"}"
                        } else {
                            it.snackbarMessage
                        }
                    )
                }
            }
        }
    }

    fun startAutoDownloadAndInstall() {
        val info = actionState.value.availableUpdate ?: return
        if (actionState.value.isDownloadingUpdate) return

        updateDownloadJob?.cancel()
        actionState.update {
            it.copy(
                isDownloadingUpdate = true,
                updateDownloadProgress = 0f,
                updateErrorMessage = null
            )
        }

        updateDownloadJob = viewModelScope.launch {
            try {
                val result = appUpdateManager.downloadUpdateApk(info) { progress ->
                    actionState.update {
                        it.copy(updateDownloadProgress = progress.coerceIn(0f, 1f))
                    }
                }
                result.onSuccess { apkFile ->
                    actionState.update {
                        it.copy(
                            isDownloadingUpdate = false,
                            updateDownloadProgress = 1f
                        )
                    }
                    handleApkInstallResult(apkFile)
                }.onFailure { error ->
                    actionState.update {
                        it.copy(
                            isDownloadingUpdate = false,
                            updateDownloadProgress = 0f,
                            updateErrorMessage = "Güncelleme indirilemedi: ${error.localizedMessage ?: "Bilinmeyen hata"}"
                        )
                    }
                }
            } catch (e: CancellationException) {
                actionState.update {
                    it.copy(
                        isDownloadingUpdate = false,
                        updateDownloadProgress = 0f
                    )
                }
                throw e
            }
        }
    }

    fun retryPendingApkInstall() {
        val path = actionState.value.pendingInstallApkPath ?: return
        val apkFile = File(path)
        if (!apkFile.exists()) {
            actionState.update {
                it.copy(
                    pendingInstallApkPath = null,
                    updateErrorMessage = "İndirilen kurulum dosyası bulunamadı. Lütfen tekrar indirin."
                )
            }
            return
        }
        handleApkInstallResult(apkFile)
    }

    fun openManualUpdatePage() {
        val targetUrl = actionState.value.availableUpdate?.htmlUrl
            ?: AppUpdateManager.GITHUB_RELEASES_WEB_URL
        if (!appUpdateManager.openManualReleasePage(targetUrl)) {
            actionState.update {
                it.copy(snackbarMessage = "Tarayıcı açılamadı; GitHub Releases sayfası açılamıyor.")
            }
        }
    }

    fun openWhatsNewDialog() {
        actionState.update { it.copy(showWhatsNewDialog = true) }
    }

    fun dismissWhatsNewDialog() {
        actionState.update { it.copy(showWhatsNewDialog = false) }
    }

    fun openDetailedChangelogPage() {
        if (!appUpdateManager.openManualReleasePage(AppUpdateManager.GITHUB_CHANGELOG_WEB_URL)) {
            actionState.update {
                it.copy(snackbarMessage = "Tarayıcı açılamadı; sürüm notları sayfası açılamıyor.")
            }
        }
    }

    fun dismissUpdateDialog() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        actionState.update {
            it.copy(
                availableUpdate = null,
                isDownloadingUpdate = false,
                updateDownloadProgress = 0f,
                updateErrorMessage = null,
                pendingInstallApkPath = null
            )
        }
    }

    private fun handleApkInstallResult(apkFile: File) {
        when (appUpdateManager.launchApkInstaller(apkFile)) {
            InstallLaunchResult.LAUNCHED -> {
                actionState.update {
                    it.copy(
                        availableUpdate = null,
                        pendingInstallApkPath = null,
                        updateErrorMessage = null,
                        snackbarMessage = "Kurulum ekranı açıldı."
                    )
                }
            }
            InstallLaunchResult.NEEDS_UNKNOWN_SOURCES_PERMISSION -> {
                actionState.update {
                    it.copy(
                        pendingInstallApkPath = apkFile.absolutePath,
                        updateErrorMessage = "Bilinmeyen kaynaklardan yükleme izni verdikten sonra kuruluma devam edin."
                    )
                }
            }
            InstallLaunchResult.FAILED -> {
                actionState.update {
                    it.copy(
                        updateErrorMessage = "Yükleyici başlatılamadı; GitHub sayfasından manuel kurmayı deneyin."
                    )
                }
            }
        }
    }

    private companion object {
        val WHITESPACE_REGEX = Regex("\\s+")
    }
}
