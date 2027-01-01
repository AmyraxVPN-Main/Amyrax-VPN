// Copyright (c) 2026 Amyrax VPN
// SPDX-License-Identifier: AGPL-3.0-only
// Third-party rights and attributions are preserved.

package com.amyrax.app.engine.direct

import android.content.Context
import com.amyrax.app.logging.AppLogRepository
import com.amyrax.app.logging.LogSource
import com.amyrax.app.platform.NativePrograms
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

internal class GateProcess(
    private val ctx: Context,
    private val pipes: GatePipes = GatePipe,
    private val run: (ProcessBuilder) -> Process = ProcessBuilder::start,
) {
    private val lock = Any()
    private var process: Process? = null
    private var server: ServerSocket? = null
    private var stack: GateStack? = null
    private val threads = mutableListOf<Thread>()
    private val failed = AtomicBoolean()
    @Volatile private var peer: Socket? = null
    @Volatile private var serving = false
    @Volatile private var stopping = false
    private val ready = CompletableDeferred<Unit>()
    private val diagnostic = OpenVpnStartupDiagnostic()

    suspend fun start(relay: GateRelay, base: Int, port: Int) {
        try {
            synchronized(lock) { launch(relay, base, port) }
        } catch (e: LinkageError) {
            throw reported(e)
        }
        check(withTimeoutOrNull(OPENVPN_START_LIMIT_MS) { ready.await(); true } == true) { "OpenVPN timed out: ${diagnostic.detail}" }
    }

    private fun launch(relay: GateRelay, base: Int, port: Int) {
        check(!stopping) { "OpenVPN was stopped" }
        val listener = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).also { server = it }
        val temporary = ctx.cacheDir.apply { mkdirs() }
        val programs = File(ctx.applicationInfo.nativeLibraryDir)
        val pipe = GateStack(port, pipes, temporary).also { stack = it }
        val child = run(ProcessBuilder(listOf(NativePrograms.file(ctx, "libovpnexec.so").absolutePath,
            "--config", "stdin", "--socks-proxy", "127.0.0.1", base.toString(),
            "--verify-x509-name", relay.serverName, "name", "--remote-cert-tls", "server",
            "--management", "127.0.0.1", listener.localPort.toString(), "--management-client", "--management-hold",
            "--management-query-passwords") + GateSystem.arguments(pipe.name))
            .directory(temporary).redirectErrorStream(true).apply {
                environment()["TMP"] = temporary.absolutePath
                environment()["TEMP"] = temporary.absolutePath
                GateSystem.prepare(this, pipe.name, programs)
            })
        process = child
        worker("direct-gate-log") {
            try {
                runCatching {
                    child.inputStream.bufferedReader().useLines { lines ->
                        lines.filterNot { " Note: " in it }.forEach(diagnostic::record)
                    }
                }
                child.waitFor()
                fail(diagnostic.exitError())
            } finally {
                runCatching { listener.close() }
                pipe.close()
            }
        }
        worker("direct-gate-stack") { pipe.serve(child.pid()) { serving = false } }
        worker("direct-gate-control") {
            acceptFrom(listener, child.pid()).use { control ->
                peer = control
                try {
                    check(!stopping)
                    manage(control, port)
                } finally {
                    peer = null
                }
            }
            if (!stopping) child.destroy()
        }
        worker("direct-gate-config") {
            try {
                child.outputStream.bufferedWriter(Charsets.US_ASCII).use { it.write("dev-node '${GateSystem.deviceNode(pipe.name, programs)}'\n" + relay.config) }
            } catch (_: IOException) {
            }
        }
    }

    private fun worker(name: String, block: () -> Unit) {
        threads += thread(isDaemon = true, name = name) {
            try {
                block()
            } catch (e: Throwable) {
                fail(e)
            }
        }
    }

    private fun fail(cause: Throwable) {
        val first = failed.compareAndSet(false, true)
        serving = false
        val starting = ready.completeExceptionally(reported(cause))
        process?.destroyForcibly()
        if (first && !starting && !stopping) AppLogRepository.warning(LogSource.XRAY, "The OpenVPN exit ended: ${cause.message ?: cause}")
    }

    private fun reported(cause: Throwable): Exception = cause as? Exception ?: IOException("The OpenVPN exit failed: $cause", cause)

    private fun manage(control: Socket, port: Int) {
        val out = control.getOutputStream()
        val session = GateManagement { value -> out.write((value + "\n").toByteArray(Charsets.US_ASCII)); out.flush() }
        val input = control.getInputStream()
        val buf = ByteArray(4096)
        val pending = StringBuilder()
        while (!stopping) {
            val n = input.read(buf)
            if (n < 0) break
            pending.append(String(buf, 0, n, Charsets.US_ASCII))
            check(pending.length < 65536)
            while ('\n' in pending) {
                val end = pending.indexOf("\n")
                val line = pending.substring(0, end).trimEnd()
                pending.delete(0, end + 1)
                if (session.handle(line)) {
                    awaitPort(port)
                    serving = true
                    ready.complete(Unit)
                }
            }
        }
    }

    private fun awaitPort(port: Int) {
        val deadline = System.nanoTime() + 3_000_000_000L
        while (true) {
            try {
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 500) }
                return
            } catch (e: IOException) {
                if (stopping || System.nanoTime() > deadline) throw e
                Thread.sleep(20)
            }
        }
    }

    fun isRunning() = processAlive() && serving

    fun processAlive() = process?.isAlive == true

    fun stop() {
        stopping = true
        synchronized(lock) {
            val asked = peer?.let { control ->
                runCatching { control.getOutputStream().run { write("signal SIGTERM\n".toByteArray(Charsets.US_ASCII)); flush() } }.isSuccess
            } == true
            process?.let { child ->
                if (!asked || !child.waitFor(900, TimeUnit.MILLISECONDS)) {
                    child.destroyForcibly()
                    child.waitFor(2, TimeUnit.SECONDS)
                }
            }
            runCatching { peer?.close() }
            runCatching { server?.close() }
            stack?.close()
            threads.forEach { it.join(500) }
            serving = false
        }
    }
}

