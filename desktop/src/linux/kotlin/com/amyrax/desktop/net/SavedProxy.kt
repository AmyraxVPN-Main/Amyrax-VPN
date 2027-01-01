package com.amyrax.desktop.net

import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * The proxy setting from before the connection, as a small script. The app runs it when it disconnects. When the app is
 * killed a waiting shell does, and when the computer went off, the next login or the next start of the app.
 */
internal class SavedProxy(data: File) : AutoCloseable {
    private val script = File(data, "system-proxy.sh")
    private val login = File(
        System.getenv("XDG_CONFIG_HOME")?.takeIf { it.startsWith("/") } ?: "${System.getProperty("user.home")}/.config",
        "autostart/com.amyrax.vpn.proxy.desktop",
    )
    private var guard: Process? = null

    val isKept: Boolean get() = script.isFile

    fun keep(desktops: List<ProxySetting>, port: Int) {
        // What is already ours is never kept as the setting of the user.
        if (script.isFile || desktops.any { it.leadsTo(port) }) return
        val lines = desktops.flatMap { it.commands() }.map { command -> command.joinToString(" ", transform = ::quoted) }
        val text = (listOf("#!/bin/sh") + lines + "rm -f ${quoted(script.path)} ${quoted(login.path)}").joinToString("\n", postfix = "\n")
        val temporary = File("${script.path}.tmp")
        temporary.writeText(text)
        if (!temporary.renameTo(script)) throw IOException("the setting of now could not be kept")
        runCatching {
            login.parentFile.mkdirs()
            login.writeText("[Desktop Entry]\nType=Application\nName=Amyrax VPN\nNoDisplay=true\nExec=sh \"${script.path}\"\n")
        }
        watch()
    }

    /** Ends when this process does, and then brings the setting back. */
    private fun watch() {
        if (guard?.isAlive == true) return
        val words = "trap '' HUP INT TERM; read -r _; [ -f \"\$0\" ] && exec sh \"\$0\""
        guard = ProcessBuilder("setsid", "sh", "-c", words, script.path)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start()
    }

    /** `true` when there was something to bring back. */
    fun bringBack(): Boolean {
        if (!script.isFile) return false
        val process = ProcessBuilder("sh", script.path).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
        return process.waitFor(LIMIT_S, TimeUnit.SECONDS)
    }

    override fun close() {
        // Nothing is left to do for it once the script is gone.
        guard?.let { runCatching { it.outputStream.close() } }
        guard = null
    }

    private companion object {
        const val LIMIT_S = 15L

        fun quoted(word: String) = "'" + word.replace("'", "'\\''") + "'"
    }
}
