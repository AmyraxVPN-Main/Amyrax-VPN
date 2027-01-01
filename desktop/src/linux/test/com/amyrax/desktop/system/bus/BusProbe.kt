package com.amyrax.desktop.system.bus

/** Not a test: `dbus-run-session java ... BusProbe` shows what a real bus answers. */
internal object BusProbe {
    @JvmStatic
    fun main(arguments: Array<String>) {
        val bus = Bus.session()
        println("name ${bus.name}")
        println(bus.call(Bus.BUS, "/org/freedesktop/DBus", Bus.BUS, "RequestName", "su", "org.example.Probe", 4))
        bus.serve("/x") { call -> if (call.member == "Echo") Answer("sa{sv}", call.body[0], mapOf("n" to Variant.of(5))) else null }
        val other = Bus.session()
        println(other.call("org.example.Probe", "/x", "org.example", "Echo", "s", "سلام"))
        println(runCatching { other.call("org.example.Probe", "/x", "org.example", "Nothing") }.exceptionOrNull())
        println((other.call(Bus.BUS, "/org/freedesktop/DBus", Bus.BUS, "ListNames").first() as List<*>).size)
    }
}
