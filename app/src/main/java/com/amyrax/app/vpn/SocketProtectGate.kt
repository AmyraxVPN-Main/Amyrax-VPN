package com.amyrax.app.vpn

import android.content.Context

object SocketProtectGate {
    const val PREF_KEY = "socket_protect_enabled"

    @Suppress("UNUSED_PARAMETER")
    fun isEnabled(context: Context): Boolean = true
}
