package com.goodtunnel.app.dns

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.nio.ByteBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class DohPreset(
    val id: String,
    val displayName: String,
    val dohUrl: String,
    val dotHost: String,
    val primaryIpv4: String,
    val secondaryIpv4: String,
    val primaryIpv6: String
) {
    CLOUDFLARE(
        id = "cloudflare",
        displayName = "Cloudflare DNS (1.1.1.1)",
        dohUrl = "https://1.1.1.1/dns-query",
        dotHost = "1dot1dot1dot1.cloudflare-dns.com",
        primaryIpv4 = "1.1.1.1",
        secondaryIpv4 = "1.0.0.1",
        primaryIpv6 = "2606:4700:4700::1111"
    ),
    QUAD9(
        id = "quad9",
        displayName = "Quad9 DNS (9.9.9.9)",
        dohUrl = "https://9.9.9.9/dns-query",
        dotHost = "dns.quad9.net",
        primaryIpv4 = "9.9.9.9",
        secondaryIpv4 = "149.112.112.112",
        primaryIpv6 = "2620:fe::fe"
    ),
    ADGUARD(
        id = "adguard",
        displayName = "AdGuard DNS (Reklam/İzleyici Filtreli)",
        dohUrl = "https://94.140.14.14/dns-query",
        dotHost = "dns.adguard-dns.com",
        primaryIpv4 = "94.140.14.14",
        secondaryIpv4 = "94.140.15.15",
        primaryIpv6 = "2a10:50c0::ad1:ff"
    ),
    YANDEX(
        id = "yandex",
        displayName = "Yandex DNS (77.88.8.8)",
        dohUrl = "https://77.88.8.8/dns-query",
        dotHost = "common.dot.dns.yandex.net",
        primaryIpv4 = "77.88.8.8",
        secondaryIpv4 = "77.88.8.1",
        primaryIpv6 = "2a02:6b8::feed:0ff"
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

    /**
     * Ham RFC 1035 DNS sorgusunu doğrudan sayısal IP tabanlı DoH uç noktasına gönderir.
     * Sayısal IP kullanımı bootstrap aşamasında sistem UDP:53 DNS sızıntısını önler.
     */
    suspend fun resolveWireQuery(
        dnsQuery: ByteArray,
        preset: DohPreset = DohPreset.CLOUDFLARE,
        timeoutMs: Int = 3500
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            require(dnsQuery.size in 12..65535) { "Geçersiz DNS sorgu boyutu" }
            val url = URL(preset.dohUrl)
            val connection = (url.openConnection() as HttpURLConnection).apply {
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
                    readBoundedBytes(input, MAX_DOH_RESPONSE_BYTES)
                }
                if (responseBytes.size !in 12..65535) {
                    error("Geçersiz DoH yanıt boyutu: ${responseBytes.size}")
                }
                responseBytes
            } finally {
                connection.disconnect()
            }
        }
    }

    /**
     * Verilen alan adını DoH üzerinden A (1) veya AAAA (28) kaydı olarak çözer.
     */
    suspend fun resolveHost(
        hostname: String,
        preset: DohPreset = DohPreset.CLOUDFLARE,
        recordType: Int = DNS_TYPE_A,
        timeoutMs: Int = 3500
    ): Result<List<String>> {
        val query = buildDnsQuery(hostname, recordType)
        return resolveWireQuery(query, preset, timeoutMs).map { response ->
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
