package com.goodtunnel.app.diagnostics

import com.goodtunnel.app.dns.DohPreset
import com.goodtunnel.app.dns.DohResolver
import java.io.BufferedInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

enum class SpeedTestPhase {
    IDLE,
    PING,
    DOWNLOAD,
    UPLOAD,
    COMPLETED,
    ERROR
}

enum class SpeedTestProvider(val id: String, val displayName: String) {
    CLOUDFLARE("cloudflare", "Cloudflare"),
    OOKLA("ookla", "Ookla"),
    LIBRESPEED("librespeed", "LibreSpeed");

    companion object {
        fun fromId(id: String?): SpeedTestProvider =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: CLOUDFLARE
    }
}

data class SpeedTestServer(
    val id: String,
    val provider: SpeedTestProvider,
    val name: String,
    val location: String,
    val host: String,
    val port: Int = 443,
    val useTls: Boolean = true,
    val pingPath: String,
    val downloadPath: String,
    val uploadPath: String
)

data class SpeedTestResult(
    val phase: SpeedTestPhase = SpeedTestPhase.IDLE,
    val progress: Float = 0f,
    val pingMs: Long? = null,
    val jitterMs: Long? = null,
    val downloadMbps: Double? = null,
    val uploadMbps: Double? = null,
    val viaTunnel: Boolean = false,
    val provider: SpeedTestProvider = SpeedTestProvider.CLOUDFLARE,
    val serverLabel: String = "",
    val errorMessage: String? = null
)

object SpeedTestEngine {
    const val SPEEDTEST_HOST = "speed.cloudflare.com"
    const val SPEEDTEST_PORT = 443

    private const val LIBRESPEED_SERVERS_URL =
        "https://librespeed.org/backend-servers/servers.php"

    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    private const val PING_COUNT = 6
    private const val DOWNLOAD_STREAMS = 6
    private const val UPLOAD_STREAMS = 4
    private const val DOWNLOAD_REQUEST_BYTES = 52_428_800L // 50 MB
    private const val UPLOAD_REQUEST_BYTES = 25_000_000L // 25 MB
    private const val IO_BUFFER_BYTES = 64 * 1024
    private const val UPLOAD_SEND_BUFFER_BYTES = 256 * 1024
    private const val DOWNLOAD_DURATION_MS = 7_000L
    private const val WARMUP_MS = 800L
    private const val UPLOAD_DURATION_MS = 6_000L
    private const val UPLOAD_WARMUP_MS = 600L
    private const val REPORT_INTERVAL_MS = 150L
    private const val SOCKET_TIMEOUT_MS = 8000
    private const val COLO_PROBE_TIMEOUT_MS = 3000
    private const val DOH_TIMEOUT_MS = 2500

    private val CLOUDFLARE_COLO_CITIES = mapOf(
        "IST" to "İstanbul",
        "ADB" to "İzmir",
        "ESB" to "Ankara",
        "AMS" to "Amsterdam",
        "FRA" to "Frankfurt",
        "SOF" to "Sofya",
        "VIE" to "Viyana",
        "OTP" to "Bükreş",
        "ATH" to "Atina",
        "LHR" to "Londra",
        "CDG" to "Paris",
        "MXP" to "Milano",
        "MIL" to "Milano",
        "MUC" to "Münih",
        "ZRH" to "Zürih",
        "WAW" to "Varşova",
        "BUD" to "Budapeşte",
        "PRG" to "Prag",
        "HEL" to "Helsinki",
        "ARN" to "Stockholm",
        "DXB" to "Dubai",
        "TLV" to "Tel Aviv",
        "MAD" to "Madrid",
        "BCN" to "Barselona",
        "FCO" to "Roma",
        "BRU" to "Brüksel",
        "CPH" to "Kopenhag",
        "OSL" to "Oslo",
        "DUB" to "Dublin",
        "IAD" to "Ashburn",
        "EWR" to "Newark",
        "LAX" to "Los Angeles",
        "SJC" to "San Jose",
        "SIN" to "Singapur",
        "NRT" to "Tokyo"
    )

    internal fun formatCloudflareColoLabel(colo: String?): String {
        val code = colo?.trim()?.uppercase()?.takeIf { it.length in 2..4 && it.all { ch -> ch in 'A'..'Z' } }
            ?: return "Cloudflare Edge"
        val city = CLOUDFLARE_COLO_CITIES[code]
        return if (city != null) {
            "$city • Cloudflare ($code)"
        } else {
            "Cloudflare Edge ($code)"
        }
    }

    internal fun formatServerLabel(server: SpeedTestServer): String {
        val loc = server.location.trim()
        val name = server.name.trim()
        return if (loc.isNotEmpty() && !loc.equals(name, ignoreCase = true)) {
            "$loc • $name"
        } else {
            name.ifEmpty { server.host }
        }
    }

    val CLOUDFLARE_EDGE_SERVER = SpeedTestServer(
        id = "cf-edge",
        provider = SpeedTestProvider.CLOUDFLARE,
        name = "Cloudflare Edge",
        location = "Otomatik Anycast",
        host = SPEEDTEST_HOST,
        port = SPEEDTEST_PORT,
        useTls = true,
        pingPath = "/__down?bytes=0",
        downloadPath = "/__down?bytes=$DOWNLOAD_REQUEST_BYTES",
        uploadPath = "/__up"
    )

    private val LIBRESPEED_FALLBACK_SERVERS = listOf(
        SpeedTestServer(
            id = "ls-de3",
            provider = SpeedTestProvider.LIBRESPEED,
            name = "LibreSpeed Falkenstein",
            location = "Almanya",
            host = "de3.backend.librespeed.org",
            port = 443,
            useTls = true,
            pingPath = "/backend/empty.php",
            downloadPath = "/backend/garbage.php?ckSize=25",
            uploadPath = "/backend/empty.php"
        ),
        SpeedTestServer(
            id = "ls-nl3",
            provider = SpeedTestProvider.LIBRESPEED,
            name = "LibreSpeed Amsterdam",
            location = "Hollanda",
            host = "nl3.backend.librespeed.org",
            port = 443,
            useTls = true,
            pingPath = "/backend/empty.php",
            downloadPath = "/backend/garbage.php?ckSize=25",
            uploadPath = "/backend/empty.php"
        ),
        SpeedTestServer(
            id = "ls-fi1",
            provider = SpeedTestProvider.LIBRESPEED,
            name = "LibreSpeed Helsinki",
            location = "Finlandiya",
            host = "fi1.backend.librespeed.org",
            port = 443,
            useTls = true,
            pingPath = "/backend/empty.php",
            downloadPath = "/backend/garbage.php?ckSize=25",
            uploadPath = "/backend/empty.php"
        )
    )

