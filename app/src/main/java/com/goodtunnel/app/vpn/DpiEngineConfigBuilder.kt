package com.goodtunnel.app.vpn

import com.goodtunnel.app.profile.DpiRoutingMode
import com.goodtunnel.app.profile.ProfileRepository
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * ByeByeDPI ve SplitWire-Turkey mimarisi temel alınarak yeniden tasarlanan
 * merkezi DPI motoru yapılandırma, dinamik port tahsisi ve SOCKS5 hazır olma doğrulayıcısı.
 */
object DpiEngineConfigBuilder {
    const val SOCKS_HOST = "127.0.0.1"
    const val DEFAULT_SOCKS_PORT = 10808
    const val DEFAULT_TUN_MTU = 1400
    const val DYNAMIC_PORT_MIN = 20000
    const val DYNAMIC_PORT_SPAN = 40000
    const val HANDSHAKE_TCP_TIMEOUT_ARG = "2.5:2048"
    const val CACHE_TTL_SECONDS = "600"

    private val portRandom = SecureRandom()

    private val DEFAULT_FALLBACK_PRIMARY_ARGS = listOf("--split", "1+s", "--tlsrec", "1+s")
    private val FALLBACK_CLEAN_TLSREC = listOf("--split", "1", "--split", "1+s", "--tlsrec", "1+s", "--mod-http", "h,d")
    private val FALLBACK_LIGHT_DISORDER = listOf("--disorder", "1+s", "--tlsrec", "1+s", "--mod-http", "h,d")
    private val FALLBACK_FAKE_TTL = listOf("--fake", "-1", "--ttl", "5", "--split", "1+s", "--tlsrec", "1+s", "--mod-http", "h,d")

    private data class ParsedProfileGroups(
        val firstGroup: List<String>,
        val extraGroups: List<Pair<String, List<String>>>
    )

    /**
     * Yerel loopback (`127.0.0.1`) üzerinde kriptografik rastgele, boşta bir TCP portu tahsis eder.
     */
    fun allocateRandomLoopbackPort(excludePort: Int = 0): Int {
        val loopback = InetAddress.getByName(SOCKS_HOST)
        repeat(24) {
            val candidate = DYNAMIC_PORT_MIN + portRandom.nextInt(DYNAMIC_PORT_SPAN)
            if (candidate == excludePort) return@repeat
            val available = runCatching {
                ServerSocket().use { socket ->
                    socket.reuseAddress = true
                    socket.bind(InetSocketAddress(loopback, candidate), 1)
                    true
                }
            }.getOrDefault(false)
            if (available) return candidate
        }
        return ServerSocket(0, 1, loopback).use { it.localPort }
    }

    /**
     * Yerel `ciadpi` SOCKS5 sunucusunun yalnızca TCP port açmasını değil, gerçek
     * SOCKS5 el sıkışmasını (`0x05 0x01 0x00` -> `0x05 0x00`) kabul ettiğini doğrular.
     */
    suspend fun awaitSocks5Ready(
        host: String = SOCKS_HOST,
        port: Int,
        maxWaitMs: Long = 1500L
    ): Boolean {
        if (port !in 1..65535) return false
        val deadlineNs = System.nanoTime() + maxWaitMs * 1_000_000L
        while (System.nanoTime() < deadlineNs) {
            val ready = withContext(Dispatchers.IO) {
                runCatching {
                    Socket().use { socket ->
                        socket.connect(InetSocketAddress(host, port), 150)
                        socket.soTimeout = 200
                        val out = socket.getOutputStream()
                        out.write(byteArrayOf(0x05, 0x01, 0x00))
                        out.flush()

                        val response = ByteArray(2)
                        val input = socket.getInputStream()
                        var read = 0
                        while (read < response.size) {
                            val count = input.read(response, read, response.size - read)
                            if (count <= 0) break
                            read += count
                        }
                        read == 2 &&
                            response[0] == 0x05.toByte() &&
                            response[1] == 0x00.toByte()
                    }
                }.getOrDefault(false)
            }
            if (ready) return true
            delay(40L)
        }
        return false
    }