internal class GateManagement(private val send: (String) -> Unit) {
    private val waiting = ArrayDeque<String>()
    private var unanswered = false

    private fun command(value: String) {
        waiting += value
        sendNext()
    }

    private fun sendNext() {
        if (unanswered) return
        val next = waiting.removeFirstOrNull() ?: return
        unanswered = true
        send(next)
    }

    fun handle(line: String): Boolean {
        when {
            line.startsWith("SUCCESS:") -> {
                unanswered = false
                sendNext()
            }
            line.startsWith("ERROR:") -> throw IOException(line.take(230))
            line.startsWith(">HOLD:") -> {
                command("state on")
                command("hold release")
            }
            line.startsWith(">PASSWORD:Need 'Auth'") -> {
                command("username 'Auth' vpn")
                command("password 'Auth' vpn")
            }
            line.startsWith(">FATAL:") -> throw IOException(line.take(230))
            line.startsWith(">NEED-OK:") ->
                throw IOException("Unsupported OpenVPN management request " + line.substringAfter("'").substringBefore("'").take(32))
            line.startsWith(">STATE:") -> return line.split(',').getOrNull(1) == "CONNECTED"
        }
        return false
    }
}

internal fun acceptFrom(listener: ServerSocket, pid: Long): Socket {
    while (true) {
        val socket = listener.accept()
        if (GateSystem.ownsTcp(pid, socket.port, listener.localPort)) {
            socket.tcpNoDelay = true
            runCatching { listener.close() }
            return socket
        }
        socket.close()
    }
}

internal class GateStack(private val port: Int, private val pipes: GatePipes, temporary: File) {
    val name = GateSystem.packetName(ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }, temporary)
    private val id = pipes.open(name)
    @Volatile private var closed = false

    fun serve(pid: Long, ended: () -> Unit) {
        while (true) {
            val result = pipes.serve(id, pid, port)
            ended()
            if (closed) return
            if (result != 0) throw IOException("The local OpenVPN port could not be opened or its packet pipe failed")
        }
    }

    fun close() {
        closed = true
        pipes.close(id)
    }
}

internal interface GatePipes {
    fun open(name: String): Long
    fun serve(id: Long, pid: Long, port: Int): Int
    fun close(id: Long)
}

internal object GatePipe : GatePipes {
    private val loadError = runCatching {
        System.loadLibrary("Direct")
        System.loadLibrary("direct_jni")
    }.exceptionOrNull()

    override fun open(name: String): Long {
        check(loadError == null) { "Direct native core failed to load: ${loadError?.message}" }
        val id = nativeOpen(name)
        check(id > 0) { "Could not create the OpenVPN packet pipe" }
        return id
    }

    override fun serve(id: Long, pid: Long, port: Int): Int = nativeServe(id, pid.toInt(), port)
    override fun close(id: Long) = nativeClose(id)

    @JvmStatic private external fun nativeOpen(name: String): Long
    @JvmStatic private external fun nativeServe(id: Long, pid: Int, port: Int): Int
    @JvmStatic private external fun nativeClose(id: Long)
}

internal class OpenVpnLocalOptionsException(detail: String) : IOException(detail)

internal class OpenVpnStartupDiagnostic {
    @Volatile var detail = "OpenVPN exited"
        private set
    private var localFileCheckFailed = false

    fun record(line: String) {
        if (line.endsWith("Options error: Please correct these errors.")) {
            localFileCheckFailed = true
            if (detail == "OpenVPN exited") detail = "OpenVPN local option validation failed"
        } else if (!localFileCheckFailed && !line.contains("Exiting due to fatal error", ignoreCase = true) &&
            errorWords.any { line.contains(it, ignoreCase = true) }) {
            detail = encodedData.replace(line.take(230), "[redacted]")
        }
    }

    fun exitError(): IOException =
        if (localFileCheckFailed) OpenVpnLocalOptionsException(detail) else IOException(detail)

    private companion object {
        val errorWords = listOf("error", "fatal", "failed", "unrecognized", "cannot", "timeout")
        val encodedData = Regex("[A-Za-z0-9+/=]{40,}")
    }
}
