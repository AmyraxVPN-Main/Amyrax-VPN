package com.amyrax.desktop.shell

import com.amyrax.app.core.Brand
import java.awt.Color
import java.awt.Desktop
import java.awt.EventQueue
import java.awt.Window
import javax.swing.JOptionPane

@Suppress("UNUSED_PARAMETER")
internal object SystemWindow {
    const val KEEPS_OLD_PICTURE = false

    fun prepare() {
        System.setProperty("apple.laf.useScreenMenuBar", "true")
    }

    fun toFront(window: Window) = Desktop.getDesktop().requestForeground(true)
    fun hideNow(window: Window) = EventQueue.invokeLater { window.isVisible = false }
    fun paint(window: Window, background: Color, text: Color) {
        window.background = background
    }

    // Cocoa handles the window backing store and resizing.
    fun betweenSizes(window: Window, background: Color, hold: Boolean) = Unit
    fun cloak(window: Window, hidden: Boolean) = Unit
    fun explain(text: String, persian: Boolean) = message(text, false)

    fun message(text: String, error: Boolean) {
        JOptionPane.showMessageDialog(null, text, Brand.NAME, if (error) JOptionPane.ERROR_MESSAGE else JOptionPane.WARNING_MESSAGE)
    }
}
