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
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SpeedTestPhase {
    IDLE,
    PING,
    DOWNLOAD,
    UPLOAD,
    COMPLETED,
    ERROR
}

data class SpeedTestResult(
    val phase: SpeedTestPhase = SpeedTestPhase.IDLE,
    val progress: Float = 0f,
    val pingMs: Long? = null,
    val jitterMs: Long? = null,
    val downloadMbps: Double? = null,
    val uploadMbps: Double? = null,
    val viaTunnel: Boolean = false,
    val serverLabel: String = "Cloudflare Edge",
    val errorMessage: String? = null
)

object SpeedTestEngine {
    const val SPEEDTEST_HOST = "speed.cloudflare.com"
    const val SPEEDTEST_PORT = 443

    private const val USER_AGENT = "GoodTunnel/1.0"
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
    private const val DOH_TIMEOUT_MS = 2500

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

    suspend fun runSpeedTest(
        socksProxyPort: Int? = null,
        onUpdate: (SpeedTestResult) -> Unit = {}
    ): SpeedTestResult = withContext(Dispatchers.IO) {
        val viaTunnel = socksProxyPort != null
        var latestResult = SpeedTestResult(
            phase = SpeedTestPhase.PING,
            progress = 0.05f,
            viaTunnel = viaTunnel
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

            val resolvedIp = resolveIpv4Address()

            // Aşama 1: PING & JITTER (progress 0.05 -> 0.20)
            val (pingMs, jitterMs) = measurePingAndJitter(
                resolvedIp = resolvedIp,
                socksProxyPort = socksProxyPort,
                activeSockets = activeSockets,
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

    private suspend fun resolveIpv4Address(): String? {
        val dohResolved = DohResolver.resolveHost(
            hostname = SPEEDTEST_HOST,
            preset = DohPreset.CLOUDFLARE,
            recordType = 1,
            timeoutMs = DOH_TIMEOUT_MS
        ).getOrNull()?.firstOrNull { it.isNotBlank() }

        if (dohResolved != null) return dohResolved

        return runCatching {
            InetAddress.getAllByName(SPEEDTEST_HOST)
                .firstOrNull { it is Inet4Address }
                ?.hostAddress
        }.getOrNull()
    }

    private fun openTlsSocket(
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
                InetSocketAddress(resolvedIp, SPEEDTEST_PORT)
            } else {
                InetSocketAddress.createUnresolved(SPEEDTEST_HOST, SPEEDTEST_PORT)
            }
        } else {
            if (resolvedIp != null) {
                InetSocketAddress(resolvedIp, SPEEDTEST_PORT)
            } else {
                InetSocketAddress(SPEEDTEST_HOST, SPEEDTEST_PORT)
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
                SPEEDTEST_HOST,
                SPEEDTEST_PORT,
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
        resolvedIp: String?,
        socksProxyPort: Int?,
        timeoutMs: Int,
        registerSocket: (Socket) -> Unit,
        unregisterSocket: (Socket) -> Unit
    ): SSLSocket {
        var rawSocket: Socket? = null
        var sslSocketRef: SSLSocket? = null
        return try {
            val ssl = openTlsSocket(resolvedIp, socksProxyPort, timeoutMs) { created ->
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
        resolvedIp: String?,
        socksProxyPort: Int?,
        activeSockets: ConcurrentLinkedQueue<Socket>,
        onProgress: (pingMs: Long, jitterMs: Long, progress: Float) -> Unit
    ): Pair<Long, Long> {
        val pingRequest = buildString {
            append("GET /__down?bytes=0 HTTP/1.1\r\n")
            append("Host: ").append(SPEEDTEST_HOST).append("\r\n")
            append("User-Agent: ").append(USER_AGENT).append("\r\n")
            append("Connection: keep-alive\r\n\r\n")
        }.toByteArray(Charsets.US_ASCII)

        val registerPingSocket: (Socket) -> Unit = { sock -> activeSockets.add(sock) }
        val unregisterPingSocket: (Socket) -> Unit = { sock -> activeSockets.remove(sock) }

        var socket: SSLSocket = openRegisteredTlsSocket(
            resolvedIp,
            socksProxyPort,
            SOCKET_TIMEOUT_MS,
            registerPingSocket,
            unregisterPingSocket
        )
        var input = BufferedInputStream(socket.getInputStream(), 4096)
        var out = socket.getOutputStream()
        var reopenUsed = false

        fun reopenSocket() {
            activeSockets.remove(socket)
            runCatching { socket.close() }
            socket = openRegisteredTlsSocket(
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
                val keepAlive = consumeHeadersAndBody(input)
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
                consumeHeadersAndBody(input)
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
        resolvedIp: String?,
        socksProxyPort: Int?,
        activeSockets: ConcurrentLinkedQueue<Socket>,
        onProgress: (mbps: Double, fraction: Float) -> Unit
    ): Double {
        val requestBytes = buildString {
            append("GET /__down?bytes=").append(DOWNLOAD_REQUEST_BYTES).append(" HTTP/1.1\r\n")
            append("Host: ").append(SPEEDTEST_HOST).append("\r\n")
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
        resolvedIp: String?,
        socksProxyPort: Int?,
        activeSockets: ConcurrentLinkedQueue<Socket>,
        onProgress: (mbps: Double, fraction: Float) -> Unit
    ): Double {
        val headerBytes = buildString {
            append("POST /__up HTTP/1.1\r\n")
            append("Host: ").append(SPEEDTEST_HOST).append("\r\n")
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

    private fun consumeHeadersAndBody(input: InputStream): Boolean {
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