    fun calculateMbps(bytes: Long, elapsedNanos: Long): Double {
        if (elapsedNanos <= 0L || bytes <= 0L) return 0.0
        return (bytes * 8.0) / (elapsedNanos / 1_000_000_000.0) / 1_000_000.0
    }

    fun calculateJitterMs(samples: List<Long>): Long {
        if (samples.size < 2) return 0L
        var diffSum = 0L
        for (i in 1 until samples.size) {
            diffSum += abs(samples[i] - samples[i - 1])
        }
        return diffSum / (samples.size - 1)
    }

    internal fun buildOoklaServersUrl(limit: Int = 15, searchQuery: String? = null): String {
        val base = "https://www.speedtest.net/api/js/servers?engine=js&https_functional=true&limit=${limit.coerceIn(1, 50)}"
        val trimmed = searchQuery?.trim().orEmpty()
        if (trimmed.isEmpty()) return base
        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        return "$base&search=$encoded"
    }

    suspend fun fetchServers(
        provider: SpeedTestProvider,
        socksProxyPort: Int? = null,
        searchQuery: String? = null
    ): List<SpeedTestServer> = withContext(Dispatchers.IO) {
        when (provider) {
            SpeedTestProvider.CLOUDFLARE -> {
                val colo = runCatching { probeCloudflareColo(socksProxyPort) }.getOrNull()
                if (colo != null) {
                    val city = CLOUDFLARE_COLO_CITIES[colo]
                    listOf(
                        CLOUDFLARE_EDGE_SERVER.copy(
                            name = "Cloudflare ($colo)",
                            location = city ?: "Anycast Edge"
                        )
                    )
                } else {
                    listOf(CLOUDFLARE_EDGE_SERVER)
                }
            }
            SpeedTestProvider.OOKLA -> {
                val trimmedQuery = searchQuery?.trim().orEmpty()
                if (trimmedQuery.isNotEmpty()) {
                    runCatching {
                        val jsonText = fetchHttpsJsonText(
                            buildOoklaServersUrl(limit = 25, searchQuery = trimmedQuery),
                            socksProxyPort
                        )
                        parseOoklaServersJson(jsonText)
                    }.getOrDefault(emptyList())
                } else {
                    coroutineScope {
                        val nearbyDeferred = async {
                            runCatching {
                                parseOoklaServersJson(
                                    fetchHttpsJsonText(buildOoklaServersUrl(limit = 12), socksProxyPort)
                                )
                            }.getOrDefault(emptyList())
                        }
                        val istanbulDeferred = async {
                            runCatching {
                                parseOoklaServersJson(
                                    fetchHttpsJsonText(buildOoklaServersUrl(limit = 8, searchQuery = "Istanbul"), socksProxyPort)
                                )
                            }.getOrDefault(emptyList())
                        }
                        val ankaraDeferred = async {
                            runCatching {
                                parseOoklaServersJson(
                                    fetchHttpsJsonText(buildOoklaServersUrl(limit = 5, searchQuery = "Ankara"), socksProxyPort)
                                )
                            }.getOrDefault(emptyList())
                        }
                        val izmirDeferred = async {
                            runCatching {
                                parseOoklaServersJson(
                                    fetchHttpsJsonText(buildOoklaServersUrl(limit = 5, searchQuery = "Izmir"), socksProxyPort)
                                )
                            }.getOrDefault(emptyList())
                        }

                        val merged = LinkedHashMap<String, SpeedTestServer>()
                        listOf(
                            nearbyDeferred.await(),
                            istanbulDeferred.await(),
                            ankaraDeferred.await(),
                            izmirDeferred.await()
                        ).forEach { batch ->
                            batch.forEach { server ->
                                merged.putIfAbsent(server.id, server)
                            }
                        }
                        merged.values.toList()
                    }
                }
            }
            SpeedTestProvider.LIBRESPEED -> runCatching {
                val jsonText = fetchHttpsJsonText(LIBRESPEED_SERVERS_URL, socksProxyPort)
                parseLibreSpeedServersJson(jsonText).ifEmpty { LIBRESPEED_FALLBACK_SERVERS }
            }.getOrDefault(LIBRESPEED_FALLBACK_SERVERS)
        }
    }

    private suspend fun probeCloudflareColo(socksProxyPort: Int?): String? {
        val resolvedIp = resolveIpv4Address(SPEEDTEST_HOST)
        val socket = openTlsSocket(SPEEDTEST_HOST, SPEEDTEST_PORT, resolvedIp, socksProxyPort, COLO_PROBE_TIMEOUT_MS)
        return try {
            val request = buildString {
                append("GET /__down?bytes=0 HTTP/1.1\r\n")
                append("Host: ").append(SPEEDTEST_HOST).append("\r\n")
                append("User-Agent: ").append(USER_AGENT).append("\r\n")
                append("Connection: close\r\n\r\n")
            }.toByteArray(Charsets.US_ASCII)
            val out = socket.getOutputStream()
            out.write(request)
            out.flush()

            val input = BufferedInputStream(socket.getInputStream(), 4096)
            val statusLine = readLineCrlf(input) ?: return null
            validateHttpStatus(statusLine)

            var coloHeader: String? = null
            var cfRayHeader: String? = null
            while (true) {
                val line = readLineCrlf(input) ?: break
                if (line.isEmpty()) break
                val idx = line.indexOf(':')
                if (idx > 0) {
                    val key = line.substring(0, idx).trim()
                    val value = line.substring(idx + 1).trim()
                    if (key.equals("colo", ignoreCase = true)) {
                        coloHeader = value
                    } else if (key.equals("cf-ray", ignoreCase = true)) {
                        cfRayHeader = value
                    }
                }
            }
            extractCloudflareColo(coloHeader, cfRayHeader)
        } finally {
            runCatching { socket.close() }
        }
    }

