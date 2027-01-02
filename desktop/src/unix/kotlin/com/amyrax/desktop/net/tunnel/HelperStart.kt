package com.amyrax.desktop.net.tunnel

import java.io.File
import java.io.IOException
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** The helper is a child of the app and talks through its standard input and output: it needs no rights of its own. */
internal object HelperLauncher {
    fun needed(program: File): List<File> = listOf(program)

    @Suppress("UNUSED_PARAMETER")
    fun start(program: File, deadline: Long, log: (String) -> Unit): StartOutcome {
        val child = try {
            ProcessBuilder(program.absolutePath, "run", "${ProcessHandle.current().pid()}", "-")
                .redirectError(ProcessBuilder.Redirect.DISCARD).start()
        } catch (error: IOException) {
            log("the helper did not start: ${error.message}")
            return StartOutcome.Refused(TunnelProblem.FAILED)
        }
        return StartOutcome.Started(ChildLink(child), Child(child))
    }

    private class Child(private val child: Process) : HelperProcess {
        override val pid: Long get() = child.pid()

        override fun exitCode(): Int? = if (child.isAlive) null else child.exitValue()

        /** Its own end removes the tunnel; it is only pushed when it does not go by itself. */
        override fun close() {
            if (!child.waitFor(END_MS, TimeUnit.MILLISECONDS)) child.destroy()
        }
    }

    private class ChildLink(private val child: Process) : HelperLink {
        private val lines = child.inputStream.bufferedReader()
        private val writer = Executors.newSingleThreadExecutor { Thread(it, "tunnel-write").apply { isDaemon = true } }

        override fun readLine(): String? = lines.readLine()

        override fun writeLine(text: String, limitMs: Int): Boolean = try {
            writer.submit {
                child.outputStream.write((text + "\n").toByteArray())
                child.outputStream.flush()
            }.get(limitMs.toLong(), TimeUnit.MILLISECONDS)
            true
        } catch (_: ExecutionException) {
            false
        } catch (_: TimeoutException) {
            false
        } catch (_: RejectedExecutionException) {
            false
        }

        override fun close() {
            writer.shutdownNow()
            // The helper ends when its input does, and with it the tunnel.
            Thread({ runCatching { child.outputStream.close() } }, "tunnel-close").apply { isDaemon = true }.start()
        }
    }

    private const val END_MS = 10_000L
}
