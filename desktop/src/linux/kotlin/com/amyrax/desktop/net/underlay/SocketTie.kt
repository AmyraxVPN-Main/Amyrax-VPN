package com.amyrax.desktop.net.underlay

import com.sun.jna.Memory
import com.sun.jna.Native
import com.amyrax.desktop.system.LibC
import java.net.SocketException
import java.nio.channels.NetworkChannel

/** On Linux the routes decide and not the address, so a socket has to name its adapter. No special rights are needed. */
internal object SocketTie {
    /** The name of the adapter of the whole-computer tunnel, as the helper gives it. */
    const val TUNNEL_NAME = "amyrax0"

    private const val SOL_SOCKET = 1
    private const val SO_BINDTOIFINDEX = 62

    private val unsafe by lazy {
        Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) as sun.misc.Unsafe
    }

    /** Java keeps the number of a socket to itself. */
    private val places = object : ClassValue<Long>() {
        @Suppress("DEPRECATION")
        override fun computeValue(type: Class<*>): Long = unsafe.objectFieldOffset(type.getDeclaredField("fdVal"))
    }

    fun tie(channel: NetworkChannel, index: Int) {
        val descriptor = unsafe.getInt(channel, places.get(channel.javaClass))
        val value = Memory(4).apply { setInt(0, index) }
        if (LibC.setsockopt(descriptor, SOL_SOCKET, SO_BINDTOIFINDEX, value, 4) != 0) {
            throw SocketException("The socket could not be tied to adapter $index (${Native.getLastError()})")
        }
    }
}
