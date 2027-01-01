package com.amyrax.desktop.shell

import com.amyrax.desktop.system.bus.Answer
import com.amyrax.desktop.system.bus.Message
import com.amyrax.desktop.system.bus.Variant

/** The menu of the icon. The desktop draws it, so it looks like every other menu there. */
internal class TrayMenu(private val view: () -> TrayView, private val onCommand: (TrayCommand) -> Unit) {
    @Volatile
    var revision = 1L

    private class Row(val id: Int, val command: TrayCommand?, val properties: Map<String, Variant>)

    private fun rows(): List<Row> {
        val now = view()
        fun row(id: Int, command: TrayCommand?, text: String) = Row(
            id, command,
            mapOf("label" to Variant.of(text.replace("_", "__")), "enabled" to Variant.of(command != null), "visible" to Variant.of(true)),
        )
        return listOfNotNull(
            row(1, TrayCommand.OPEN, now.open),
            now.pause?.let { row(2, TrayCommand.PAUSE, it) },
            row(3, now.toggle, now.toggleText),
            Row(4, null, mapOf("type" to Variant.of("separator"), "visible" to Variant.of(true))),
            row(5, TrayCommand.EXIT, now.exit),
        )
    }

    private fun properties(id: Int): Map<String, Variant> =
        if (id == 0) mapOf("children-display" to Variant.of("submenu")) else rows().firstOrNull { it.id == id }?.properties.orEmpty()

    private fun node(id: Int, children: List<Any>) = listOf(id, properties(id), children)

    private fun clicked(id: Any?, event: Any?) {
        if (event == "clicked") rows().firstOrNull { it.id == id }?.command?.let(onCommand)
    }

    fun answer(call: Message): Answer? = when (call.member) {
        "GetLayout" -> {
            val children = if (call.body[0] == 0) rows().map { Variant("(ia{sv}av)", node(it.id, emptyList())) } else emptyList()
            Answer("u(ia{sv}av)", revision, node(call.body[0] as Int, children))
        }
        "GetGroupProperties" -> {
            val ids = (call.body[0] as List<*>).filterIsInstance<Int>().ifEmpty { listOf(0) + rows().map { it.id } }
            Answer("a(ia{sv})", ids.map { listOf(it, properties(it)) })
        }
        "GetProperty" -> properties(call.body[0] as Int)[call.body[1]]?.let { Answer("v", it) }
        "Event" -> Answer().also { clicked(call.body[0], call.body[1]) }
        "EventGroup" -> {
            (call.body[0] as List<*>).forEach { event -> (event as List<*>).let { clicked(it[0], it[1]) } }
            Answer("ai", emptyList<Int>())
        }
        "AboutToShow" -> Answer("b", false)
        "AboutToShowGroup" -> Answer("aiai", emptyList<Int>(), emptyList<Int>())
        "Get" -> about()[call.body[1]]?.let { Answer("v", it) }
        "GetAll" -> Answer("a{sv}", about())
        "Introspect" -> Answer("s", ABOUT)
        else -> null
    }

    private fun about() = mapOf(
        "Version" to Variant("u", 3),
        "Status" to Variant.of("normal"),
        "TextDirection" to Variant.of(if (view().rightToLeft) "rtl" else "ltr"),
        "IconThemePath" to Variant("as", emptyList<String>()),
    )

    internal companion object {
        const val MENU = "com.canonical.dbusmenu"

        private fun method(name: String, takes: String, gives: String) = """<method name="$name">""" +
            takes.split(' ').filter { it.isNotEmpty() }.joinToString("") { """<arg type="$it" direction="in"/>""" } +
            gives.split(' ').filter { it.isNotEmpty() }.joinToString("") { """<arg type="$it" direction="out"/>""" } + "</method>"

        private val ABOUT = """<node><interface name="$MENU"><property name="Version" type="u" access="read"/>""" +
            """<property name="Status" type="s" access="read"/><property name="TextDirection" type="s" access="read"/>""" +
            """<property name="IconThemePath" type="as" access="read"/>""" +
            method("GetLayout", "i i as", "u (ia{sv}av)") + method("GetGroupProperties", "ai as", "a(ia{sv})") +
            method("GetProperty", "i s", "v") + method("Event", "i s v u", "") + method("EventGroup", "a(isvu)", "ai") +
            method("AboutToShow", "i", "b") + method("AboutToShowGroup", "ai", "ai ai") +
            """<signal name="LayoutUpdated"><arg type="u"/><arg type="i"/></signal>""" +
            """<signal name="ItemsPropertiesUpdated"><arg type="a(ia{sv})"/><arg type="a(ias)"/></signal></interface></node>"""
    }
}
