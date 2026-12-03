package com.goodtunnel.app.diagnostics

import com.goodtunnel.app.dns.DohPreset
import com.goodtunnel.app.dns.DohResolver
import com.goodtunnel.app.vpn.VpnStateHolder
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URI
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/**
 * Tek bir sızıntı/bütünlük kontrol adımının sonucunu temsil eder.
 */
data class LeakTestItem(
    val title: String,
    val passed: Boolean,
    val summary: String,
    val detail: String
)

/**
 * DNS (DoH), IPv6 ve tünel çıkış bütünlüğü testlerinin toplu sonucu.
 */
data class LeakTestResult(
    val overallPassed: Boolean,
    val isVpnActive: Boolean,
    val dohCheck: LeakTestItem,
    val ipv6Check: LeakTestItem,
    val tunnelCheck: LeakTestItem,
    val egressInfo: String,
    val testedAtMs: Long = System.currentTimeMillis()
)

/**
 * DoH çözümleme, doğrudan IPv6 sızıntı tespiti ve SOCKS5 tünel çıkış bütünlüğü
 * kontrollerini çalıştıran tanılama motoru.
 */
class LeakTestEngine {

    /**
     * Aktif VPN/proxy ve seçili DoH önayarı altında kapsamlı DNS/IPv6/tünel sızıntı testini çalıştırır.
     */
    suspend fun runLeakTest(
        isVpnActive: Boolean,
        socksProxyPort: Int?,
        dohPreset: DohPreset = DohPreset.CLOUDFLARE,
        customDohUrl: String? = null
    ): LeakTestResult = withContext(Dispatchers.IO) {
        coroutineScope {
            val normalizedCustomUrl = customDohUrl?.trim()?.takeIf { it.isNotEmpty() }
            val dohDeferred = async { runDohCheck(dohPreset, normalizedCustomUrl) }
            val ipv6Deferred = async { runIpv6LeakCheck(isVpnActive) }
            val tunnelDeferred = async { runTunnelCheck(isVpnActive, socksProxyPort) }

            val dohCheck = dohDeferred.await()
            val ipv6Check = ipv6Deferred.await()
            val (tunnelCheck, egressInfo) = tunnelDeferred.await()
            val overallPassed = dohCheck.passed && ipv6Check.passed && tunnelCheck.passed

            VpnStateHolder.logEvent(
                level = if (overallPassed) DiagnosticLevel.INFO else DiagnosticLevel.WARN,
                category = DiagnosticCategory.DNS_LEAK,
                code = "LEAK_TEST_COMPLETED",
                message = if (overallPassed) {
                    "Sızıntı testi geçti (VPN=${if (isVpnActive) "aktif" else "kapalı"})"
                } else {
                    "Sızıntı testinde uyarı tespit edildi (VPN=${if (isVpnActive) "aktif" else "kapalı"})"
                },
                metadata = mapOf(
                    "doh" to dohCheck.passed.toString(),
                    "ipv6" to ipv6Check.passed.toString(),
                    "tunnel" to tunnelCheck.passed.toString(),
                    "dohPreset" to dohPreset.id
                )
            )

            LeakTestResult(
                overallPassed = overallPassed,
                isVpnActive = isVpnActive,
                dohCheck = dohCheck,
                ipv6Check = ipv6Check,
                tunnelCheck = tunnelCheck,
                egressInfo = egressInfo
            )
        }
    }