    internal fun extractCloudflareColo(coloHeader: String?, cfRayHeader: String?): String? {
        val direct = coloHeader?.trim()?.uppercase()
            ?.takeIf { it.length in 2..4 && it.all { ch -> ch in 'A'..'Z' } }
        if (direct != null) return direct
        val fromRay = cfRayHeader?.substringAfterLast('-', "")?.trim()?.uppercase()
            ?.takeIf { it.length in 2..4 && it.all { ch -> ch in 'A'..'Z' } }
        return fromRay
    }

    private suspend fun fetchHttpsJsonText(
        urlStr: String,
        socksProxyPort: Int?,
        redirectsLeft: Int = 2
    ): String {
        val uri = URI(urlStr)
        val host = uri.host ?: throw IOException("Geçersiz sunucu adresi")
        val port = if (uri.port > 0) uri.port else 443
        val path = buildString {
            append(uri.rawPath?.takeIf { it.isNotBlank() } ?: "/")
            uri.rawQuery?.let { append('?').append(it) }
        }
        val resolvedIp = resolveIpv4Address(host)
        val socket = openTlsSocket(host, port, resolvedIp, socksProxyPort, SOCKET_TIMEOUT_MS)
        var redirectLocation: String? = null
        try {
            val request = buildString {
                append("GET ").append(path).append(" HTTP/1.1\r\n")
                append("Host: ").append(formatHostHeader(host, port)).append("\r\n")
                append("User-Agent: ").append(USER_AGENT).append("\r\n")
                append("Accept: application/json, */*;q=0.8\r\n")
                append("Accept-Encoding: identity\r\n")
                append("Connection: close\r\n\r\n")
            }.toByteArray(Charsets.US_ASCII)
            val out = socket.getOutputStream()
            out.write(request)
            out.flush()

            val input = BufferedInputStream(socket.getInputStream(), 16 * 1024)
            val statusLine = readLineCrlf(input) ?: throw EOFException("Yanıt alınamadı")
            val statusCode = statusLine.split(' ').getOrNull(1)?.toIntOrNull()

            var contentLength = -1L
            var isChunked = false
            var locationHeader: String? = null
            while (true) {
                val line = readLineCrlf(input) ?: break
                if (line.isEmpty()) break
                val idx = line.indexOf(':')
                if (idx > 0) {
                    val key = line.substring(0, idx).trim()
                    val value = line.substring(idx + 1).trim()
                    if (key.equals("Content-Length", ignoreCase = true)) {
                        contentLength = value.toLongOrNull() ?: -1L
                    } else if (key.equals("Transfer-Encoding", ignoreCase = true) &&
                        value.contains("chunked", ignoreCase = true)
                    ) {
                        isChunked = true
                    } else if (key.equals("Location", ignoreCase = true)) {
                        locationHeader = value
                    }
                }
            }

            if (statusCode in listOf(301, 302, 303, 307, 308) &&
                !locationHeader.isNullOrBlank() &&
                redirectsLeft > 0
            ) {
                redirectLocation = URI(urlStr).resolve(locationHeader).toString()
            } else {
                validateHttpStatus(statusLine)
                val bytes = if (isChunked) {
                    readChunkedBodyBytes(input, 512 * 1024)
                } else if (contentLength >= 0L) {
                    readFixedBytes(input, contentLength.coerceAtMost(512 * 1024L).toInt())
                } else {
                    readUntilEofBytes(input, 512 * 1024)
                }
                return bytes.toString(Charsets.UTF_8)
            }
        } finally {
            runCatching { socket.close() }
        }
        val nextUrl = redirectLocation ?: throw IOException("Geçersiz yönlendirme")
        return fetchHttpsJsonText(nextUrl, socksProxyPort, redirectsLeft - 1)
    }

    private fun readChunkedBodyBytes(input: InputStream, maxBytes: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (out.size() < maxBytes) {
            val sizeLine = readLineCrlf(input) ?: break
            val chunkSize = sizeLine.substringBefore(';').trim().toIntOrNull(16) ?: break
            if (chunkSize == 0) break
            var remaining = chunkSize
            while (remaining > 0) {
                val read = input.read(buf, 0, minOf(remaining, buf.size))
                if (read <= 0) break
                val allow = minOf(read, maxBytes - out.size())
                if (allow > 0) out.write(buf, 0, allow)
                remaining -= read
            }
            readLineCrlf(input)
        }
        return out.toByteArray()
    }

    private fun readFixedBytes(input: InputStream, len: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream(len)
        val buf = ByteArray(4096)
        var remaining = len
        while (remaining > 0) {
            val read = input.read(buf, 0, minOf(remaining, buf.size))
            if (read <= 0) break
            out.write(buf, 0, read)
            remaining -= read
        }
        return out.toByteArray()
    }

