package com.goodtunnel.app.adblock

import android.content.Context
import com.goodtunnel.app.dns.DohResolver
import com.goodtunnel.app.profile.EncryptedStorage
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Yerel DoH proxy içinde çalışan düşük bellekli, lock-free DNS tabanlı reklam engelleyici.
 * - Whitelist kuralları daima Blacklist ve filtre listelerinden önceliklidir.
 * - RAM ayrıştırılmış liste önbelleği ve 1ms `updateFastState` ile disk yükü yaratmaz.
 * - Bugün/ömür boyu/en çok engellenen istatistiklerini Android Keystore AES-256-GCM ile saklar.
 */
object AdBlockEngine {
    private const val DIR_NAME = "adblock"
    private const val CACHE_META_FILE = "meta.txt"
    private const val STATS_FILE = "stats.enc"
    private const val MAX_LIST_DOWNLOAD_BYTES = 24 * 1024 * 1024
    private const val DOWNLOAD_TIMEOUT_MS = 18_000
    private const val MAX_REDIRECTS = 3
    private const val MAX_TOTAL_RULES = 400_000
    private const val MAX_CUSTOM_LIST_URL_LENGTH = 512
    private const val MAX_RECENT_BLOCKED = 50
    private const val MAX_TRACKED_TOP_DOMAINS = 200
    private val SAFE_LIST_ID_REGEX = Regex("^[a-zA-Z0-9_-]{1,64}$")
    private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

    private val statsJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private data class CachedParsedList(
        val lastModifiedMs: Long,
        val rules: ParsedFilterRules
    )

    private data class RuleSnapshot(
        val enabled: Boolean = false,
        val blockedDomains: Set<String> = emptySet(),
        val exceptionDomains: Set<String> = emptySet(),
        val userWhitelist: Set<String> = emptySet(),
        val userBlacklist: Set<String> = emptySet(),
        val enabledListIds: Set<String> = emptySet(),
        val customLists: List<CustomAdBlockListConfig> = emptyList(),
        val listCounts: Map<String, Int> = emptyMap(),
        val listUpdatedAtMs: Map<String, Long> = emptyMap(),
        val lastUpdatedAtMs: Long = 0L
    ) {
        val activeRuleCount: Int
            get() = blockedDomains.size + userBlacklist.size
    }

    private val reloadMutex = Mutex()
    private val statsMutex = Any()
    private val parsedListCache = HashMap<String, CachedParsedList>()

    private val totalQueryCounter = AtomicLong(0L)
    private val blockedCounter = AtomicLong(0L)
    private val todayBlockedCounter = AtomicLong(0L)
    private val lifetimeBlockedCounter = AtomicLong(0L)
    private val domainBlockCounts = ConcurrentHashMap<String, Long>()

    @Volatile
    private var currentDayKey: String = todayDateKey()

    @Volatile
    private var statsFileRef: File? = null

    @Volatile
    private var statsLoaded: Boolean = false

    @Volatile
    private var pausedUntilMs: Long = 0L

    @Volatile
    private var snapshot = RuleSnapshot()

    private val _stats = MutableStateFlow(AdBlockStats())
    val stats: StateFlow<AdBlockStats> = _stats.asStateFlow()

    private val _recentBlocked = MutableStateFlow<List<BlockedQueryEntry>>(emptyList())
    val recentBlocked: StateFlow<List<BlockedQueryEntry>> = _recentBlocked.asStateFlow()

    fun isSafeListId(id: String): Boolean = SAFE_LIST_ID_REGEX.matches(id)

    fun isEnabled(): Boolean = snapshot.enabled

    fun isPaused(): Boolean = pausedUntilMs > System.currentTimeMillis()

