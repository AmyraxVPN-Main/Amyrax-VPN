package com.amyrax.desktop.shell

import java.awt.Desktop
import java.awt.MenuItem
import java.awt.PopupMenu
import java.awt.SystemTray
import java.awt.TrayIcon as AwtIcon
import java.awt.desktop.AppReopenedListener

internal class TrayIcon(
    first: TrayView,
    private val onCommand: (TrayCommand) -> Unit,
    @Suppress("UNUSED_PARAMETER") onSessionEnd: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onFailure: (Throwable) -> Unit,
) {
    private val icon = if (SystemTray.isSupported()) runCatching {
        AwtIcon(AppIcon.tray(32, first.connected)).apply {
            isImageAutoSize = true
            SystemTray.getSystemTray().add(this)
        }
    }.getOrNull() else null
    val works get() = icon != null

    init {
        Desktop.getDesktop().apply {
            addAppEventListener(AppReopenedListener { onCommand(TrayCommand.OPEN) })
            setQuitHandler { _, response ->
                response.cancelQuit()
                onCommand(TrayCommand.EXIT)
            }
        }
        update(first)
    }

    fun update(next: TrayView) {
        val icon = icon ?: return
        icon.image = AppIcon.tray(32, next.connected)
        icon.toolTip = next.tooltip
        icon.popupMenu = PopupMenu().apply {
            fun item(label: String, command: TrayCommand?) {
                add(MenuItem(label).apply {
                    isEnabled = command != null
                    if (command != null) addActionListener { onCommand(command) }
                })
            }
            item(next.open, TrayCommand.OPEN)
            addSeparator()
            item(next.toggleText, next.toggle)
            next.pause?.let { item(it, TrayCommand.PAUSE) }
            addSeparator()
            item(next.exit, TrayCommand.EXIT)
        }
    }

    fun balloon(title: String, text: String) {
        icon?.displayMessage(title, text, AwtIcon.MessageType.INFO)
    }

    fun remove() {
        icon?.let { SystemTray.getSystemTray().remove(it) }
    }
}
