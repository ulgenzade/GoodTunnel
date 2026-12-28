package com.goodtunnel.app.dns

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.lang.ref.WeakReference
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.net.URL
import java.nio.ByteBuffer
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

enum class DohPreset(
    val id: String,
    val displayName: String,
    val dohUrl: String,
    val dotHost: String,
    val primaryIpv4: String,
    val secondaryIpv4: String,
    val primaryIpv6: String,
    val description: String = "",
    val isNumericIpEndpoint: Boolean = true,
    val isAdFilteringServer: Boolean = false
) {
    CLOUDFLARE(
        id = "cloudflare",
        displayName = "Cloudflare DNS (1.1.1.1)",
        dohUrl = "https://1.1.1.1/dns-query",
        dotHost = "1dot1dot1dot1.cloudflare-dns.com",
        primaryIpv4 = "1.1.1.1",
        secondaryIpv4 = "1.0.0.1",
        primaryIpv6 = "2606:4700:4700::1111",
        description = "Hızlı ve gizlilik odaklı",
        isNumericIpEndpoint = true,
        isAdFilteringServer = false
    ),
    GOOGLE(
        id = "google",
        displayName = "Google DNS (8.8.8.8)",
        dohUrl = "https://8.8.8.8/dns-query",
        dotHost = "dns.google",
        primaryIpv4 = "8.8.8.8",
        secondaryIpv4 = "8.8.4.4",
        primaryIpv6 = "2001:4860:4860::8888",
        description = "Yüksek erişilebilirlik, küresel ağ",
        isNumericIpEndpoint = true,
        isAdFilteringServer = false
    ),
    QUAD9(
        id = "quad9",
        displayName = "Quad9 DNS (9.9.9.9)",
        dohUrl = "https://9.9.9.9/dns-query",
        dotHost = "dns.quad9.net",
        primaryIpv4 = "9.9.9.9",
        secondaryIpv4 = "149.112.112.112",
        primaryIpv6 = "2620:fe::fe",
        description = "Zararlı yazılım korumalı",
        isNumericIpEndpoint = true,
        isAdFilteringServer = false
    ),
    ADGUARD(
        id = "adguard",
        displayName = "AdGuard DNS (Reklam Filtreli)",
        dohUrl = "https://94.140.14.14/dns-query",
        dotHost = "dns.adguard-dns.com",
        primaryIpv4 = "94.140.14.14",
        secondaryIpv4 = "94.140.15.15",
        primaryIpv6 = "2a10:50c0::ad1:ff",
        description = "Sunucu taraflı reklam ve izleyici engelleme",
        isNumericIpEndpoint = true,
        isAdFilteringServer = true
    ),
    ADGUARD_UNFILTERED(
        id = "adguard_unfiltered",
        displayName = "AdGuard DNS (Filtresiz)",
        dohUrl = "https://94.140.14.140/dns-query",
        dotHost = "unfiltered.adguard-dns.com",
        primaryIpv4 = "94.140.14.140",
        secondaryIpv4 = "94.140.14.141",
        primaryIpv6 = "2a10:50c0::1:ff",
        description = "Kayıt tutmayan filtresiz DNS",
        isNumericIpEndpoint = true,
        isAdFilteringServer = false
    ),
    MULLVAD(
        id = "mullvad",
        displayName = "Mullvad DNS (Reklam Filtreli)",
        dohUrl = "https://adblock.dns.mullvad.net/dns-query",
        dotHost = "adblock.dns.mullvad.net",
        primaryIpv4 = "194.242.2.3",
        secondaryIpv4 = "194.242.2.2",
        primaryIpv6 = "2a07:e340::3",
        description = "Sıkı gizlilik ve reklam filtresi",
        isNumericIpEndpoint = false,
        isAdFilteringServer = true
    ),
    CONTROLD(
        id = "controld",
        displayName = "Control D (Filtresiz)",
        dohUrl = "https://freedns.controld.com/p0",
        dotHost = "p0.freedns.controld.com",
        primaryIpv4 = "76.76.2.0",
        secondaryIpv4 = "76.76.10.0",
        primaryIpv6 = "2606:1a40::",
        description = "Hızlı, filtresiz genel DoH",
        isNumericIpEndpoint = false,
        isAdFilteringServer = false
    ),
    OPENDNS(
        id = "opendns",
        displayName = "OpenDNS (Cisco)",
        dohUrl = "https://doh.opendns.com/dns-query",
        dotHost = "dns.opendns.com",
        primaryIpv4 = "208.67.222.222",
        secondaryIpv4 = "208.67.220.220",
        primaryIpv6 = "2620:119:35::35",
        description = "Cisco güvenli DNS",
        isNumericIpEndpoint = false,
        isAdFilteringServer = false
    ),
    CLEANBROWSING(
        id = "cleanbrowsing",
        displayName = "CleanBrowsing (Güvenlik)",
        dohUrl = "https://doh.cleanbrowsing.org/doh/security-filter/",
        dotHost = "security-filter-dns.cleanbrowsing.org",
        primaryIpv4 = "185.228.168.9",
        secondaryIpv4 = "185.228.169.9",
        primaryIpv6 = "2a0d:2a00:1::2",
        description = "Phishing ve zararlı site filtresi",
        isNumericIpEndpoint = false,
        isAdFilteringServer = false
    ),
    YANDEX(
        id = "yandex",
        displayName = "Yandex DNS (77.88.8.8)",
        dohUrl = "https://77.88.8.8/dns-query",
        dotHost = "common.dot.dns.yandex.net",
        primaryIpv4 = "77.88.8.8",
        secondaryIpv4 = "77.88.8.1",
        primaryIpv6 = "2a02:6b8::feed:0ff",
        description = "Düşük gecikmeli alternatif",
        isNumericIpEndpoint = true,
        isAdFilteringServer = false
    ),
    CUSTOM(
        id = "custom",
        displayName = "Özel DNS (Elle DoH)",
        dohUrl = "",
        dotHost = "",
        primaryIpv4 = "1.1.1.1",
        secondaryIpv4 = "8.8.8.8",
        primaryIpv6 = "",
        description = "Kendi HTTPS DoH adresinizi girin",
        isNumericIpEndpoint = false,
        isAdFilteringServer = false
    );

    companion object {
        fun fromId(id: String?): DohPreset {
            return entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: CLOUDFLARE
        }
    }
}

