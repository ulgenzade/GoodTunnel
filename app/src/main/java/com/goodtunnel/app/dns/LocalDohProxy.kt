package com.goodtunnel.app.dns

import com.goodtunnel.app.adblock.AdBlockEngine
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.Socket
import java.net.SocketAddress
import java.net.SocketException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select

/**
 * Canlı DNS monitörü için RAM üzerinde tutulan tekil DNS çözümleme kaydı.
 */
data class LiveDnsEntry(
    val domain: String,
    val latencyMs: Long,
    val cached: Boolean,
    val success: Boolean,
    val presetName: String,
    val blocked: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Yalnızca RAM üzerinde son 40 DNS sorgusunu tutan canlı izleme deposu (asla diske yazmaz).
 */
object LiveDnsMonitor {
    private const val MAX_ENTRIES = 40
    private val _entries = MutableStateFlow<List<LiveDnsEntry>>(emptyList())
    val entries: StateFlow<List<LiveDnsEntry>> = _entries.asStateFlow()

    fun record(entry: LiveDnsEntry) {
        _entries.update { current ->
            (listOf(entry) + current).take(MAX_ENTRIES)
        }
    }

    fun clear() {
        _entries.value = emptyList()
    }
}

/**
 * hev-socks5-tunnel tarafından 127.0.0.1 ephemeral portuna yönlendirilen UDP/53 DNS
 * paketlerini alıp DoH (DNS-over-HTTPS) üzerinden çözen yerel UDP proxy sunucusu.
 */
class LocalDohProxy {
    private data class Config(
        val preset: DohPreset,
        val customEndpointUrl: String?
    ) {
        val label: String
            get() = if (!customEndpointUrl.isNullOrBlank()) {
                "Özel DoH"
            } else {
                preset.displayName
            }
    }

    private data class CacheEntry(
        val response: ByteArray,
        val softExpiresAtNanos: Long,
        val hardExpiresAtNanos: Long
    )

    private sealed class CacheLookup {
        data class Fresh(val response: ByteArray) : CacheLookup()
        data class Stale(val response: ByteArray) : CacheLookup()
        data object Miss : CacheLookup()
    }

    private val stateLock = Any()
    private val cacheLock = Any()

    @Volatile
    private var activeConfig: Config = Config(DohPreset.CLOUDFLARE, null)

    @Volatile
    private var dropQuicActive: Boolean = true

    @Volatile
    private var activeSocketProtector: ((Socket) -> Boolean)? = null

    private val configGeneration = AtomicLong(0L)

    private var socket: DatagramSocket? = null
    private var scope: CoroutineScope? = null

    private val inFlightQueries = ConcurrentHashMap<String, CompletableDeferred<ByteArray?>>()

    private val cache = object : LinkedHashMap<String, CacheEntry>(MAX_CACHE_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean {
            return size > MAX_CACHE_ENTRIES
        }
    }

    fun start(
        preset: DohPreset,
        customEndpointUrl: String? = null,
        dropQuic: Boolean = true,
        socketProtector: ((Socket) -> Boolean)? = null
    ): Int {
        stop()

        val normalizedUrl = customEndpointUrl?.trim()?.takeIf { it.isNotEmpty() }
        configGeneration.incrementAndGet()
        activeConfig = Config(preset, normalizedUrl)
        dropQuicActive = dropQuic
        activeSocketProtector = socketProtector

        val boundSocket = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))
        val localPort = boundSocket.localPort
        val proxyScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        synchronized(stateLock) {
            socket = boundSocket
            scope = proxyScope
        }

        proxyScope.launch {
            val buffer = ByteArray(MAX_UDP_PACKET_BYTES)
            while (isActive && !boundSocket.isClosed) {
                val packet = DatagramPacket(buffer, buffer.size)
                try {
                    boundSocket.receive(packet)
                } catch (_: SocketException) {
                    break
                } catch (_: IOException) {
                    continue
                }

                if (packet.length < DNS_HEADER_BYTES) {
                    continue
                }

                val queryBytes = packet.data.copyOfRange(packet.offset, packet.offset + packet.length)
                val clientAddr = packet.socketAddress
                launch {
                    handleQuery(boundSocket, queryBytes, clientAddr)
                }
            }
        }

        proxyScope.launch {
            DohResolver.prewarm(preset, normalizedUrl, socketProtector)
        }

        return localPort
    }

    fun updateConfig(preset: DohPreset, customEndpointUrl: String? = null) {
        val normalizedUrl = customEndpointUrl?.trim()?.takeIf { it.isNotEmpty() }
        configGeneration.incrementAndGet()
        activeConfig = Config(preset, normalizedUrl)
        clearCache()
    }

    fun setDropQuic(enabled: Boolean) {
        configGeneration.incrementAndGet()
        dropQuicActive = enabled
        clearCache()
    }

    fun clearCache() {
        synchronized(cacheLock) {
            cache.clear()
        }
    }

    fun stop() {
        val socketToClose: DatagramSocket?
        val scopeToCancel: CoroutineScope?

        synchronized(stateLock) {
            socketToClose = socket
            scopeToCancel = scope
            socket = null
            scope = null
        }

        runCatching { socketToClose?.close() }
        scopeToCancel?.cancel()

        activeSocketProtector = null
        configGeneration.incrementAndGet()
        inFlightQueries.values.forEach { it.complete(null) }
        inFlightQueries.clear()

        synchronized(cacheLock) {
            cache.clear()
        }
    }

    private suspend fun handleQuery(
        boundSocket: DatagramSocket,
        query: ByteArray,
        clientAddr: SocketAddress
    ) {
        val startNanos = System.nanoTime()
        val queryGen = configGeneration.get()
        val config = activeConfig
        val protector = activeSocketProtector
        val domain = parseQueryDomain(query) ?: "unknown"
        val qtype = parseQueryType(query)
        if (isDdrDiscoveryDomain(domain) || qtype == DNS_TYPE_AAAA || (dropQuicActive && qtype == DNS_TYPE_HTTPS)) {
            val noDataReply = buildNoDataDnsResponse(query)
            if (noDataReply != null) {
                sendUdpReply(boundSocket, noDataReply, clientAddr)
                return
            }
        }
        if (domain != "unknown") {
            AdBlockEngine.recordDnsQuery()
        }

        if (domain != "unknown" && AdBlockEngine.shouldBlock(domain)) {
            val blockedReply = buildBlockedDnsResponse(query)
            if (blockedReply != null) {
                sendUdpReply(boundSocket, blockedReply, clientAddr)
                AdBlockEngine.recordBlocked(domain)
                val latencyMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(0L)
                LiveDnsMonitor.record(
                    LiveDnsEntry(
                        domain = domain,
                        latencyMs = latencyMs,
                        cached = false,
                        success = true,
                        presetName = "AdBlock",
                        blocked = true
                    )
                )
                return
            }
        }

        val cacheKey = buildCacheKey(query, domain)

        if (cacheKey != null) {
            when (val lookup = getCachedResponse(cacheKey, startNanos)) {
                is CacheLookup.Fresh -> {
                    val reply = lookup.response.copyOf()
                    reply[0] = query[0]
                    reply[1] = query[1]
                    sendUdpReply(boundSocket, reply, clientAddr)
                    val latencyMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(0L)
                    LiveDnsMonitor.record(
                        LiveDnsEntry(
                            domain = domain,
                            latencyMs = latencyMs,
                            cached = true,
                            success = true,
                            presetName = config.label
                        )
                    )
                    return
                }

                is CacheLookup.Stale -> {
                    val reply = lookup.response.copyOf()
                    reply[0] = query[0]
                    reply[1] = query[1]
                    sendUdpReply(boundSocket, reply, clientAddr)
                    val latencyMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(0L)
                    LiveDnsMonitor.record(
                        LiveDnsEntry(
                            domain = domain,
                            latencyMs = latencyMs,
                            cached = true,
                            success = true,
                            presetName = config.label
                        )
                    )
                    // Arka planda sessizce yenile (single-flight).
                    triggerBackgroundRefresh(queryGen, cacheKey, query, config, protector)
                    return
                }

                CacheLookup.Miss -> Unit
            }
        }

        if (cacheKey != null) {
            val inFlightKey = "$queryGen|$cacheKey"
            val myDeferred = CompletableDeferred<ByteArray?>()
            val existing = inFlightQueries.putIfAbsent(inFlightKey, myDeferred)
            if (existing != null) {
                val coalesced = existing.await()
                val latencyMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(0L)
                if (coalesced != null && coalesced.size >= DNS_HEADER_BYTES) {
                    val reply = coalesced.copyOf()
                    reply[0] = query[0]
                    reply[1] = query[1]
                    sendUdpReply(boundSocket, reply, clientAddr)
                    LiveDnsMonitor.record(
                        LiveDnsEntry(
                            domain = domain,
                            latencyMs = latencyMs,
                            cached = true,
                            success = true,
                            presetName = config.label
                        )
                    )
                } else {
                    LiveDnsMonitor.record(
                        LiveDnsEntry(
                            domain = domain,
                            latencyMs = latencyMs,
                            cached = false,
                            success = false,
                            presetName = config.label
                        )
                    )
                }
                return
            }

            var resolvedPayload: ByteArray? = null
            var usedPresetLabel = config.label
            try {
                val resolved = resolveWithFailover(query, config, protector)
                resolvedPayload = resolved.first
                usedPresetLabel = resolved.second
                val latencyMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(0L)
                if (resolvedPayload != null && resolvedPayload.size >= DNS_HEADER_BYTES) {
                    val reply = resolvedPayload.copyOf()
                    reply[0] = query[0]
                    reply[1] = query[1]
                    if (configGeneration.get() == queryGen) {
                        putCachedResponse(cacheKey, reply, System.nanoTime())
                    }
                    sendUdpReply(boundSocket, reply, clientAddr)
                    LiveDnsMonitor.record(
                        LiveDnsEntry(
                            domain = domain,
                            latencyMs = latencyMs,
                            cached = false,
                            success = true,
                            presetName = usedPresetLabel
                        )
                    )
                } else {
                    LiveDnsMonitor.record(
                        LiveDnsEntry(
                            domain = domain,
                            latencyMs = latencyMs,
                            cached = false,
                            success = false,
                            presetName = usedPresetLabel
                        )
                    )
                }
            } finally {
                myDeferred.complete(resolvedPayload)
                inFlightQueries.remove(inFlightKey, myDeferred)
            }
            return
        }

        val (response, usedLabel) = resolveWithFailover(query, config, protector)
        val latencyMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(0L)
        if (response != null && response.size >= DNS_HEADER_BYTES) {
            val reply = response.copyOf()
            reply[0] = query[0]
            reply[1] = query[1]
            sendUdpReply(boundSocket, reply, clientAddr)
            LiveDnsMonitor.record(
                LiveDnsEntry(
                    domain = domain,
                    latencyMs = latencyMs,
                    cached = false,
                    success = true,
                    presetName = usedLabel
                )
            )
        } else {
            LiveDnsMonitor.record(
                LiveDnsEntry(
                    domain = domain,
                    latencyMs = latencyMs,
                    cached = false,
                    success = false,
                    presetName = usedLabel
                )
            )
        }
    }

    private fun triggerBackgroundRefresh(
        queryGen: Long,
        cacheKey: String,
        query: ByteArray,
        config: Config,
        socketProtector: ((Socket) -> Boolean)?
    ) {
        val proxyScope = synchronized(stateLock) { scope } ?: return
        val inFlightKey = "$queryGen|$cacheKey"
        val myDeferred = CompletableDeferred<ByteArray?>()
        if (inFlightQueries.putIfAbsent(inFlightKey, myDeferred) != null) {
            return
        }
        proxyScope.launch {
            var resolvedPayload: ByteArray? = null
            try {
                resolvedPayload = resolveWithFailover(query, config, socketProtector).first
                if (resolvedPayload != null &&
                    resolvedPayload.size >= DNS_HEADER_BYTES &&
                    configGeneration.get() == queryGen
                ) {
                    putCachedResponse(cacheKey, resolvedPayload, System.nanoTime())
                }
            } finally {
                myDeferred.complete(resolvedPayload)
                inFlightQueries.remove(inFlightKey, myDeferred)
            }
        }
    }

    private suspend fun resolveWithFailover(
        query: ByteArray,
        config: Config,
        socketProtector: ((Socket) -> Boolean)?
    ): Pair<ByteArray?, String> {
        val customUrl = config.customEndpointUrl
        val failoverPreset = fallbackPresetFor(config.preset, customUrl)

        if (failoverPreset == null) {
            val single = if (customUrl != null) {
                resolveViaCustomEndpoint(query, customUrl, socketProtector = socketProtector)
            } else {
                DohResolver.resolveWireQuery(query, config.preset, socketProtector = socketProtector)
            }.getOrNull()
            return if (single != null && single.size >= DNS_HEADER_BYTES) {
                single to config.label
            } else {
                null to config.label
            }
        }

        val secondaryLabel = "${failoverPreset.displayName} (Yedek)"
        return coroutineScope {
            val primaryDone = CompletableDeferred<ByteArray?>()
            val primary = async {
                val res = DohResolver.resolveWireQuery(
                    dnsQuery = query,
                    preset = config.preset,
                    socketProtector = socketProtector
                ).getOrNull()?.takeIf { it.size >= DNS_HEADER_BYTES }
                primaryDone.complete(res)
                res
            }

            // 600ms içinde primary dönmezse veya erken hata verirse secondary'yi paralel başlat.
            val secondary = async {
                val timer = async { delay(HEDGED_FAILOVER_DELAY_MS) }
                val earlyPrimary = select<ByteArray?> {
                    primaryDone.onAwait { it }
                    timer.onAwait { null }
                }
                timer.cancel()
                if (earlyPrimary != null) {
                    return@async null
                }
                DohResolver.resolveWireQuery(
                    dnsQuery = query,
                    preset = failoverPreset,
                    socketProtector = socketProtector
                ).getOrNull()?.takeIf { it.size >= DNS_HEADER_BYTES }
            }

            val firstResult = select<Pair<ByteArray?, String>> {
                primary.onAwait { res ->
                    if (res != null) res to config.label else (secondary.await() to secondaryLabel)
                }
                secondary.onAwait { res ->
                    if (res != null) res to secondaryLabel else (primary.await() to config.label)
                }
            }
            if (primary.isActive) primary.cancel()
            if (secondary.isActive) secondary.cancel()
            if (firstResult.first != null) firstResult else (null to config.label)
        }
    }

    private fun sendUdpReply(
        boundSocket: DatagramSocket,
        payload: ByteArray,
        clientAddr: SocketAddress
    ) {
        if (boundSocket.isClosed) return
        runCatching {
            boundSocket.send(DatagramPacket(payload, payload.size, clientAddr))
        }
    }

    private fun getCachedResponse(key: String, nowNanos: Long): CacheLookup {
        synchronized(cacheLock) {
            val entry = cache[key] ?: return CacheLookup.Miss
            if (nowNanos >= entry.hardExpiresAtNanos) {
                cache.remove(key)
                return CacheLookup.Miss
            }
            if (nowNanos < entry.softExpiresAtNanos) {
                return CacheLookup.Fresh(entry.response)
            }
            return CacheLookup.Stale(entry.response)
        }
    }

    private fun putCachedResponse(key: String, response: ByteArray, nowNanos: Long) {
        val ttlSeconds = extractMinTtlSeconds(response)
        val softExpiresAt = nowNanos + ttlSeconds * 1_000_000_000L
        val hardExpiresAt = softExpiresAt + STALE_GRACE_SECONDS * 1_000_000_000L
        synchronized(cacheLock) {
            val iterator = cache.entries.iterator()
            while (iterator.hasNext()) {
                if (nowNanos >= iterator.next().value.hardExpiresAtNanos) {
                    iterator.remove()
                }
            }
            cache[key] = CacheEntry(
                response = response.copyOf(),
                softExpiresAtNanos = softExpiresAt,
                hardExpiresAtNanos = hardExpiresAt
            )
        }
    }

    private suspend fun resolveViaCustomEndpoint(
        dnsQuery: ByteArray,
        endpointUrl: String,
        timeoutMs: Int = DOH_TIMEOUT_MS,
        socketProtector: ((Socket) -> Boolean)? = null
    ): Result<ByteArray> = DohResolver.resolveWireQuery(
        dnsQuery = dnsQuery,
        preset = DohPreset.CUSTOM,
        timeoutMs = timeoutMs,
        customEndpointUrl = endpointUrl,
        socketProtector = socketProtector
    )

    private fun buildCacheKey(wire: ByteArray, domain: String): String? {
        if (wire.size < DNS_HEADER_BYTES) return null
        val qdCount = ((wire[4].toInt() and 0xFF) shl 8) or (wire[5].toInt() and 0xFF)
        if (qdCount != 1) return null

        var offset = DNS_HEADER_BYTES
        var jumps = 0
        val visited = HashSet<Int>(4)
        while (offset < wire.size) {
            val len = wire[offset].toInt() and 0xFF
            if (len == 0) {
                offset++
                break
            }
            if ((len and 0xC0) == 0xC0) {
                if (offset + 1 >= wire.size) return null
                val ptr = ((len and 0x3F) shl 8) or (wire[offset + 1].toInt() and 0xFF)
                if (ptr < DNS_HEADER_BYTES || ptr >= wire.size || !visited.add(ptr)) return null
                if (++jumps > MAX_COMPRESSION_JUMPS) return null
                offset += 2
                // Question sonundaki QTYPE/QCLASS pointer'ın hemen arkasındadır.
                break
            }
            if ((len and 0xC0) != 0) return null
            offset += 1 + len
            if (offset > wire.size) return null
        }

        if (offset + 4 > wire.size) return null
        val qtype = ((wire[offset].toInt() and 0xFF) shl 8) or (wire[offset + 1].toInt() and 0xFF)
        val qclass = ((wire[offset + 2].toInt() and 0xFF) shl 8) or (wire[offset + 3].toInt() and 0xFF)
        val rdBit = wire[2].toInt() and 0x01
        return "${domain.lowercase()}|$qtype|$qclass|$rdBit"
    }

    companion object {
        private const val DNS_HEADER_BYTES = 12
        private const val MAX_UDP_PACKET_BYTES = 4096
        private const val MAX_CACHE_ENTRIES = 2048
        internal const val MIN_CACHE_TTL_SECONDS = 120L
        internal const val MAX_CACHE_TTL_SECONDS = 1800L
        internal const val STALE_GRACE_SECONDS = 600L
        private const val HEDGED_FAILOVER_DELAY_MS = 600L
        private const val DOH_TIMEOUT_MS = 3500
        private const val MAX_COMPRESSION_JUMPS = 16
        private const val MAX_DOMAIN_LENGTH = 255
        private const val DNS_TYPE_A = 1
        private const val DNS_TYPE_AAAA = 28
        private const val DNS_TYPE_HTTPS = 65
        private const val DNS_CLASS_IN = 1
        private const val BLOCKED_RECORD_TTL_SECONDS = 60
        private const val DDR_DISCOVERY_DOMAIN = "_dns.resolver.arpa"

        internal fun isDdrDiscoveryDomain(domain: String): Boolean {
            val normalized = domain.trim().trimEnd('.').lowercase()
            return normalized == DDR_DISCOVERY_DOMAIN ||
                normalized.endsWith(".$DDR_DISCOVERY_DOMAIN")
        }

        internal fun fallbackPresetFor(preset: DohPreset, customEndpointUrl: String? = null): DohPreset? {
            if (!customEndpointUrl.isNullOrBlank()) return null
            return when (preset) {
                DohPreset.CLOUDFLARE -> DohPreset.GOOGLE
                DohPreset.GOOGLE -> DohPreset.CLOUDFLARE
                else -> null
            }
        }

        /**
         * DNS yanıtındaki Answer RR kayıtlarının en küçük TTL değerini çıkarır
         * ve [MIN_CACHE_TTL_SECONDS]..[MAX_CACHE_TTL_SECONDS] aralığına sıkıştırır.
         */
        internal fun extractMinTtlSeconds(wire: ByteArray): Long {
            if (wire.size < DNS_HEADER_BYTES) return MIN_CACHE_TTL_SECONDS
            val qdCount = ((wire[4].toInt() and 0xFF) shl 8) or (wire[5].toInt() and 0xFF)
            val anCount = ((wire[6].toInt() and 0xFF) shl 8) or (wire[7].toInt() and 0xFF)
            if (anCount <= 0) return MIN_CACHE_TTL_SECONDS

            var offset = DNS_HEADER_BYTES
            repeat(qdCount) {
                offset = skipWireName(wire, offset) ?: return MIN_CACHE_TTL_SECONDS
                if (offset + 4 > wire.size) return MIN_CACHE_TTL_SECONDS
                offset += 4
            }

            var minTtl = Long.MAX_VALUE
            repeat(anCount) {
                offset = skipWireName(wire, offset) ?: return@repeat
                if (offset + 10 > wire.size) return if (minTtl == Long.MAX_VALUE) MIN_CACHE_TTL_SECONDS else minTtl.coerceIn(MIN_CACHE_TTL_SECONDS, MAX_CACHE_TTL_SECONDS)
                val ttl = ((wire[offset + 4].toLong() and 0xFF) shl 24) or
                    ((wire[offset + 5].toLong() and 0xFF) shl 16) or
                    ((wire[offset + 6].toLong() and 0xFF) shl 8) or
                    (wire[offset + 7].toLong() and 0xFF)
                val rdLength = ((wire[offset + 8].toInt() and 0xFF) shl 8) or (wire[offset + 9].toInt() and 0xFF)
                offset += 10 + rdLength
                if (offset > wire.size) return if (minTtl == Long.MAX_VALUE) MIN_CACHE_TTL_SECONDS else minTtl.coerceIn(MIN_CACHE_TTL_SECONDS, MAX_CACHE_TTL_SECONDS)
                if (ttl in 1L..0x7FFFFFFFL && ttl < minTtl) {
                    minTtl = ttl
                }
            }
            return if (minTtl == Long.MAX_VALUE) {
                MIN_CACHE_TTL_SECONDS
            } else {
                minTtl.coerceIn(MIN_CACHE_TTL_SECONDS, MAX_CACHE_TTL_SECONDS)
            }
        }

        private fun skipWireName(wire: ByteArray, startOffset: Int): Int? {
            var offset = startOffset
            var jumps = 0
            while (offset < wire.size) {
                val len = wire[offset].toInt() and 0xFF
                if (len == 0) {
                    return offset + 1
                }
                if ((len and 0xC0) == 0xC0) {
                    if (offset + 1 >= wire.size || ++jumps > MAX_COMPRESSION_JUMPS) return null
                    return offset + 2
                }
                if ((len and 0xC0) != 0) return null
                offset += 1 + len
            }
            return null
        }

        private fun findQuestionTypeOffset(query: ByteArray): Int? {
            if (query.size < DNS_HEADER_BYTES) return null
            val qdCount = ((query[4].toInt() and 0xFF) shl 8) or (query[5].toInt() and 0xFF)
            if (qdCount != 1) return null

            var offset = DNS_HEADER_BYTES
            var jumps = 0
            while (offset < query.size) {
                val len = query[offset].toInt() and 0xFF
                if (len == 0) {
                    offset++
                    break
                }
                if ((len and 0xC0) == 0xC0) {
                    if (offset + 1 >= query.size) return null
                    offset += 2
                    if (++jumps > MAX_COMPRESSION_JUMPS) return null
                    break
                }
                if ((len and 0xC0) != 0) return null
                offset += 1 + len
                if (offset > query.size) return null
            }

            if (offset + 4 > query.size) return null
            return offset
        }

        /**
         * Tek sorulu DNS wire paketinden ilk sorunun QTYPE değerini sınır kontrollü olarak çıkarır.
         */
        internal fun parseQueryType(query: ByteArray): Int? {
            val offset = findQuestionTypeOffset(query) ?: return null
            return ((query[offset].toInt() and 0xFF) shl 8) or (query[offset + 1].toInt() and 0xFF)
        }

        /**
         * IPv6 (AAAA) veya HTTP/3 QUIC (HTTPS) ipucu sorgularını 0 ms'de NOERROR (NODATA) ile yanıtlar.
         */
        internal fun buildNoDataDnsResponse(query: ByteArray): ByteArray? {
            val offset = findQuestionTypeOffset(query) ?: return null
            val questionEndOffset = offset + 4
            val rdBit = query[2].toInt() and 0x01
            val baos = ByteArrayOutputStream(questionEndOffset)
            val dos = DataOutputStream(baos)

            dos.writeByte(query[0].toInt() and 0xFF)
            dos.writeByte(query[1].toInt() and 0xFF)
            dos.writeByte(0x80 or rdBit)
            dos.writeByte(0x80)
            dos.writeShort(1) // QDCOUNT
            dos.writeShort(0) // ANCOUNT
            dos.writeShort(0) // NSCOUNT
            dos.writeShort(0) // ARCOUNT
            dos.write(query, DNS_HEADER_BYTES, questionEndOffset - DNS_HEADER_BYTES)
            dos.flush()
            return baos.toByteArray()
        }

        /**
         * Reklam engelleyici tarafından engellenen alan adı için RFC 1035 uyumlu yerel DNS yanıtı oluşturur.
         * A sorgularına `0.0.0.0`, AAAA sorgularına `::` ve diğer tiplere `NXDOMAIN (RCODE=3)` döner.
         */
        internal fun buildBlockedDnsResponse(query: ByteArray): ByteArray? {
            val offset = findQuestionTypeOffset(query) ?: return null
            val questionEndOffset = offset + 4
            val qtype = ((query[offset].toInt() and 0xFF) shl 8) or (query[offset + 1].toInt() and 0xFF)
            val qclass = ((query[offset + 2].toInt() and 0xFF) shl 8) or (query[offset + 3].toInt() and 0xFF)

            val rdBit = query[2].toInt() and 0x01
            val baos = ByteArrayOutputStream(questionEndOffset + 32)
            val dos = DataOutputStream(baos)

            // Transaction ID
            dos.writeByte(query[0].toInt() and 0xFF)
            dos.writeByte(query[1].toInt() and 0xFF)

            val hasNullIpAnswer = qclass == DNS_CLASS_IN && (qtype == DNS_TYPE_A || qtype == DNS_TYPE_AAAA)
            // QR=1 (Response), RD korunur; RA=1, A/AAAA dışı tiplerde RCODE=3 (NXDOMAIN)
            dos.writeByte(0x80 or rdBit)
            dos.writeByte(if (hasNullIpAnswer) 0x80 else 0x83)

            dos.writeShort(1) // QDCOUNT
            dos.writeShort(if (hasNullIpAnswer) 1 else 0) // ANCOUNT
            dos.writeShort(0) // NSCOUNT
            dos.writeShort(0) // ARCOUNT

            // Orijinal Question bölümünü kopyala
            dos.write(query, DNS_HEADER_BYTES, questionEndOffset - DNS_HEADER_BYTES)

            if (hasNullIpAnswer) {
                dos.writeShort(0xC00C) // Question QNAME işaretçisi (offset 12)
                dos.writeShort(qtype)
                dos.writeShort(DNS_CLASS_IN)
                dos.writeInt(BLOCKED_RECORD_TTL_SECONDS)
                if (qtype == DNS_TYPE_A) {
                    dos.writeShort(4)
                    dos.write(byteArrayOf(0, 0, 0, 0))
                } else {
                    dos.writeShort(16)
                    dos.write(ByteArray(16))
                }
            }

            dos.flush()
            return baos.toByteArray()
        }

        /**
         * DNS wire formatındaki ilk sorudan sorgulanan alan adını sınır kontrollü ve
         * sıkıştırma işaretçisi (compression pointer) döngü korumalı olarak çıkarır.
         */
        fun parseQueryDomain(wire: ByteArray): String? {
            if (wire.size < DNS_HEADER_BYTES) return null
            val qdCount = ((wire[4].toInt() and 0xFF) shl 8) or (wire[5].toInt() and 0xFF)
            if (qdCount <= 0) return null

            val labels = ArrayList<String>(4)
            val visitedPointers = HashSet<Int>(4)
            var offset = DNS_HEADER_BYTES
            var jumps = 0
            var totalLength = 0

            while (offset < wire.size) {
                val len = wire[offset].toInt() and 0xFF
                if (len == 0) {
                    break
                }
                if ((len and 0xC0) == 0xC0) {
                    if (offset + 1 >= wire.size) return null
                    val pointer = ((len and 0x3F) shl 8) or (wire[offset + 1].toInt() and 0xFF)
                    if (pointer < DNS_HEADER_BYTES || pointer >= wire.size) return null
                    if (!visitedPointers.add(pointer)) return null
                    if (++jumps > MAX_COMPRESSION_JUMPS) return null
                    offset = pointer
                    continue
                }
                if ((len and 0xC0) != 0) {
                    return null
                }

                offset++
                if (offset + len > wire.size) return null
                totalLength += len + 1
                if (totalLength > MAX_DOMAIN_LENGTH) return null

                val label = String(wire, offset, len, Charsets.US_ASCII)
                labels.add(label)
                offset += len
            }

            if (labels.isEmpty()) return null
            return labels.joinToString(".")
        }
    }
}
