package com.amyrax.desktop.shell

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLong
import com.sun.jna.platform.unix.X11
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import com.amyrax.desktop.net.findTool
import com.amyrax.app.core.Brand
import java.awt.Color
import java.awt.Toolkit
import java.awt.Window
import java.io.File
import javax.swing.JOptionPane

/** What the desktop has to know about the window. Java draws through X11, also on Wayland. */
internal object SystemWindow {
    private val x11: X11? by lazy { runCatching { X11.INSTANCE }.getOrNull() }

    var appId = Brand.APP_ID

    /** Before the first window: the name by which the desktop finds the icon and the entry of the app. */
    fun prepare() {
        runCatching {
            val toolkit = Toolkit.getDefaultToolkit()
            val field = Class.forName("sun.awt.X11.XToolkit").getDeclaredField("awtAppClassName")
            val unsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) as sun.misc.Unsafe
            @Suppress("DEPRECATION")
            if (toolkit.javaClass.name == "sun.awt.X11.XToolkit") {
                unsafe.putObjectVolatile(unsafe.staticFieldBase(field), unsafe.staticFieldOffset(field), appId)
            }
        }
    }

    fun toFront(window: Window) = with(window) { display, id ->
        // "From a tool" says that the user asked for it, so the desktop does not only let the icon blink.
        val event = X11.XEvent()
        event.setType(X11.XClientMessageEvent::class.java)
        event.xclient.type = X11.ClientMessage
        event.xclient.window = id
        event.xclient.message_type = XInternAtom(display, "_NET_ACTIVE_WINDOW", false)
        event.xclient.format = 32
        event.xclient.data.setType(Array<NativeLong>::class.java)
        event.xclient.data.l = Array(5) { NativeLong(if (it == 0) FROM_TOOL else 0L) }
        XSendEvent(display, XDefaultRootWindow(display), 0, NativeLong(SUBSTRUCTURE), event)
    }

    /** The title bar takes the color of the page: KDE reads a color scheme, GNOME only knows light and dark. */
    fun paint(window: Window, background: Color, text: Color) {
        val dark = isDark(background)
        val scheme = runCatching { scheme(background, text) }.getOrNull()
        with(window) { display, id ->
            text(display, id, "_GTK_THEME_VARIANT", "UTF8_STRING", if (dark) "dark" else "light")
            text(display, id, "_KDE_NET_WM_DESKTOP_FILE", "UTF8_STRING", appId)
            scheme?.let { text(display, id, "_KDE_NET_WM_COLOR_SCHEME", "STRING", it.path) }
        }
    }

    /** X forgets the old picture by itself, see [betweenSizes]. */
    const val KEEPS_OLD_PICTURE = false

    /**
     * What the window shows between its new size and the first picture for that size. With [hold] it is the old picture,
     * which is right while someone pulls at an edge. Otherwise it is the plain [background] of the page: when a window
     * fills the screen, Java would leave the old picture in the upper left corner for a moment.
     */
    fun betweenSizes(window: Window, background: Color, hold: Boolean) = with(window) { display, id ->
        between(display, id, NativeLong(background.rgb.toLong() and 0xffffffffL), if (hold) X11.NorthWestGravity else X11.ForgetGravity)
    }

    private fun X11.between(display: X11.Display, id: X11.Window, colour: NativeLong, gravity: Int) {
        val wish = X11.XSetWindowAttributes().apply {
            background_pixel = colour
            bit_gravity = gravity
        }
        XChangeWindowAttributes(display, id, NativeLong((X11.CWBackPixel or X11.CWBitGravity).toLong()), wish)
        val root = X11.WindowByReference()
        val parent = X11.WindowByReference()
        val children = PointerByReference()
        val count = IntByReference()
        if (XQueryTree(display, id, root, parent, children, count) == 0) return
        val inside = children.value ?: return
        try {
            inside.getLongArray(0, count.value).forEach { between(display, X11.Window(it), colour, gravity) }
        } finally {
            XFree(inside)
        }
    }

    /** The window is shown when its first picture is ready; here nothing flashes before it. */
    @Suppress("UNUSED_PARAMETER")
    fun cloak(window: Window, hidden: Boolean) = Unit

    /** From any thread, also when the one of the windows hangs. */
    fun hideNow(window: Window) = with(window) { display, id -> XUnmapWindow(display, id) }

    /** Nobody is asked for anything on Linux, so there is nothing to explain. */
    @Suppress("UNUSED_PARAMETER")
    fun explain(text: String, persian: Boolean) = Unit

    fun message(text: String, error: Boolean) {
        val plain = text.filterNot { it in "\u202B\u202C" }
        val command = when (findTool("kdialog", "zenity")) {
            "kdialog" -> listOf("kdialog", "--title", Brand.NAME, if (error) "--error" else "--sorry", plain)
            "zenity" -> listOf("zenity", if (error) "--error" else "--warning", "--title", Brand.NAME, "--no-markup", "--text", plain)
            else -> null
        }
        val shown = command != null && runCatching {
            val builder = ProcessBuilder(command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD)
            builder.environment().keys.removeAll(setOf("LD_PRELOAD", "LD_LIBRARY_PATH"))
            builder.start().waitFor() in 0..1
        }.getOrDefault(false)
        if (!shown) {
            JOptionPane.showMessageDialog(null, plain, Brand.NAME, if (error) JOptionPane.ERROR_MESSAGE else JOptionPane.WARNING_MESSAGE)
        }
    }

    private fun with(window: Window, work: X11.(X11.Display, X11.Window) -> Unit) {
        val x11 = x11 ?: return
        runCatching {
            val number = Native.getWindowID(window)
            val display = x11.XOpenDisplay(null) ?: return
            try {
                x11.work(display, X11.Window(number))
                x11.XFlush(display)
            } finally {
                x11.XCloseDisplay(display)
            }
        }
    }

    private fun X11.text(display: X11.Display, id: X11.Window, name: String, type: String, value: String) {
        val bytes = value.toByteArray()
        val memory = Memory(bytes.size.toLong()).apply { write(0, bytes, 0, bytes.size) }
        XChangeProperty(display, id, XInternAtom(display, name, false), XInternAtom(display, type, false), 8, X11.PropModeReplace, memory, bytes.size)
    }

    private fun scheme(background: Color, text: Color): File {
        fun Color.words() = "$red,$green,$blue"
        val folder = File(System.getenv("XDG_RUNTIME_DIR")?.takeIf { File(it).canWrite() } ?: System.getProperty("java.io.tmpdir"), "amyrax-vpn")
        val file = File(folder, "window-%06x.colors".format(background.rgb and 0xffffff))
        if (file.isFile) return file
        folder.mkdirs()
        val colors = "BackgroundNormal=${background.words()}\nBackgroundAlternate=${background.words()}\nForegroundNormal=${text.words()}\nForegroundInactive=${text.words()}\n"
        val groups = listOf("Window", "View", "Button", "Header", "Tooltip").joinToString("\n") { "[Colors:$it]\n$colors" }
        file.writeText(
            "[General]\nName=Amyrax VPN\nColorScheme=AmyraxVPN\n\n$groups\n[Colors:Header][Inactive]\n$colors\n" +
                "[WM]\nactiveBackground=${background.words()}\nactiveBlend=${background.words()}\nactiveForeground=${text.words()}\n" +
                "inactiveBackground=${background.words()}\ninactiveBlend=${background.words()}\ninactiveForeground=${text.words()}\n",
        )
        return file
    }

    private fun isDark(color: Color) = 0.299 * color.red + 0.587 * color.green + 0.114 * color.blue < 128

    private const val FROM_TOOL = 2L
    private const val SUBSTRUCTURE = (1L shl 19) or (1L shl 20)
}
