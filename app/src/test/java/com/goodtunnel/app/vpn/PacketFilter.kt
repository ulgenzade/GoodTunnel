package com.goodtunnel.app.vpn

/**
 * IPv4 ve IPv6 paket başlığı inceleyici.
 * M0 doğrulama kararı doğrultusunda ciadpi'da --drop-udp bulunmadığı için
 * QUIC (UDP/443) ve DNS (port 53) tespiti burada yapılır.
 */
object PacketFilter {
    private const val PROTO_TCP = 6
    private const val PROTO_UDP = 17
    private const val PORT_DNS = 53
    private const val PORT_QUIC = 443

    data class PacketHeaderInfo(
        val ipVersion: Int,
        val protocol: Int,
        val srcPort: Int,
        val dstPort: Int,
        val transportOffset: Int,
        val isFragmented: Boolean = false
    )

    data class DnsUdpQuery(
        val ipVersion: Int,
        val srcIp: ByteArray,
        val dstIp: ByteArray,
        val srcPort: Int,
        val dstPort: Int,
        val payload: ByteArray
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is DnsUdpQuery) return false
            return ipVersion == other.ipVersion &&
                srcPort == other.srcPort &&
                dstPort == other.dstPort &&
                srcIp.contentEquals(other.srcIp) &&
                dstIp.contentEquals(other.dstIp) &&
                payload.contentEquals(other.payload)
        }

        override fun hashCode(): Int {
            var result = ipVersion
            result = 31 * result + srcIp.contentHashCode()
            result = 31 * result + dstIp.contentHashCode()
            result = 31 * result + srcPort
            result = 31 * result + dstPort
            result = 31 * result + payload.contentHashCode()
            return result
        }
    }

    fun shouldDropQuic(packet: ByteArray, length: Int): Boolean {
        val info = parseHeader(packet, length) ?: return false
        return isQuicPacket(info)
    }

    fun isQuicPacket(header: PacketHeaderInfo): Boolean {
        return header.protocol == PROTO_UDP && header.dstPort == PORT_QUIC
    }

    fun isDnsPacket(packet: ByteArray, length: Int): Boolean {
        val info = parseHeader(packet, length) ?: return false
        return isDnsPacket(info)
    }

    fun isDnsPacket(header: PacketHeaderInfo): Boolean {
        val isDnsTransport = header.protocol == PROTO_UDP || header.protocol == PROTO_TCP
        return isDnsTransport && (header.dstPort == PORT_DNS || header.srcPort == PORT_DNS)
    }

    /**
     * TUN'dan çıkan geçerli bir UDP/53 DNS sorgusunu ayrıştırır.
     * Parçalanmış (fragmented) veya hatalı uzunluktaki paketleri reddeder.
     */
    fun parseUdpDnsQuery(packet: ByteArray, length: Int): DnsUdpQuery? {
        val info = parseHeader(packet, length) ?: return null
        if (info.protocol != PROTO_UDP || info.dstPort != PORT_DNS) return null

        val udpOffset = info.transportOffset
        return when (info.ipVersion) {
            4 -> {
                val totalLen = readUint16(packet, 2)
                val effectiveLen = minOf(length, totalLen)
                val fragField = readUint16(packet, 6)
                if ((fragField and 0x3FFF) != 0) return null
                if (effectiveLen < udpOffset + 8) return null
                val udpLen = readUint16(packet, udpOffset + 4)
                if (udpLen < 20 || udpOffset + udpLen > effectiveLen) return null
                DnsUdpQuery(
                    ipVersion = 4,
                    srcIp = packet.copyOfRange(12, 16),
                    dstIp = packet.copyOfRange(16, 20),
                    srcPort = info.srcPort,
                    dstPort = info.dstPort,
                    payload = packet.copyOfRange(udpOffset + 8, udpOffset + udpLen)
                )
            }

            6 -> {
                if (info.isFragmented) return null
                val payloadLen = readUint16(packet, 4)
                val effectiveLen = minOf(length, 40 + payloadLen)
                if (effectiveLen < udpOffset + 8) return null
                val udpLen = readUint16(packet, udpOffset + 4)
                if (udpLen < 20 || udpOffset + udpLen > effectiveLen) return null
                DnsUdpQuery(
                    ipVersion = 6,
                    srcIp = packet.copyOfRange(8, 24),
                    dstIp = packet.copyOfRange(24, 40),
                    srcPort = info.srcPort,
                    dstPort = info.dstPort,
                    payload = packet.copyOfRange(udpOffset + 8, udpOffset + udpLen)
                )
            }

            else -> null
        }
    }

    /**
     * DoH üzerinden alınan DNS wire yanıtını, kaynak/hedef IP ve portları ters çevirerek
     * checksum'ı hesaplanmış geçerli bir IPv4 veya IPv6 UDP yanıt paketine dönüştürür.
     */
    fun buildDnsUdpResponse(
        query: DnsUdpQuery,
        dnsResponse: ByteArray,
        maxPacketSize: Int = 4096
    ): ByteArray? {
        if (dnsResponse.size < 12) return null
        val udpLength = 8 + dnsResponse.size
        if (udpLength > 65535) return null

        return when (query.ipVersion) {
            4 -> buildIpv4UdpResponse(query, dnsResponse, udpLength, maxPacketSize)
            6 -> buildIpv6UdpResponse(query, dnsResponse, udpLength, maxPacketSize)
            else -> null
        }
    }

    fun parseHeader(packet: ByteArray, length: Int): PacketHeaderInfo? {
        if (length <= 0 || packet.size < length) return null
        val version = (packet[0].toInt() ushr 4) and 0x0F
        return when (version) {
            4 -> parseIpv4(packet, length)
            6 -> parseIpv6(packet, length)
            else -> null
        }
    }

    private fun parseIpv4(packet: ByteArray, length: Int): PacketHeaderInfo? {
        if (length < 20) return null
        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl + 4) return null

        val protocol = packet[9].toInt() and 0xFF
        val minTransportLen = if (protocol == PROTO_UDP) 8 else 4
        if (length < ihl + minTransportLen) return null

        val srcPort = readUint16(packet, ihl)
        val dstPort = readUint16(packet, ihl + 2)
        return PacketHeaderInfo(
            ipVersion = 4,
            protocol = protocol,
            srcPort = srcPort,
            dstPort = dstPort,
            transportOffset = ihl
        )
    }

    private fun parseIpv6(packet: ByteArray, length: Int): PacketHeaderInfo? {
        if (length < 40) return null
        var nextHeader = packet[6].toInt() and 0xFF
        var offset = 40
        var isFragmented = false

        // Standart IPv6 uzantı başlıklarını güvenli sınır kontrolüyle atla.
        var hops = 0
        while (isIpv6ExtensionHeader(nextHeader) && hops < 6) {
            if (nextHeader == 44) {
                isFragmented = true
            }
            if (length < offset + 2) return null
            val hdrNext = packet[offset].toInt() and 0xFF
            val extLenBytes = when (nextHeader) {
                44 -> 8 // Fragment header sabit 8 bayt
                51 -> ((packet[offset + 1].toInt() and 0xFF) + 2) * 4 // AH
                else -> ((packet[offset + 1].toInt() and 0xFF) + 1) * 8
            }
            if (extLenBytes <= 0 || length < offset + extLenBytes) return null
            offset += extLenBytes
            nextHeader = hdrNext
            hops++
        }

        val minTransportLen = if (nextHeader == PROTO_UDP) 8 else 4
        if (length < offset + minTransportLen) return null

        val srcPort = readUint16(packet, offset)
        val dstPort = readUint16(packet, offset + 2)
        return PacketHeaderInfo(
            ipVersion = 6,
            protocol = nextHeader,
            srcPort = srcPort,
            dstPort = dstPort,
            transportOffset = offset,
            isFragmented = isFragmented
        )
    }

    private fun isIpv6ExtensionHeader(nextHeader: Int): Boolean {
        return nextHeader == 0 ||  // Hop-by-Hop
            nextHeader == 43 ||    // Routing
            nextHeader == 44 ||    // Fragment
            nextHeader == 51 ||    // Authentication Header
            nextHeader == 60       // Destination Options
    }

    private fun buildIpv4UdpResponse(
        query: DnsUdpQuery,
        dnsResponse: ByteArray,
        udpLength: Int,
        maxPacketSize: Int
    ): ByteArray? {
        if (query.srcIp.size != 4 || query.dstIp.size != 4) return null
        val totalLength = 20 + udpLength
        if (totalLength > maxPacketSize) return null

        val out = ByteArray(totalLength)
        out[0] = 0x45.toByte()
        writeUint16(out, 2, totalLength)
        writeUint16(out, 6, 0x4000) // Don't Fragment
        out[8] = 64.toByte()
        out[9] = PROTO_UDP.toByte()
        System.arraycopy(query.dstIp, 0, out, 12, 4)
        System.arraycopy(query.srcIp, 0, out, 16, 4)
        writeUint16(out, 10, foldChecksum(sumBytes16(out, 0, 20)))

        writeUint16(out, 20, query.dstPort)
        writeUint16(out, 22, query.srcPort)
        writeUint16(out, 24, udpLength)
        System.arraycopy(dnsResponse, 0, out, 28, dnsResponse.size)

        var sum = sumBytes16(out, 12, 8)
        sum += PROTO_UDP.toLong()
        sum += udpLength.toLong()
        sum = sumBytes16(out, 20, udpLength, sum)
        val udpCs = foldChecksum(sum)
        writeUint16(out, 26, if (udpCs == 0) 0xFFFF else udpCs)
        return out
    }

    private fun buildIpv6UdpResponse(
        query: DnsUdpQuery,
        dnsResponse: ByteArray,
        udpLength: Int,
        maxPacketSize: Int
    ): ByteArray? {
        if (query.srcIp.size != 16 || query.dstIp.size != 16) return null
        val totalLength = 40 + udpLength
        if (totalLength > maxPacketSize) return null

        val out = ByteArray(totalLength)
        out[0] = 0x60.toByte()
        writeUint16(out, 4, udpLength)
        out[6] = PROTO_UDP.toByte()
        out[7] = 64.toByte()
        System.arraycopy(query.dstIp, 0, out, 8, 16)
        System.arraycopy(query.srcIp, 0, out, 24, 16)

        writeUint16(out, 40, query.dstPort)
        writeUint16(out, 42, query.srcPort)
        writeUint16(out, 44, udpLength)
        System.arraycopy(dnsResponse, 0, out, 48, dnsResponse.size)

        var sum = sumBytes16(out, 8, 32)
        sum += ((udpLength ushr 16) and 0xFFFF).toLong()
        sum += (udpLength and 0xFFFF).toLong()
        sum += PROTO_UDP.toLong()
        sum = sumBytes16(out, 40, udpLength, sum)
        val udpCs = foldChecksum(sum)
        writeUint16(out, 46, if (udpCs == 0) 0xFFFF else udpCs)
        return out
    }

    private fun sumBytes16(data: ByteArray, offset: Int, length: Int, initial: Long = 0L): Long {
        var sum = initial
        var i = offset
        val end = offset + length
        while (i + 1 < end) {
            val word = ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
            sum += word.toLong()
            i += 2
        }
        if (i < end) {
            val word = (data[i].toInt() and 0xFF) shl 8
            sum += word.toLong()
        }
        return sum
    }

    private fun foldChecksum(initialSum: Long): Int {
        var sum = initialSum
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFFL) + (sum ushr 16)
        }
        return (sum.inv() and 0xFFFFL).toInt()
    }

    private fun readUint16(data: ByteArray, offset: Int): Int {
        return ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)
    }

    private fun writeUint16(data: ByteArray, offset: Int, value: Int) {
        data[offset] = ((value ushr 8) and 0xFF).toByte()
        data[offset + 1] = (value and 0xFF).toByte()
    }
}
