package com.amyrax.desktop.shell

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.graphics.toArgb
import com.amyrax.desktop.ui.BackPress
import com.amyrax.desktop.ui.MinimizedPause
import com.amyrax.desktop.ui.PageVeil
import com.amyrax.desktop.ui.onWindowKey
import com.amyrax.app.core.Brand
import com.amyrax.app.ui.MainActivity
import com.amyrax.app.ui.theme.AmyraxColors
import java.awt.Color
import java.awt.Component
import java.awt.Container
import java.awt.Frame
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import javax.swing.Timer
import javax.swing.WindowConstants
import kotlin.math.abs
import org.jetbrains.skiko.SkiaLayer

@OptIn(ExperimentalComposeUiApi::class)
internal class AppWindow(
    private val activity: MainActivity,
    private val settings: ShellSettings,
    private val onUserClose: () -> Unit,
    private val onCloseApp: () -> Unit,
) {
    val window = ComposeWindow()

    private val remember = Timer(500) { settle() }.apply { isRepeats = false }
    private var revealed = false
    private val veil = PageVeil()

    /** For the case that no new size comes. */
    private val raiseVeil = Timer(VEIL_MS) { veil.down = false }.apply { isRepeats = false }

    init {
        window.title = Brand.NAME
        window.iconImages = AppIcon.windowImages()
        window.defaultCloseOperation = WindowConstants.DO_NOTHING_ON_CLOSE
        window.addNotify()
        paintFrame()
        val frame = window.insets
        window.minimumSize = WindowPlacement.outer(WindowPlacement.MINIMUM, frame)
        window.bounds = WindowPlacement.place(settings.bounds, WindowPlacement.screens(), frame)
        BackPress.installMouseBack(window)
        MinimizedPause.install(window)
        listen()
        window.setContent(onKeyEvent = activity::onWindowKey) {
            LaunchedEffect(Unit) { snapshotFlow { colors() }.collect { paintFrame() } }
            LaunchedEffect(Unit) {
                // The second frame starts when the first one has been drawn.
                repeat(2) { withFrameNanos {} }
                reveal()
            }
            veil.Over { activity.Content(onMinimize = ::minimize, onCloseApp = onCloseApp) }
        }
    }

    private fun listen() {
        window.addWindowListener(object : WindowAdapter() {
            override fun windowClosing(event: WindowEvent) = onUserClose()
        })
        window.addWindowStateListener { event ->
            if (SystemWindow.KEEPS_OLD_PICTURE && (event.oldState xor event.newState) and Frame.MAXIMIZED_BOTH != 0) lowerVeil()
            report()
        }
        window.addComponentListener(object : ComponentAdapter() {
            override fun componentShown(event: ComponentEvent) = report()
            override fun componentHidden(event: ComponentEvent) = report()
            override fun componentMoved(event: ComponentEvent) = remember.restart()
            override fun componentResized(event: ComponentEvent) {
                if (veil.down) picture()?.let { it.paint(it.graphics ?: return@let) }
                // One size after the other: someone pulls at an edge.
                if (remember.isRunning && window.extendedState == Frame.NORMAL) betweenSizes(hold = true)
                remember.restart()
            }
        })
    }

    fun open() {
        SystemWindow.cloak(window, true)
        window.isVisible = true
        Timer(REVEAL_MS) { reveal() }.apply { isRepeats = false }.start()
    }

    private fun reveal() {
        if (revealed) return
        revealed = true
        SystemWindow.cloak(window, false)
        betweenSizes(hold = false)
    }

    private var holding: Boolean? = null

    private fun betweenSizes(hold: Boolean) {
        if (!revealed || holding == hold) return
        holding = hold
        SystemWindow.betweenSizes(window, window.background, hold)
    }

    /** The empty picture is drawn at once, see [PageVeil]. */
    private fun lowerVeil() {
        val picture = picture() ?: return
        val room = window.width - window.insets.run { left + right }
        if (!revealed || !picture.isShowing || abs(picture.width - room) < 2) return
        veil.down = true
        raiseVeil.restart()
        picture.paint(picture.graphics ?: return)
        window.graphics?.apply {
            color = window.background
            fillRect(0, 0, window.width, window.height)
            dispose()
        }
    }

    fun show() {
        WindowPlacement.bringBack(window)
        if (!window.isVisible) window.isVisible = true
        if (window.extendedState and Frame.ICONIFIED != 0) {
            window.extendedState = window.extendedState and Frame.ICONIFIED.inv()
            WindowPlacement.bringBack(window)
        }
        window.toFront()
        SystemWindow.toFront(window)
    }

    fun hide() {
        saveBounds()
        window.isVisible = false
    }

    fun minimize() {
        window.extendedState = window.extendedState or Frame.ICONIFIED
    }

    private fun settle() {
        betweenSizes(hold = false)
        val least = window.minimumSize
        if (window.extendedState == Frame.NORMAL && (window.width < least.width || window.height < least.height)) {
            window.setSize(maxOf(window.width, least.width), maxOf(window.height, least.height))
        }
        saveBounds()
    }

    private fun saveBounds() {
        remember.stop()
        if (window.isVisible && window.extendedState == Frame.NORMAL) settings.bounds = window.bounds
    }

    @Volatile
    var seen = true
        private set

    private fun report() {
        seen = window.isVisible && window.extendedState and Frame.ICONIFIED == 0
        activity.setWindowVisible(seen)
    }

    private fun colors() = AmyraxColors.Background to AmyraxColors.TextPrimary

    private fun paintFrame() {
        val (background, text) = colors()
        val color = Color(background.toArgb())
        window.background = color
        window.rootPane.background = color
        window.contentPane.background = color
        SystemWindow.paint(window, color, Color(text.toArgb()))
        holding = null
        betweenSizes(hold = false)
    }

    private fun picture() = window.contentPane.all().filterIsInstance<SkiaLayer>().firstOrNull()

    private fun Component.all(): Sequence<Component> =
        sequenceOf(this) + ((this as? Container)?.components.orEmpty().asSequence().flatMap { it.all() })

    private companion object {
        const val REVEAL_MS = 3_000
        const val VEIL_MS = 700
    }
}
