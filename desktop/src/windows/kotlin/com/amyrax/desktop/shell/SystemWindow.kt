package com.amyrax.desktop.shell

import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.platform.win32.User32
import java.awt.Color
import java.awt.Component
import java.awt.Container
import java.awt.Frame
import java.awt.Window

/** What the desktop has to know about the window. */
internal object SystemWindow {
    /** Before the first window. */
    fun prepare() = Unit

    fun toFront(window: Window) {
        User32.INSTANCE.SetForegroundWindow(TitleBar.handle(window))
    }

    fun paint(window: Window, background: Color, text: Color) = TitleBar.paint(window, background, text)

    /** A new window would be white until its first picture is ready. */
    fun cloak(window: Window, hidden: Boolean) = TitleBar.cloak(window, hidden)

    /** The old picture stays on the screen until the one in the new size is ready. */
    const val KEEPS_OLD_PICTURE = true

    /** What Windows fills new room with before a picture is there; without this it is white. */
    @Suppress("UNUSED_PARAMETER")
    fun betweenSizes(window: Window, background: Color, hold: Boolean) {
        fill(window, background)
        if (background == brushColor) return
        val next = Win32.gdi.CreateSolidBrush(TitleBar.colorRef(background)) ?: return
        // While the app is busy with its picture Windows fills by itself, with the brush of the kind of window.
        val frame = TitleBar.handle(window)
        Win32.user.SetClassLongPtrW(frame, BRUSH, next)
        User32.INSTANCE.EnumChildWindows(frame, { child, _ -> Win32.user.SetClassLongPtrW(child, BRUSH, next); true }, null)
        brush?.let(Win32.gdi::DeleteObject)
        brush = next
        brushColor = background
    }

    private var brush: Pointer? = null
    private var brushColor: Color? = null

    private fun fill(part: Component, color: Color) {
        // Asked for its colour, a part without one names that of its parent, but Windows has not been told.
        if (!part.isBackgroundSet || part.background != color) part.background = color
        (part as? Container)?.components?.forEach { fill(it, color) }
    }

    /** From any thread, also when the one of the windows hangs. */
    fun hideNow(window: Window) {
        Win32.user.ShowWindowAsync(TitleBar.handle(window), 0)
    }

    fun message(text: String, error: Boolean) = Win32.message(text, error)

    /** Before Windows asks for permission, in words of the app. */
    fun explain(text: String, persian: Boolean) {
        val owner = runCatching {
            Window.getWindows().firstOrNull { it is Frame && it.isShowing && it.extendedState and Frame.ICONIFIED == 0 }?.let(TitleBar::handle)
        }.getOrNull()
        val direction = if (persian) MB_RIGHT or MB_RTLREADING else 0
        Win32.user.MessageBoxW(owner, WString(text), WString(Win32.APP_NAME), MB_ICONINFORMATION or MB_SETFOREGROUND or MB_TOPMOST or direction)
    }

    private const val BRUSH = -10
    private const val MB_ICONINFORMATION = 0x40
    private const val MB_SETFOREGROUND = 0x10000
    private const val MB_TOPMOST = 0x40000
    private const val MB_RIGHT = 0x80000
    private const val MB_RTLREADING = 0x100000
}
