package com.amyrax.app.platform

internal object PlatformFeatures {
    /** The system this app was made for, as files on the app's page name it. */
    const val SYSTEM = "android"

    const val OPENVPN_EXITS = true

    const val PER_APP_ROUTING = true

    const val NOTIFICATIONS = true

    const val HOME_SCREEN_EXTRAS = true

    const val BATTERY_MANAGEMENT = true

    const val GPS_LOCATION = true

    const val TUN_INTERFACE = true

    const val PACKET_FILTER = true

    const val SCREEN_STATE = true

    const val TCP_FAST_OPEN = true

    const val LOGCAT = true

    const val PHONE = true

    const val CUSTOM_OPENER = false

    /** Whether a program chosen for the tunnel is on this computer. A phone has none. */
    @Suppress("UNUSED_PARAMETER")
    fun hasProgram(path: String): Boolean = false
}
