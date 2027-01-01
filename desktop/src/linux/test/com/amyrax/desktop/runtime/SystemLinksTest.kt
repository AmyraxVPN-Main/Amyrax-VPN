package com.amyrax.desktop.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetAddress

class SystemLinksTest {
    @Test
    fun `the default route of the main table is found`() {
        val route = SystemLinks.default4("wlan0\t00000000\t0101A8C0\t0003\t0\t0\t600\t00000000\t0\t0\t0")!!
        assertEquals("wlan0", route.name)
        assertEquals(InetAddress.getByName("192.168.1.1"), route.gateway)
        assertEquals(600L, route.metric)
        assertNull(SystemLinks.default4("Iface\tDestination\tGateway \tFlags\tRefCnt\tUse\tMetric\tMask\t\tMTU\tWindow\tIRTT"))
        assertNull(SystemLinks.default4("wlan0\t0001A8C0\t00000000\t0001\t0\t0\t600\t00FFFFFF\t0\t0\t0"))
        assertNull("half of the net, as some tunnels do it", SystemLinks.default4("tun0\t00000000\t00000000\t0001\t0\t0\t0\t00000080\t0\t0\t0"))
    }

    @Test
    fun `a line without a router has none`() {
        assertNull(SystemLinks.default4("ppp0\t00000000\t00000000\t0001\t0\t0\t50\t00000000\t0\t0\t0")!!.gateway)
    }

    @Test
    fun `the default route of IPv6 is found`() {
        val line = "00000000000000000000000000000000 00 00000000000000000000000000000000 00 fe800000000000000000000000000001 00000258 00000001 00000000 00000003    wlan0"
        val route = SystemLinks.default6(line)!!
        assertEquals("wlan0", route.name)
        assertEquals(600L, route.metric)
        assertEquals(InetAddress.getByName("fe80::1"), route.gateway)
        assertNull(SystemLinks.default6(line.replace("   wlan0", "      lo")))
    }

    @Test
    fun `DNS servers on this computer are left out`() {
        val local = file("nameserver 127.0.0.53\nnameserver 198.18.77.2\n")
        val real = file("# made by a program\nnameserver 10.0.0.1\nsearch home\nnameserver 2001:db8::5\n")
        assertEquals(listOf("10.0.0.1", "2001:db8::5").map(InetAddress::getByName), SystemLinks.resolvers(listOf(File("/nowhere"), local, real)))
        assertEquals(emptyList<InetAddress>(), SystemLinks.resolvers(listOf(local)))
    }

    @Test
    fun `the facts of NetworkManager are read`() {
        val facts = NetworkManager.read(
            "GENERAL.TYPE:wifi\nGENERAL.CON-UUID:1-2\nGENERAL.CONNECTION:Home: up\nGENERAL.METERED:yes (guessed)\nIP4.DNS[1]:10.0.0.1\nIP6.DNS[1]:2001:db8::5\n",
        )!!
        assertEquals("wifi", facts.type)
        assertEquals("Home: up", facts.name)
        assertTrue(facts.metered)
        assertEquals(listOf("10.0.0.1", "2001:db8::5").map(InetAddress::getByName), facts.dns)
        val quiet = NetworkManager.read("GENERAL.TYPE:tun\nGENERAL.CON-UUID:\nGENERAL.CONNECTION:\nGENERAL.METERED:no")!!
        assertNull(quiet.id)
        assertFalse(quiet.metered)
        assertNull(NetworkManager.read("Error: Device 'x' not found."))
    }

    private fun file(text: String) = File.createTempFile("resolv", ".conf").apply { deleteOnExit(); writeText(text) }

    @Test
    fun `a tunnel with a default route in any table leads`() {
        val routes = "default via 172.19.0.2 dev tun0 table 2022 \ndefault via 10.0.0.1 dev wlan0 proto dhcp metric 600 \n10.0.0.0/24 dev tun7 table 5"
        assertEquals(setOf("tun0", "wlan0"), OtherTunnels.adaptersIn(routes))
    }

    @Test
    fun `a VPN that marks packets is found, also when its route comes late, and lost when it goes`() {
        var present = emptyList<String>()
        var defaults = setOf("wlan0")
        var now = 0L
        var asked = 0
        val tunnels = OtherTunnels({ present }, { asked++; defaults }, { now })
        assertNull(tunnels.leading())
        assertEquals("no tunnel, nothing to ask", 0, asked)
        present = listOf("tun0")
        assertNull(tunnels.leading())
        assertNull(tunnels.leading())
        assertEquals("not at every look", 1, asked)
        defaults = setOf("wlan0", "tun0")
        now += 1_000
        assertEquals("tun0", tunnels.leading())
        repeat(5) { now += 1_000; assertEquals("tun0", tunnels.leading()) }
        assertEquals(2, asked)
        present = emptyList()
        assertNull(tunnels.leading())
        present = listOf("vnet0")
        repeat(50) { now += 1_000; assertNull(tunnels.leading()) }
        assertEquals("a tunnel of a virtual computer is not asked about for ever", 10, asked)
    }
}
