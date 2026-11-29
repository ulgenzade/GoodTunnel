package com.goodtunnel.app

import com.goodtunnel.app.vpn.PacketFilter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PacketFilterTest {

    @Test
    fun ipv4Udp443_shouldDropQuicReturnsTrue() {
        val packet = buildIpv4Packet(protocol = 17, srcPort = 54321, dstPort = 443)
        assertTrue(PacketFilter.shouldDropQuic(packet, packet.size))
        assertFalse(PacketFilter.isDnsPacket(packet, packet.size))
    }

    @Test
    fun ipv4Udp53_isDnsPacketReturnsTrue() {
        val packet = buildIpv4Packet(protocol = 17, srcPort = 51234, dstPort = 53)
        assertTrue(PacketFilter.isDnsPacket(packet, packet.size))
        assertFalse(PacketFilter.shouldDropQuic(packet, packet.size))
    }

    @Test
    fun ipv4Tcp443_shouldDropQuicReturnsFalse() {
        val packet = buildIpv4Packet(protocol = 6, srcPort = 54321, dstPort = 443)
        assertFalse(PacketFilter.shouldDropQuic(packet, packet.size))
        assertFalse(PacketFilter.isDnsPacket(packet, packet.size))
    }

    @Test
    fun ipv6Udp443_shouldDropQuicReturnsTrue() {
        val packet = buildIpv6Packet(nextHeader = 17, srcPort = 54321, dstPort = 443)
        assertTrue(PacketFilter.shouldDropQuic(packet, packet.size))
        assertFalse(PacketFilter.isDnsPacket(packet, packet.size))
    }

    @Test
    fun ipv6Udp53AndTcp443_handledCorrectly() {
        val ipv6Dns = buildIpv6Packet(nextHeader = 17, srcPort = 40000, dstPort = 53)
        val ipv6TcpHttps = buildIpv6Packet(nextHeader = 6, srcPort = 40000, dstPort = 443)

        assertTrue(PacketFilter.isDnsPacket(ipv6Dns, ipv6Dns.size))
        assertFalse(PacketFilter.shouldDropQuic(ipv6Dns, ipv6Dns.size))
        assertFalse(PacketFilter.shouldDropQuic(ipv6TcpHttps, ipv6TcpHttps.size))
    }

    @Test
    fun malformedOrTruncatedPackets_doNotMatch() {
        assertFalse(PacketFilter.shouldDropQuic(ByteArray(0), 0))
        assertFalse(PacketFilter.shouldDropQuic(ByteArray(10), 10))
        assertFalse(PacketFilter.isDnsPacket(ByteArray(12), 12))
    }

    @Test
    fun parseUdpDnsQuery_ipv4ValidQuery_extractsAddressesPortsAndPayload() {
        val srcIp = byteArrayOf(10, 8, 0, 2)
        val dstIp = byteArrayOf(1, 1, 1, 1)
        val dnsPayload = byteArrayOf(
            0x12, 0x34, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00, 0x03, 'a'.code.toByte(), 'p'.code.toByte(), 'i'.code.toByte(), 0x00
        )
        val packet = buildIpv4UdpDnsPacket(srcIp, dstIp, srcPort = 55123, dstPort = 53, payload = dnsPayload)

        val query = PacketFilter.parseUdpDnsQuery(packet, packet.size)
        assertNotNull(query)
        query!!
        assertEquals(4, query.ipVersion)
        assertArrayEquals(srcIp, query.srcIp)
        assertArrayEquals(dstIp, query.dstIp)
        assertEquals(55123, query.srcPort)
        assertEquals(53, query.dstPort)
        assertArrayEquals(dnsPayload, query.payload)
    }

    @Test
    fun parseUdpDnsQuery_ipv4FragmentedOrShortUdp_returnsNull() {
        val srcIp = byteArrayOf(10, 8, 0, 2)
        val dstIp = byteArrayOf(8, 8, 8, 8)
        val dnsPayload = ByteArray(16) { it.toByte() }
        val fragmented = buildIpv4UdpDnsPacket(srcIp, dstIp, srcPort = 55123, dstPort = 53, payload = dnsPayload, fragField = 0x2001)
        assertNull(PacketFilter.parseUdpDnsQuery(fragmented, fragmented.size))

        val tooShortDns = buildIpv4UdpDnsPacket(srcIp, dstIp, srcPort = 55123, dstPort = 53, payload = ByteArray(8))
        assertNull(PacketFilter.parseUdpDnsQuery(tooShortDns, tooShortDns.size))
    }

    @Test
    fun parseUdpDnsQuery_ipv6ValidQuery_extractsAddressesPortsAndPayload() {
        val srcIp = byteArrayOf(0xFD.toByte(), 0x00, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 2)
        val dstIp = byteArrayOf(0x26, 0x06, 0x47, 0x00, 0x47, 0x00, 0, 0, 0, 0, 0, 0, 0, 0, 0x11, 0x11)
        val dnsPayload = byteArrayOf(
            0xAB.toByte(), 0xCD.toByte(), 0x01, 0x00, 0x00, 0x01, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00, 0x01, 'x'.code.toByte(), 0x00
        )
        val packet = buildIpv6UdpDnsPacket(srcIp, dstIp, srcPort = 49152, dstPort = 53, payload = dnsPayload)

        val query = PacketFilter.parseUdpDnsQuery(packet, packet.size)
        assertNotNull(query)
        query!!
        assertEquals(6, query.ipVersion)
        assertArrayEquals(srcIp, query.srcIp)
        assertArrayEquals(dstIp, query.dstIp)
        assertEquals(49152, query.srcPort)
        assertEquals(53, query.dstPort)
        assertArrayEquals(dnsPayload, query.payload)
    }

    @Test
    fun buildDnsUdpResponse_ipv4_swapsEndpointsAndProducesValidChecksums() {
        val srcIp = byteArrayOf(10, 0, 0, 2)
        val dstIp = byteArrayOf(1, 1, 1, 1)
        val queryPayload = ByteArray(20) { (it + 1).toByte() }
        val queryPacket = buildIpv4UdpDnsPacket(srcIp, dstIp, srcPort = 53001, dstPort = 53, payload = queryPayload)
        val query = PacketFilter.parseUdpDnsQuery(queryPacket, queryPacket.size)!!

        val dnsResponse = ByteArray(29) { (0x80 + it).toByte() }
        val responsePacket = PacketFilter.buildDnsUdpResponse(query, dnsResponse)
        assertNotNull(responsePacket)
        responsePacket!!

        assertEquals(20 + 8 + dnsResponse.size, responsePacket.size)
        assertEquals(0x45, responsePacket[0].toInt() and 0xFF)
        assertEquals(17, responsePacket[9].toInt() and 0xFF)
        assertTrue(PacketFilter.isDnsPacket(responsePacket, responsePacket.size))

        // Kaynak ve hedef IP ters çevrilmiş olmalı
        assertArrayEquals(dstIp, responsePacket.copyOfRange(12, 16))
        assertArrayEquals(srcIp, responsePacket.copyOfRange(16, 20))

        // Kaynak ve hedef port ters çevrilmiş olmalı
        assertEquals(53, readUint16(responsePacket, 20))
        assertEquals(53001, readUint16(responsePacket, 22))
        assertEquals(8 + dnsResponse.size, readUint16(responsePacket, 24))
        assertArrayEquals(dnsResponse, responsePacket.copyOfRange(28, responsePacket.size))

        // IPv4 başlık checksum doğrulaması (16-bit one's complement toplamı 0xFFFF olmalı)
        val ipHeaderSum = onesComplementFoldNoInvert(sumBytes16(responsePacket, 0, 20))
        assertEquals(0xFFFF, ipHeaderSum)

        // IPv4 UDP checksum doğrulaması (pseudo-header + UDP toplamı 0xFFFF olmalı)
        val udpLen = 8 + dnsResponse.size
        var udpPseudoSum = sumBytes16(responsePacket, 12, 8)
        udpPseudoSum += 17L
        udpPseudoSum += udpLen.toLong()
        udpPseudoSum = sumBytes16(responsePacket, 20, udpLen, udpPseudoSum)
        assertEquals(0xFFFF, onesComplementFoldNoInvert(udpPseudoSum))
    }

    @Test
    fun buildDnsUdpResponse_ipv6_swapsEndpointsAndProducesValidChecksums() {
        val srcIp = byteArrayOf(0xFD.toByte(), 0x00, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 2)
        val dstIp = byteArrayOf(0x20, 0x01, 0x48, 0x60, 0x48, 0x60, 0, 0, 0, 0, 0, 0, 0, 0, 0x88.toByte(), 0x88.toByte())
        val queryPayload = ByteArray(18) { (it + 3).toByte() }
        val queryPacket = buildIpv6UdpDnsPacket(srcIp, dstIp, srcPort = 61234, dstPort = 53, payload = queryPayload)
        val query = PacketFilter.parseUdpDnsQuery(queryPacket, queryPacket.size)!!

        val dnsResponse = ByteArray(33) { (0x40 + it).toByte() }
        val responsePacket = PacketFilter.buildDnsUdpResponse(query, dnsResponse)
        assertNotNull(responsePacket)
        responsePacket!!

        assertEquals(40 + 8 + dnsResponse.size, responsePacket.size)
        assertEquals(0x60, responsePacket[0].toInt() and 0xFF)
        assertEquals(17, responsePacket[6].toInt() and 0xFF)
        assertTrue(PacketFilter.isDnsPacket(responsePacket, responsePacket.size))

        // Kaynak ve hedef IP ters çevrilmiş olmalı
        assertArrayEquals(dstIp, responsePacket.copyOfRange(8, 24))
        assertArrayEquals(srcIp, responsePacket.copyOfRange(24, 40))

        // Kaynak ve hedef port ters çevrilmiş olmalı
        assertEquals(53, readUint16(responsePacket, 40))
        assertEquals(61234, readUint16(responsePacket, 42))
        val udpLen = 8 + dnsResponse.size
        assertEquals(udpLen, readUint16(responsePacket, 44))
        assertArrayEquals(dnsResponse, responsePacket.copyOfRange(48, responsePacket.size))

        // IPv6 UDP checksum doğrulaması (pseudo-header + UDP toplamı 0xFFFF olmalı)
        var udpPseudoSum = sumBytes16(responsePacket, 8, 32)
        udpPseudoSum += ((udpLen ushr 16) and 0xFFFF).toLong()
        udpPseudoSum += (udpLen and 0xFFFF).toLong()
        udpPseudoSum += 17L
        udpPseudoSum = sumBytes16(responsePacket, 40, udpLen, udpPseudoSum)
        assertEquals(0xFFFF, onesComplementFoldNoInvert(udpPseudoSum))
    }

    @Test
    fun buildDnsUdpResponse_invalidInputs_returnsNull() {
        val query = PacketFilter.DnsUdpQuery(
            ipVersion = 4,
            srcIp = byteArrayOf(10, 0, 0, 2),
            dstIp = byteArrayOf(1, 1, 1, 1),
            srcPort = 50000,
            dstPort = 53,
            payload = ByteArray(16)
        )
        assertNull(PacketFilter.buildDnsUdpResponse(query, ByteArray(11)))
        assertNull(PacketFilter.buildDnsUdpResponse(query, ByteArray(64), maxPacketSize = 50))
    }

    private fun buildIpv4UdpDnsPacket(
        srcIp: ByteArray,
        dstIp: ByteArray,
        srcPort: Int,
        dstPort: Int,
        payload: ByteArray,
        fragField: Int = 0x4000
    ): ByteArray {
        val udpLen = 8 + payload.size
        val totalLen = 20 + udpLen
        val packet = ByteArray(totalLen)
        packet[0] = 0x45.toByte()
        writeUint16(packet, 2, totalLen)
        writeUint16(packet, 6, fragField)
        packet[8] = 64.toByte()
        packet[9] = 17.toByte()
        System.arraycopy(srcIp, 0, packet, 12, 4)
        System.arraycopy(dstIp, 0, packet, 16, 4)
        writeUint16(packet, 20, srcPort)
        writeUint16(packet, 22, dstPort)
        writeUint16(packet, 24, udpLen)
        System.arraycopy(payload, 0, packet, 28, payload.size)
        return packet
    }

    private fun buildIpv6UdpDnsPacket(
        srcIp: ByteArray,
        dstIp: ByteArray,
        srcPort: Int,
        dstPort: Int,
        payload: ByteArray
    ): ByteArray {
        val udpLen = 8 + payload.size
        val packet = ByteArray(40 + udpLen)
        packet[0] = 0x60.toByte()
        writeUint16(packet, 4, udpLen)
        packet[6] = 17.toByte()
        packet[7] = 64.toByte()
        System.arraycopy(srcIp, 0, packet, 8, 16)
        System.arraycopy(dstIp, 0, packet, 24, 16)
        writeUint16(packet, 40, srcPort)
        writeUint16(packet, 42, dstPort)
        writeUint16(packet, 44, udpLen)
        System.arraycopy(payload, 0, packet, 48, payload.size)
        return packet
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

    private fun onesComplementFoldNoInvert(initialSum: Long): Int {
        var sum = initialSum
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFFL) + (sum ushr 16)
        }
        return (sum and 0xFFFFL).toInt()
    }

    private fun readUint16(data: ByteArray, offset: Int): Int {
        return ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)
    }

    private fun buildIpv4Packet(protocol: Int, srcPort: Int, dstPort: Int): ByteArray {
        val transportLen = if (protocol == 17) 8 else 20
        val packet = ByteArray(20 + transportLen)
        packet[0] = 0x45.toByte() // IPv4, IHL = 5 (20 bayt)
        packet[9] = protocol.toByte()
        writeUint16(packet, 20, srcPort)
        writeUint16(packet, 22, dstPort)
        return packet
    }

    private fun buildIpv6Packet(nextHeader: Int, srcPort: Int, dstPort: Int): ByteArray {
        val transportLen = if (nextHeader == 17) 8 else 20
        val packet = ByteArray(40 + transportLen)
        packet[0] = 0x60.toByte() // IPv6
        packet[6] = nextHeader.toByte()
        writeUint16(packet, 40, srcPort)
        writeUint16(packet, 42, dstPort)
        return packet
    }

    private fun writeUint16(data: ByteArray, offset: Int, value: Int) {
        data[offset] = ((value ushr 8) and 0xFF).toByte()
        data[offset + 1] = (value and 0xFF).toByte()
    }
}