    /**
     * Profilin ham `ciadpi` argümanlarını temizler, yönlendirme (`-H`) kurallarını uygular
     * ve çoklu grup tanımlı değilse tek bir temiz `-A torst` fallback grubu ile güçlendirir.
     */
    fun buildProxyArgs(
        rawProfileArgs: List<String>,
        socksHost: String = SOCKS_HOST,
        socksPort: Int = DEFAULT_SOCKS_PORT,
        routingMode: DpiRoutingMode = DpiRoutingMode.ALL_EXCEPT_BYPASS,
        hostsFilePath: String? = null,
        @Suppress("UNUSED_PARAMETER") dropQuic: Boolean = true,
        includeAutoFallback: Boolean = true
    ): Array<String> {
        // JNI katmanı (goodtunnel_jni.c) argv[0] = "ciadpi" değerini otomatik başa ekler.
        val sanitized = ProfileRepository.sanitizeCiadpiArgs(
            rawProfileArgs.dropWhile { it == "ciadpi" }
        )
        val parsed = parseProfileGroups(sanitized)

        val args = ArrayList<String>(sanitized.size + 40)
        args.add("-i")
        args.add(socksHost)
        args.add("-p")
        args.add(socksPort.toString())

        if (includeAutoFallback && !hasTcpTimeoutFlag(sanitized)) {
            args.add("-T")
            args.add(HANDSHAKE_TCP_TIMEOUT_ARG)
        }

        when {
            routingMode == DpiRoutingMode.ALL_EXCEPT_BYPASS && hostsFilePath != null -> {
                // Grup 0: bypass domainleri dokunulmadan geçer (-H ... -A n).
                args.add("-H")
                args.add(hostsFilePath)
                args.add("-A")
                args.add("n")
                args.addAll(parsed.firstGroup)
                parsed.extraGroups.forEach { (trigger, groupArgs) ->
                    args.add("-A")
                    args.add(trigger)
                    args.addAll(groupArgs)
                }
            }

            routingMode == DpiRoutingMode.ONLY_TARGET_DOMAINS && hostsFilePath != null -> {
                args.add("-H")
                args.add(hostsFilePath)
                args.addAll(parsed.firstGroup)
                parsed.extraGroups.forEach { (trigger, groupArgs) ->
                    args.add("-A")
                    args.add(trigger)
                    args.add("-H")
                    args.add(hostsFilePath)
                    args.addAll(groupArgs)
                }
            }

            else -> {
                args.addAll(parsed.firstGroup)
                parsed.extraGroups.forEach { (trigger, groupArgs) ->
                    args.add("-A")
                    args.add(trigger)
                    args.addAll(groupArgs)
                }
            }
        }

        if (includeAutoFallback && parsed.extraGroups.isEmpty()) {
            val secondStageArgs = if (usesCleanSplitTlsRec1s(parsed.firstGroup)) {
                FALLBACK_LIGHT_DISORDER
            } else {
                FALLBACK_CLEAN_TLSREC
            }
            if (parsed.firstGroup != secondStageArgs) {
                args.add("-A")
                args.add("torst,redirect")
                if (routingMode == DpiRoutingMode.ONLY_TARGET_DOMAINS && hostsFilePath != null) {
                    args.add("-H")
                    args.add(hostsFilePath)
                }
                args.add("-u")
                args.add(CACHE_TTL_SECONDS)
                args.addAll(secondStageArgs)
            }
            if (!hasFakeFlag(parsed.firstGroup)) {
                args.add("-A")
                args.add("torst,redirect")
                if (routingMode == DpiRoutingMode.ONLY_TARGET_DOMAINS && hostsFilePath != null) {
                    args.add("-H")
                    args.add(hostsFilePath)
                }
                args.add("-u")
                args.add(CACHE_TTL_SECONDS)
                args.addAll(FALLBACK_FAKE_TTL)
            }
        }

        return args.toTypedArray()
    }

