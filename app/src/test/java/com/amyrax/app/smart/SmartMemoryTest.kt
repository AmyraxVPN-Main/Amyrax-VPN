package com.amyrax.app.smart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartMemoryTest {
    private val direct = SmartRoute(SmartRouteKind.DIRECT)
    private val germany = SmartRoute(SmartRouteKind.TOR, "de")
    private val day = 20_000L

    @Test
    fun `what is stored comes back`() {
        val memory = SmartMemory.EMPTY
            .with("wifi|a=b", direct) { it.connected(day).measured(400L, 30L, day).broke(day) }
            .with("wifi|a=b", germany) { it.missed(day) }
            .with("lte", direct) { it.missed(day) }
        val again = SmartMemory.decode(memory.encode())
        assertEquals(memory.encode(), again.encode())
        assertEquals(memory.stats("wifi|a=b", direct), again.stats("wifi|a=b", direct))
        assertEquals(1, again.stats("wifi|a=b", germany)?.failed)
        assertNull(again.stats("wifi|a=b", SmartRoute(SmartRouteKind.TOR)))
    }

    @Test
    fun `broken text is skipped`() {
        val text = "net\tdirect=1,2,3\tnosuch=1,1,1,1,1,1\ttor=2,0,0,20,30,40\n\n\tdirect=1,1,1,1,1,1\nalone"
        val memory = SmartMemory.decode(text)
        assertNull(memory.stats("net", direct))
        assertEquals(2, memory.stats("net", SmartRoute(SmartRouteKind.TOR))?.ok)
        assertEquals("", SmartMemory.decode(null).encode())
    }

    @Test
    fun `an unnamed network and an own config leave no trace`() {
        assertSame(SmartMemory.EMPTY, SmartMemory.EMPTY.with(null, direct) { it.missed(day) })
        assertSame(SmartMemory.EMPTY, SmartMemory.EMPTY.with("a\tb", direct) { it.missed(day) })
        val own = SmartRoute(SmartRouteKind.XRAY_OWN, profileId = "x")
        assertSame(SmartMemory.EMPTY, SmartMemory.EMPTY.with("net", own) { it.missed(day) })
    }

    @Test
    fun `only the latest networks are kept`() {
        val memory = (1..SmartMemory.NETWORKS + 5).fold(SmartMemory.EMPTY) { m, i -> m.with("net$i", direct) { it.missed(day) } }
        assertEquals(SmartMemory.NETWORKS, memory.encode().lines().size)
        assertNull(memory.stats("net1", direct))
        assertEquals(1, memory.stats("net${SmartMemory.NETWORKS + 5}", direct)?.failed)
    }

    @Test
    fun `counts stay small and fade`() {
        val many = (1..100).fold(RouteStats()) { s, _ -> s.connected(day) }
        assertTrue(many.tries <= 12)
        assertEquals(0, RouteStats(failed = 3, day = day).aged(day + 6).failed)
        assertEquals(3, RouteStats(failed = 3, day = day).aged(day + 2).failed)
    }

    @Test
    fun `a clock set back does no harm`() {
        val stats = RouteStats(ok = 3, day = day)
        assertEquals(stats, stats.aged(day - 100))
    }
}
