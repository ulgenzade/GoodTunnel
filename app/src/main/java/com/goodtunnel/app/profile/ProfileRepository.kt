package com.goodtunnel.app.profile

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.telephony.TelephonyManager
import com.goodtunnel.app.adblock.AdBlockEngine
import com.goodtunnel.app.adblock.AdBlockFilterPresets
import com.goodtunnel.app.adblock.CustomAdBlockListConfig
import com.goodtunnel.app.dns.DohPreset
import com.goodtunnel.app.dns.DohResolver
import java.io.File
import java.net.URI
import java.security.MessageDigest
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class PhysicalNetworkSnapshot(
    val keyHash: String,
    val label: String
)

data class SavedNetworkEntry(
    val keyHash: String,
    val label: String,
    val profileId: String
)

@Serializable
internal data class ProfilePreferencesSnapshot(
    val selectedProfileId: String = DEFAULT_PROFILE_ID,
    val selectedDnsPresetId: String = DohPreset.CLOUDFLARE.id,
    val dropQuicOverride: Boolean? = null,
    val excludedPackages: List<String> = emptyList(),
    val networkProfileCache: Map<String, String> = emptyMap(),
    val networkProfileLabels: Map<String, String> = emptyMap(),
    val customTestDomains: List<String> = emptyList(),
    val splitTunnelMode: SplitTunnelMode = SplitTunnelMode.EXCLUDE,
    val autoSwitchOnNetworkChange: Boolean = true,
    val useProfileDns: Boolean = false,
    val autoStartOnBoot: Boolean = false,
    val bypassDomains: List<String> = emptyList(),
    val dpiRoutingMode: DpiRoutingMode = DpiRoutingMode.ALL_EXCEPT_BYPASS,
    val defaultSpeedTestProviderId: String = "cloudflare",
    val lastSeenChangelogVersion: String = "",
    val customDohUrl: String = "",
    val customDohBootstrapIp: String = "",
    val adBlockEnabled: Boolean = false,
    val adBlockAutoUpdate: Boolean = true,
    val enabledAdBlockListIds: List<String> = AdBlockFilterPresets.DEFAULT_ENABLED_IDS,
    val adBlockWhitelist: List<String> = emptyList(),
    val adBlockCustomBlocklist: List<String> = emptyList(),
    val customAdBlockLists: List<CustomAdBlockListConfig> = emptyList()
) {
    companion object {
        const val DEFAULT_PROFILE_ID = "tr-genel-1"
    }
}

class ProfileRepository(context: Context) {
    private val appContext = context.applicationContext
    private val ioMutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val customProfilesFile = File(appContext.filesDir, "custom_profiles.json")
    private val prefsFile = File(appContext.filesDir, "profile_prefs.json")

    private val _profiles = MutableStateFlow<List<DpiProfile>>(emptyList())
    val profiles: StateFlow<List<DpiProfile>> = _profiles.asStateFlow()

    private val _selectedProfileId = MutableStateFlow(ProfilePreferencesSnapshot.DEFAULT_PROFILE_ID)
    val selectedProfileId: StateFlow<String> = _selectedProfileId.asStateFlow()

    private val _selectedDnsPresetId = MutableStateFlow(DohPreset.CLOUDFLARE.id)
    val selectedDnsPresetId: StateFlow<String> = _selectedDnsPresetId.asStateFlow()

    private val _dropQuicOverride = MutableStateFlow<Boolean?>(null)
    val dropQuicOverride: StateFlow<Boolean?> = _dropQuicOverride.asStateFlow()

    private val _excludedPackages = MutableStateFlow<Set<String>>(emptySet())
    val excludedPackages: StateFlow<Set<String>> = _excludedPackages.asStateFlow()

    private val _customTestDomains = MutableStateFlow<List<String>>(emptyList())
    val customTestDomains: StateFlow<List<String>> = _customTestDomains.asStateFlow()

    private val _splitTunnelMode = MutableStateFlow(SplitTunnelMode.EXCLUDE)
    val splitTunnelMode: StateFlow<SplitTunnelMode> = _splitTunnelMode.asStateFlow()

    private val _autoSwitchOnNetworkChange = MutableStateFlow(true)
    val autoSwitchOnNetworkChange: StateFlow<Boolean> = _autoSwitchOnNetworkChange.asStateFlow()

    private val _useProfileDns = MutableStateFlow(false)
    val useProfileDns: StateFlow<Boolean> = _useProfileDns.asStateFlow()

    private val _autoStartOnBoot = MutableStateFlow(false)
    val autoStartOnBoot: StateFlow<Boolean> = _autoStartOnBoot.asStateFlow()

    private val _bypassDomains = MutableStateFlow<List<String>>(emptyList())
    val bypassDomains: StateFlow<List<String>> = _bypassDomains.asStateFlow()

    private val _dpiRoutingMode = MutableStateFlow(DpiRoutingMode.ALL_EXCEPT_BYPASS)
    val dpiRoutingMode: StateFlow<DpiRoutingMode> = _dpiRoutingMode.asStateFlow()

    private val _networkCacheCount = MutableStateFlow(0)
    val networkCacheCount: StateFlow<Int> = _networkCacheCount.asStateFlow()

    private val _savedNetworks = MutableStateFlow<List<SavedNetworkEntry>>(emptyList())
    val savedNetworks: StateFlow<List<SavedNetworkEntry>> = _savedNetworks.asStateFlow()

    private val _defaultSpeedTestProviderId = MutableStateFlow("cloudflare")
    val defaultSpeedTestProviderId: StateFlow<String> = _defaultSpeedTestProviderId.asStateFlow()

    private val _lastSeenChangelogVersion = MutableStateFlow("")
    val lastSeenChangelogVersion: StateFlow<String> = _lastSeenChangelogVersion.asStateFlow()

    private val _customDohUrl = MutableStateFlow("")
    val customDohUrl: StateFlow<String> = _customDohUrl.asStateFlow()

    private val _customDohBootstrapIp = MutableStateFlow("")
    val customDohBootstrapIp: StateFlow<String> = _customDohBootstrapIp.asStateFlow()

    private val _adBlockEnabled = MutableStateFlow(false)
    val adBlockEnabled: StateFlow<Boolean> = _adBlockEnabled.asStateFlow()

    private val _adBlockAutoUpdate = MutableStateFlow(true)
    val adBlockAutoUpdate: StateFlow<Boolean> = _adBlockAutoUpdate.asStateFlow()

    private val _enabledAdBlockListIds = MutableStateFlow<Set<String>>(AdBlockFilterPresets.DEFAULT_ENABLED_IDS.toSet())
    val enabledAdBlockListIds: StateFlow<Set<String>> = _enabledAdBlockListIds.asStateFlow()

    private val _adBlockWhitelist = MutableStateFlow<List<String>>(emptyList())
    val adBlockWhitelist: StateFlow<List<String>> = _adBlockWhitelist.asStateFlow()