    fun validateCustomListUrl(rawUrl: String): Result<String> = runCatching {
        val trimmed = rawUrl.trim()
        require(trimmed.isNotEmpty()) { "Filtre listesi URL'si boş olamaz." }
        require(trimmed.length <= MAX_CUSTOM_LIST_URL_LENGTH) {
            "Filtre listesi URL'si en fazla $MAX_CUSTOM_LIST_URL_LENGTH karakter olabilir."
        }
        require(trimmed.none { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F }) {
            "URL boşluk veya geçersiz kontrol karakteri içeremez."
        }
        require(trimmed.startsWith("https://", ignoreCase = true)) {
            "Güvenlik için yalnızca HTTPS (https://...) filtre adresleri desteklenir."
        }
        val uri = URI(trimmed)
        require(uri.scheme.equals("https", ignoreCase = true)) {
            "Yalnızca HTTPS protokolü desteklenir."
        }
        val host = uri.host?.trim()?.lowercase().orEmpty()
        require(host.isNotEmpty()) { "Geçerli bir alan adı belirtin." }
        require(!DohResolver.isBlockedPrivateOrLocalHost(host)) {
            "Yerel veya özel ağ (LAN) adresleri filtre kaynağı olarak kullanılamaz."
        }
        if (uri.port != -1) {
            require(uri.port in 1..65535) { "Geçersiz port numarası." }
        }
        URL(trimmed)
        trimmed
    }

    fun shouldBlock(rawDomain: String): Boolean {
        val current = snapshot
        if (!current.enabled) return false
        if (pausedUntilMs > System.currentTimeMillis()) return false

        val domain = AdBlockRuleParser.normalizeDomain(rawDomain) ?: return false

        if (matchesDomainOrParent(domain, current.userWhitelist)) return false
        if (matchesDomainOrParent(domain, current.userBlacklist)) return true
        if (matchesDomainOrParent(domain, current.exceptionDomains)) return false
        return matchesDomainOrParent(domain, current.blockedDomains)
    }

    /**
     * Bir alan adının neden engellendiğini veya izin verildiğini ve kaynak listesini açıklar.
     */
    fun explainDomain(rawDomain: String): DomainCheckExplanation {
        val domain = AdBlockRuleParser.normalizeDomain(rawDomain)
            ?: return DomainCheckExplanation(
                domain = rawDomain.trim(),
                blocked = false,
                reason = "Geçersiz alan adı biçimi",
                sourceName = "-"
            )

        val current = snapshot
        if (matchesDomainOrParent(domain, current.userWhitelist)) {
            return DomainCheckExplanation(
                domain = domain,
                blocked = false,
                reason = "İzin listesinde (Whitelist)",
                sourceName = "Kurallarım · İzin Verilenler"
            )
        }
        if (matchesDomainOrParent(domain, current.userBlacklist)) {
            return DomainCheckExplanation(
                domain = domain,
                blocked = true,
                reason = "Özel engelleme kuralıyla eşleşti",
                sourceName = "Kurallarım · Özel Engelleme"
            )
        }
        if (matchesDomainOrParent(domain, current.exceptionDomains)) {
            return DomainCheckExplanation(
                domain = domain,
                blocked = false,
                reason = "Filtre istisna kuralı (@@||)",
                sourceName = "Filtre İstisnası"
            )
        }

        // Yerleşik modüller içinde ara
        for (module in AdBlockFilterPresets.BUILT_IN_MODULES) {
            if (module.id in current.enabledListIds) {
                val domains = AdBlockFilterPresets.builtInDomainsFor(module.id)
                if (matchesDomainOrParent(domain, domains)) {
                    return DomainCheckExplanation(
                        domain = domain,
                        blocked = true,
                        reason = "Yerleşik koruma modülü tarafından engelleniyor",
                        sourceName = module.name
                    )
                }
            }
        }

        // Uzak & özel listelerde ara (RAM önbelleğinden anında)
        val remoteLists = AdBlockFilterPresets.REMOTE_LISTS +
            current.customLists.map(AdBlockFilterPresets::toFilterList)
        for (list in remoteLists) {
            if (list.id in current.enabledListIds) {
                val cached = synchronized(statsMutex) { parsedListCache[list.id]?.rules }
                if (cached != null && matchesDomainOrParent(domain, cached.blockedDomains)) {
                    return DomainCheckExplanation(
                        domain = domain,
                        blocked = true,
                        reason = "Filtre listesi kuralıyla eşleşti",
                        sourceName = list.name
                    )
                }
            }
        }

        if (matchesDomainOrParent(domain, current.blockedDomains)) {
            return DomainCheckExplanation(
                domain = domain,
                blocked = true,
                reason = "Aktif filtre kuralıyla eşleşti",
                sourceName = "Aktif Filtreler"
            )
        }

        return DomainCheckExplanation(
            domain = domain,
            blocked = false,
            reason = "Hiçbir engelleme kuralıyla eşleşmedi",
            sourceName = "Temiz"
        )
    }

