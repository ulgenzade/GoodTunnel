package com.goodtunnel.app.nativebridge

/**
 * Callback interface invoked from native sockets to protect outgoing connections
 * against VPN routing loops via [android.net.VpnService.protect].
 */
fun interface SocketProtector {
    fun protect(fd: Int): Boolean
}

data class TunnelStats(
    val txPackets: Long = 0L,
    val txBytes: Long = 0L,
    val rxPackets: Long = 0L,
    val rxBytes: Long = 0L
)

/**
 * JNI bridge for GoodTunnel native engines (ciadpi SOCKS5 proxy and hev-socks5-tunnel).
 * Provides graceful fallback when the native shared library is unavailable.
 */
object NativeEngineBridge {
    private const val NATIVE_LIBRARY_NAME = "goodtunnel_jni"
    private const val ERR_NATIVE_UNAVAILABLE = -100

    private val nativeLoaded: Boolean = try {
        System.loadLibrary(NATIVE_LIBRARY_NAME)
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    } catch (_: SecurityException) {
        false
    }

    fun isNativeLoaded(): Boolean = nativeLoaded

    fun startProxy(
        args: Array<String>,
        protector: SocketProtector,
        requireSocketProtect: Boolean = false
    ): Int {
        if (!nativeLoaded) return ERR_NATIVE_UNAVAILABLE
        return nativeStartProxy(args, protector, requireSocketProtect)
    }

    fun stopProxy() {
        if (!nativeLoaded) return
        nativeStopProxy()
    }

    fun startTunnel(
        tunFd: Int,
        socksHost: String,
        socksPort: Int,
        udpMode: String = "udp",
        mtu: Int = 8500
    ): Int {
        if (!nativeLoaded) return ERR_NATIVE_UNAVAILABLE
        return nativeStartTunnel(tunFd, socksHost, socksPort, udpMode, mtu)
    }

    fun stopTunnel() {
        if (!nativeLoaded) return
        nativeStopTunnel()
    }

    fun setDropQuic(enabled: Boolean) {
        if (!nativeLoaded) return
        nativeSetDropQuic(enabled)
    }

    fun setDohPort(port: Int) {
        if (!nativeLoaded) return
        nativeSetDohPort(port)
    }

    fun getTunnelStats(): TunnelStats {
        if (!nativeLoaded) return TunnelStats()
        val raw = try {
            nativeGetTunnelStats()
        } catch (_: Throwable) {
            return TunnelStats()
        }
        if (raw.size < 4) return TunnelStats()
        return TunnelStats(
            txPackets = raw[0],
            txBytes = raw[1],
            rxPackets = raw[2],
            rxBytes = raw[3]
        )
    }

    private external fun nativeStartProxy(
        args: Array<String>,
        protector: SocketProtector,
        requireSocketProtect: Boolean
    ): Int
    private external fun nativeStopProxy()
    private external fun nativeStartTunnel(
        tunFd: Int,
        socksHost: String,
        socksPort: Int,
        udpMode: String,
        mtu: Int
    ): Int
    private external fun nativeStopTunnel()
    private external fun nativeGetTunnelStats(): LongArray
    private external fun nativeSetDropQuic(enabled: Boolean)
    private external fun nativeSetDohPort(port: Int)
}