    private val _adBlockCustomBlocklist = MutableStateFlow<List<String>>(emptyList())
    val adBlockCustomBlocklist: StateFlow<List<String>> = _adBlockCustomBlocklist.asStateFlow()

    private val _customAdBlockLists = MutableStateFlow<List<CustomAdBlockListConfig>>(emptyList())
    val customAdBlockLists: StateFlow<List<CustomAdBlockListConfig>> = _customAdBlockLists.asStateFlow()

    private var cachedDefaultProfiles: List<DpiProfile> = emptyList()
    private var prefsSnapshot = ProfilePreferencesSnapshot()
    private var prefsLoaded = false

    suspend fun initialize(): List<DpiProfile> = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            cachedDefaultProfiles = loadDefaultProfilesFromAssets()
            val customProfiles = loadCustomProfilesLocked()
            prefsSnapshot = loadPrefsLocked()
            prefsLoaded = true
            applySnapshotToFlows(prefsSnapshot)
            mergeProfiles(cachedDefaultProfiles, customProfiles).also {
                _profiles.value = it
            }
        }
    }

    suspend fun getProfiles(): List<DpiProfile> {
        if (_profiles.value.isEmpty()) {
            return initialize()
        }
        return _profiles.value
    }

    suspend fun loadProfiles(): List<DpiProfile> = initialize()

    suspend fun getProfileById(id: String): DpiProfile? {
        return getProfiles().firstOrNull { it.id == id }
    }

    suspend fun getSelectedProfileId(): String {
        if (_profiles.value.isEmpty()) initialize()
        return _selectedProfileId.value
    }

    suspend fun setSelectedProfileId(profileId: String) = selectProfile(profileId)

    suspend fun selectProfile(profileId: String) = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            prefsSnapshot = prefsSnapshot.copy(selectedProfileId = profileId)
            savePrefsLocked(prefsSnapshot)
            _selectedProfileId.value = profileId
        }
    }

    suspend fun setSelectedDnsPreset(presetId: String) = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            val normalized = DohPreset.fromId(presetId).id
            prefsSnapshot = prefsSnapshot.copy(selectedDnsPresetId = normalized)
            savePrefsLocked(prefsSnapshot)
            _selectedDnsPresetId.value = normalized
        }
    }

    suspend fun setCustomDohConfig(url: String, bootstrapIp: String): Result<Unit> = withContext(Dispatchers.IO) {
        val validUrl = DohResolver.validateCustomDohUrl(url).getOrElse { return@withContext Result.failure(it) }
        val validBootstrap = DohResolver.validateBootstrapIp(bootstrapIp).getOrElse { return@withContext Result.failure(it) }
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            prefsSnapshot = prefsSnapshot.copy(
                selectedDnsPresetId = DohPreset.CUSTOM.id,
                customDohUrl = validUrl,
                customDohBootstrapIp = validBootstrap
            )
            savePrefsLocked(prefsSnapshot)
            _selectedDnsPresetId.value = DohPreset.CUSTOM.id
            _customDohUrl.value = validUrl
            _customDohBootstrapIp.value = validBootstrap
        }
        Result.success(Unit)
    }

    suspend fun setAdBlockEnabled(enabled: Boolean) = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            prefsSnapshot = prefsSnapshot.copy(adBlockEnabled = enabled)
            savePrefsLocked(prefsSnapshot)
            _adBlockEnabled.value = enabled
        }
    }

    suspend fun setAdBlockAutoUpdate(enabled: Boolean) = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            prefsSnapshot = prefsSnapshot.copy(adBlockAutoUpdate = enabled)
            savePrefsLocked(prefsSnapshot)
            _adBlockAutoUpdate.value = enabled
        }
    }

    suspend fun setAdBlockFilterListEnabled(listId: String, enabled: Boolean) = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            val knownCustom = prefsSnapshot.customAdBlockLists.any { it.id == listId }
            if (AdBlockFilterPresets.findById(listId) == null && !knownCustom) {
                return@withContext
            }
            val updatedSet = LinkedHashSet(prefsSnapshot.enabledAdBlockListIds)
            if (enabled) updatedSet.add(listId) else updatedSet.remove(listId)
            val updatedList = updatedSet.toList()
            prefsSnapshot = prefsSnapshot.copy(enabledAdBlockListIds = updatedList)
            savePrefsLocked(prefsSnapshot)
            _enabledAdBlockListIds.value = updatedSet
        }
    }

    suspend fun setEnabledAdBlockListIds(listIds: Set<String>) = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            val customIds = prefsSnapshot.customAdBlockLists.map { it.id }.toSet()
            val valid = listIds.filter { AdBlockFilterPresets.findById(it) != null || it in customIds }
            val preservedCustom = prefsSnapshot.enabledAdBlockListIds.filter { it in customIds }
            val combined = (valid + preservedCustom).distinct()
            prefsSnapshot = prefsSnapshot.copy(enabledAdBlockListIds = combined)
            savePrefsLocked(prefsSnapshot)
            _enabledAdBlockListIds.value = combined.toSet()
        }
    }

    suspend fun addAdBlockWhitelistBatch(domains: Collection<String>): Int = withContext(Dispatchers.IO) {
        val cleaned = domains.mapNotNull { sanitizeDomainRule(it) }
        if (cleaned.isEmpty()) return@withContext 0
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            val existingLower = prefsSnapshot.adBlockWhitelist.mapTo(HashSet()) { it.lowercase() }
            val toAdd = cleaned.filter { existingLower.add(it.lowercase()) }
            if (toAdd.isEmpty()) return@withLock 0
            val updated = prefsSnapshot.adBlockWhitelist + toAdd
            prefsSnapshot = prefsSnapshot.copy(adBlockWhitelist = updated)
            savePrefsLocked(prefsSnapshot)
            _adBlockWhitelist.value = updated
            toAdd.size
        }
    }

    suspend fun addAdBlockBlacklistBatch(domains: Collection<String>): Int = withContext(Dispatchers.IO) {
        val cleaned = domains.mapNotNull { sanitizeDomainRule(it) }
        if (cleaned.isEmpty()) return@withContext 0
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            val existingLower = prefsSnapshot.adBlockCustomBlocklist.mapTo(HashSet()) { it.lowercase() }
            val toAdd = cleaned.filter { existingLower.add(it.lowercase()) }
            if (toAdd.isEmpty()) return@withLock 0
            val updated = prefsSnapshot.adBlockCustomBlocklist + toAdd
            prefsSnapshot = prefsSnapshot.copy(adBlockCustomBlocklist = updated)
            savePrefsLocked(prefsSnapshot)
            _adBlockCustomBlocklist.value = updated
            toAdd.size
        }
    }

    suspend fun addCustomAdBlockList(name: String, rawUrl: String): Result<CustomAdBlockListConfig> = withContext(Dispatchers.IO) {
        val cleanName = name.trim().filterNot { it.code < 0x20 || it.code == 0x7F }.take(64)
        if (cleanName.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Lütfen liste için bir ad girin."))
        }
        val validUrl = AdBlockEngine.validateCustomListUrl(rawUrl).getOrElse {
            return@withContext Result.failure(it)
        }
        val created = CustomAdBlockListConfig(
            id = "custom-${System.currentTimeMillis()}",
            name = cleanName,
            url = validUrl
        )
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            if (prefsSnapshot.customAdBlockLists.any { it.url.equals(validUrl, ignoreCase = true) }) {
                return@withContext Result.failure(IllegalStateException("Bu URL zaten özel listeleriniz arasında."))
            }
            val updatedLists = prefsSnapshot.customAdBlockLists + created
            val updatedIds = (prefsSnapshot.enabledAdBlockListIds + created.id).distinct()
            prefsSnapshot = prefsSnapshot.copy(
                customAdBlockLists = updatedLists,
                enabledAdBlockListIds = updatedIds
            )
            savePrefsLocked(prefsSnapshot)
            _customAdBlockLists.value = updatedLists
            _enabledAdBlockListIds.value = updatedIds.toSet()
        }
        Result.success(created)
    }

    suspend fun removeCustomAdBlockList(listId: String) = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            val updatedLists = prefsSnapshot.customAdBlockLists.filterNot { it.id == listId }
            val updatedIds = prefsSnapshot.enabledAdBlockListIds.filterNot { it == listId }
            prefsSnapshot = prefsSnapshot.copy(
                customAdBlockLists = updatedLists,
                enabledAdBlockListIds = updatedIds
            )
            savePrefsLocked(prefsSnapshot)
            _customAdBlockLists.value = updatedLists
            _enabledAdBlockListIds.value = updatedIds.toSet()
        }
    }

    suspend fun addAdBlockWhitelistDomain(domain: String): Boolean = withContext(Dispatchers.IO) {
        val normalized = sanitizeDomainRule(domain) ?: return@withContext false
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            if (prefsSnapshot.adBlockWhitelist.any { it.equals(normalized, ignoreCase = true) }) {
                return@withContext false
            }
            val updated = prefsSnapshot.adBlockWhitelist + normalized
            prefsSnapshot = prefsSnapshot.copy(adBlockWhitelist = updated)
            savePrefsLocked(prefsSnapshot)
            _adBlockWhitelist.value = updated
            true
        }
    }

    suspend fun removeAdBlockWhitelistDomain(domain: String) = withContext(Dispatchers.IO) {
        val normalized = sanitizeDomainRule(domain) ?: domain.trim().lowercase()
        if (normalized.isEmpty()) return@withContext
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            val updated = prefsSnapshot.adBlockWhitelist.filterNot { it.equals(normalized, ignoreCase = true) }
            if (updated.size == prefsSnapshot.adBlockWhitelist.size) return@withContext
            prefsSnapshot = prefsSnapshot.copy(adBlockWhitelist = updated)
            savePrefsLocked(prefsSnapshot)
            _adBlockWhitelist.value = updated
        }
    }

    suspend fun addAdBlockCustomBlocklistDomain(domain: String): Boolean = withContext(Dispatchers.IO) {
        val normalized = sanitizeDomainRule(domain) ?: return@withContext false
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            if (prefsSnapshot.adBlockCustomBlocklist.any { it.equals(normalized, ignoreCase = true) }) {
                return@withContext false
            }
            val updated = prefsSnapshot.adBlockCustomBlocklist + normalized
            prefsSnapshot = prefsSnapshot.copy(adBlockCustomBlocklist = updated)
            savePrefsLocked(prefsSnapshot)
            _adBlockCustomBlocklist.value = updated
            true
        }
    }

    suspend fun removeAdBlockCustomBlocklistDomain(domain: String) = withContext(Dispatchers.IO) {
        val normalized = sanitizeDomainRule(domain) ?: domain.trim().lowercase()
        if (normalized.isEmpty()) return@withContext
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            val updated = prefsSnapshot.adBlockCustomBlocklist.filterNot { it.equals(normalized, ignoreCase = true) }
            if (updated.size == prefsSnapshot.adBlockCustomBlocklist.size) return@withContext
            prefsSnapshot = prefsSnapshot.copy(adBlockCustomBlocklist = updated)
            savePrefsLocked(prefsSnapshot)
            _adBlockCustomBlocklist.value = updated
        }
    }

    suspend fun getDropQuicEnabled(): Boolean {
        if (_profiles.value.isEmpty()) initialize()
        val selected = _profiles.value.firstOrNull { it.id == _selectedProfileId.value }
            ?: _profiles.value.firstOrNull()
        return _dropQuicOverride.value ?: (selected?.udp?.dropQuic ?: false)
    }

    suspend fun setDropQuicEnabled(enabled: Boolean) = setDropQuicOverride(enabled)

    suspend fun setDropQuicOverride(dropQuic: Boolean?) = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            prefsSnapshot = prefsSnapshot.copy(dropQuicOverride = dropQuic)
            savePrefsLocked(prefsSnapshot)
            _dropQuicOverride.value = dropQuic
        }
    }

    suspend fun getDisallowedPackages(): Set<String> {
        if (_profiles.value.isEmpty()) initialize()
        return _excludedPackages.value
    }

    suspend fun setDisallowedPackages(packages: Set<String>) = setExcludedPackages(packages)

    suspend fun setExcludedPackages(packages: Set<String>) = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            val cleaned = packages
                .map { it.trim() }
                .filter { it.isNotEmpty() && it != appContext.packageName }
                .toSortedSet()
            prefsSnapshot = prefsSnapshot.copy(excludedPackages = cleaned.toList())
            savePrefsLocked(prefsSnapshot)
            _excludedPackages.value = cleaned
        }
    }

    suspend fun addCustomTestDomain(domain: String) = withContext(Dispatchers.IO) {
        val normalized = normalizeTestDomain(domain) ?: return@withContext
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            if (prefsSnapshot.customTestDomains.any { it.equals(normalized, ignoreCase = true) }) {
                return@withLock
            }
            val updated = prefsSnapshot.customTestDomains + normalized
            prefsSnapshot = prefsSnapshot.copy(customTestDomains = updated)
            savePrefsLocked(prefsSnapshot)
            _customTestDomains.value = updated
        }
    }

    suspend fun removeCustomTestDomain(domain: String) = withContext(Dispatchers.IO) {
        val normalized = normalizeTestDomain(domain) ?: domain.trim().lowercase()
        if (normalized.isEmpty()) return@withContext
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            val updated = prefsSnapshot.customTestDomains.filterNot {
                it.equals(normalized, ignoreCase = true)
            }
            if (updated.size == prefsSnapshot.customTestDomains.size) return@withLock
            prefsSnapshot = prefsSnapshot.copy(customTestDomains = updated)
            savePrefsLocked(prefsSnapshot)
            _customTestDomains.value = updated
        }
    }

    suspend fun setSplitTunnelMode(mode: SplitTunnelMode) = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            prefsSnapshot = prefsSnapshot.copy(splitTunnelMode = mode)
            savePrefsLocked(prefsSnapshot)
            _splitTunnelMode.value = mode
        }
    }

    suspend fun setAutoSwitchOnNetworkChange(enabled: Boolean) = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            prefsSnapshot = prefsSnapshot.copy(autoSwitchOnNetworkChange = enabled)
            savePrefsLocked(prefsSnapshot)
            _autoSwitchOnNetworkChange.value = enabled
        }
    }

    suspend fun setUseProfileDns(enabled: Boolean) = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            prefsSnapshot = prefsSnapshot.copy(useProfileDns = enabled)
            savePrefsLocked(prefsSnapshot)
            _useProfileDns.value = enabled
        }
    }

    suspend fun setAutoStartOnBoot(enabled: Boolean) = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            prefsSnapshot = prefsSnapshot.copy(autoStartOnBoot = enabled)
            savePrefsLocked(prefsSnapshot)
            _autoStartOnBoot.value = enabled
        }
    }

    suspend fun addBypassDomain(domain: String) = withContext(Dispatchers.IO) {
        val normalized = sanitizeDomainRule(domain) ?: return@withContext
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            if (prefsSnapshot.bypassDomains.any { it.equals(normalized, ignoreCase = true) }) {
                return@withLock
            }
            val updated = prefsSnapshot.bypassDomains + normalized
            prefsSnapshot = prefsSnapshot.copy(bypassDomains = updated)
            savePrefsLocked(prefsSnapshot)
            _bypassDomains.value = updated
        }
    }

    suspend fun addBypassDomainsBatch(domains: Collection<String>): Int = withContext(Dispatchers.IO) {
        val cleaned = domains.mapNotNull { sanitizeDomainRule(it) }
        if (cleaned.isEmpty()) return@withContext 0
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            val existingLower = prefsSnapshot.bypassDomains.mapTo(HashSet()) { it.lowercase() }
            val toAdd = ArrayList<String>()
            for (domain in cleaned) {
                if (existingLower.add(domain.lowercase())) {
                    toAdd.add(domain)
                }
            }
            if (toAdd.isEmpty()) return@withLock 0
            val updated = prefsSnapshot.bypassDomains + toAdd
            prefsSnapshot = prefsSnapshot.copy(bypassDomains = updated)
            savePrefsLocked(prefsSnapshot)
            _bypassDomains.value = updated
            toAdd.size
        }
    }

    suspend fun setDpiRoutingMode(mode: DpiRoutingMode) = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            prefsSnapshot = prefsSnapshot.copy(dpiRoutingMode = mode)
            savePrefsLocked(prefsSnapshot)
            _dpiRoutingMode.value = mode
        }
    }

    suspend fun removeBypassDomain(domain: String) = withContext(Dispatchers.IO) {
        val normalized = sanitizeDomainRule(domain) ?: domain.trim().lowercase()
        if (normalized.isEmpty()) return@withContext
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            val updated = prefsSnapshot.bypassDomains.filterNot {
                it.equals(normalized, ignoreCase = true)
            }
            if (updated.size == prefsSnapshot.bypassDomains.size) return@withLock
            prefsSnapshot = prefsSnapshot.copy(bypassDomains = updated)
            savePrefsLocked(prefsSnapshot)
            _bypassDomains.value = updated
        }
    }

    suspend fun saveCustomProfile(profile: DpiProfile) = withContext(Dispatchers.IO) {
        val sanitizedProfile = profile.copy(ciadpiArgs = sanitizeCiadpiArgs(profile.ciadpiArgs))
        ioMutex.withLock {
            val currentCustom = loadCustomProfilesLocked().toMutableList()
            val index = currentCustom.indexOfFirst { it.id == sanitizedProfile.id }
            if (index >= 0) {
                currentCustom[index] = sanitizedProfile
            } else {
                currentCustom.add(sanitizedProfile)
            }
            saveCustomProfilesLocked(currentCustom)
            val defaults = cachedDefaultProfiles.ifEmpty { loadDefaultProfilesFromAssets() }
            _profiles.value = mergeProfiles(defaults, currentCustom)
        }
    }

    suspend fun deleteCustomProfile(profileId: String) = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            val updated = loadCustomProfilesLocked().filterNot { it.id == profileId }
            saveCustomProfilesLocked(updated)
            val defaults = cachedDefaultProfiles.ifEmpty { loadDefaultProfilesFromAssets() }
            _profiles.value = mergeProfiles(defaults, updated)
        }
    }

    fun exportProfileJson(profile: DpiProfile): String = json.encodeToString(profile)

    fun exportProfilesJson(profiles: List<DpiProfile>): String = json.encodeToString(profiles)

    suspend fun exportAllProfilesJson(): String = json.encodeToString(getProfiles())

    suspend fun importProfileJson(rawJson: String): Result<DpiProfile> = runCatching {
        val parsed = json.decodeFromString<DpiProfile>(rawJson.trim())
        require(parsed.id.isNotBlank()) { "Profil kimliği (id) boş olamaz." }
        require(parsed.name.isNotBlank()) { "Profil adı boş olamaz." }
        val sanitizedArgs = sanitizeCiadpiArgs(parsed.ciadpiArgs)
        require(sanitizedArgs.isNotEmpty()) { "ciadpiArgs listesi boş olamaz." }
        val sanitizedProfile = parsed.copy(ciadpiArgs = sanitizedArgs)
        saveCustomProfile(sanitizedProfile)
        sanitizedProfile
    }

    suspend fun importProfilesJson(rawJson: String): Result<List<DpiProfile>> = runCatching {
        val trimmed = rawJson.trim()
        val list = if (trimmed.startsWith("[")) {
            json.decodeFromString<List<DpiProfile>>(trimmed)
        } else {
            listOf(json.decodeFromString<DpiProfile>(trimmed))
        }
        val sanitizedList = list.map { profile ->
            val sanitizedArgs = sanitizeCiadpiArgs(profile.ciadpiArgs)
            require(profile.id.isNotBlank() && sanitizedArgs.isNotEmpty()) {
                "Geçersiz profil kaydı: ${profile.id}"
            }
            profile.copy(ciadpiArgs = sanitizedArgs)
        }
        sanitizedList.forEach { saveCustomProfile(it) }
        sanitizedList
    }

    suspend fun saveProfileForNetwork(
        networkKeyHash: String,
        profileId: String,
        label: String? = null
    ) = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            val updatedMap = LinkedHashMap(prefsSnapshot.networkProfileCache).apply {
                remove(networkKeyHash)
                put(networkKeyHash, profileId)
            }
            val trimmedMap = trimNetworkCacheLru(updatedMap)
            val existingLabel = prefsSnapshot.networkProfileLabels[networkKeyHash]
            val incomingLabel = label?.trim()?.takeIf { it.isNotEmpty() }
                ?: getCurrentPhysicalNetworkSnapshot()
                    .takeIf { it.keyHash == networkKeyHash }
                    ?.label
            val resolvedLabel = when {
                !existingLabel.isNullOrBlank() && !isGenericNetworkLabel(existingLabel) -> existingLabel
                !incomingLabel.isNullOrBlank() -> incomingLabel
                !existingLabel.isNullOrBlank() -> existingLabel
                else -> "Kayıtlı Ağ"
            }
            val updatedLabels = LinkedHashMap(prefsSnapshot.networkProfileLabels).apply {
                put(networkKeyHash, resolvedLabel.take(32))
                keys.retainAll(trimmedMap.keys)
            }
            prefsSnapshot = prefsSnapshot.copy(
                networkProfileCache = trimmedMap,
                networkProfileLabels = updatedLabels
            )
            savePrefsLocked(prefsSnapshot)
            syncNetworkStateFlowsLocked(prefsSnapshot)
        }
    }

    suspend fun refreshSavedNetworkLabelIfGeneric(
        networkKeyHash: String,
        detectedLabel: String
    ) = withContext(Dispatchers.IO) {
        val cleaned = detectedLabel.trim().take(32)
        if (cleaned.isEmpty() || isGenericNetworkLabel(cleaned)) return@withContext
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            if (!prefsSnapshot.networkProfileCache.containsKey(networkKeyHash)) return@withLock
            val existing = prefsSnapshot.networkProfileLabels[networkKeyHash]
            if (!existing.isNullOrBlank() && !isGenericNetworkLabel(existing)) return@withLock
            if (existing == cleaned) return@withLock
            val updatedLabels = LinkedHashMap(prefsSnapshot.networkProfileLabels).apply {
                put(networkKeyHash, cleaned)
            }
            prefsSnapshot = prefsSnapshot.copy(networkProfileLabels = updatedLabels)
            savePrefsLocked(prefsSnapshot)
            syncNetworkStateFlowsLocked(prefsSnapshot)
        }
    }

    suspend fun updateNetworkProfile(networkKeyHash: String, profileId: String) = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            if (!prefsSnapshot.networkProfileCache.containsKey(networkKeyHash)) return@withLock
            val updatedMap = LinkedHashMap(prefsSnapshot.networkProfileCache).apply {
                put(networkKeyHash, profileId)
            }
            prefsSnapshot = prefsSnapshot.copy(networkProfileCache = updatedMap)
            savePrefsLocked(prefsSnapshot)
            syncNetworkStateFlowsLocked(prefsSnapshot)
        }
    }

    suspend fun renameSavedNetwork(networkKeyHash: String, newLabel: String) = withContext(Dispatchers.IO) {
        val cleaned = newLabel.trim().take(32)
        if (cleaned.isEmpty()) return@withContext
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            if (!prefsSnapshot.networkProfileCache.containsKey(networkKeyHash)) return@withLock
            val updatedLabels = LinkedHashMap(prefsSnapshot.networkProfileLabels).apply {
                put(networkKeyHash, cleaned)
            }
            prefsSnapshot = prefsSnapshot.copy(networkProfileLabels = updatedLabels)
            savePrefsLocked(prefsSnapshot)
            syncNetworkStateFlowsLocked(prefsSnapshot)
        }
    }

    suspend fun removeSavedNetwork(networkKeyHash: String) = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            val updatedMap = LinkedHashMap(prefsSnapshot.networkProfileCache).apply {
                remove(networkKeyHash)
            }
            val updatedLabels = LinkedHashMap(prefsSnapshot.networkProfileLabels).apply {
                remove(networkKeyHash)
            }
            prefsSnapshot = prefsSnapshot.copy(
                networkProfileCache = updatedMap,
                networkProfileLabels = updatedLabels
            )
            savePrefsLocked(prefsSnapshot)
            syncNetworkStateFlowsLocked(prefsSnapshot)
        }
    }

    suspend fun setDefaultSpeedTestProvider(providerId: String) = withContext(Dispatchers.IO) {
        val safeId = providerId.trim().lowercase().ifBlank { "cloudflare" }
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            prefsSnapshot = prefsSnapshot.copy(defaultSpeedTestProviderId = safeId)
            savePrefsLocked(prefsSnapshot)
            _defaultSpeedTestProviderId.value = safeId
        }
    }

    suspend fun setLastSeenChangelogVersion(version: String) = withContext(Dispatchers.IO) {
        val normalized = version.trim()
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            prefsSnapshot = prefsSnapshot.copy(lastSeenChangelogVersion = normalized)
            savePrefsLocked(prefsSnapshot)
            _lastSeenChangelogVersion.value = normalized
        }
    }

    suspend fun getProfileForNetwork(networkKeyHash: String): String? = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            ensurePrefsLoadedLocked()
            val profileId = prefsSnapshot.networkProfileCache[networkKeyHash] ?: return@withLock null
            val updatedMap = LinkedHashMap(prefsSnapshot.networkProfileCache).apply {
                remove(networkKeyHash)
                put(networkKeyHash, profileId)
            }
            prefsSnapshot = prefsSnapshot.copy(networkProfileCache = updatedMap)
            profileId
        }
    }

    suspend fun clearNetworkCache() = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            prefsSnapshot = prefsSnapshot.copy(
                networkProfileCache = emptyMap(),
                networkProfileLabels = emptyMap()
            )
            savePrefsLocked(prefsSnapshot)
            syncNetworkStateFlowsLocked(prefsSnapshot)
        }
    }

    /**
     * Fiziksel ağı (Wi-Fi / Mobil / Ethernet) stabil ağ özelliklerinden SHA-256 karma olarak üretir.
     * Görüntüleme etiketi olarak varsa Wi-Fi SSID veya mobil operatör adını çözer; karma anahtar düz metin sızdırmaz.
     */
    fun getCurrentPhysicalNetworkSnapshot(wifiInfoHint: WifiInfo? = null): PhysicalNetworkSnapshot {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return PhysicalNetworkSnapshot(
                keyHash = computeNetworkKey("unknown", "none"),
                label = "Bilinmiyor"
            )

        @Suppress("DEPRECATION")
        val allNetworks = cm.allNetworks
        val physicalNetwork = cm.activeNetwork?.takeIf { network ->
            val caps = cm.getNetworkCapabilities(network)
            caps != null &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        } ?: allNetworks.firstOrNull { network ->
            val caps = cm.getNetworkCapabilities(network)
            caps != null &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        }

        if (physicalNetwork == null) {
            return PhysicalNetworkSnapshot(
                keyHash = computeNetworkKey("offline", "none"),
                label = "Çevrimdışı"
            )
        }

        val caps = cm.getNetworkCapabilities(physicalNetwork)
            ?: return PhysicalNetworkSnapshot(
                keyHash = computeNetworkKey("unknown", "none"),
                label = "Bilinmiyor"
            )

        val (transport, label) = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> {
                val ssid = resolveWifiSsid(caps, wifiInfoHint)
                "wifi" to (ssid ?: "Wi-Fi Ağı")
            }
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> {
                val operatorName = resolveCellularOperatorName()
                "cellular" to formatCellularNetworkLabel(operatorName)
            }
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet" to "Ethernet"
            else -> "other" to "Diğer Ağ"
        }

        val linkProps = cm.getLinkProperties(physicalNetwork)
        val interfaceHint = linkProps?.interfaceName ?: "default"
        val gatewayHint = linkProps?.routes
            ?.firstOrNull { it.isDefaultRoute && it.gateway != null }
            ?.gateway
            ?.hostAddress
        val dnsHint = linkProps?.dnsServers?.firstOrNull()?.hostAddress ?: "none"
        return PhysicalNetworkSnapshot(
            keyHash = computeNetworkKey(transport, "$interfaceHint|${gatewayHint ?: dnsHint}"),
            label = label
        )
    }

    private fun resolveWifiSsid(
        caps: NetworkCapabilities,
        wifiInfoHint: WifiInfo?
    ): String? {
        @Suppress("DEPRECATION")
        sanitizeWifiSsid(wifiInfoHint?.ssid)?.let { return it }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            @Suppress("DEPRECATION")
            val transportSsid = (caps.transportInfo as? WifiInfo)?.ssid
            sanitizeWifiSsid(transportSsid)?.let { return it }
        }

        return runCatching {
            val wm = appContext.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            @Suppress("DEPRECATION")
            sanitizeWifiSsid(wm?.connectionInfo?.ssid)
        }.getOrNull()
    }

    private fun resolveCellularOperatorName(): String? {
        return runCatching {
            val tm = appContext.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            tm?.networkOperatorName?.trim()?.takeIf { it.isNotEmpty() }
                ?: tm?.simOperatorName?.trim()?.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    /**
     * Aktif ağ kimliğini yalnızca SHA-256 karma (hash) olarak üretir.
     * Gizlilik kuralı: Düz metin SSID veya ham ağ tanımlayıcı asla saklanmaz.
     */
    fun getCurrentNetworkKeyHash(): String = getCurrentPhysicalNetworkSnapshot().keyHash

    companion object {
        private const val ASSET_DEFAULT_PROFILES = "profiles/default_profiles.json"
        const val MAX_NETWORK_CACHE_SIZE = 50
        private const val SHARE_URI_SCHEME = "goodtunnel"
        private const val SHARE_URI_HOST = "profile"
        private const val SHARE_URI_PATH = "/v1"
        private const val SHARE_URI_PREFIX = "goodtunnel://profile/v1?data="
        const val MAX_SHARE_PAYLOAD_BYTES = 8192

        private val shareJson = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        private val VALUE_FLAGS = setOf(
            "-s", "--split",
            "-d", "--disorder",
            "-o", "--oob",
            "-q", "--disoob",
            "-r", "--tlsrec",
            "-f", "--fake",
            "-t", "--ttl",
            "-a", "--auto",
            "-n", "--fake-sni",
            "-M", "--mod-http",
            "-e", "--oob-data",
            "-O", "--fake-offset",
            "-u", "--udp-fake",
            "-T", "--timeout",
            "-K", "--proto",
            "-A", "--auto-mode",
            "-L",
            "-b", "--buf-size",
            "-g", "--def-ttl",
            "-Q", "--fake-tls-mod",
            "-R", "--round",
            "-m", "--tlsminor",
            "-W", "--tls-timeout",
            "-B", "--copy",
            "--tls-sni",
            "--sni-dom",
            "--cache-ttl",
            "--tcp-timeout",
            "-/",
            "--cache-merge"
        )

        private val BOOLEAN_FLAGS = setOf(
            "-S", "--drop-sack",
            "-Y", "--md5sig",
            "-Z", "--wait-send",
            "-1", "-2", "-3", "-4", "-5", "-6", "-7", "-8", "-9"
        )

        private val DOMAIN_LABEL_REGEX = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$")
        private val NUMERIC_TLD_REGEX = Regex("^[0-9]+$")
        private val NEGATIVE_INT_REGEX = Regex("^-[0-9]+$")

        val TR_BANKING_GOV_BYPASS_DOMAINS = listOf(
            "gov.tr", "edu.tr", "ziraatbank.com.tr", "halkbank.com.tr", "vakifbank.com.tr",
            "isbank.com.tr", "garantibbva.com.tr", "akbank.com", "yapikredi.com.tr",
            "qnbfinansbank.com", "denizbank.com", "teb.com.tr", "ing.com.tr",
            "hsbc.com.tr", "sekerbank.com.tr", "odeabank.com.tr", "fibabanka.com.tr",
            "kuveytturk.com.tr", "albarakaturk.com.tr", "turkiyefinans.com.tr",
            "ziraatkatilim.com.tr", "vakifkatilim.com.tr", "emlakkatilim.com.tr", "enpara.com"
        )

        val TR_GAMES_SHOPPING_BYPASS_DOMAINS = listOf(
            "trendyol.com", "hepsiburada.com", "sahibinden.com", "n11.com",
            "amazon.com.tr", "pttavm.com", "ciceksepeti.com", "steampowered.com",
            "steamcommunity.com", "riotgames.com", "riotcdn.net", "leagueoflegends.com",
            "playvalorant.com", "epicgames.com", "xboxlive.com", "minecraft.net",
            "nvidia.com", "microsoft.com"
        )

        val DEFAULT_TARGET_DPI_DOMAINS = listOf(
            "discord.com", "discord.gg", "discordapp.com", "discordapp.net",
            "discord.media", "roblox.com", "rbxcdn.com", "rbxinfra.net",
            "rbxtrk.com", "arkoselabs.com", "wattpad.com", "pastebin.com",
            "imgur.com", "archive.org", "eksisozluk.com", "onlyfans.com"
        )

        /**
         * Sıkı allowlist tabanlı `ciadpi` argüman temizleyici.
         * Yalnızca güvenli DPI desync bayraklarını ve değerlerini geçirir;
         * yerel soket/dosya/daemon bayrakları (`-i`, `-p`, `-H`, `-D`, `--unix`, vb.)
         * ve bilinmeyen tüm bayrak + değerleri atar.
         */
        fun sanitizeCiadpiArgs(args: List<String>): List<String> {
            val result = ArrayList<String>(args.size)
            var index = 0
            while (index < args.size) {
                val raw = args[index].trim()
                if (raw.isEmpty() || containsControlChars(raw)) {
                    index++
                    continue
                }

                if (raw in BOOLEAN_FLAGS) {
                    result.add(raw)
                    index++
                    continue
                }

                if (raw in VALUE_FLAGS) {
                    val next = args.getOrNull(index + 1)?.trim()
                    if (!next.isNullOrEmpty() &&
                        (!next.startsWith("-") || NEGATIVE_INT_REGEX.matches(next)) &&
                        !containsControlChars(next)
                    ) {
                        result.add(raw)
                        result.add(next)
                        index += 2
                    } else {
                        index++
                    }
                    continue
                }

                val eqIndex = raw.indexOf('=')
                if (eqIndex > 0) {
                    val flagPart = raw.substring(0, eqIndex)
                    val valuePart = raw.substring(eqIndex + 1)
                    if (flagPart in VALUE_FLAGS && valuePart.isNotEmpty() && !containsControlChars(valuePart)) {
                        result.add(raw)
                    }
                    index++
                    continue
                }

                if (raw.startsWith("-") && !raw.startsWith("--") && raw.length > 2) {
                    val shortFlag = raw.substring(0, 2)
                    val attachedValue = raw.substring(2)
                    if (shortFlag in VALUE_FLAGS && attachedValue.isNotEmpty() && !containsControlChars(attachedValue)) {
                        result.add(raw)
                    }
                    index++
                    continue
                }

                // Allowlist dışındaki bilinmeyen bayrağın varsa ardındaki değerini de atla.
                if (raw.startsWith("-")) {
                    val next = args.getOrNull(index + 1)?.trim()
                    index += if (!next.isNullOrEmpty() && !next.startsWith("-")) 2 else 1
                } else {
                    index++
                }
            }
            return result
        }

        /**
         * Bypass domain kuralını temizler ve doğrular.
         * Şema, port ve path temizlendikten sonra geçerli bir hostname değilse
         * veya `..`, `\`, boşluk, kontrol karakteri içeriyorsa `null` döner.
         */
        fun sanitizeDomainRule(raw: String): String? {
            if (raw.isEmpty() || containsControlChars(raw)) return null
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null
            if (trimmed.contains("..") || trimmed.contains('\\') || trimmed.contains('@')) return null

            var candidate = trimmed.lowercase()
            if (candidate.contains("://")) {
                if (!candidate.startsWith("https://") && !candidate.startsWith("http://")) {
                    return null
                }
                candidate = candidate.removePrefix("https://").removePrefix("http://")
            }

            candidate = candidate
                .substringBefore('/')
                .substringBefore('?')
                .substringBefore('#')
                .substringBefore(':')
                .trimEnd('.')

            if (candidate.isEmpty() || candidate.length > 253) return null
            if (candidate.contains('/') || candidate.contains('\\') || candidate.contains("..")) return null
            if (!candidate.contains('.')) return null

            val labels = candidate.split('.')
            if (labels.size < 2) return null
            if (labels.any { !DOMAIN_LABEL_REGEX.matches(it) }) return null
            if (NUMERIC_TLD_REGEX.matches(labels.last())) return null

            return candidate
        }

        /**
         * Profili `goodtunnel://profile/v1?data=<Base64UrlNoPadding>` biçiminde paylaşım URI'sine kodlar.
         */
        fun encodeProfileShareUri(profile: DpiProfile): String {
            val sanitized = profile.copy(ciadpiArgs = sanitizeCiadpiArgs(profile.ciadpiArgs))
            val jsonBytes = shareJson.encodeToString(sanitized).toByteArray(Charsets.UTF_8)
            val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(jsonBytes)
            return "$SHARE_URI_PREFIX$encoded"
        }

        /**
         * Paylaşım URI'sini doğrular, boyut sınırını (`8192` bayt) denetler,
         * JSON çözümler ve `sanitizeCiadpiArgs` allowlist filtresi uygular.
         */
        fun decodeProfileShareUri(uri: String): Result<DpiProfile> = runCatching {
            val trimmed = uri.trim()
            require(trimmed.isNotEmpty()) { "Paylaşım URI boş olamaz." }
            val parsedUri = URI.create(trimmed)
            require(
                parsedUri.scheme == SHARE_URI_SCHEME &&
                    parsedUri.host == SHARE_URI_HOST &&
                    parsedUri.path == SHARE_URI_PATH
            ) { "Desteklenmeyen profil paylaşım URI şeması." }

            val rawQuery = parsedUri.rawQuery.orEmpty()
            val encodedData = rawQuery
                .split('&')
                .firstNotNullOfOrNull { param ->
                    val eqIdx = param.indexOf('=')
                    if (eqIdx > 0 && param.substring(0, eqIdx) == "data") {
                        param.substring(eqIdx + 1)
                    } else {
                        null
                    }
                }
                ?.trim()
            require(!encodedData.isNullOrEmpty()) { "Paylaşım URI içinde 'data' parametresi eksik." }

            val maxBase64Chars = ((MAX_SHARE_PAYLOAD_BYTES + 2) / 3) * 4 + 4
            require(encodedData.length <= maxBase64Chars) {
                "Profil paylaşım verisi izin verilen sınırı ($MAX_SHARE_PAYLOAD_BYTES bayt) aşıyor."
            }

            val decodedBytes = Base64.getUrlDecoder().decode(encodedData)
            require(decodedBytes.size <= MAX_SHARE_PAYLOAD_BYTES) {
                "Profil paylaşım verisi izin verilen sınırı ($MAX_SHARE_PAYLOAD_BYTES bayt) aşıyor."
            }

            val rawJson = String(decodedBytes, Charsets.UTF_8)
            val parsed = shareJson.decodeFromString<DpiProfile>(rawJson)
            require(parsed.id.isNotBlank()) { "Profil kimliği (id) boş olamaz." }
            require(parsed.name.isNotBlank()) { "Profil adı boş olamaz." }
            val sanitizedArgs = sanitizeCiadpiArgs(parsed.ciadpiArgs)
            require(sanitizedArgs.isNotEmpty()) { "Geçerli ciadpiArgs bulunamadı." }

            parsed.copy(ciadpiArgs = sanitizedArgs)
        }

        private fun containsControlChars(value: String): Boolean {
            return value.any { it.code < 0x20 || it.code == 0x7F }
        }

        fun sanitizeWifiSsid(rawSsid: String?): String? {
            val trimmed = rawSsid?.trim() ?: return null
            if (trimmed.isEmpty()) return null
            val unquoted = trimmed.removeSurrounding("\"").trim()
            if (unquoted.isEmpty()) return null
            if (unquoted.equals("<unknown ssid>", ignoreCase = true) ||
                unquoted.equals("0x", ignoreCase = true)
            ) {
                return null
            }
            val cleaned = unquoted.filterNot { it.code < 0x20 || it.code == 0x7F }.trim()
            return cleaned.takeIf { it.isNotEmpty() }?.take(32)
        }

        fun formatCellularNetworkLabel(operatorName: String?): String {
            val cleaned = operatorName
                ?.filterNot { it.code < 0x20 || it.code == 0x7F }
                ?.trim()
                .orEmpty()
            return if (cleaned.isEmpty()) {
                "Mobil Veri"
            } else {
                "Mobil Ağ ($cleaned)".take(32)
            }
        }

        fun isGenericNetworkLabel(label: String?): Boolean {
            val trimmed = label?.trim().orEmpty()
            if (trimmed.isEmpty()) return true
            return trimmed.equals("Wi-Fi Ağı", ignoreCase = true) ||
                trimmed.equals("Mobil Veri", ignoreCase = true) ||
                trimmed.equals("Ethernet", ignoreCase = true) ||
                trimmed.equals("Diğer Ağ", ignoreCase = true) ||
                trimmed.equals("Kayıtlı Ağ", ignoreCase = true) ||
                trimmed.equals("Bilinmiyor", ignoreCase = true) ||
                trimmed.equals("Çevrimdışı", ignoreCase = true) ||
                trimmed.startsWith("Kayıtlı Ağ #", ignoreCase = true)
        }

        /**
         * Taşıma türü ve ham tanımlayıcıdan sabit uzunluklu SHA-256 ağ anahtarı üretir.
         * SSID veya ağ tanımlayıcı düz metin olarak tutulmaz.
         */
        fun computeNetworkKey(transport: String, rawIdentifier: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest("$transport::$rawIdentifier".toByteArray(Charsets.UTF_8))
            val hex = digest.joinToString("") { "%02x".format(it) }
            return "${transport.lowercase()}-${hex.take(16)}"
        }
    }

    private fun loadDefaultProfilesFromAssets(): List<DpiProfile> {
        return runCatching {
            appContext.assets.open(ASSET_DEFAULT_PROFILES).bufferedReader().use { reader ->
                json.decodeFromString<List<DpiProfile>>(reader.readText())
            }
        }.getOrDefault(emptyList())
    }

    private fun loadCustomProfilesLocked(): List<DpiProfile> {
        val raw = EncryptedStorage.readEncryptedText(customProfilesFile) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<DpiProfile>>(raw)
        }.getOrDefault(emptyList())
    }

    private fun saveCustomProfilesLocked(profiles: List<DpiProfile>) {
        EncryptedStorage.writeEncryptedText(customProfilesFile, json.encodeToString(profiles))
    }

    private fun loadPrefsLocked(): ProfilePreferencesSnapshot {
        val raw = EncryptedStorage.readEncryptedText(prefsFile)
            ?: return ProfilePreferencesSnapshot()
        return runCatching {
            val loaded = json.decodeFromString<ProfilePreferencesSnapshot>(raw)
            val normalizedProfileId = if (loaded.selectedProfileId == "tr-omni-bypass") {
                ProfilePreferencesSnapshot.DEFAULT_PROFILE_ID
            } else {
                loaded.selectedProfileId
            }
            loaded.copy(
                selectedProfileId = normalizedProfileId,
                networkProfileCache = trimNetworkCacheLru(LinkedHashMap(loaded.networkProfileCache)),
                bypassDomains = loaded.bypassDomains.mapNotNull { sanitizeDomainRule(it) }.distinct(),
                enabledAdBlockListIds = AdBlockFilterPresets.migrateLegacyEnabledIds(loaded.enabledAdBlockListIds)
            )
        }.getOrDefault(ProfilePreferencesSnapshot())
    }

    private fun ensurePrefsLoadedLocked() {
        if (!prefsLoaded) {
            prefsSnapshot = loadPrefsLocked()
            prefsLoaded = true
        }
    }

    private fun normalizeTestDomain(raw: String): String? = sanitizeDomainRule(raw)

    private fun savePrefsLocked(snapshot: ProfilePreferencesSnapshot) {
        EncryptedStorage.writeEncryptedText(prefsFile, json.encodeToString(snapshot))
    }

    private fun trimNetworkCacheLru(cache: LinkedHashMap<String, String>): Map<String, String> {
        while (cache.size > MAX_NETWORK_CACHE_SIZE) {
            val oldestKey = cache.keys.firstOrNull() ?: break
            cache.remove(oldestKey)
        }
        return cache
    }

    private fun syncNetworkStateFlowsLocked(snapshot: ProfilePreferencesSnapshot) {
        _networkCacheCount.value = snapshot.networkProfileCache.size
        _savedNetworks.value = snapshot.networkProfileCache.entries.mapIndexed { idx, (keyHash, profileId) ->
            val label = snapshot.networkProfileLabels[keyHash]?.takeIf { it.isNotBlank() }
                ?: "Kayıtlı Ağ #${idx + 1}"
            SavedNetworkEntry(
                keyHash = keyHash,
                label = label,
                profileId = profileId
            )
        }.asReversed()
    }

    private fun applySnapshotToFlows(snapshot: ProfilePreferencesSnapshot) {
        _selectedProfileId.value = snapshot.selectedProfileId
        _selectedDnsPresetId.value = snapshot.selectedDnsPresetId
        _dropQuicOverride.value = snapshot.dropQuicOverride
        _excludedPackages.value = snapshot.excludedPackages.toSet()
        _customTestDomains.value = snapshot.customTestDomains
        _splitTunnelMode.value = snapshot.splitTunnelMode
        _autoSwitchOnNetworkChange.value = snapshot.autoSwitchOnNetworkChange
        _useProfileDns.value = snapshot.useProfileDns
        _autoStartOnBoot.value = snapshot.autoStartOnBoot
        _bypassDomains.value = snapshot.bypassDomains
        _dpiRoutingMode.value = snapshot.dpiRoutingMode
        _defaultSpeedTestProviderId.value = snapshot.defaultSpeedTestProviderId
        _lastSeenChangelogVersion.value = snapshot.lastSeenChangelogVersion
        _customDohUrl.value = snapshot.customDohUrl
        _customDohBootstrapIp.value = snapshot.customDohBootstrapIp
        _adBlockEnabled.value = snapshot.adBlockEnabled
        _adBlockAutoUpdate.value = snapshot.adBlockAutoUpdate
        _enabledAdBlockListIds.value = snapshot.enabledAdBlockListIds.toSet()
        _adBlockWhitelist.value = snapshot.adBlockWhitelist
        _adBlockCustomBlocklist.value = snapshot.adBlockCustomBlocklist
        _customAdBlockLists.value = snapshot.customAdBlockLists
        syncNetworkStateFlowsLocked(snapshot)
    }

    private fun mergeProfiles(
        defaults: List<DpiProfile>,
        customs: List<DpiProfile>
    ): List<DpiProfile> {
        val byId = LinkedHashMap<String, DpiProfile>()
        defaults.forEach { byId[it.id] = it }
        customs.forEach { byId[it.id] = it }
        return byId.values.toList()
    }
}