    private fun hasTcpTimeoutFlag(args: List<String>): Boolean =
        args.any { token ->
            token == "-T" || token == "--tcp-timeout" ||
                (token.startsWith("-T") && token.length > 2) ||
                token.startsWith("--tcp-timeout=")
        }

    private fun hasFakeFlag(groupArgs: List<String>): Boolean =
        groupArgs.any { token ->
            token == "-f" || token == "--fake" ||
                (token.startsWith("-f") && token.length > 2) ||
                token.startsWith("--fake=")
        }

    private fun usesCleanSplitTlsRec1s(groupArgs: List<String>): Boolean {
        val hasDisorderOrFake = groupArgs.any { token ->
            token == "-d" || token == "--disorder" ||
                (token.startsWith("-d") && token.length > 2) ||
                token.startsWith("--disorder=") ||
                token == "-f" || token == "--fake" ||
                (token.startsWith("-f") && token.length > 2) ||
                token.startsWith("--fake=")
        }
        if (hasDisorderOrFake) return false
        return groupArgs.zipWithNext().any { (flag, value) ->
            (flag == "-r" || flag == "--tlsrec") && value == "1+s"
        } || groupArgs.any { it == "-r1+s" || it == "--tlsrec=1+s" }
    }

    private fun parseProfileGroups(sanitized: List<String>): ParsedProfileGroups {
        var firstGroup: List<String>? = null
        val extraGroups = ArrayList<Pair<String, List<String>>>()
        var currentGroup = ArrayList<String>()
        var pendingTrigger: String? = null

        var i = 0
        while (i < sanitized.size) {
            val token = sanitized[i]
            when {
                token == "-L" || token == "--auto-mode" ||
                    token == "-u" || token == "--cache-ttl" -> {
                    i += if (i + 1 < sanitized.size) 2 else 1
                }

                (token.startsWith("-L") && token.length > 2) ||
                    token.startsWith("--auto-mode=") ||
                    (token.startsWith("-u") && token.length > 2) ||
                    token.startsWith("--cache-ttl=") -> {
                    i++
                }

                token == "-A" || token == "--auto" -> {
                    val trigger = sanitized.getOrNull(i + 1)
                    if (trigger != null) {
                        if (pendingTrigger == null) {
                            firstGroup = currentGroup.toList()
                        } else if (currentGroup.isNotEmpty()) {
                            extraGroups.add(pendingTrigger to currentGroup.toList())
                        }
                        currentGroup = ArrayList()
                        pendingTrigger = trigger
                        i += 2
                    } else {
                        i++
                    }
                }

                (token.startsWith("-A") && token.length > 2) ||
                    token.startsWith("--auto=") -> {
                    val trigger = if (token.startsWith("--auto=")) {
                        token.substringAfter('=')
                    } else {
                        token.substring(2)
                    }
                    if (pendingTrigger == null) {
                        firstGroup = currentGroup.toList()
                    } else if (currentGroup.isNotEmpty()) {
                        extraGroups.add(pendingTrigger to currentGroup.toList())
                    }
                    currentGroup = ArrayList()
                    pendingTrigger = trigger
                    i++
                }

                else -> {
                    currentGroup.add(token)
                    i++
                }
            }
        }

        if (pendingTrigger == null) {
            firstGroup = currentGroup.toList()
        } else if (currentGroup.isNotEmpty()) {
            extraGroups.add(pendingTrigger to currentGroup.toList())
        }

        val normalizedFirst = firstGroup?.takeIf { it.isNotEmpty() } ?: DEFAULT_FALLBACK_PRIMARY_ARGS
        return ParsedProfileGroups(
            firstGroup = normalizedFirst,
            extraGroups = extraGroups
        )
    }
}
