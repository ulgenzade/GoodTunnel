package com.goodtunnel.app

import com.goodtunnel.app.profile.DpiRoutingMode
import com.goodtunnel.app.vpn.DpiEngineConfigBuilder
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DpiEngineConfigBuilderTest {

    @Test
    fun buildProxyArgs_buildsCleanTorstFallbackWithoutForcedProtoOrTrailingPassthrough() {
        val args = DpiEngineConfigBuilder.buildProxyArgs(
            rawProfileArgs = listOf("ciadpi", "--split", "1+s", "--disorder", "3+s", "--tlsrec", "1+s"),
            socksHost = "127.0.0.1",
            socksPort = 34567,
            routingMode = DpiRoutingMode.ALL_EXCEPT_BYPASS,
            hostsFilePath = null,
            dropQuic = true
        ).toList()

        assertEquals(
            listOf(
                "-i", "127.0.0.1",
                "-p", "34567",
                "-T", "4:2048",
                "--split", "1+s", "--disorder", "3+s", "--tlsrec", "1+s",
                "-A", "torst,redirect",
                "--split", "1", "--split", "1+s", "--tlsrec", "1+s", "--mod-http", "h,d"
            ),
            args
        )
        assertEquals(8500, DpiEngineConfigBuilder.DEFAULT_TUN_MTU)
        assertFalse(args.contains("-u"))
        assertFalse(args.contains("--fake"))
        assertFalse(args.contains("-K"))
        assertFalse(args.contains("u"))
        assertFalse(args.contains("-a"))
    }

    @Test
    fun buildProxyArgs_preservesExplicitProtoWithoutInjectingUdpFakeGroup() {
        val argsWithProto = DpiEngineConfigBuilder.buildProxyArgs(
            rawProfileArgs = listOf("--proto", "t", "--split", "1+s", "--tlsrec", "1+s"),
            socksPort = 41234,
            dropQuic = false
        ).toList()

        assertEquals(
            listOf(
                "-i", "127.0.0.1",
                "-p", "41234",
                "-T", "4:2048",
                "--proto", "t", "--split", "1+s", "--tlsrec", "1+s",
                "-A", "torst,redirect",
                "--disorder", "1+s", "--tlsrec", "1+s", "--mod-http", "h,d"
            ),
            argsWithProto
        )
        assertFalse(argsWithProto.contains("-u"))
        assertFalse(argsWithProto.contains("--fake"))
        assertFalse(argsWithProto.contains("-a"))
    }

    @Test
    fun buildProxyArgs_neverInjectsDestructiveFlags() {
        val args = DpiEngineConfigBuilder.buildProxyArgs(
            rawProfileArgs = listOf("--disorder", "3+s", "--tlsrec", "3+s", "-L", "s", "-u", "60"),
            hostsFilePath = "/data/bypass.txt",
            routingMode = DpiRoutingMode.ALL_EXCEPT_BYPASS,
            dropQuic = true
        ).toList()

        assertFalse(args.contains("-L"))
        assertFalse(args.contains("-W"))
        assertFalse(args.contains("-/"))
        assertFalse(args.contains("ssl_err"))
        assertFalse(args.contains("--oob"))
        assertFalse(args.contains("-K"))
        assertFalse(args.contains("-u"))
        assertFalse(args.contains("--fake"))
        assertFalse(args.contains("-a"))
        assertEquals(
            listOf(
                "-T", "4:2048",
                "-H", "/data/bypass.txt", "-A", "n",
                "--disorder", "3+s", "--tlsrec", "3+s",
                "-A", "torst,redirect",
                "--split", "1", "--split", "1+s", "--tlsrec", "1+s", "--mod-http", "h,d"
            ),
            args.drop(4)
        )
    }

    @Test
    fun buildProxyArgs_omitsAutoFallbackWhenDisabled() {
        val args = DpiEngineConfigBuilder.buildProxyArgs(
            rawProfileArgs = listOf("--disorder", "3+s", "--tlsrec", "3+s"),
            socksPort = 34568,
            includeAutoFallback = false
        ).toList()

        assertEquals(
            listOf(
                "-i", "127.0.0.1",
                "-p", "34568",
                "--disorder", "3+s", "--tlsrec", "3+s"
            ),
            args
        )
        assertFalse(args.contains("-T"))
        assertFalse(args.contains("-A"))
    }

    @Test
    fun allocateRandomLoopbackPort_returnsDynamicPortExcludingBusyOrExcludedPort() {
        val excluded = DpiEngineConfigBuilder.allocateRandomLoopbackPort()
        assertTrue(excluded in DpiEngineConfigBuilder.DYNAMIC_PORT_MIN until (DpiEngineConfigBuilder.DYNAMIC_PORT_MIN + DpiEngineConfigBuilder.DYNAMIC_PORT_SPAN))

        val next = DpiEngineConfigBuilder.allocateRandomLoopbackPort(excludePort = excluded)
        assertNotEquals(excluded, next)
        assertTrue(next in DpiEngineConfigBuilder.DYNAMIC_PORT_MIN until (DpiEngineConfigBuilder.DYNAMIC_PORT_MIN + DpiEngineConfigBuilder.DYNAMIC_PORT_SPAN))
    }

    @Test
    fun awaitSocks5Ready_verifiesRealSocks5HandshakeAndRejectsInvalidGreeting() = runBlocking {
        ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).use { server ->
            val port = server.localPort
            val worker = thread(start = true) {
                server.accept().use { client ->
                    val buf = ByteArray(3)
                    val read = client.getInputStream().read(buf)
                    if (read == 3 && buf[0] == 0x05.toByte() && buf[1] == 0x01.toByte() && buf[2] == 0x00.toByte()) {
                        client.getOutputStream().write(byteArrayOf(0x05, 0x00))
                        client.getOutputStream().flush()
                    }
                }
            }
            assertTrue(DpiEngineConfigBuilder.awaitSocks5Ready("127.0.0.1", port, maxWaitMs = 1000L))
            worker.join(1000L)
        }

        ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).use { badServer ->
            val badPort = badServer.localPort
            val worker = thread(start = true) {
                while (!badServer.isClosed) {
                    val client = runCatching { badServer.accept() }.getOrNull() ?: break
                    client.use { socket ->
                        socket.getOutputStream().write(byteArrayOf(0x04, 0x00))
                        socket.getOutputStream().flush()
                    }
                }
            }
            assertFalse(DpiEngineConfigBuilder.awaitSocks5Ready("127.0.0.1", badPort, maxWaitMs = 160L))
            badServer.close()
            worker.join(1000L)
        }
    }

    @Test
    fun mediaBypassDomainsIncludeYoutubeAndArePrependedInBypassMode() {
        val mediaDomains = com.goodtunnel.app.vpn.GoodTunnelVpnService.DEFAULT_MEDIA_BYPASS_DOMAINS
        assertTrue(mediaDomains.contains("youtube.com"))
        assertTrue(mediaDomains.contains("googlevideo.com"))
        assertTrue(mediaDomains.contains("youtubei.googleapis.com"))

        val args = DpiEngineConfigBuilder.buildProxyArgs(
            rawProfileArgs = listOf("--split", "1", "--split", "1+s", "--tlsrec", "1+s"),
            routingMode = DpiRoutingMode.ALL_EXCEPT_BYPASS,
            hostsFilePath = "/data/bypass_hosts.txt",
            dropQuic = true
        ).toList()

        val hostsIdx = args.indexOf("-H")
        assertTrue(hostsIdx >= 0)
        assertEquals("/data/bypass_hosts.txt", args[hostsIdx + 1])
        assertEquals("-A", args[hostsIdx + 2])
        assertEquals("n", args[hostsIdx + 3])
    }
}
