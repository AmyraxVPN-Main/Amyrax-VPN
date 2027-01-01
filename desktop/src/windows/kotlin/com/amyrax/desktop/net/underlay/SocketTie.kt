package com.amyrax.desktop.net.underlay

import java.nio.channels.NetworkChannel

/** On Windows a socket leaves through the adapter whose address it has. */
internal object SocketTie {
    /** The name of the adapter of the whole-computer tunnel, as the helper gives it. */
    const val TUNNEL_NAME = "Amyrax VPN"

    @Suppress("UNUSED_PARAMETER")
    fun tie(channel: NetworkChannel, index: Int) = Unit
}
