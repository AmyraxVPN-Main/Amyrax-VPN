package com.amyrax.desktop.shell

internal enum class TrayCommand { OPEN, CONNECT, DISCONNECT, PAUSE, EXIT }

/** What the icon beside the clock shows and offers. */
internal data class TrayView(
    val connected: Boolean,
    val tooltip: String,
    val open: String,
    val toggleText: String,
    val toggle: TrayCommand?,
    val pause: String?,
    val exit: String,
    val rightToLeft: Boolean,
)
