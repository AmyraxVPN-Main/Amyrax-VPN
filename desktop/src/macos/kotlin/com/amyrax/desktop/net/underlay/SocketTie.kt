package com.amyrax.desktop.net.underlay

import java.net.SocketException
import java.nio.channels.NetworkChannel

internal object SocketTie {
    const val TUNNEL_NAME = "Amyrax VPN"

    @Suppress("UNUSED_PARAMETER")
    fun tie(channel: NetworkChannel, index: Int): Unit = throw SocketException("No macOS tunnel adapter")
}