    private suspend fun runDohCheck(
        dohPreset: DohPreset,
        customDohUrl: String? = null
    ): LeakTestItem {
        val startedNs = System.nanoTime()
        val label = if (!customDohUrl.isNullOrBlank()) {
            val host = runCatching { URI(customDohUrl).host }.getOrNull().orEmpty()
            if (host.isNotBlank()) "Özel DNS ($host)" else dohPreset.displayName
        } else {
            dohPreset.displayName
        }
        return try {
            val result = DohResolver.resolveHost(
                hostname = DOH_TEST_DOMAIN,
                preset = dohPreset,
                recordType = DNS_TYPE_A,
                timeoutMs = DOH_TIMEOUT_MS,
                customEndpointUrl = customDohUrl
            )
            val latencyMs = elapsedMs(startedNs)
            val ips = result.getOrElse { throw it }
            val validIpv4 = ips.firstOrNull { isValidIpv4(it) }
            if (validIpv4 != null) {
                LeakTestItem(
                    title = TITLE_DOH,
                    passed = true,
                    summary = "$label doğrulandı ($latencyMs ms)",
                    detail = "$DOH_TEST_DOMAIN -> ${maskIpAddress(validIpv4)} (${ips.size} kayıt, $latencyMs ms)"
                )
            } else {
                LeakTestItem(
                    title = TITLE_DOH,
                    passed = false,
                    summary = "$label geçerli IPv4 döndürmedi",
                    detail = "Dönen kayıt sayısı: ${ips.size} ($latencyMs ms)"
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            val latencyMs = elapsedMs(startedNs)
            LeakTestItem(
                title = TITLE_DOH,
                passed = false,
                summary = "$label erişilemedi",
                detail = "${t.javaClass.simpleName}: ${t.message ?: "DoH sorgusu başarısız"} ($latencyMs ms)"
            )
        }
    }

    private suspend fun runIpv6LeakCheck(isVpnActive: Boolean): LeakTestItem = coroutineScope {
        val probes = IPV6_PROBE_TARGETS.map { ipv6Literal ->
            async(Dispatchers.IO) {
                probeDirectIpv6Tcp(ipv6Literal, IPV6_PROBE_PORT, IPV6_TIMEOUT_MS)
            }
        }.awaitAll()

        val reachableTargets = probes.filter { it.reachable }
        if (reachableTargets.isNotEmpty()) {
            val endpoints = reachableTargets.joinToString(", ") { "${it.host}:${IPV6_PROBE_PORT}" }
            if (isVpnActive) {
                LeakTestItem(
                    title = TITLE_IPV6,
                    passed = false,
                    summary = "UYARI: IPv6 trafiği VPN tünelini atlıyor!",
                    detail = "Doğrudan IPv6 bağlantısı kuruldu ($endpoints). IPv6 trafiği tünel dışına sızıyor olabilir."
                )
            } else {
                LeakTestItem(
                    title = TITLE_IPV6,
                    passed = true,
                    summary = "VPN kapalı; ağ IPv6 durumu: Erişilebilir",
                    detail = "Ağda doğrudan IPv6 çıkışı etkin ($endpoints). VPN açıldığında ::/0 rotası tünele yönlendirilir."
                )
            }
        } else {
            val errorNotes = probes.joinToString(" | ") { "${it.host}: ${it.note}" }
            if (isVpnActive) {
                LeakTestItem(
                    title = TITLE_IPV6,
                    passed = true,
                    summary = "IPv6 trafiği tünel dışına sızmıyor",
                    detail = "Doğrudan IPv6 hedeflerine tünel dışı TCP bağlantısı kurulamadı ($errorNotes)."
                )
            } else {
                LeakTestItem(
                    title = TITLE_IPV6,
                    passed = true,
                    summary = "VPN kapalı; ağ IPv6 durumu: Kapalı / Ulaşılamıyor",
                    detail = "Mevcut ağda doğrudan IPv6 erişimi yok ($errorNotes)."
                )
            }
        }
    }

    private fun probeDirectIpv6Tcp(host: String, port: Int, timeoutMs: Int): Ipv6ProbeOutcome {
        val startedNs = System.nanoTime()
        var socket: Socket? = null
        return try {
            val addr = InetAddress.getByName(host)
            require(addr is Inet6Address) { "IPv6 adresi bekleniyordu: $host" }
            socket = Socket()
            socket.connect(InetSocketAddress(addr, port), timeoutMs)
            Ipv6ProbeOutcome(
                host = host,
                reachable = true,
                note = "Bağlandı (${elapsedMs(startedNs)} ms)"
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Ipv6ProbeOutcome(
                host = host,
                reachable = false,
                note = "${t.javaClass.simpleName} (${elapsedMs(startedNs)} ms)"
            )
        } finally {
            runCatching { socket?.close() }
        }
    }

    private fun runTunnelCheck(
        isVpnActive: Boolean,
        socksProxyPort: Int?
    ): Pair<LeakTestItem, String> {
        if (isVpnActive && socksProxyPort == null) {
            return LeakTestItem(
                title = TITLE_TUNNEL,
                passed = false,
                summary = "SOCKS5 tünel portu bulunamadı",
                detail = "VPN aktif görünüyor ancak yerel SOCKS5 port bilgisi sağlanmadı."
            ) to "Bilinmiyor"
        }

        val useSocksProxy = isVpnActive && socksProxyPort != null
        val startedNs = System.nanoTime()
        var rawSocket: Socket? = null
        var sslSocket: SSLSocket? = null

        return try {
            val endpoint = InetSocketAddress(InetAddress.getByName(TRACE_HOST), TRACE_PORT)
            rawSocket = if (useSocksProxy) {
                Socket(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", socksProxyPort!!)))
            } else {
                Socket()
            }
            rawSocket.soTimeout = TUNNEL_TIMEOUT_MS
            rawSocket.connect(endpoint, TUNNEL_TIMEOUT_MS)

            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            sslSocket = (factory.createSocket(rawSocket, TRACE_HOST, TRACE_PORT, true) as SSLSocket).apply {
                soTimeout = TUNNEL_TIMEOUT_MS
                sslParameters = sslParameters.apply {
                    endpointIdentificationAlgorithm = "HTTPS"
                }
            }
            sslSocket.startHandshake()

            val request = buildString {
                append("GET ").append(TRACE_PATH).append(" HTTP/1.1\r\n")
                append("Host: ").append(TRACE_HOST).append("\r\n")
                append("User-Agent: GoodTunnel/1.0\r\n")
                append("Connection: close\r\n\r\n")
            }.toByteArray(Charsets.US_ASCII)

            val out = sslSocket.outputStream
            out.write(request)
            out.flush()

            val input = BufferedInputStream(sslSocket.inputStream, 4096)
            val (statusCode, bodyText) = readHttpResponse(input)
            if (statusCode !in 200..299) {
                throw IOException("HTTP durum kodu: $statusCode")
            }

            val traceFields = parseTraceFields(bodyText)
            val ip = traceFields["ip"]
            val loc = traceFields["loc"]
            val tls = traceFields["tls"]
            val warp = traceFields["warp"]
            if (ip.isNullOrBlank()) {
                throw IOException("Trace yanıtında çıkış IP alanı bulunamadı")
            }

            val maskedIp = maskIpAddress(ip)
            val egressInfo = buildString {
                append("IP: ").append(maskedIp)
                append(" | Konum: ").append(loc ?: "-")
                append(" | TLS: ").append(tls ?: "-")
                append(" | WARP: ").append(warp ?: "off")
            }
            val latencyMs = elapsedMs(startedNs)

            val item = if (useSocksProxy) {
                LeakTestItem(
                    title = TITLE_TUNNEL,
                    passed = true,
                    summary = "SOCKS5 tünel çıkışı doğrulandı ($latencyMs ms)",
                    detail = "$egressInfo | Yerel proxy: 127.0.0.1:$socksProxyPort"
                )
            } else {
                LeakTestItem(
                    title = TITLE_TUNNEL,
                    passed = true,
                    summary = "Doğrudan çıkış doğrulandı ($latencyMs ms)",
                    detail = "$egressInfo | VPN kapalı (doğrudan bağlantı)"
                )
            }
            item to egressInfo
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            val latencyMs = elapsedMs(startedNs)
            val summary = if (useSocksProxy) {
                "SOCKS5 tünel üzerinden çıkış doğrulanamadı"
            } else {
                "Çıkış bütünlük testi başarısız"
            }
            val item = LeakTestItem(
                title = TITLE_TUNNEL,
                passed = false,
                summary = summary,
                detail = "${t.javaClass.simpleName}: ${t.message ?: "Bağlantı hatası"} ($latencyMs ms)"
            )
            item to "Doğrulanamadı"
        } finally {
            runCatching { sslSocket?.close() }
            runCatching { rawSocket?.close() }
        }
    }

    private fun readHttpResponse(input: InputStream): Pair<Int, String> {
        val raw = readBoundedBytes(input, MAX_TRACE_RESPONSE_BYTES).toString(Charsets.UTF_8)
        val headerSeparator = raw.indexOf("\r\n\r\n")
        val altSeparator = if (headerSeparator < 0) raw.indexOf("\n\n") else -1
        val splitIndex = when {
            headerSeparator >= 0 -> headerSeparator
            altSeparator >= 0 -> altSeparator
            else -> throw EOFException("Eksik HTTP yanıt başlığı")
        }
        val sepLength = if (headerSeparator >= 0) 4 else 2
        val headerBlock = raw.substring(0, splitIndex)
        val bodyBlock = raw.substring(splitIndex + sepLength)
        val statusLine = headerBlock.lineSequence().firstOrNull().orEmpty()
        val statusCode = statusLine
            .trim()
            .split(WHITESPACE_REGEX)
            .getOrNull(1)
            ?.toIntOrNull()
            ?: throw IOException("Geçersiz HTTP durum satırı")
        return statusCode to bodyBlock
    }

    private fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray {
        val buffer = ByteArray(2048)
        val output = ByteArrayOutputStream()
        var total = 0
        while (true) {
            val remaining = maxBytes - total
            if (remaining <= 0) break
            val read = input.read(buffer, 0, minOf(buffer.size, remaining))
            if (read == -1) break
            output.write(buffer, 0, read)
            total += read
        }
        return output.toByteArray()
    }

    private fun parseTraceFields(body: String): Map<String, String> {
        val fields = LinkedHashMap<String, String>()
        body.lineSequence().forEach { line ->
            val eqIdx = line.indexOf('=')
            if (eqIdx > 0) {
                val key = line.substring(0, eqIdx).trim()
                val value = line.substring(eqIdx + 1).trim()
                if (key in TRACE_ALLOWED_KEYS && value.isNotEmpty()) {
                    fields[key] = value
                }
            }
        }
        return fields
    }

    private fun isValidIpv4(value: String): Boolean {
        return runCatching { InetAddress.getByName(value) is Inet4Address }.getOrDefault(false)
    }

    private fun maskIpAddress(ip: String): String {
        val trimmed = ip.trim()
        val v4Parts = trimmed.split('.')
        if (v4Parts.size == 4 && v4Parts.all { it.toIntOrNull() in 0..255 }) {
            return "${v4Parts[0]}.${v4Parts[1]}.*.*"
        }
        if (trimmed.contains(':')) {
            val v6Parts = trimmed.split(':').filter { it.isNotEmpty() }
            return if (v6Parts.size >= 2) "${v6Parts[0]}:${v6Parts[1]}:****" else "****"
        }
        return "[MASKED]"
    }

    private fun elapsedMs(startedNs: Long): Long {
        return ((System.nanoTime() - startedNs) / 1_000_000L).coerceAtLeast(0L)
    }

    private data class Ipv6ProbeOutcome(
        val host: String,
        val reachable: Boolean,
        val note: String
    )

    companion object {
        private const val DOH_TEST_DOMAIN = "cloudflare.com"
        private const val DNS_TYPE_A = 1
        private const val DOH_TIMEOUT_MS = 3500
        private const val IPV6_TIMEOUT_MS = 2500
        private const val IPV6_PROBE_PORT = 443
        private const val TUNNEL_TIMEOUT_MS = 4500
        private const val TRACE_HOST = "1.1.1.1"
        private const val TRACE_PORT = 443
        private const val TRACE_PATH = "/cdn-cgi/trace"
        private const val MAX_TRACE_RESPONSE_BYTES = 16 * 1024

        private const val TITLE_DOH = "Şifreli DNS (DoH)"
        private const val TITLE_IPV6 = "IPv6 Sızıntı Kontrolü"
        private const val TITLE_TUNNEL = "Tünel / Çıkış Bütünlüğü"

        private val IPV6_PROBE_TARGETS = listOf(
            "2606:4700:4700::1111",
            "2001:4860:4860::8888"
        )
        private val TRACE_ALLOWED_KEYS = setOf("ip", "loc", "tls", "warp")
        private val WHITESPACE_REGEX = Regex("\\s+")
    }
}
