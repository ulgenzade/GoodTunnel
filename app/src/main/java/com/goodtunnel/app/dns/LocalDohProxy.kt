package com.goodtunnel.app.dns

import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.SocketAddress
import java.net.SocketException
import java.net.URL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Canlı DNS monitörü için RAM üzerinde tutulan tekil DNS çözümleme kaydı.
 */
data class LiveDnsEntry(
    val domain: String,
    val latencyMs: Long,
    val cached: Boolean,
    val success: Boolean,
    val presetName: String,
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
        val expiresAtNanos: Long
    )

    private val stateLock = Any()
    private val cacheLock = Any()

    @Volatile
    private var activeConfig: Config = Config(DohPreset.CLOUDFLARE, null)

    private var socket: DatagramSocket? = null
    private var scope: CoroutineScope? = null

    private val cache = object : LinkedHashMap<String, CacheEntry>(MAX_CACHE_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean {
            return size > MAX_CACHE_ENTRIES
        }
    }

    fun start(preset: DohPreset, customEndpointUrl: String? = null): Int {
        stop()

        val normalizedUrl = customEndpointUrl?.trim()?.takeIf { it.isNotEmpty() }
        activeConfig = Config(preset, normalizedUrl)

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

        return localPort
    }

    fun updateConfig(preset: DohPreset, customEndpointUrl: String? = null) {
        val normalizedUrl = customEndpointUrl?.trim()?.takeIf { it.isNotEmpty() }
        activeConfig = Config(preset, normalizedUrl)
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
        val config = activeConfig
        val domain = parseQueryDomain(query) ?: "unknown"
        val cacheKey = buildCacheKey(query, domain)

        if (cacheKey != null) {
            val cachedBytes = getCachedResponse(cacheKey, startNanos)
            if (cachedBytes != null && cachedBytes.size >= DNS_HEADER_BYTES) {
                val reply = cachedBytes.copyOf()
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
        }

        val customUrl = config.customEndpointUrl
        val result = if (customUrl != null) {
            resolveViaCustomEndpoint(query, customUrl)
        } else {
            DohResolver.resolveWireQuery(query, config.preset)
        }

        val latencyMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(0L)
        val response = result.getOrNull()
        if (response != null && response.size >= DNS_HEADER_BYTES) {
            val reply = response.copyOf()
            reply[0] = query[0]
            reply[1] = query[1]

            if (cacheKey != null) {
                putCachedResponse(cacheKey, reply, System.nanoTime())
            }

            sendUdpReply(boundSocket, reply, clientAddr)
            LiveDnsMonitor.record(
                LiveDnsEntry(
                    domain = domain,
                    latencyMs = latencyMs,
                    cached = false,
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

    private fun getCachedResponse(key: String, nowNanos: Long): ByteArray? {
        synchronized(cacheLock) {
            val entry = cache[key] ?: return null
            if (nowNanos >= entry.expiresAtNanos) {
                cache.remove(key)
                return null
            }
            return entry.response
        }
    }

    private fun putCachedResponse(key: String, response: ByteArray, nowNanos: Long) {
        synchronized(cacheLock) {
            val iterator = cache.entries.iterator()
            while (iterator.hasNext()) {
                if (nowNanos >= iterator.next().value.expiresAtNanos) {
                    iterator.remove()
                }
            }
            cache[key] = CacheEntry(
                response = response.copyOf(),
                expiresAtNanos = nowNanos + CACHE_TTL_NANOS
            )
        }
    }

    private suspend fun resolveViaCustomEndpoint(
        dnsQuery: ByteArray,
        endpointUrl: String,
        timeoutMs: Int = DOH_TIMEOUT_MS
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            require(dnsQuery.size in DNS_HEADER_BYTES..MAX_DOH_WIRE_BYTES) {
                "Geçersiz DNS sorgu boyutu"
            }
            val parsedUrl = URL(endpointUrl)
            require(parsedUrl.protocol.equals("https", ignoreCase = true)) {
                "Yalnızca HTTPS DoH uç noktaları desteklenir"
            }
            val connection = (parsedUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                doOutput = true
                useCaches = false
                setRequestProperty("Content-Type", "application/dns-message")
                setRequestProperty("Accept", "application/dns-message")
            }
            try {
                connection.outputStream.use { out ->
                    out.write(dnsQuery)
                    out.flush()
                }
                val code = connection.responseCode
                if (code !in 200..299) {
                    error("DoH HTTP hatası: $code")
                }
                val responseBytes = connection.inputStream.use { input ->
                    DohResolver.readBoundedBytes(input, MAX_DOH_WIRE_BYTES)
                }
                if (responseBytes.size !in DNS_HEADER_BYTES..MAX_DOH_WIRE_BYTES) {
                    error("Geçersiz DoH yanıt boyutu: ${responseBytes.size}")
                }
                responseBytes
            } finally {
                connection.disconnect()
            }
        }
    }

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
        private const val MAX_DOH_WIRE_BYTES = 65535
        private const val MAX_CACHE_ENTRIES = 256
        private const val CACHE_TTL_NANOS = 60_000_000_000L
        private const val DOH_TIMEOUT_MS = 3500
        private const val MAX_COMPRESSION_JUMPS = 16
        private const val MAX_DOMAIN_LENGTH = 255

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
