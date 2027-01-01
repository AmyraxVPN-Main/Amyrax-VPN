package com.amyrax.desktop.shell

import com.amyrax.desktop.system.bus.Answer
import com.amyrax.desktop.system.bus.Bus
import com.amyrax.desktop.system.bus.Message
import com.amyrax.desktop.system.bus.Variant
import com.amyrax.app.core.Brand
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit

/** The icon beside the clock, spoken to the desktop itself: KDE, and every desktop with "app indicators". */
internal class TrayIcon(
    first: TrayView,
    private val onCommand: (TrayCommand) -> Unit,
    @Suppress("UNUSED_PARAMETER") onSessionEnd: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onFailure: (Throwable) -> Unit,
) {
    @Volatile
    var works = false
        private set

    @Volatile
    private var view = first

    @Volatile
    private var bus: Bus? = null
    private var gone = false
    private var balloonId = 0L
    private val itemName = "org.kde.StatusNotifierItem-${ProcessHandle.current().pid()}-1"
    private val worker = Executors.newSingleThreadScheduledExecutor { Thread(it, "tray").apply { isDaemon = true } }
    private val menu = TrayMenu({ view }, onCommand)

    init {
        val ready = CountDownLatch(1)
        worker.execute {
            begin()
            ready.countDown()
        }
        ready.await(3, TimeUnit.SECONDS)
    }

    private fun post(job: () -> Unit) {
        try {
            worker.execute {
                try {
                    job()
                } catch (error: IOException) {
                    android.util.Log.w(TAG, "The desktop does not answer: ${error.message}")
                }
            }
        } catch (_: RejectedExecutionException) {
            // The app ends.
        }
    }

    private fun begin() {
        if (gone) return
        try {
            val bus = Bus.session(onClosed = {
                works = false
                bus = null
                if (!gone) worker.schedule(::begin, AGAIN_S, TimeUnit.SECONDS)
            })
            this.bus = bus
            bus.serve(ITEM_PATH, ::answer)
            bus.serve(MENU_PATH, menu::answer)
            bus.listen("sender='${Bus.BUS}',member='NameOwnerChanged',arg0='$WATCHER'") { signal ->
                if (signal.member == "NameOwnerChanged" && signal.body.firstOrNull() == WATCHER) {
                    // The panel has been started anew.
                    if ((signal.body[2] as String).isEmpty()) works = false else post(::register)
                }
            }
            bus.listen("interface='$NOTES',member='ActionInvoked'") { signal ->
                if (signal.member == "ActionInvoked" && signal.body.firstOrNull() == balloonId) onCommand(TrayCommand.OPEN)
            }
            bus.call(Bus.BUS, "/org/freedesktop/DBus", Bus.BUS, "RequestName", "su", itemName, 4)
            register()
        } catch (error: Exception) {
            android.util.Log.w(TAG, "No icon beside the clock: $error")
        }
    }

    private fun register() {
        val bus = bus ?: return
        works = try {
            bus.call(WATCHER, "/StatusNotifierWatcher", WATCHER, "RegisterStatusNotifierItem", "s", itemName)
            bus.call(WATCHER, "/StatusNotifierWatcher", PROPERTIES, "Get", "ss", WATCHER, "IsStatusNotifierHostRegistered")
                .firstOrNull().let { (it as? Variant)?.value != false }
        } catch (_: IOException) {
            // GNOME without the extension has no such place. The window then stays the only door.
            false
        }
    }

    fun update(next: TrayView) = post {
        val before = view
        if (next == before) return@post
        view = next
        val bus = bus ?: return@post
        if (next.connected != before.connected) bus.emit(ITEM_PATH, ITEM, "NewIcon")
        if (next.tooltip != before.tooltip) bus.emit(ITEM_PATH, ITEM, "NewToolTip")
        if (next.copy(connected = false, tooltip = "") != before.copy(connected = false, tooltip = "")) {
            bus.emit(MENU_PATH, TrayMenu.MENU, "LayoutUpdated", "ui", ++menu.revision, 0)
        }
    }

    fun balloon(title: String, text: String) = post {
        val bus = bus ?: return@post
        val hints = mapOf("desktop-entry" to Variant.of(Brand.APP_ID), "transient" to Variant.of(true))
        balloonId = bus.call(
            NOTES, "/org/freedesktop/Notifications", NOTES, "Notify", "susssasa{sv}i",
            Brand.NAME, balloonId, Brand.APP_ID, title, text, listOf("default", view.open), hints, -1,
        ).first() as Long
    }

    fun remove() {
        gone = true
        works = false
        bus?.close()
        worker.shutdown()
    }

    private fun properties(): Map<String, Variant> {
        val lines = view.tooltip.lines()
        val tip = listOf("", emptyList<Any>(), lines.first(), lines.drop(1).joinToString("\n").escaped())
        return mapOf(
            "Category" to Variant.of("Communications"),
            "Id" to Variant.of(Brand.APP_ID),
            "Title" to Variant.of(Brand.NAME),
            "Status" to Variant.of("Active"),
            "WindowId" to Variant.of(0),
            "IconName" to Variant.of(""),
            "IconThemePath" to Variant.of(""),
            "IconPixmap" to Variant("a(iiay)", SIZES.map { pixels(AppIcon.tray(it, view.connected)) }),
            "OverlayIconName" to Variant.of(""),
            "OverlayIconPixmap" to Variant("a(iiay)", emptyList<Any>()),
            "AttentionIconName" to Variant.of(""),
            "AttentionIconPixmap" to Variant("a(iiay)", emptyList<Any>()),
            "AttentionMovieName" to Variant.of(""),
            "ToolTip" to Variant("(sa(iiay)ss)", tip),
            "ItemIsMenu" to Variant.of(false),
            "Menu" to Variant("o", MENU_PATH),
        )
    }

    private fun answer(call: Message): Answer? = when (call.member) {
        "Get" -> properties()[call.body[1]]?.let { Answer("v", it) }
        "GetAll" -> Answer("a{sv}", if (call.body[0] == ITEM) properties() else emptyMap<String, Variant>())
        "Introspect" -> Answer("s", ABOUT_ITEM)
        "Activate", "SecondaryActivate" -> Answer().also { onCommand(TrayCommand.OPEN) }
        "ProvideXdgActivationToken", "ContextMenu", "Scroll" -> Answer()
        else -> null
    }

    internal companion object {
        const val TAG = "Tray"
        const val AGAIN_S = 5L
        const val ITEM_PATH = "/StatusNotifierItem"
        const val MENU_PATH = "/MenuBar"
        const val ITEM = "org.kde.StatusNotifierItem"
        const val WATCHER = "org.kde.StatusNotifierWatcher"
        const val NOTES = "org.freedesktop.Notifications"
        const val PROPERTIES = "org.freedesktop.DBus.Properties"
        val SIZES = listOf(16, 22, 24, 32, 44, 48, 64)

        fun String.escaped() = replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

        /** Width, height and the points as alpha, red, green, blue. */
        fun pixels(image: BufferedImage): List<Any> {
            val bytes = ByteArrayOutputStream(image.width * image.height * 4)
            DataOutputStream(bytes).use { out ->
                image.getRGB(0, 0, image.width, image.height, null, 0, image.width).forEach(out::writeInt)
            }
            return listOf(image.width, image.height, bytes.toByteArray())
        }

        private val ABOUT_ITEM = """<node><interface name="$ITEM">""" +
            listOf("Category s", "Id s", "Title s", "Status s", "WindowId i", "IconName s", "IconThemePath s", "IconPixmap a(iiay)",
                "OverlayIconName s", "OverlayIconPixmap a(iiay)", "AttentionIconName s", "AttentionIconPixmap a(iiay)", "AttentionMovieName s",
                "ToolTip (sa(iiay)ss)", "ItemIsMenu b", "Menu o",
            ).joinToString("") { line -> line.split(' ').let { """<property name="${it[0]}" type="${it[1]}" access="read"/>""" } } +
            listOf("Activate", "SecondaryActivate", "ContextMenu").joinToString("") {
                """<method name="$it"><arg name="x" type="i" direction="in"/><arg name="y" type="i" direction="in"/></method>"""
            } + listOf("NewTitle", "NewIcon", "NewAttentionIcon", "NewOverlayIcon", "NewToolTip").joinToString("") { """<signal name="$it"/>""" } +
            """<signal name="NewStatus"><arg name="status" type="s"/></signal></interface></node>"""
    }
}
