package com.amyrax.app.engine.tor

import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket

internal object TorThroughputProbe {
    const val BYTES = 262_144
    private const val HOST = "speed.cloudflare.com"
    private const val TIMEOUT_MS = 20_000

    fun measureKbps(socksPort: Int, maxMs: Long = 8_000): Int {
        Socket(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", socksPort))).use { socket ->
            socket.soTimeout = TIMEOUT_MS
            socket.connect(InetSocketAddress.createUnresolved(HOST, 80), TIMEOUT_MS)
            socket.getOutputStream().apply {
                write("GET /__down?bytes=$BYTES HTTP/1.0\r\nHost: $HOST\r\nUser-Agent: Mozilla/5.0\r\n\r\n".toByteArray())
                flush()
            }
            val input = socket.getInputStream()
            val buffer = ByteArray(16 * 1024)
            val first = input.read(buffer)
            if (first <= 0) return 0
            val started = System.nanoTime()
            val deadline = started + maxMs * 1_000_000L
            var total = 0L
            while (System.nanoTime() < deadline) {
                val n = input.read(buffer)
                if (n < 0) break
                total += n
            }
            return kbps(total, System.nanoTime() - started)
        }
    }

    /** A site may turn away the shared address of an exit for what others did; then another one is asked. */
    fun measureCappedKbps(socksPort: Int, bytes: Int = 2_000_000, maxMs: Long = 3_500): Int {
        val first = runCatching { measureCappedKbps(socksPort, HOST, "/__down?bytes=$bytes", bytes, maxMs) }.getOrDefault(0)
        return if (first > 0) first else measureCappedKbps(socksPort, "cachefly.cachefly.net", "/10mb.test", bytes, maxMs)
    }

    private fun measureCappedKbps(socksPort: Int, host: String, path: String, bytes: Int, maxMs: Long): Int {
        Socket(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", socksPort))).use { socket ->
            socket.soTimeout = TIMEOUT_MS
            socket.connect(InetSocketAddress.createUnresolved(host, 80), TIMEOUT_MS)
            socket.getOutputStream().apply {
                write("GET $path HTTP/1.0\r\nHost: $host\r\nUser-Agent: Mozilla/5.0\r\n\r\n".toByteArray())
                flush()
            }
            val input = socket.getInputStream()
            val buffer = ByteArray(32 * 1024)
            if (input.read(buffer) <= 0) return 0
            val started = System.nanoTime()
            val deadline = started + maxMs * 1_000_000L
            var total = 0L
            while (System.nanoTime() < deadline) {
                val n = input.read(buffer)
                if (n < 0) break
                total += n
            }
            return kbps(total, System.nanoTime() - started)
        }
    }

    fun kbps(bytes: Long, elapsedNanos: Long): Int {
        if (bytes < 16_384 || elapsedNanos <= 0) return 0
        return ((bytes / 1024.0) / (elapsedNanos / 1e9)).toInt()
    }
}