    fun recordDnsQuery() {
        val total = totalQueryCounter.incrementAndGet()
        if (total % 5L == 0L) {
            publishStats(lastBlocked = _stats.value.lastBlockedDomain)
        }
    }

    fun recordBlocked(rawDomain: String) {
        rollDayIfNeeded()
        val newSession = blockedCounter.incrementAndGet()
        val newToday = todayBlockedCounter.incrementAndGet()
        val newLifetime = lifetimeBlockedCounter.incrementAndGet()
        val domain = rawDomain.trim().lowercase().takeIf { it.isNotEmpty() }

        if (domain != null) {
            _recentBlocked.update { current ->
                (listOf(BlockedQueryEntry(domain = domain)) + current).take(MAX_RECENT_BLOCKED)
            }
            if (domainBlockCounts.size < MAX_TRACKED_TOP_DOMAINS || domainBlockCounts.containsKey(domain)) {
                domainBlockCounts.merge(domain, 1L, Long::plus)
            }
        }

        if (newSession % 10L == 0L) {
            persistStatsAsync()
        }

        val current = snapshot
        _stats.value = buildStatsModel(
            current = current,
            totalBlocked = newSession,
            todayBlocked = newToday,
            lifetimeBlocked = newLifetime,
            lastBlocked = domain
        )
    }

    fun pauseForMinutes(minutes: Int) {
        val safeMinutes = minutes.coerceIn(1, 180)
        pausedUntilMs = System.currentTimeMillis() + safeMinutes * 60_000L
        publishStats(lastBlocked = _stats.value.lastBlockedDomain)
    }

    fun resumeNow() {
        pausedUntilMs = 0L
        publishStats(lastBlocked = _stats.value.lastBlockedDomain)
    }

    fun refreshStatsSnapshot() {
        publishStats(lastBlocked = _stats.value.lastBlockedDomain)
    }

    fun resetBlockedCount() {
        totalQueryCounter.set(0L)
        blockedCounter.set(0L)
        todayBlockedCounter.set(0L)
        domainBlockCounts.clear()
        _recentBlocked.value = emptyList()
        persistStatsAsync()
        publishStats(lastBlocked = null)
    }

    /**
     * Disk okumadan/ayrıştırmadan mevcut filtre setini koruyarak yalnızca aç/kapa, whitelist veya
     * blacklist durumunu ~1 ms içinde günceller.
     */
    fun updateFastState(
        enabled: Boolean,
        whitelist: List<String>,
        customBlocklist: List<String>
    ) {
        val normalizedWhitelist = whitelist.mapNotNull(AdBlockRuleParser::normalizeDomain).toSet()
        val normalizedBlacklist = customBlocklist.mapNotNull(AdBlockRuleParser::normalizeDomain).toSet()
        val current = snapshot
        snapshot = current.copy(
            enabled = enabled,
            userWhitelist = normalizedWhitelist,
            userBlacklist = normalizedBlacklist
        )
        publishStats(lastBlocked = _stats.value.lastBlockedDomain)
    }

