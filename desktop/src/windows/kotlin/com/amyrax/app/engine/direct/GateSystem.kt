package com.amyrax.app.engine.direct

import com.sun.jna.Memory
import com.sun.jna.platform.win32.IPHlpAPI
import com.sun.jna.platform.win32.WinError
import com.sun.jna.ptr.IntByReference
import java.io.File
import java.io.IOException

/** What OpenVPN needs from this system. */
internal object GateSystem {
    @Suppress("UNUSED_PARAMETER")
    fun arguments(packets: String) = listOf("--script-security", "0")

    /** Where the packets of OpenVPN come out. */
    fun packetName(random: String, @Suppress("UNUSED_PARAMETER") temporary: File): String = "\\\\.\\pipe\\amyrax-gate-$random"

    @Suppress("UNUSED_PARAMETER")
    fun deviceNode(packets: String, programs: File): String = packets

    @Suppress("UNUSED_PARAMETER")
    fun prepare(builder: ProcessBuilder, packets: String, programs: File) = Unit

    fun ownsTcp(pid: Long, localPort: Int, remotePort: Int): Boolean = tcpOwner(localPort, remotePort) == pid

    private fun tcpOwner(localPort: Int, remotePort: Int): Long? {
        val size = IntByReference(32 * 1024)
        repeat(5) {
            val table = Memory(size.value.toLong())
            val result = IPHlpAPI.INSTANCE.GetExtendedTcpTable(table, size, false, IPHlpAPI.AF_INET,
                IPHlpAPI.TCP_TABLE_CLASS.TCP_TABLE_OWNER_PID_CONNECTIONS, 0)
            if (result == WinError.NO_ERROR) {
                for (row in 0 until table.getInt(0)) {
                    val at = 4L + row * 24L
                    fun port(offset: Int) = java.lang.Short.toUnsignedInt(java.lang.Short.reverseBytes(table.getShort(at + offset)))
                    if (table.getInt(at + 4) == LOOPBACK && port(8) == localPort &&
                        table.getInt(at + 12) == LOOPBACK && port(16) == remotePort) return Integer.toUnsignedLong(table.getInt(at + 20))
                }
                return null
            }
            if (result != WinError.ERROR_INSUFFICIENT_BUFFER) throw IOException("Windows did not list its connections ($result)")
            size.value += 4096
        }
        throw IOException("Windows did not list its connections")
    }

    private const val LOOPBACK = 0x0100007F
}
