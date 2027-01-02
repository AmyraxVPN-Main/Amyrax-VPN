package com.amyrax.app.engine.direct

import com.amyrax.desktop.system.OwnPrograms
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

/** What OpenVPN needs from this system. */
internal object GateSystem {
    /**
     * OpenVPN starts the program behind `dev-node` only from level 2 on. No server gains anything by that: the
     * configuration is written by this app, only the text of the certificates comes from outside, and OpenVPN takes no
     * scripts from what a server pushes.
     */
    fun arguments(packets: String) = listOf("--script-security", "2", "--setenv", "AMYRAX_GATE", packets)

    /** Where the packets of OpenVPN come out: a socket file. Its path must be short. */
    fun packetName(random: String, temporary: File): String {
        check(!com.amyrax.desktop.system.OwnSystem.mac) { "OpenVPN exits are unavailable on macOS" }
        val folder = System.getenv("XDG_RUNTIME_DIR")?.let(::File)?.takeIf { it.isDirectory && it.canWrite() } ?: temporary
        return File(folder, "amyrax-gate-${random.take(16)}").path
    }

    fun deviceNode(@Suppress("UNUSED_PARAMETER") packets: String, programs: File): String =
        "unix:" + File(programs, OwnPrograms.GATE).path

    @Suppress("UNUSED_PARAMETER")
    fun prepare(builder: ProcessBuilder, packets: String, programs: File) = OwnPrograms.tie(builder, programs)

    /** The kernel names the socket, /proc tells whether this process holds it. */
    fun ownsTcp(pid: Long, localPort: Int, remotePort: Int): Boolean {
        val ends = Regex("""\s*\d+: 0100007F:%04X 0100007F:%04X """.format(localPort, remotePort))
        val inode = Files.readAllLines(Path.of("/proc/net/tcp")).firstOrNull { ends.matchesAt(it, 0) }
            ?.trim()?.split(Regex("\\s+"))?.getOrNull(INODE) ?: return false
        val files = File("/proc/$pid/fd").listFiles() ?: return false
        return files.any { file -> runCatching { Files.readSymbolicLink(file.toPath()).toString() }.getOrNull() == "socket:[$inode]" }
    }

    private const val INODE = 9
}