    internal fun applyInMemoryForTest(
        enabled: Boolean,
        blockedDomains: Set<String> = emptySet(),
        exceptionDomains: Set<String> = emptySet(),
        userWhitelist: Set<String> = emptySet(),
        userBlacklist: Set<String> = emptySet()
    ) {
        pausedUntilMs = 0L
        snapshot = RuleSnapshot(
            enabled = enabled,
            blockedDomains = blockedDomains.mapNotNull(AdBlockRuleParser::normalizeDomain).toSet(),
            exceptionDomains = exceptionDomains.mapNotNull(AdBlockRuleParser::normalizeDomain).toSet(),
            userWhitelist = userWhitelist.mapNotNull(AdBlockRuleParser::normalizeDomain).toSet(),
            userBlacklist = userBlacklist.mapNotNull(AdBlockRuleParser::normalizeDomain).toSet(),
            listCounts = mapOf("test" to blockedDomains.size),
            lastUpdatedAtMs = System.currentTimeMillis()
        )
        publishStats(lastBlocked = _stats.value.lastBlockedDomain)
    }

    suspend fun initialize(
        context: Context,
        enabled: Boolean,
        enabledListIds: Set<String>,
        whitelist: List<String>,
        customBlocklist: List<String>,
        customLists: List<CustomAdBlockListConfig> = emptyList()
    ) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        loadPersistedStatsOnce(appContext)
        reloadMutex.withLock {
            rebuildSnapshotLocked(
                context = appContext,
                enabled = enabled,
                enabledListIds = enabledListIds,
                whitelist = whitelist,
                customBlocklist = customBlocklist,
                customLists = customLists
            )
        }
    }

    suspend fun updateConfig(
        context: Context,
        enabled: Boolean,
        enabledListIds: Set<String>,
        whitelist: List<String>,
        customBlocklist: List<String>,
        customLists: List<CustomAdBlockListConfig> = emptyList()
    ) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        loadPersistedStatsOnce(appContext)
        reloadMutex.withLock {
            rebuildSnapshotLocked(
                context = appContext,
                enabled = enabled,
                enabledListIds = enabledListIds,
                whitelist = whitelist,
                customBlocklist = customBlocklist,
                customLists = customLists
            )
        }
    }

    suspend fun downloadAndUpdateLists(
        context: Context,
        enabled: Boolean,
        enabledListIds: Set<String>,
        whitelist: List<String>,
        customBlocklist: List<String>,
        customLists: List<CustomAdBlockListConfig> = emptyList(),
        onProgress: (AdBlockUpdateProgress) -> Unit = {}
    ): AdBlockUpdateResult = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        loadPersistedStatsOnce(appContext)
        val dir = ensureCacheDir(appContext)
        val allLists = AdBlockFilterPresets.ALL + customLists.map(AdBlockFilterPresets::toFilterList)
        val targets = allLists.filter { !it.isBuiltIn && it.id in enabledListIds }

        var updatedCount = 0
        val failedListNames = mutableListOf<String>()

        targets.forEachIndexed { index, list ->
            onProgress(
                AdBlockUpdateProgress(
                    currentListName = list.name,
                    completedCount = index,
                    totalCount = targets.size
                )
            )
            if (isSafeListId(list.id) && downloadListFile(list, File(dir, "${list.id}.txt"))) {
                updatedCount++
            } else {
                failedListNames.add(list.name)
            }
            onProgress(
                AdBlockUpdateProgress(
                    currentListName = list.name,
                    completedCount = index + 1,
                    totalCount = targets.size
                )
            )
        }

        val nowMs = System.currentTimeMillis()
        if (updatedCount > 0 || targets.isEmpty()) {
            runCatching {
                File(dir, CACHE_META_FILE).writeText(nowMs.toString())
            }
        }

        val totalRules = reloadMutex.withLock {
            rebuildSnapshotLocked(
                context = appContext,
                enabled = enabled,
                enabledListIds = enabledListIds,
                whitelist = whitelist,
                customBlocklist = customBlocklist,
                customLists = customLists
            )
            snapshot.activeRuleCount
        }

        AdBlockUpdateResult(
            updatedCount = updatedCount,
            failedListNames = failedListNames,
            totalActiveRules = totalRules
        )
    }

    suspend fun downloadSingleList(
        context: Context,
        list: AdBlockFilterList,
        enabled: Boolean,
        enabledListIds: Set<String>,
        whitelist: List<String>,
        customBlocklist: List<String>,
        customLists: List<CustomAdBlockListConfig> = emptyList()
    ): Boolean = withContext(Dispatchers.IO) {
        if (list.isBuiltIn || !isSafeListId(list.id)) return@withContext list.isBuiltIn
        val appContext = context.applicationContext
        loadPersistedStatsOnce(appContext)
        val dir = ensureCacheDir(appContext)
        val downloaded = downloadListFile(list, File(dir, "${list.id}.txt"))
        if (downloaded) {
            runCatching {
                File(dir, CACHE_META_FILE).writeText(System.currentTimeMillis().toString())
            }
            reloadMutex.withLock {
                rebuildSnapshotLocked(
                    context = appContext,
                    enabled = enabled,
                    enabledListIds = enabledListIds,
                    whitelist = whitelist,
                    customBlocklist = customBlocklist,
                    customLists = customLists
                )
            }
        }
        downloaded
    }

    suspend fun loadFilterListDomains(
        context: Context,
        listId: String
    ): List<String> = withContext(Dispatchers.IO) {
        val builtIn = AdBlockFilterPresets.builtInDomainsFor(listId)
        if (builtIn.isNotEmpty()) {
            return@withContext builtIn.sorted()
        }
        if (!isSafeListId(listId)) return@withContext emptyList()
        val cached = synchronized(statsMutex) { parsedListCache[listId]?.rules }
        if (cached != null) {
            return@withContext cached.blockedDomains.sorted()
        }
        val dir = ensureCacheDir(context.applicationContext)
        val cacheFile = File(dir, "$listId.txt")
        if (!cacheFile.exists() || !cacheFile.isFile) {
            return@withContext emptyList()
        }
        runCatching {
            val parsed = cacheFile.bufferedReader(Charsets.UTF_8).use { reader ->
                AdBlockRuleParser.parse(lines = reader.lineSequence())
            }
            synchronized(statsMutex) {
                parsedListCache[listId] = CachedParsedList(cacheFile.lastModified(), parsed)
            }
            parsed.blockedDomains.sorted()
        }.getOrDefault(emptyList())
    }

    suspend fun deleteCachedListFile(context: Context, listId: String) = withContext(Dispatchers.IO) {
        if (!isSafeListId(listId)) return@withContext
        synchronized(statsMutex) {
            parsedListCache.remove(listId)
        }
        val dir = ensureCacheDir(context.applicationContext)
        runCatching { File(dir, "$listId.txt").delete() }
    }

    private fun rebuildSnapshotLocked(
        context: Context,
        enabled: Boolean,
        enabledListIds: Set<String>,
        whitelist: List<String>,
        customBlocklist: List<String>,
        customLists: List<CustomAdBlockListConfig>
    ) {
        val dir = ensureCacheDir(context)
        val blocked = HashSet<String>(2048)
        val exceptions = HashSet<String>(128)
        val listCounts = LinkedHashMap<String, Int>()
        val listUpdatedMap = LinkedHashMap<String, Long>()

        val allLists = AdBlockFilterPresets.ALL + customLists.map(AdBlockFilterPresets::toFilterList)

        for (list in allLists) {
            if (list.isBuiltIn) {
                val builtInDomains = AdBlockFilterPresets.builtInDomainsFor(list.id)
                listCounts[list.id] = builtInDomains.size
                if (list.id in enabledListIds) {
                    blocked.addAll(builtInDomains)
                }
                continue
            }

            if (!isSafeListId(list.id)) continue
            val cacheFile = File(dir, "${list.id}.txt")
            if (!cacheFile.exists() || !cacheFile.isFile) {
                listCounts[list.id] = 0
                synchronized(statsMutex) { parsedListCache.remove(list.id) }
                continue
            }

            val modifiedMs = cacheFile.lastModified()
            listUpdatedMap[list.id] = modifiedMs

            val cached = synchronized(statsMutex) {
                parsedListCache[list.id]?.takeIf { it.lastModifiedMs == modifiedMs }?.rules
            }

            val parsed = cached ?: runCatching {
                cacheFile.bufferedReader(Charsets.UTF_8).use { reader ->
                    AdBlockRuleParser.parse(
                        lines = reader.lineSequence(),
                        maxRules = MAX_TOTAL_RULES
                    )
                }.also { fresh ->
                    synchronized(statsMutex) {
                        parsedListCache[list.id] = CachedParsedList(modifiedMs, fresh)
                    }
                }
            }.getOrNull()

            if (parsed != null) {
                listCounts[list.id] = parsed.blockedDomains.size
                if (list.id in enabledListIds) {
                    if (blocked.size < MAX_TOTAL_RULES) {
                        val remaining = MAX_TOTAL_RULES - blocked.size
                        if (parsed.blockedDomains.size <= remaining) {
                            blocked.addAll(parsed.blockedDomains)
                        } else {
                            blocked.addAll(parsed.blockedDomains.take(remaining))
                        }
                    }
                    exceptions.addAll(parsed.exceptionDomains)
                }
            } else {
                listCounts[list.id] = 0
            }
        }

        val normalizedWhitelist = whitelist.mapNotNull(AdBlockRuleParser::normalizeDomain).toSet()
        val normalizedBlacklist = customBlocklist.mapNotNull(AdBlockRuleParser::normalizeDomain).toSet()
        val lastUpdatedMs = runCatching {
            File(dir, CACHE_META_FILE).takeIf { it.exists() }?.readText()?.trim()?.toLongOrNull()
        }.getOrNull() ?: listUpdatedMap.values.maxOrNull() ?: 0L

        snapshot = RuleSnapshot(
            enabled = enabled,
            blockedDomains = blocked,
            exceptionDomains = exceptions,
            userWhitelist = normalizedWhitelist,
            userBlacklist = normalizedBlacklist,
            enabledListIds = enabledListIds.toSet(),
            customLists = customLists.toList(),
            listCounts = listCounts,
            listUpdatedAtMs = listUpdatedMap,
            lastUpdatedAtMs = lastUpdatedMs
        )
        publishStats(lastBlocked = _stats.value.lastBlockedDomain)
    }

    private fun downloadListFile(list: AdBlockFilterList, targetFile: File): Boolean {
        val validStart = validateCustomListUrl(list.sourceUrl).getOrNull() ?: return false
        val tempFile = File(targetFile.parentFile, "${list.id}.txt.tmp")
        var currentUrl = validStart
        var redirectCount = 0
        var connection: HttpURLConnection? = null
        return try {
            while (true) {
                connection = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = DOWNLOAD_TIMEOUT_MS
                    readTimeout = DOWNLOAD_TIMEOUT_MS
                    instanceFollowRedirects = false
                    useCaches = false
                    setRequestProperty("User-Agent", "GoodTunnel-AdBlock/2.0")
                }
                val code = connection.responseCode
                if (code in REDIRECT_CODES) {
                    val location = connection.getHeaderField("Location")
                    connection.disconnect()
                    connection = null
                    if (location.isNullOrBlank() || ++redirectCount > MAX_REDIRECTS) {
                        return false
                    }
                    val resolved = URI(currentUrl).resolve(location).toString()
                    currentUrl = validateCustomListUrl(resolved).getOrNull() ?: return false
                    continue
                }
                if (code !in 200..299) {
                    return false
                }
                break
            }

            var totalBytes = 0L
            connection!!.inputStream.use { input ->
                tempFile.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        totalBytes += read
                        if (totalBytes > MAX_LIST_DOWNLOAD_BYTES) {
                            error("Filtre listesi boyut sınırını ($MAX_LIST_DOWNLOAD_BYTES bayt) aştı")
                        }
                        output.write(buffer, 0, read)
                    }
                }
            }

            if (totalBytes <= 0L) {
                tempFile.delete()
                return false
            }

            if (targetFile.exists()) {
                targetFile.delete()
            }
            val moved = tempFile.renameTo(targetFile)
            if (!moved) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            true
        } catch (_: Throwable) {
            runCatching { tempFile.delete() }
            false
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    private fun loadPersistedStatsOnce(context: Context) {
        if (statsLoaded) return
        synchronized(statsMutex) {
            if (statsLoaded) return
            val file = File(ensureCacheDir(context), STATS_FILE)
            statsFileRef = file
            val today = todayDateKey()
            currentDayKey = today

            val raw = runCatching { EncryptedStorage.readEncryptedText(file) }.getOrNull()
            if (!raw.isNullOrBlank()) {
                val parsed = runCatching { statsJson.decodeFromString<PersistedAdBlockStats>(raw) }.getOrNull()
                if (parsed != null) {
                    lifetimeBlockedCounter.set(parsed.lifetimeBlocked.coerceAtLeast(0L))
                    val todayValue = if (parsed.dayKey == today) parsed.todayBlocked.coerceAtLeast(0L) else 0L
                    todayBlockedCounter.set(todayValue)
                    parsed.topDomainCounts.forEach { (dom, count) ->
                        if (count > 0L) domainBlockCounts[dom] = count
                    }
                }
            }
            statsLoaded = true
        }
    }

    private fun rollDayIfNeeded() {
        val today = todayDateKey()
        if (today != currentDayKey) {
            synchronized(statsMutex) {
                if (today != currentDayKey) {
                    currentDayKey = today
                    todayBlockedCounter.set(0L)
                }
            }
        }
    }

    private fun persistStatsAsync() {
        val file = statsFileRef ?: return
        val top50 = domainBlockCounts.entries
            .sortedByDescending { it.value }
            .take(50)
            .associate { it.key to it.value }
        val payload = PersistedAdBlockStats(
            dayKey = currentDayKey,
            todayBlocked = todayBlockedCounter.get(),
            lifetimeBlocked = lifetimeBlockedCounter.get(),
            topDomainCounts = top50
        )
        runCatching {
            EncryptedStorage.writeEncryptedText(file, statsJson.encodeToString(payload))
        }
    }

    private fun ensureCacheDir(context: Context): File {
        val dir = File(context.filesDir, DIR_NAME)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    private fun publishStats(lastBlocked: String?) {
        _stats.value = buildStatsModel(
            current = snapshot,
            totalBlocked = blockedCounter.get(),
            todayBlocked = todayBlockedCounter.get(),
            lifetimeBlocked = lifetimeBlockedCounter.get(),
            lastBlocked = lastBlocked
        )
    }

    private fun buildStatsModel(
        current: RuleSnapshot,
        totalBlocked: Long,
        todayBlocked: Long,
        lifetimeBlocked: Long,
        lastBlocked: String?
    ): AdBlockStats {
        val top5 = domainBlockCounts.entries
            .sortedByDescending { it.value }
            .take(5)
            .map { TopBlockedDomain(it.key, it.value) }
        return AdBlockStats(
            enabled = current.enabled,
            totalBlockedCount = totalBlocked,
            totalDnsQueries = totalQueryCounter.get(),
            todayBlockedCount = todayBlocked,
            lifetimeBlockedCount = lifetimeBlocked,
            pausedUntilMs = pausedUntilMs,
            activeRuleCount = current.activeRuleCount,
            lastBlockedDomain = lastBlocked,
            lastUpdatedAtMs = current.lastUpdatedAtMs,
            loadedListCounts = current.listCounts,
            listUpdatedAtMs = current.listUpdatedAtMs,
            topBlockedDomains = top5
        )
    }

    private fun todayDateKey(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())
    }

    private fun matchesDomainOrParent(domain: String, set: Set<String>): Boolean {
        if (set.isEmpty()) return false
        if (domain in set) return true
        var dotIdx = domain.indexOf('.')
        while (dotIdx != -1) {
            val parent = domain.substring(dotIdx + 1)
            if (parent.contains('.') && parent in set) {
                return true
            }
            dotIdx = domain.indexOf('.', dotIdx + 1)
        }
        return false
    }
}
