package com.amyrax.desktop.ui

import com.sun.jna.Native
import com.amyrax.desktop.system.bus.Bus
import com.amyrax.desktop.system.bus.Variant
import com.amyrax.app.core.Brand
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Window
import java.io.File
import java.io.IOException
import java.net.URI
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicInteger

/** The file window of the desktop itself, asked for through its "portal". */
internal object SystemFilePicker : FilePicker {
    val PROGRAMS = FileFilter(listOf(FileFilter.ALL), null)

    fun isProgram(file: File) = file.isFile && file.canExecute()

    private const val DESKTOP = "org.freedesktop.portal.Desktop"
    private const val PATH = "/org/freedesktop/portal/desktop"
    private const val CHOOSER = "org.freedesktop.portal.FileChooser"
    private const val REQUEST = "org.freedesktop.portal.Request"
    private val number = AtomicInteger()

    override fun save(fileName: String, filter: FileFilter): File? =
        ask("SaveFile", mapOf("current_name" to Variant.of(fileName)) + filters(filter), { window(FileDialog.SAVE, fileName) })

    override fun open(filter: FileFilter): File? = ask("OpenFile", filters(filter), { window(FileDialog.LOAD, null) })

    private fun filters(filter: FileFilter): Map<String, Variant> {
        val patterns = filter.patterns.filter { it != FileFilter.ALL }
        if (patterns.isEmpty()) return emptyMap()
        val known = patterns.map { entry -> listOf(entry.replace(";", ", "), entry.split(';').map { listOf(0, it) }) }
        return mapOf("filters" to Variant("a(sa(us))", known + listOf(listOf("*", listOf(listOf(0, "*"))))))
    }

    private fun ask(what: String, options: Map<String, Variant>, otherwise: () -> File?): File? {
        val bus = try {
            Bus.session()
        } catch (_: IOException) {
            return otherwise()
        }
        bus.use {
            val token = "amyrax${number.incrementAndGet()}"
            val answer = CompletableFuture<List<Any?>>()
            var request = "$PATH/request/${bus.name.removePrefix(":").replace('.', '_')}/$token"
            bus.listen("interface='$REQUEST',member='Response'") { signal -> if (signal.path == request) answer.complete(signal.body) }
            try {
                val all = options + ("handle_token" to Variant.of(token))
                request = bus.call(DESKTOP, PATH, CHOOSER, what, "ssa{sv}", parent(), Brand.NAME, all, limitMs = 20_000).first() as String
            } catch (_: IOException) {
                return otherwise()
            }
            val (code, results) = answer.get()
            if (code != 0L) return null
            val files = ((results as Map<*, *>)["uris"] as? Variant)?.value as? List<*>
            return files?.firstOrNull()?.let { File(URI(it as String)) }
        }
    }

    private fun parent(): String = runCatching {
        Window.getWindows().firstOrNull { it.isShowing && it.isActive }?.let { "x11:%x".format(Native.getWindowID(it)) }
    }.getOrNull().orEmpty()

    private fun window(mode: Int, name: String?): File? {
        val dialog = FileDialog(null as Frame?, Brand.NAME, mode)
        name?.let(dialog::setFile)
        dialog.isVisible = true
        return dialog.files.firstOrNull()
    }
}
