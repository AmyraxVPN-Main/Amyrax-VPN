package com.amyrax.desktop.net

import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg.HKEY_CURRENT_USER
import com.amyrax.desktop.net.tunnel.LocalProbes
import com.amyrax.app.logging.AppLogRepository
import com.amyrax.app.logging.LogSource
import java.io.File

object SystemProxy : ProxySwitch {
    private const val PROGRAM = "amyrax-guard.exe"

    @Volatile
    private var guard: GuardClient? = null

    @Volatile
    var onLost: (() -> Unit)? = null

    @Volatile
    var onBack: (() -> Unit)? = null

    fun start(programDir: File, @Suppress("UNUSED_PARAMETER") data: File) {
        if (System.getProperty("amyrax.systemProxy") == "off") {
            AppLogRepository.info(LogSource.TUN, "[Front] The Windows proxy setting stays untouched (test option)")
            return
        }
        val program = File(programDir, PROGRAM).absolutePath
        val own = ProcessHandle.current().pid().toString()
        val saved = SavedProxy()
        guard = GuardClient(
            command = listOf(program, "attach", own, programDir.absolutePath),
            repair = saved::restore,
            leadsTo = saved::leadsTo,
            onLost = { onLost?.invoke() },
            onBack = { onBack?.invoke() },
            log = { line -> AppLogRepository.warning(LogSource.TUN, "[Front] $line") },
        ).also { it.start() }
    }

    override fun on(port: Int): Boolean = guard?.on(port) ?: true

    override fun off(): Boolean = guard?.off() ?: true

    fun close() {
        guard?.close()
    }

    /** A proxy of another program that programs would keep using beside the tunnel. */
    internal fun foreign(key: String = SETTINGS): Boolean = try {
        val script = Advapi32Util.registryValueExists(HKEY_CURRENT_USER, key, "AutoConfigURL") &&
            Advapi32Util.registryGetStringValue(HKEY_CURRENT_USER, key, "AutoConfigURL").isNotBlank()
        val on = Advapi32Util.registryValueExists(HKEY_CURRENT_USER, key, "ProxyEnable") &&
            Advapi32Util.registryGetIntValue(HKEY_CURRENT_USER, key, "ProxyEnable") == 1
        script || on && Advapi32Util.registryValueExists(HKEY_CURRENT_USER, key, "ProxyServer") &&
            LocalProbes.localPorts(Advapi32Util.registryGetStringValue(HKEY_CURRENT_USER, key, "ProxyServer")).isNotEmpty()
    } catch (_: RuntimeException) {
        // Also a value of an unexpected kind.
        false
    }

    private const val SETTINGS = """Software\Microsoft\Windows\CurrentVersion\Internet Settings"""
}
