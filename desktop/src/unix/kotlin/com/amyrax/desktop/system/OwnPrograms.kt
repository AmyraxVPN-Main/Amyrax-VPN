package com.amyrax.desktop.system

import java.io.File
import java.nio.file.Files

/** The programs that come with the app, by the names of this system. */
internal object OwnPrograms {
    const val XRAY = "amyrax-xray"
    const val PSIPHON = "amyrax-psiphon"
    const val TOR = "amyrax-tor"
    const val PLUGIN = "amyrax-pt"
    const val BYEDPI = "amyrax-byedpi"
    const val OPENVPN = "openvpn"
    const val TUNNEL = "amyrax-tunnel"
    const val GATE = "amyrax-gate"
    private const val BINDER = "libamyrax-bind.so"

    val ALL = if (OwnSystem.mac) listOf(
        "libaether.dylib", "libaether_jni.dylib", "libDirect.dylib", "libdirect_jni.dylib",
        XRAY, PSIPHON, TOR, PLUGIN, BYEDPI, "libevent-2.1.7.dylib", "amyrax-proxy",
    ) else listOf(
        "libaether.so", "libaether_jni.so", "libDirect.so", "libdirect_jni.so",
        XRAY, PSIPHON, TOR, PLUGIN, BYEDPI, GATE, TUNNEL, BINDER,
    )

    /** Below `runtime` in the sources, as the packager calls it too. */
    val FOLDER = OwnPackage.SUFFIX

    fun dataFolder(property: (String) -> String?, environment: (String) -> String?): File = if (OwnSystem.mac) {
        File(property("user.home"), "Library/Application Support/Amyrax VPN")
    } else File(
        environment("XDG_DATA_HOME")?.takeIf { it.startsWith("/") } ?: "${property("user.home")}/.local/share",
        "amyrax-vpn",
    )

    /** OpenVPN is a part of the system on Linux; a copy beside the others comes first. */
    fun file(folder: File, name: String): File {
        val own = File(folder, name)
        if (OwnSystem.mac || name != OPENVPN || own.isFile) return own
        return listOf("/usr/bin", "/usr/sbin", "/usr/local/bin", "/usr/local/sbin").map { File(it, name) }.firstOrNull { it.canExecute() } ?: own
    }

    /** The engines that open connections, by full path. */
    fun engines(folder: File): List<String> =
        listOf(XRAY, PSIPHON, TOR, PLUGIN, BYEDPI, OPENVPN).map { file(folder, it) }.filter { it.isFile }.map(::real).distinct()

    /** The kernel names a running program by its real place. */
    private fun real(file: File): String = runCatching { file.toPath().toRealPath().toString() }.getOrDefault(file.absolutePath)

    /** By this an engine knows when the app is gone, and ends as well. */
    fun belonging(): Map<String, String> = mapOf("AMYRAX_APP" to "${ProcessHandle.current().pid()}")

    /** For programs that do not know the adapter of the engines themselves. */
    fun tie(builder: ProcessBuilder, folder: File) {
        if (OwnSystem.mac) return
        val libraries = folder.absolutePath
        builder.environment()["LD_PRELOAD"] = File(libraries, BINDER).path
        if (File(builder.command().first()).parentFile?.absolutePath == libraries) builder.environment()["LD_LIBRARY_PATH"] = libraries
    }

    /** Tor cannot start a program whose path has spaces and does not look beside itself, so it gets a link in its own folder. */
    fun pluginToken(plugin: File): String = "./${plugin.name}"

    fun linkPlugin(programs: File, torDir: File) {
        val plugin = File(programs, PLUGIN).absoluteFile.toPath()
        val link = File(torDir, PLUGIN).toPath()
        if (runCatching { Files.readSymbolicLink(link) }.getOrNull() == plugin) return
        Files.deleteIfExists(link)
        Files.createSymbolicLink(link, plugin)
    }

    /** A full path, or the name of a program of the menu. */
    fun isProgram(path: String): Boolean = (path.startsWith("/") || path.startsWith("app:")) && path.length in 5..4_000

    fun isPackaged(program: File): Boolean = program.name == "AmyraxVPN"

    /** Started like this, the new copy does not end with this one. */
    fun launch(program: File) {
        val command = if (OwnSystem.mac) listOf(program.path) else listOf("setsid", "--fork", program.path)
        ProcessBuilder(command)
            .redirectInput(File("/dev/null")).redirectOutput(File("/dev/null")).redirectError(File("/dev/null")).start()
    }
}
