package com.amyrax.app.platform

import android.content.Context
import com.amyrax.desktop.ui.ToastCenter

/** A balloon at the tray while the window is hidden, otherwise a line in the window. */
@Suppress("UNUSED_PARAMETER")
internal fun showUpdateNotice(context: Context, channel: String, title: String, text: String): Boolean {
    ToastCenter.show("$title\n$text", ToastCenter.LONG_MS)
    return true
}

@Suppress("UNUSED_PARAMETER")
internal fun hideUpdateNotice(context: Context) = Unit
