package com.amyrax.app.platform

import com.amyrax.desktop.apps.Programs
import com.amyrax.desktop.system.OwnSystem

internal object PlatformFeatures {
    /** The system this app was made for, as files on the app's page name it. */
    val SYSTEM = OwnSystem.NAME.lowercase()

    val WHOLE_COMPUTER = SYSTEM != "macos"
    val OPENVPN_EXITS = SYSTEM != "macos"
    val PER_APP_ROUTING = WHOLE_COMPUTER
    const val NOTIFICATIONS = false
    const val HOME_SCREEN_EXTRAS = false
    const val BATTERY_MANAGEMENT = false
    const val GPS_LOCATION = false
    const val TUN_INTERFACE = false
    const val PACKET_FILTER = false
    const val SCREEN_STATE = false
    const val TCP_FAST_OPEN = false
    const val LOGCAT = false
    const val PHONE = false
    const val CUSTOM_OPENER = true

    fun hasProgram(path: String): Boolean = Programs.exists(path)
}