object DohResolver {
    private const val DNS_TYPE_A = 1
    private const val DNS_TYPE_AAAA = 28
    private const val MAX_DOH_RESPONSE_BYTES = 65536
    private const val MAX_CUSTOM_DOH_URL_LENGTH = 256
    private val DNS_MESSAGE_MEDIA_TYPE = "application/dns-message".toMediaType()
    private val IPV4_LITERAL_REGEX = Regex("^((25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(25[0-5]|2[0-4]\\d|[01]?\\d\\d?)$")
    private val IPV6_CHARS_REGEX = Regex("^[0-9a-fA-F:]+$")

    private val sharedClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .connectionPool(ConnectionPool(6, 5, TimeUnit.MINUTES))
            .connectTimeout(2000, TimeUnit.MILLISECONDS)
            .readTimeout(2500, TimeUnit.MILLISECONDS)
            .callTimeout(3000, TimeUnit.MILLISECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val systemTrustManager: X509TrustManager by lazy {
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(null as KeyStore?)
        factory.trustManagers.filterIsInstance<X509TrustManager>().first()
    }

    private val protectedClientLock = Any()
    private var cachedProtectorRef: WeakReference<(Socket) -> Boolean>? = null
    private var cachedProtectedClient: OkHttpClient? = null

    private fun clientForProtector(socketProtector: ((Socket) -> Boolean)?): OkHttpClient {
        if (socketProtector == null) return sharedClient
        synchronized(protectedClientLock) {
            val existingProtector = cachedProtectorRef?.get()
            val existingClient = cachedProtectedClient
            if (existingProtector === socketProtector && existingClient != null) {
                return existingClient
            }
            val built = sharedClient.newBuilder()
                .socketFactory(ProtectedSocketFactory(socketProtector))
                .sslSocketFactory(
                    createProtectedSslSocketFactory(socketProtector),
                    systemTrustManager
                )
                .build()
            cachedProtectorRef = WeakReference(socketProtector)
            cachedProtectedClient = built
            return built
        }
    }

    /**
     * Verilen host adının yerel loopback, özel LAN (RFC1918/CGNAT) veya link-local adresi
     * olup olmadığını DNS sorgusu yapmadan kontrol eder (SSRF koruması).
     */
    fun isBlockedPrivateOrLocalHost(rawHost: String): Boolean {
        val host = rawHost.trim().trim('[', ']').trimEnd('.').lowercase()
        if (host.isEmpty()) return true
        if (host == "localhost" ||
            host.endsWith(".localhost") ||
            host.endsWith(".local") ||
            host.endsWith(".internal") ||
            host == "0.0.0.0" ||
            host == "::" ||
            host == "::1" ||
            host == "0:0:0:0:0:0:0:1"
        ) {
            return true
        }
        if (IPV4_LITERAL_REGEX.matches(host)) {
            val parts = host.split('.').mapNotNull { it.toIntOrNull() }
            if (parts.size != 4) return true
            val b0 = parts[0]
            val b1 = parts[1]
            return b0 == 0 ||
                b0 == 10 ||
                b0 == 127 ||
                (b0 == 169 && b1 == 254) ||
                (b0 == 172 && b1 in 16..31) ||
                (b0 == 192 && b1 == 168) ||
                (b0 == 100 && b1 in 64..127)
        }
        if (host.contains(':')) {
            val bare = host.substringBefore('%')
            if (bare.startsWith("fc") ||
                bare.startsWith("fd") ||
                bare.startsWith("fe80") ||
                bare.startsWith("::ffff:127.") ||
                bare.startsWith("::ffff:10.") ||
                bare.startsWith("::ffff:192.168.") ||
                bare.startsWith("::ffff:169.254.")
            ) {
                return true
            }
        }
        return false
    }

    /**
     * Kullanıcının elle girdiği DoH URL'sini güvenlik kurallarına göre doğrular.
     * Yalnızca `https://` şemasına sahip, kontrol karakteri/boşluk içermeyen ve yerel/LAN olmayan
     * adresler kabul edilir.
     */
    fun validateCustomDohUrl(rawUrl: String): Result<String> = runCatching {
        val trimmed = rawUrl.trim()
        require(trimmed.isNotEmpty()) { "DoH URL adresi boş olamaz." }
        require(trimmed.length <= MAX_CUSTOM_DOH_URL_LENGTH) {
            "DoH URL adresi en fazla $MAX_CUSTOM_DOH_URL_LENGTH karakter olabilir."
        }
        require(trimmed.none { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F }) {
            "DoH URL adresi boşluk veya geçersiz kontrol karakteri içeremez."
        }
        require(trimmed.startsWith("https://", ignoreCase = true)) {
            "Güvenlik için yalnızca HTTPS (https://...) DoH adresleri kabul edilir."
        }

        val uri = URI(trimmed)
        require(uri.scheme.equals("https", ignoreCase = true)) {
            "Yalnızca HTTPS protokolü desteklenir."
        }
        val host = uri.host?.trim()?.lowercase().orEmpty()
        require(host.isNotEmpty()) { "Geçerli bir alan adı veya IP adresi belirtin." }
        require(!isBlockedPrivateOrLocalHost(host)) {
            "Yerel veya özel ağ (LAN) adresleri DoH sunucusu olarak kullanılamaz."
        }
        if (uri.port != -1) {
            require(uri.port in 1..65535) { "Geçersiz port numarası." }
        }
        URL(trimmed)
        trimmed
    }

    /**
     * İsteğe bağlı Bootstrap IP (IPv4 veya IPv6) değerini DNS çözümlemesi tetiklemeden doğrular.
     */
    fun validateBootstrapIp(rawIp: String): Result<String> = runCatching {
        val trimmed = rawIp.trim()
        if (trimmed.isEmpty()) return@runCatching ""
        require(trimmed.length <= 64 && trimmed.none { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F }) {
            "Geçersiz IP adresi biçimi."
        }
        val isIpv4 = IPV4_LITERAL_REGEX.matches(trimmed)
        val isIpv6 = !isIpv4 && trimmed.contains(':') && IPV6_CHARS_REGEX.matches(trimmed) &&
            runCatching { InetAddress.getByName(trimmed) }.isSuccess
        require(isIpv4 || isIpv6) {
            "Bootstrap IP geçerli bir IPv4 (örn. 1.1.1.1) veya IPv6 adresi olmalıdır."
        }
        trimmed
    }

    /**
     * Ham RFC 1035 DNS sorgusunu HTTP/2 multiplexed OkHttp havuzu üzerinden DoH uç noktasına gönderir.
     */
    suspend fun resolveWireQuery(
        dnsQuery: ByteArray,
        preset: DohPreset = DohPreset.CLOUDFLARE,
        timeoutMs: Int = 3500,
        customEndpointUrl: String? = null,
        socketProtector: ((Socket) -> Boolean)? = null
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            require(dnsQuery.size in 12..65535) { "Geçersiz DNS sorgu boyutu" }
            val resolvedEndpoint = when {
                !customEndpointUrl.isNullOrBlank() -> validateCustomDohUrl(customEndpointUrl).getOrThrow()
                preset == DohPreset.CUSTOM -> DohPreset.CLOUDFLARE.dohUrl
                else -> preset.dohUrl
            }
            val baseClient = clientForProtector(socketProtector)
            val safeTimeoutMs = timeoutMs.coerceIn(500, 10_000).toLong()
            val callClient = if (safeTimeoutMs == 3000L) {
                baseClient
            } else {
                baseClient.newBuilder()
                    .connectTimeout(minOf(2000L, safeTimeoutMs), TimeUnit.MILLISECONDS)
                    .readTimeout(safeTimeoutMs, TimeUnit.MILLISECONDS)
                    .callTimeout(safeTimeoutMs, TimeUnit.MILLISECONDS)
                    .build()
            }
            val request = Request.Builder()
                .url(resolvedEndpoint)
                .header("Accept", "application/dns-message")
                .post(dnsQuery.toRequestBody(DNS_MESSAGE_MEDIA_TYPE))
                .build()

            callClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("DoH HTTP hatası: ${response.code}")
                }
                val body = response.body ?: error("DoH boş yanıt döndü")
                val responseBytes = body.byteStream().use { input ->
                    readBoundedBytes(input, MAX_DOH_RESPONSE_BYTES)
                }
                if (responseBytes.size !in 12..65535) {
                    error("Geçersiz DoH yanıt boyutu: ${responseBytes.size}")
                }
                responseBytes
            }
        }
    }

    /**
     * İlk DNS sorgusu gelmeden önce HTTP/2 + TLS oturumunu arka planda ısıtır.
     */
    suspend fun prewarm(
        preset: DohPreset = DohPreset.CLOUDFLARE,
        customEndpointUrl: String? = null,
        socketProtector: ((Socket) -> Boolean)? = null
    ) {
        val query = runCatching { buildDnsQuery("cloudflare.com", DNS_TYPE_A) }.getOrNull() ?: return
        runCatching {
            resolveWireQuery(
                dnsQuery = query,
                preset = preset,
                timeoutMs = 2500,
                customEndpointUrl = customEndpointUrl,
                socketProtector = socketProtector
            )
        }
    }

    /**
     * Verilen alan adını DoH üzerinden A (1) veya AAAA (28) kaydı olarak çözer.
     */
    suspend fun resolveHost(
        hostname: String,
        preset: DohPreset = DohPreset.CLOUDFLARE,
        recordType: Int = DNS_TYPE_A,
        timeoutMs: Int = 3500,
        customEndpointUrl: String? = null
    ): Result<List<String>> {
        val query = buildDnsQuery(hostname, recordType)
        return resolveWireQuery(query, preset, timeoutMs, customEndpointUrl).map { response ->
            parseIpAnswers(response, recordType)
        }
    }

    /**
     * DNS ve IPv6 sızıntı önleme kontrol listesi ve mimari notlar.
     */
    fun dnsLeakPreventionNotes(): List<String> = listOf(
        "Tüm DoH önayarları sayısal IP uç noktası (1.1.1.1, 9.9.9.9, 94.140.14.14, 77.88.8.8) kullanır; bootstrap sırasında sistem UDP:53 sızıntısı oluşmaz.",
        "TUN arayüzüne hem IPv4 (0.0.0.0/0) hem IPv6 (::/0) varsayılan rotaları ve her iki aile için DNS sunucusu eklenerek dual-stack DNS/IPv6 sızıntısı engellenir.",
        "Android Özel DNS (DoT) sistem ayarlarında açıksa, tünel içi şifreli DoT trafiği korunur; ISS düz UDP:53 zehirlenmesi devre dışı kalır.",
        "Log ve tanılama kayıtlarında yalnızca alan adı veya sunucu önayar kimliği tutulur; sorgu geçmişi saklanmaz."
    )

    internal fun buildDnsQuery(hostname: String, recordType: Int = DNS_TYPE_A): ByteArray {
        val baos = ByteArrayOutputStream(64)
        val dos = DataOutputStream(baos)
        dos.writeShort(0x1337) // Transaction ID
        dos.writeShort(0x0100) // Standard query, recursion desired
        dos.writeShort(1)      // QDCOUNT = 1
        dos.writeShort(0)      // ANCOUNT = 0
        dos.writeShort(0)      // NSCOUNT = 0
        dos.writeShort(0)      // ARCOUNT = 0

        hostname.trimEnd('.').split('.').forEach { label ->
            val bytes = label.toByteArray(Charsets.UTF_8)
            require(bytes.size in 1..63) { "Geçersiz DNS etiketi" }
            dos.writeByte(bytes.size)
            dos.write(bytes)
        }
        dos.writeByte(0)
        dos.writeShort(recordType)
        dos.writeShort(1) // IN class
        dos.flush()
        return baos.toByteArray()
    }

    internal fun parseIpAnswers(packet: ByteArray, expectedType: Int): List<String> {
        if (packet.size < 12) return emptyList()
        val buf = ByteBuffer.wrap(packet)
        buf.position(4)
        val qdCount = buf.short.toInt() and 0xFFFF
        val anCount = buf.short.toInt() and 0xFFFF
        buf.position(12)

        repeat(qdCount) {
            skipDnsName(buf)
            if (buf.remaining() < 4) return emptyList()
            buf.position(buf.position() + 4)
        }

        val results = mutableListOf<String>()
        repeat(anCount) {
            if (!buf.hasRemaining()) return results
            skipDnsName(buf)
            if (buf.remaining() < 10) return results
            val type = buf.short.toInt() and 0xFFFF
            buf.short // class
            buf.int   // ttl
            val rdLength = buf.short.toInt() and 0xFFFF
            if (buf.remaining() < rdLength) return results
            val rdata = ByteArray(rdLength)
            buf.get(rdata)
            if (type == expectedType && ((type == DNS_TYPE_A && rdLength == 4) || (type == DNS_TYPE_AAAA && rdLength == 16))) {
                runCatching { InetAddress.getByAddress(rdata).hostAddress }
                    .getOrNull()
                    ?.let(results::add)
            }
        }
        return results
    }

    internal fun readBoundedBytes(input: InputStream, maxBytes: Int = MAX_DOH_RESPONSE_BYTES): ByteArray {
        require(maxBytes > 0) { "maxBytes pozitif olmalıdır" }
        val buffer = ByteArray(4096)
        val output = ByteArrayOutputStream()
        var totalRead = 0
        while (true) {
            val remaining = maxBytes - totalRead
            val toRead = minOf(buffer.size, remaining + 1)
            val read = input.read(buffer, 0, toRead)
            if (read == -1) break
            totalRead += read
            if (totalRead > maxBytes) {
                error("DoH yanıt boyutu maksimum sınırı ($maxBytes byte) aştı")
            }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    internal fun createProtectedSslSocketFactory(
        protectSocket: (Socket) -> Boolean
    ): SSLSocketFactory = ProtectedSslSocketFactory(protectSocket)

    private class ProtectedSocketFactory(
        private val protectSocket: (Socket) -> Boolean,
        private val delegate: SocketFactory = SocketFactory.getDefault()
    ) : SocketFactory() {
        override fun createSocket(): Socket {
            val socket = delegate.createSocket()
            try {
                if (!socket.isBound) {
                    socket.bind(InetSocketAddress(0))
                }
                if (!protectSocket(socket)) {
                    throw IOException("VPN DoH soket koruması başarısız")
                }
                return socket
            } catch (t: Throwable) {
                runCatching { socket.close() }
                throw t
            }
        }

        override fun createSocket(host: String, port: Int): Socket =
            connectProtected(InetSocketAddress(host, port), null)

        override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
            connectProtected(InetSocketAddress(host, port), InetSocketAddress(localHost, localPort))

        override fun createSocket(host: InetAddress, port: Int): Socket =
            connectProtected(InetSocketAddress(host, port), null)

        override fun createSocket(
            address: InetAddress,
            port: Int,
            localAddress: InetAddress,
            localPort: Int
        ): Socket = connectProtected(InetSocketAddress(address, port), InetSocketAddress(localAddress, localPort))

        private fun connectProtected(
            remoteAddr: InetSocketAddress,
            localAddr: InetSocketAddress?
        ): Socket {
            val raw = Socket()
            try {
                if (localAddr != null) {
                    raw.bind(localAddr)
                } else if (!raw.isBound) {
                    raw.bind(InetSocketAddress(0))
                }
                if (!protectSocket(raw)) {
                    throw IOException("VPN DoH soket koruması başarısız")
                }
                raw.connect(remoteAddr)
                return raw
            } catch (t: Throwable) {
                runCatching { raw.close() }
                throw t
            }
        }
    }

    private class ProtectedSslSocketFactory(
        private val protectSocket: (Socket) -> Boolean,
        private val delegate: SSLSocketFactory = getDefault() as SSLSocketFactory
    ) : SSLSocketFactory() {
        override fun getDefaultCipherSuites(): Array<String> = delegate.defaultCipherSuites

        override fun getSupportedCipherSuites(): Array<String> = delegate.supportedCipherSuites

        override fun createSocket(): Socket {
            val socket = delegate.createSocket()
            try {
                if (!socket.isBound) {
                    socket.bind(InetSocketAddress(0))
                }
                if (!protectSocket(socket)) {
                    throw IOException("VPN DoH soket koruması başarısız")
                }
                return socket
            } catch (t: Throwable) {
                runCatching { socket.close() }
                throw t
            }
        }

        override fun createSocket(s: Socket, host: String, port: Int, autoClose: Boolean): Socket {
            if (!protectSocket(s)) {
                if (autoClose) runCatching { s.close() }
                throw IOException("VPN DoH soket koruması başarısız")
            }
            return delegate.createSocket(s, host, port, autoClose)
        }

        override fun createSocket(host: String, port: Int): Socket =
            connectProtected(InetSocketAddress(host, port), host, port, localAddr = null)

        override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
            connectProtected(InetSocketAddress(host, port), host, port, InetSocketAddress(localHost, localPort))

        override fun createSocket(host: InetAddress, port: Int): Socket =
            connectProtected(InetSocketAddress(host, port), host.hostName, port, localAddr = null)

        override fun createSocket(
            address: InetAddress,
            port: Int,
            localAddress: InetAddress,
            localPort: Int
        ): Socket = connectProtected(
            InetSocketAddress(address, port),
            address.hostName,
            port,
            InetSocketAddress(localAddress, localPort)
        )

        private fun connectProtected(
            remoteAddr: InetSocketAddress,
            host: String,
            port: Int,
            localAddr: InetSocketAddress?
        ): Socket {
            val raw = Socket()
            try {
                if (localAddr != null) {
                    raw.bind(localAddr)
                } else if (!raw.isBound) {
                    raw.bind(InetSocketAddress(0))
                }
                if (!protectSocket(raw)) {
                    throw IOException("VPN DoH soket koruması başarısız")
                }
                raw.connect(remoteAddr)
                return delegate.createSocket(raw, host, port, true)
            } catch (t: Throwable) {
                runCatching { raw.close() }
                throw t
            }
        }
    }

    private fun skipDnsName(buf: ByteBuffer) {
        while (buf.hasRemaining()) {
            val len = buf.get().toInt() and 0xFF
            if (len == 0) return
            if ((len and 0xC0) == 0xC0) {
                if (buf.hasRemaining()) buf.get()
                return
            }
            val skip = minOf(len, buf.remaining())
            buf.position(buf.position() + skip)
        }
    }
}
