package com.amyrax.desktop.system

import java.io.File

/** The programs that come with the app, by the names of this system. */
internal object OwnPrograms {
    const val XRAY = "amyrax-xray.exe"
    const val PSIPHON = "amyrax-psiphon.exe"
    const val TOR = "amyrax-tor.exe"
    const val PLUGIN = "amyrax-pt.exe"
    const val BYEDPI = "amyrax-byedpi.exe"
    const val OPENVPN = "amyrax-openvpn.exe"
    const val TUNNEL = "amyrax-tunnel.exe"

    val ALL = listOf(
        "aether.dll", "aether_jni.dll", "Direct.dll", "direct_jni.dll",
        XRAY, PSIPHON, TOR, PLUGIN, BYEDPI, OPENVPN, "amyrax-guard.exe",
    )

    /** Below `runtime` in the sources, as the packager calls it too. */
    const val FOLDER = "windows-x64"

    fun dataFolder(property: (String) -> String?, environment: (String) -> String?): File = File(
        environment("LOCALAPPDATA")?.takeIf { it.isNotBlank() } ?: "${property("user.home")}\\AppData\\Local",
        "AmyraxVPN",
    )

    fun file(folder: File, name: String): File = File(folder, name)

    /** The engines that open connections, by full path. */
    fun engines(folder: File): List<String> =
        folder.listFiles().orEmpty().filter { it.extension.equals("exe", true) && it.name != TUNNEL }.map { it.absolutePath }

    /** For programs that do not know the adapter of the engines themselves: here all of them do. */
    @Suppress("UNUSED_PARAMETER")
    fun tie(builder: ProcessBuilder, folder: File) = Unit

    /** Windows looks for it beside Tor. */
    fun pluginToken(plugin: File): String = plugin.name

    @Suppress("UNUSED_PARAMETER")
    fun linkPlugin(programs: File, torDir: File) = Unit

    private val FULL_PATH = Regex("""[A-Za-z]:\\[^\\].*""")

    fun isProgram(path: String): Boolean = FULL_PATH.matches(path)

    /** Windows ends the engines together with the app. */
    fun belonging(): Map<String, String> = emptyMap()

    fun isPackaged(program: File): Boolean {
        val name = program.name.lowercase()
        return name.endsWith(".exe") && name !in setOf("java.exe", "javaw.exe")
    }

    /** Started like this, the new copy does not end with this one. */
    fun launch(program: File) {
        val explorer = File(System.getenv("SystemRoot") ?: "C:\\Windows", "explorer.exe").path
        ProcessBuilder(explorer, "\"${program.path}\"").start()
    }
}
