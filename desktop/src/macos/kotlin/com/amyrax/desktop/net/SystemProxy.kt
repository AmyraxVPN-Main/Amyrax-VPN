package com.amyrax.desktop.net

import com.amyrax.app.logging.AppLogRepository
import com.amyrax.app.logging.LogSource
import java.io.File
import java.util.concurrent.TimeUnit

/** The helper owns the setting until its input closes, including when the JVM crashes. */
object SystemProxy : ProxySwitch {
    @Volatile var onLost: (() -> Unit)? = null
    @Volatile var onBack: (() -> Unit)? = null
    private var command: List<String>? = null
    private var active: Process? = null

    fun start(programs: File, data: File) {
        if (System.getProperty("amyrax.systemProxy") == "off") return
        val backup = File(data, "macos-proxy.plist")
        command = listOf(File(programs, "amyrax-proxy").absolutePath, backup.absolutePath)
        if (backup.exists()) runCatching {
            check(ProcessBuilder(command).inheritIO().start().waitFor() == 0)
        }.onFailure { AppLogRepository.warning(LogSource.TUN, "Could not restore the macOS proxy", it) }
    }

    @Synchronized
    override fun on(port: Int): Boolean {
        val args = command ?: return true
        if (!off()) return false
        return runCatching {
            val child = ProcessBuilder(args + port.toString()).redirectError(ProcessBuilder.Redirect.INHERIT).start()
            active = child
            check(child.inputStream.bufferedReader().readLine() == "ready")
            child.onExit().thenRun {
                val lost = synchronized(this) { active === child }
                if (lost) onLost?.invoke()
            }
            true
        }.getOrElse {
            off()
            AppLogRepository.warning(LogSource.TUN, "Could not set the macOS proxy", it)
            false
        }
    }

    @Synchronized
    override fun off(): Boolean {
        val child = active ?: return true
        active = null
        child.outputStream.close()
        return child.waitFor(5, TimeUnit.SECONDS) && child.exitValue() == 0
    }

    fun close() { off() }
    internal fun foreign() = false
}