    private fun readUntilEofBytes(input: InputStream, maxBytes: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (out.size() < maxBytes) {
            val read = input.read(buf, 0, minOf(buf.size, maxBytes - out.size()))
            if (read <= 0) break
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    internal fun parseOoklaServersJson(jsonText: String): List<SpeedTestServer> {
        val arr = Json.parseToJsonElement(jsonText).jsonArray
        val servers = ArrayList<SpeedTestServer>(arr.size)
        for (element in arr) {
            val obj = element.jsonObject
            val httpsEl = obj["https_functional"] as? JsonPrimitive
            val hasHttps = if (httpsEl != null) {
                httpsEl.booleanOrNull
                    ?: httpsEl.intOrNull?.let { it != 0 }
                    ?: httpsEl.contentOrNull?.trim()?.let { it != "0" && !it.equals("false", ignoreCase = true) }
                    ?: false
            } else {
                true
            }
            if (!hasHttps) continue

            val urlStr = (obj["url"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val urlUri = if (urlStr.isNotEmpty()) runCatching { URI(urlStr) }.getOrNull() else null
            val hostField = (obj["host"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val (host, port) = if (hostField.isNotEmpty()) {
                val cleanHost = hostField.substringBefore('/').substringBefore(':').trim()
                val parsedPort = hostField.substringBefore('/').substringAfter(':', "").toIntOrNull()
                    ?: urlUri?.port?.takeIf { it > 0 }
                    ?: 8080
                cleanHost to parsedPort
            } else {
                val uriHost = urlUri?.host?.trim().orEmpty()
                val uriPort = urlUri?.port?.takeIf { it > 0 } ?: 8080
                uriHost to uriPort
            }
            if (host.isEmpty()) continue

            val id = (obj["id"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty().ifBlank { "$host:$port" }
            val sponsor = (obj["sponsor"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val city = (obj["name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val country = (obj["country"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val displayName = sponsor.ifBlank { city.ifBlank { host } }
            val location = city.ifBlank { country.ifBlank { host } }
            servers.add(
                SpeedTestServer(
                    id = "ookla-$id",
                    provider = SpeedTestProvider.OOKLA,
                    name = displayName,
                    location = location,
                    host = host,
                    port = port,
                    useTls = true,
                    pingPath = "/hello",
                    downloadPath = "/download?size=25000000",
                    uploadPath = "/upload"
                )
            )
        }
        return servers
    }

    internal fun parseLibreSpeedServersJson(jsonText: String): List<SpeedTestServer> {
        val arr = Json.parseToJsonElement(jsonText).jsonArray
        val servers = ArrayList<SpeedTestServer>(arr.size)
        for (element in arr) {
            val obj = element.jsonObject
            val serverUrl = (obj["server"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            if (serverUrl.isEmpty()) continue
            val normalizedUrl = if (serverUrl.startsWith("//")) "https:$serverUrl" else serverUrl
            val uri = runCatching { URI(normalizedUrl) }.getOrNull() ?: continue
            if (!uri.scheme.equals("https", ignoreCase = true)) continue
            val host = uri.host ?: continue
            val port = if (uri.port > 0) uri.port else 443
            val basePath = (uri.rawPath ?: "").trimEnd('/')
            val pingRel = (obj["pingURL"] as? JsonPrimitive)?.contentOrNull?.ifBlank { null }?.trimStart('/')
                ?: "backend/empty.php"
            val dlRel = (obj["dlURL"] as? JsonPrimitive)?.contentOrNull?.ifBlank { null }?.trimStart('/')
                ?: "backend/garbage.php"
            val ulRel = (obj["ulURL"] as? JsonPrimitive)?.contentOrNull?.ifBlank { null }?.trimStart('/')
                ?: "backend/empty.php"
            val dlWithSize = if (dlRel.contains('?')) dlRel else "$dlRel?ckSize=25"
            val name = (obj["name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty().ifBlank { host }
            val id = (obj["id"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty().ifBlank { host }
            servers.add(
                SpeedTestServer(
                    id = "ls-$id",
                    provider = SpeedTestProvider.LIBRESPEED,
                    name = name.substringBefore('(').trim().ifBlank { name },
                    location = name.substringAfter('(', "").substringBefore(')').trim().ifBlank { host },
                    host = host,
                    port = port,
                    useTls = true,
                    pingPath = "$basePath/$pingRel",
                    downloadPath = "$basePath/$dlWithSize",
                    uploadPath = "$basePath/$ulRel"
                )
            )
            if (servers.size >= 15) break
        }
        return servers
    }

    suspend fun runSpeedTest(
        socksProxyPort: Int? = null,
        provider: SpeedTestProvider = SpeedTestProvider.CLOUDFLARE,
        selectedServer: SpeedTestServer? = null,
        onUpdate: (SpeedTestResult) -> Unit = {}
    ): SpeedTestResult = withContext(Dispatchers.IO) {
        val viaTunnel = socksProxyPort != null
        val initialServerLabel = selectedServer?.let(::formatServerLabel)
            ?: when (provider) {
                SpeedTestProvider.CLOUDFLARE -> "Cloudflare Edge (Konum algılanıyor…)"
                SpeedTestProvider.OOKLA -> "Ookla (En yakın sunucu aranıyor…)"
                SpeedTestProvider.LIBRESPEED -> "LibreSpeed (En yakın sunucu aranıyor…)"
            }
        var latestResult = SpeedTestResult(
            phase = SpeedTestPhase.PING,
            progress = 0.03f,
            viaTunnel = viaTunnel,
            provider = provider,
            serverLabel = initialServerLabel
        )
        val activeSockets = ConcurrentLinkedQueue<Socket>()
        val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                closeAllSockets(activeSockets)
            }
        }

        try {
            onUpdate(latestResult)
            currentCoroutineContext().ensureActive()

            val server = selectedServer ?: if (provider == SpeedTestProvider.CLOUDFLARE) {
                CLOUDFLARE_EDGE_SERVER
            } else {
                val list = fetchServers(provider, socksProxyPort)
                list.firstOrNull() ?: throw IOException("${provider.displayName} sunucu listesi alınamadı")
            }
            val resolvedLabel = formatServerLabel(server)
            latestResult = latestResult.copy(serverLabel = resolvedLabel, progress = 0.05f)
            onUpdate(latestResult)

            val resolvedIp = resolveIpv4Address(server.host)

            // Aşama 1: PING & JITTER (progress 0.05 -> 0.20)
            val (pingMs, jitterMs) = measurePingAndJitter(
                server = server,
                resolvedIp = resolvedIp,
                socksProxyPort = socksProxyPort,
                activeSockets = activeSockets,
                onServerResolved = { detectedLabel ->
                    if (detectedLabel.isNotBlank() && latestResult.serverLabel != detectedLabel) {
                        latestResult = latestResult.copy(serverLabel = detectedLabel)
                        onUpdate(latestResult)
                    }
                },
                onProgress = { curPing, curJitter, progress ->
                    latestResult = latestResult.copy(
                        phase = SpeedTestPhase.PING,
                        progress = progress,
                        pingMs = curPing,
                        jitterMs = curJitter
                    )
                    onUpdate(latestResult)
                }
            )
            latestResult = latestResult.copy(
                phase = SpeedTestPhase.PING,
                progress = 0.20f,
                pingMs = pingMs,
                jitterMs = jitterMs
            )
            onUpdate(latestResult)

            // Aşama 2: DOWNLOAD (progress 0.20 -> 0.60)
            currentCoroutineContext().ensureActive()
            latestResult = latestResult.copy(
                phase = SpeedTestPhase.DOWNLOAD,
                progress = 0.20f
            )
            onUpdate(latestResult)

            val downloadMbps = measureDownload(
                server = server,
                resolvedIp = resolvedIp,
                socksProxyPort = socksProxyPort,
                activeSockets = activeSockets,
                onProgress = { mbps, fraction ->
                    latestResult = latestResult.copy(
                        phase = SpeedTestPhase.DOWNLOAD,
                        progress = 0.20f + fraction.coerceIn(0f, 1f) * 0.40f,
                        downloadMbps = mbps
                    )
                    onUpdate(latestResult)
                }
            )
            latestResult = latestResult.copy(
                phase = SpeedTestPhase.DOWNLOAD,
                progress = 0.60f,
                downloadMbps = downloadMbps
            )
            onUpdate(latestResult)

            // Aşama 3: UPLOAD (progress 0.60 -> 0.98)
            currentCoroutineContext().ensureActive()
            latestResult = latestResult.copy(
                phase = SpeedTestPhase.UPLOAD,
                progress = 0.60f
            )
            onUpdate(latestResult)

            val uploadMbps = measureUpload(
                server = server,
                resolvedIp = resolvedIp,
                socksProxyPort = socksProxyPort,
                activeSockets = activeSockets,
                onProgress = { mbps, fraction ->
                    latestResult = latestResult.copy(
                        phase = SpeedTestPhase.UPLOAD,
                        progress = 0.60f + fraction.coerceIn(0f, 1f) * 0.38f,
                        uploadMbps = mbps
                    )
                    onUpdate(latestResult)
                }
            )
            latestResult = latestResult.copy(
                phase = SpeedTestPhase.UPLOAD,
                progress = 0.98f,
                uploadMbps = uploadMbps
            )
            onUpdate(latestResult)

            // Aşama 4: COMPLETED (progress 1f)
            val completed = latestResult.copy(
                phase = SpeedTestPhase.COMPLETED,
                progress = 1f,
                errorMessage = null
            )
            onUpdate(completed)
            completed
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            val errorResult = latestResult.copy(
                phase = SpeedTestPhase.ERROR,
                errorMessage = mapErrorMessage(t)
            )
            onUpdate(errorResult)
            errorResult
        } finally {
            cancelHandle?.dispose()
            closeAllSockets(activeSockets)
        }
    }

    private suspend fun resolveIpv4Address(host: String): String? {
        val dohResolved = DohResolver.resolveHost(
            hostname = host,
            preset = DohPreset.CLOUDFLARE,
            recordType = 1,
            timeoutMs = DOH_TIMEOUT_MS
        ).getOrNull()?.firstOrNull { it.isNotBlank() }

        if (dohResolved != null) return dohResolved

        return runCatching {
            InetAddress.getAllByName(host)
                .firstOrNull { it is Inet4Address }
                ?.hostAddress
        }.getOrNull()
    }

    private fun formatHostHeader(host: String, port: Int): String =
        if (port == 443) host else "$host:$port"

    private fun openTlsSocket(
        host: String,
        port: Int,
        resolvedIp: String?,
        socksProxyPort: Int?,
        timeoutMs: Int,
        onSocketCreated: (Socket) -> Unit = {}
    ): SSLSocket {
        val raw = if (socksProxyPort != null) {
            Socket(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", socksProxyPort)))
        } else {
            Socket()
        }
        onSocketCreated(raw)
        val endpoint = if (socksProxyPort != null) {
            if (resolvedIp != null) {
                InetSocketAddress(resolvedIp, port)
            } else {
                InetSocketAddress.createUnresolved(host, port)
            }
        } else {
            if (resolvedIp != null) {
                InetSocketAddress(resolvedIp, port)
            } else {
                InetSocketAddress(host, port)
            }
        }

        var sslSocket: SSLSocket? = null
        try {
            raw.soTimeout = timeoutMs
            raw.tcpNoDelay = true
            runCatching { raw.sendBufferSize = UPLOAD_SEND_BUFFER_BYTES }
            raw.connect(endpoint, timeoutMs)
            sslSocket = ((SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(
                raw,
                host,
                port,
                true
            ) as SSLSocket).apply {
                soTimeout = timeoutMs
                tcpNoDelay = true
                runCatching { sendBufferSize = UPLOAD_SEND_BUFFER_BYTES }
                sslParameters = sslParameters.apply {
                    endpointIdentificationAlgorithm = "HTTPS"
                }
            }
            onSocketCreated(sslSocket)
            sslSocket.startHandshake()
            return sslSocket
        } catch (t: Throwable) {
            runCatching { sslSocket?.close() }
            runCatching { raw.close() }
            throw t
        }
    }

    private fun openRegisteredTlsSocket(
        host: String,
        port: Int,
        resolvedIp: String?,
        socksProxyPort: Int?,
        timeoutMs: Int,
        registerSocket: (Socket) -> Unit,
        unregisterSocket: (Socket) -> Unit
    ): SSLSocket {
        var rawSocket: Socket? = null
        var sslSocketRef: SSLSocket? = null
        return try {
            val ssl = openTlsSocket(host, port, resolvedIp, socksProxyPort, timeoutMs) { created ->
                if (rawSocket == null) {
                    rawSocket = created
                } else if (created is SSLSocket) {
                    sslSocketRef = created
                }
                registerSocket(created)
            }
            rawSocket?.let(unregisterSocket)
            ssl
        } catch (t: Throwable) {
            sslSocketRef?.let(unregisterSocket)
            rawSocket?.let(unregisterSocket)
            throw t
        }
    }

    private suspend fun measurePingAndJitter(
        server: SpeedTestServer,
        resolvedIp: String?,
        socksProxyPort: Int?,
        activeSockets: ConcurrentLinkedQueue<Socket>,
        onServerResolved: (String) -> Unit = {},
        onProgress: (pingMs: Long, jitterMs: Long, progress: Float) -> Unit
    ): Pair<Long, Long> {
        val pingRequest = buildString {
            append("GET ").append(server.pingPath).append(" HTTP/1.1\r\n")
            append("Host: ").append(formatHostHeader(server.host, server.port)).append("\r\n")
            append("User-Agent: ").append(USER_AGENT).append("\r\n")
            append("Connection: keep-alive\r\n\r\n")
        }.toByteArray(Charsets.US_ASCII)

        val registerPingSocket: (Socket) -> Unit = { sock -> activeSockets.add(sock) }
        val unregisterPingSocket: (Socket) -> Unit = { sock -> activeSockets.remove(sock) }

        var socket: SSLSocket = openRegisteredTlsSocket(
            server.host,
            server.port,
            resolvedIp,
            socksProxyPort,
            SOCKET_TIMEOUT_MS,
            registerPingSocket,
            unregisterPingSocket
        )
        var input = BufferedInputStream(socket.getInputStream(), 4096)
        var out = socket.getOutputStream()
        var reopenUsed = false
        var coloHeaderValue: String? = null
        var cfRayHeaderValue: String? = null
        var coloReported = false

        val inspectHeader: ((String, String) -> Unit)? =
            if (server.provider == SpeedTestProvider.CLOUDFLARE) {
                { key, value ->
                    if (!coloReported) {
                        if (key.equals("colo", ignoreCase = true)) {
                            coloHeaderValue = value
                        } else if (key.equals("cf-ray", ignoreCase = true)) {
                            cfRayHeaderValue = value
                        }
                    }
                }
            } else {
                null
            }

        fun maybeReportColo() {
            if (coloReported || server.provider != SpeedTestProvider.CLOUDFLARE) return
            val code = extractCloudflareColo(coloHeaderValue, cfRayHeaderValue)
            if (code != null) {
                coloReported = true
                onServerResolved(formatCloudflareColoLabel(code))
            }
        }

        fun reopenSocket() {
            activeSockets.remove(socket)
            runCatching { socket.close() }
            socket = openRegisteredTlsSocket(
                server.host,
                server.port,
                resolvedIp,
                socksProxyPort,
                SOCKET_TIMEOUT_MS,
                registerPingSocket,
                unregisterPingSocket
            )
            input = BufferedInputStream(socket.getInputStream(), 4096)
            out = socket.getOutputStream()
        }

        try {
            // Isınma (warm-up) isteği — ölçüme dahil edilmez.
            currentCoroutineContext().ensureActive()
            try {
                out.write(pingRequest)
                out.flush()
                val statusLine = readLineCrlf(input)
                    ?: throw EOFException("Isınma yanıtı alınamadı")
                validateHttpStatus(statusLine)
                val keepAlive = consumeHeadersAndBody(input, inspectHeader)
                maybeReportColo()
                if (!keepAlive && !reopenUsed) {
                    reopenUsed = true
                    reopenSocket()
                }
            } catch (e: IOException) {
                if (reopenUsed) throw e
                reopenUsed = true
                reopenSocket()
                out.write(pingRequest)
                out.flush()
                val statusLine = readLineCrlf(input)
                    ?: throw EOFException("Isınma yanıtı alınamadı")
                validateHttpStatus(statusLine)
                consumeHeadersAndBody(input, inspectHeader)
                maybeReportColo()
            }

            // Aynı açık keep-alive soket üzerinden 6 ping ölçümü.
            val pingSamples = ArrayList<Long>(PING_COUNT)
            for (index in 0 until PING_COUNT) {
                currentCoroutineContext().ensureActive()
                var measuredMs = 0L
                var keepAlive = true
                var attempt = 0
                while (true) {
                    try {
                        val startNs = System.nanoTime()
                        out.write(pingRequest)
                        out.flush()

                        val statusLine = readLineCrlf(input)
                            ?: throw EOFException("Sunucudan yanıt alınamadı")
                        measuredMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                        validateHttpStatus(statusLine)
                        keepAlive = consumeHeadersAndBody(input)
                        break
                    } catch (e: IOException) {
                        if (reopenUsed || attempt > 0) throw e
                        reopenUsed = true
                        attempt++
                        reopenSocket()
                    }
                }

                pingSamples.add(measuredMs)
                if (!keepAlive && index < PING_COUNT - 1 && !reopenUsed) {
                    reopenUsed = true
                    reopenSocket()
                }

                val progress = 0.05f + ((index + 1).toFloat() / PING_COUNT.toFloat()) * 0.15f
                onProgress(
                    pingSamples.average().toLong(),
                    calculateJitterMs(pingSamples),
                    progress
                )
            }

            // En büyük 1 aykırı değeri (max outlier) çıkar.
            val trimmed = if (pingSamples.size > 1) {
                val maxIdx = pingSamples.indices.maxByOrNull { pingSamples[it] } ?: 0
                pingSamples.filterIndexed { idx, _ -> idx != maxIdx }
            } else {
                pingSamples
            }
            val finalPing = trimmed.average().toLong()
            val finalJitter = calculateJitterMs(trimmed)
            return finalPing to finalJitter
        } finally {
            activeSockets.remove(socket)
            runCatching { socket.close() }
        }
    }

    private suspend fun measureDownload(
        server: SpeedTestServer,
        resolvedIp: String?,
        socksProxyPort: Int?,
        activeSockets: ConcurrentLinkedQueue<Socket>,
        onProgress: (mbps: Double, fraction: Float) -> Unit
    ): Double {
        val requestBytes = buildString {
            append("GET ").append(server.downloadPath).append(" HTTP/1.1\r\n")
            append("Host: ").append(formatHostHeader(server.host, server.port)).append("\r\n")
            append("User-Agent: ").append(USER_AGENT).append("\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(Charsets.US_ASCII)

        return runParallelTransferPhase(
            streams = DOWNLOAD_STREAMS,
            durationMs = DOWNLOAD_DURATION_MS,
            warmupMs = WARMUP_MS,
            activeSockets = activeSockets,
            onProgress = onProgress
        ) { totalBytes, stopFlag, registerSocket, unregisterSocket ->
            val buffer = ByteArray(IO_BUFFER_BYTES)
            while (!stopFlag.get() && currentCoroutineContext().isActive) {
                val socket = openRegisteredTlsSocket(
                    server.host,
                    server.port,
                    resolvedIp,
                    socksProxyPort,
                    SOCKET_TIMEOUT_MS,
                    registerSocket,
                    unregisterSocket
                )
                try {
                    if (stopFlag.get()) break
                    val out = socket.getOutputStream()
                    out.write(requestBytes)
                    out.flush()

                    val input = BufferedInputStream(socket.getInputStream(), IO_BUFFER_BYTES)
                    skipHttpHeaders(input)

                    var receivedForRequest = 0L
                    while (!stopFlag.get() &&
                        receivedForRequest < DOWNLOAD_REQUEST_BYTES &&
                        currentCoroutineContext().isActive
                    ) {
                        val toRead = (DOWNLOAD_REQUEST_BYTES - receivedForRequest)
                            .coerceAtMost(buffer.size.toLong())
                            .toInt()
                        val read = input.read(buffer, 0, toRead)
                        if (read <= 0) break
                        receivedForRequest += read
                        totalBytes.addAndGet(read.toLong())
                    }
                } finally {
                    unregisterSocket(socket)
                    runCatching { socket.close() }
                }
            }
        }
    }

    private suspend fun measureUpload(
        server: SpeedTestServer,
        resolvedIp: String?,
        socksProxyPort: Int?,
        activeSockets: ConcurrentLinkedQueue<Socket>,
        onProgress: (mbps: Double, fraction: Float) -> Unit
    ): Double {
        val headerBytes = buildString {
            append("POST ").append(server.uploadPath).append(" HTTP/1.1\r\n")
            append("Host: ").append(formatHostHeader(server.host, server.port)).append("\r\n")
            append("User-Agent: ").append(USER_AGENT).append("\r\n")
            append("Content-Type: application/octet-stream\r\n")
            append("Content-Length: ").append(UPLOAD_REQUEST_BYTES).append("\r\n")
            append("Connection: keep-alive\r\n\r\n")
        }.toByteArray(Charsets.US_ASCII)

        return runParallelTransferPhase(
            streams = UPLOAD_STREAMS,
            durationMs = UPLOAD_DURATION_MS,
            warmupMs = UPLOAD_WARMUP_MS,
            activeSockets = activeSockets,
            onProgress = onProgress
        ) { totalBytes, stopFlag, registerSocket, unregisterSocket ->
            val payloadChunk = ByteArray(IO_BUFFER_BYTES) { 0x5A }
            while (!stopFlag.get() && currentCoroutineContext().isActive) {
                val socket = openRegisteredTlsSocket(
                    server.host,
                    server.port,
                    resolvedIp,
                    socksProxyPort,
                    SOCKET_TIMEOUT_MS,
                    registerSocket,
                    unregisterSocket
                )
                try {
                    if (stopFlag.get()) break
                    runCatching { socket.sendBufferSize = UPLOAD_SEND_BUFFER_BYTES }
                    socket.tcpNoDelay = true
                    val out = socket.getOutputStream()
                    val input = BufferedInputStream(socket.getInputStream(), 4096)

                    var requestsOnSocket = 0
                    while (!stopFlag.get() && currentCoroutineContext().isActive) {
                        try {
                            // Başlık ve ilk gövde bloklarını ayrı flush olmadan art arda yaz.
                            out.write(headerBytes)

                            var sentForRequest = 0L
                            while (!stopFlag.get() &&
                                sentForRequest < UPLOAD_REQUEST_BYTES &&
                                currentCoroutineContext().isActive
                            ) {
                                val chunkSize = (UPLOAD_REQUEST_BYTES - sentForRequest)
                                    .coerceAtMost(payloadChunk.size.toLong())
                                    .toInt()
                                out.write(payloadChunk, 0, chunkSize)
                                sentForRequest += chunkSize
                                totalBytes.addAndGet(chunkSize.toLong())
                            }

                            if (stopFlag.get() || !currentCoroutineContext().isActive) break

                            out.flush()
                            val statusLine = readLineCrlf(input) ?: break
                            validateHttpStatus(statusLine)
                            val keepAlive = consumeHeadersAndBody(input)
                            requestsOnSocket++
                            if (!keepAlive) break
                        } catch (e: IOException) {
                            if (stopFlag.get() || !currentCoroutineContext().isActive) break
                            if (requestsOnSocket > 0) break
                            throw e
                        }
                    }
                } finally {
                    unregisterSocket(socket)
                    runCatching { socket.close() }
                }
            }
        }
    }

    private suspend fun runParallelTransferPhase(
        streams: Int,
        durationMs: Long,
        warmupMs: Long,
        activeSockets: ConcurrentLinkedQueue<Socket>,
        onProgress: (mbps: Double, fraction: Float) -> Unit,
        workerLoop: suspend (
            totalBytes: AtomicLong,
            stopFlag: AtomicBoolean,
            registerSocket: (Socket) -> Unit,
            unregisterSocket: (Socket) -> Unit
        ) -> Unit
    ): Double = coroutineScope {
        val totalBytes = AtomicLong(0L)
        val stopFlag = AtomicBoolean(false)
        val phaseSockets = ConcurrentLinkedQueue<Socket>()
        val lastError = AtomicReference<Throwable?>(null)

        val registerSocket: (Socket) -> Unit = { sock ->
            phaseSockets.add(sock)
            activeSockets.add(sock)
            if (stopFlag.get()) {
                phaseSockets.remove(sock)
                activeSockets.remove(sock)
                runCatching { sock.close() }
            }
        }
        val unregisterSocket: (Socket) -> Unit = { sock ->
            phaseSockets.remove(sock)
            activeSockets.remove(sock)
        }

        val startNs = System.nanoTime()
        var warmupRecorded = false
        var warmupBytes = 0L
        var warmupElapsedNs = 0L

        val workers = List(streams) {
            launch(Dispatchers.IO) {
                try {
                    workerLoop(totalBytes, stopFlag, registerSocket, unregisterSocket)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    if (!stopFlag.get()) {
                        lastError.compareAndSet(null, t)
                    }
                }
            }
        }

        try {
            while (isActive) {
                delay(REPORT_INTERVAL_MS)
                val nowNs = System.nanoTime()
                val elapsedNs = (nowNs - startNs).coerceAtLeast(1L)
                val elapsedMs = elapsedNs / 1_000_000L
                val currentBytes = totalBytes.get()

                if (!warmupRecorded && elapsedMs >= warmupMs) {
                    warmupRecorded = true
                    warmupBytes = currentBytes
                    warmupElapsedNs = elapsedNs
                }

                val mbps = if (warmupRecorded && elapsedNs > warmupElapsedNs) {
                    calculateMbps(
                        (currentBytes - warmupBytes).coerceAtLeast(0L),
                        elapsedNs - warmupElapsedNs
                    )
                } else {
                    calculateMbps(currentBytes, elapsedNs)
                }

                val fraction = (elapsedMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                onProgress(mbps, fraction)

                if (elapsedMs >= durationMs || workers.all { it.isCompleted }) {
                    break
                }
            }
        } finally {
            stopFlag.set(true)
            closePhaseSockets(phaseSockets, activeSockets)
            workers.forEach { it.cancel() }
        }

        val endNs = System.nanoTime()
        val finalElapsedNs = (endNs - startNs).coerceAtLeast(1L)
        val finalBytes = totalBytes.get()
        if (finalBytes == 0L) {
            lastError.get()?.let { throw it }
        }

        if (warmupRecorded && finalElapsedNs > warmupElapsedNs) {
            calculateMbps(
                (finalBytes - warmupBytes).coerceAtLeast(0L),
                finalElapsedNs - warmupElapsedNs
            )
        } else {
            calculateMbps(finalBytes, finalElapsedNs)
        }
    }

    private fun closePhaseSockets(
        phaseSockets: ConcurrentLinkedQueue<Socket>,
        activeSockets: ConcurrentLinkedQueue<Socket>
    ) {
        while (true) {
            val socket = phaseSockets.poll() ?: break
            activeSockets.remove(socket)
            runCatching { socket.close() }
        }
    }

    private fun closeAllSockets(sockets: ConcurrentLinkedQueue<Socket>) {
        while (true) {
            val socket = sockets.poll() ?: break
            runCatching { socket.close() }
        }
    }

    private fun consumeHeadersAndBody(
        input: InputStream,
        onHeader: ((String, String) -> Unit)? = null
    ): Boolean {
        var contentLength = 0L
        var isChunked = false
        var keepAlive = true
        while (true) {
            val line = readLineCrlf(input) ?: throw EOFException("Eksik HTTP başlığı")
            if (line.isEmpty()) break
            val colonIdx = line.indexOf(':')
            if (colonIdx > 0) {
                val name = line.substring(0, colonIdx).trim()
                val value = line.substring(colonIdx + 1).trim()
                onHeader?.invoke(name, value)
                when {
                    name.equals("Content-Length", ignoreCase = true) -> {
                        contentLength = value.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                    }
                    name.equals("Connection", ignoreCase = true) -> {
                        if (value.contains("close", ignoreCase = true)) {
                            keepAlive = false
                        }
                    }
                    name.equals("Transfer-Encoding", ignoreCase = true) -> {
                        if (value.contains("chunked", ignoreCase = true)) {
                            isChunked = true
                        }
                    }
                }
            }
        }

        if (isChunked) {
            consumeChunkedBody(input)
        } else if (contentLength > 0L) {
            val skipBuf = ByteArray(minOf(contentLength, 4096L).toInt())
            var remaining = contentLength
            while (remaining > 0L) {
                val toRead = minOf(remaining, skipBuf.size.toLong()).toInt()
                val read = input.read(skipBuf, 0, toRead)
                if (read <= 0) throw EOFException("Eksik HTTP gövdesi")
                remaining -= read
            }
        }
        return keepAlive
    }

    private fun consumeChunkedBody(input: InputStream) {
        val skipBuf = ByteArray(4096)
        while (true) {
            val sizeLine = readLineCrlf(input) ?: throw EOFException("Eksik chunked gövde")
            val chunkSize = sizeLine.substringBefore(';').trim().toLongOrNull(16)
                ?: throw IOException("Geçersiz chunk boyutu")
            if (chunkSize == 0L) {
                while (true) {
                    val trailer = readLineCrlf(input) ?: break
                    if (trailer.isEmpty()) break
                }
                break
            }
            var remaining = chunkSize
            while (remaining > 0L) {
                val toRead = minOf(remaining, skipBuf.size.toLong()).toInt()
                val read = input.read(skipBuf, 0, toRead)
                if (read <= 0) throw EOFException("Eksik chunk verisi")
                remaining -= read
            }
            readLineCrlf(input) ?: throw EOFException("Eksik chunk sonu")
        }
    }

    private fun skipHttpHeaders(input: InputStream) {
        val statusLine = readLineCrlf(input)
            ?: throw IOException("HTTP yanıt başlığı okunamadı")
        validateHttpStatus(statusLine)

        while (true) {
            val line = readLineCrlf(input) ?: throw IOException("Eksik HTTP başlığı")
            if (line.isEmpty()) break
        }
    }

    private fun readLineCrlf(input: InputStream): String? {
        val sb = StringBuilder(128)
        var prev = -1
        while (true) {
            val b = input.read()
            if (b == -1) {
                return if (sb.isEmpty()) null else sb.toString()
            }
            if (b == '\n'.code) {
                if (prev == '\r'.code && sb.isNotEmpty()) {
                    sb.setLength(sb.length - 1)
                }
                return sb.toString()
            }
            sb.append(b.toChar())
            prev = b
            if (sb.length > 8192) {
                throw IOException("HTTP başlık satırı çok uzun")
            }
        }
    }

    private fun validateHttpStatus(statusLine: String) {
        val parts = statusLine.split(' ')
        val code = parts.getOrNull(1)?.toIntOrNull()
        if (code == null || code !in 200..299) {
            throw IOException("Beklenmeyen HTTP durum kodu: ${code ?: "bilinmiyor"}")
        }
    }

    private fun mapErrorMessage(t: Throwable): String {
        return when (t) {
            is SocketTimeoutException -> "Bağlantı zaman aşımına uğradı"
            is UnknownHostException -> "Hız testi sunucusu çözümlenemedi"
            is SSLException -> "TLS el sıkışma hatası"
            is IOException -> "Ağ bağlantı hatası"
            else -> "Hız testi tamamlanamadı"
        }
    }
}
