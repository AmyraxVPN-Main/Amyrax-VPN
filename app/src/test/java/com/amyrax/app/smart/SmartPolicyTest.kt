package com.amyrax.app.smart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartPolicyTest {
    private val catalog = SmartCatalog(
        riseup = setOf("nl", "us"),
        psiphon = setOf("de", "nl", "us"),
        gate = setOf("jp", "us", "ir"),
        tor = setOf("de", "nl"),
    )
    private val day = 20_000L
    private val net = "wifi-home"

    private fun ranked(
        target: SmartTarget = SmartTarget.Automatic,
        goal: SmartGoal = SmartGoal.BALANCED,
        memory: SmartMemory = SmartMemory.EMPTY,
        today: Long = day,
    ) = SmartPolicy.ranked(target, goal, catalog, memory, net, today)

    private fun kinds(routes: List<SmartRoute>) = routes.map { it.kind }

    @Test
    fun `an unknown network starts with Direct and keeps Tor for last`() {
        for (goal in listOf(SmartGoal.BALANCED, SmartGoal.FASTEST)) {
            val routes = kinds(ranked(goal = goal))
            assertEquals(SmartRouteKind.DIRECT, routes.first())
            assertEquals(SmartRouteKind.TOR, routes.last())
            assertEquals(6, routes.size)
        }
    }

    @Test
    fun `more sites never leaves through a bare Cloudflare address`() {
        val routes = kinds(ranked(goal = SmartGoal.MORE_SITES))
        assertEquals("the lighter ones first", listOf(SmartRouteKind.POW_PSIPHON, SmartRouteKind.POW_DOUBLE), routes.take(2))
        assertTrue(SmartRouteKind.DIRECT !in routes && SmartRouteKind.POW_WARP !in routes && SmartRouteKind.XRAY_AUTO !in routes)
        assertEquals(SmartRouteKind.TOR_RISEUP, routes.last())
    }

    @Test
    fun `a country is only asked of the services that have it`() {
        assertEquals(
            listOf(SmartRouteKind.POW_PSIPHON, SmartRouteKind.DIRECT_PSIPHON, SmartRouteKind.POW_CHAIN, SmartRouteKind.TOR),
            kinds(ranked(SmartTarget.Country("de"))),
        )
        assertEquals(listOf(SmartRouteKind.DIRECT_GATE, SmartRouteKind.TOR), kinds(ranked(SmartTarget.Country("jp"))))
        assertTrue(ranked(SmartTarget.Country("nl")).all { it.country == "nl" })
        assertTrue(SmartRouteKind.DIRECT_RISEUP in kinds(ranked(SmartTarget.Country("nl"))))
    }

    @Test
    fun `a country nobody lists still has a route to try`() {
        assertEquals(listOf(SmartRouteKind.TOR), kinds(ranked(SmartTarget.Country("is"))))
    }

    @Test
    fun `a volunteer server stays last where the country has a usual route`() {
        val us = SmartTarget.Country("us")
        val gate = SmartRoute(SmartRouteKind.DIRECT_GATE, "us")
        assertEquals(gate, ranked(us).last())
        val memory = ranked(us).filter { it != gate }
            .fold(SmartMemory.EMPTY.with(net, gate) { it.connected(day).measured(160L, 5L, day) }) { memory, route ->
                memory.with(net, route) { it.connected(day).measured(4_500L, 900L, day) }
            }
        assertEquals(gate, ranked(us, memory = memory).last())
        val slow = SmartRoute(SmartRouteKind.TOR, "us")
        assertNull(SmartPolicy.betterThan(slow, LinkGrade.POOR, listOf(slow, gate), SmartGoal.BALANCED, memory, net, day, emptySet()))
    }

    @Test
    fun `the location list can tell where only volunteers serve`() {
        fun only(code: String) = SmartPolicy.onlyVolunteers(ranked(SmartTarget.Country(code)))
        assertTrue(only("jp"))
        assertFalse(only("us"))
        assertFalse(only("is"))
    }

    @Test
    fun `an own config is never replaced by something else`() {
        val routes = ranked(SmartTarget.OwnConfig("mine"))
        assertEquals(listOf(SmartRoute(SmartRouteKind.XRAY_OWN, profileId = "mine")), routes)
    }

    @Test
    fun `with OpenDirect on Direct leaves through its relays only`() {
        val relays = catalog.copy(openDirect = setOf("fr"))
        val fr = SmartPolicy.candidates(SmartTarget.Country("fr"), SmartGoal.BALANCED, relays)
        assertEquals(listOf(SmartRouteKind.DIRECT, SmartRouteKind.TOR), kinds(fr))
        val nl = SmartPolicy.candidates(SmartTarget.Country("nl"), SmartGoal.BALANCED, relays)
        assertTrue(nl.none { it.kind == SmartRouteKind.DIRECT_RISEUP || it.kind == SmartRouteKind.DIRECT })
    }

    @Test
    fun `the location list leaves Iran out`() {
        assertFalse("ir" in catalog.countries)
        assertTrue(catalog.countries.containsAll(setOf("de", "nl", "us", "jp")))
    }

    @Test
    fun `a route that failed here gives way to one that worked`() {
        val direct = SmartRoute(SmartRouteKind.DIRECT)
        val xray = SmartRoute(SmartRouteKind.XRAY_AUTO)
        val memory = SmartMemory.EMPTY
            .with(net, direct) { it.missed(day) }
            .with(net, xray) { it.connected(day).measured(400L, 40L, day) }
        assertEquals(SmartRouteKind.XRAY_AUTO, ranked(memory = memory).first().kind)
    }

    @Test
    fun `what failed on one network says nothing about another`() {
        val memory = SmartMemory.EMPTY.with("office", SmartRoute(SmartRouteKind.DIRECT)) { it.missed(day).missed(day) }
        assertEquals(SmartRouteKind.DIRECT, ranked(memory = memory).first().kind)
    }

    @Test
    fun `an old failure is forgiven`() {
        val memory = SmartMemory.EMPTY.with(net, SmartRoute(SmartRouteKind.DIRECT)) { it.missed(day).missed(day) }
        assertTrue(ranked(memory = memory).first().kind != SmartRouteKind.DIRECT)
        assertEquals(SmartRouteKind.DIRECT, ranked(memory = memory, today = day + 7).first().kind)
    }

    @Test
    fun `Tor is not preferred only because it connected once`() {
        val memory = SmartMemory.EMPTY
            .with(net, SmartRoute(SmartRouteKind.TOR)) { it.connected(day).measured(2_000L, 300L, day) }
        assertEquals(SmartRouteKind.DIRECT, ranked(memory = memory).first().kind)
    }

    @Test
    fun `Tor comes first where nothing else gets through`() {
        var memory = SmartMemory.EMPTY
            .with(net, SmartRoute(SmartRouteKind.TOR)) { it.connected(day).connected(day).connected(day) }
        for (kind in listOf(SmartRouteKind.DIRECT, SmartRouteKind.POW_WARP, SmartRouteKind.XRAY_AUTO, SmartRouteKind.POW_PSIPHON, SmartRouteKind.POW_CHAIN)) {
            memory = memory.with(net, SmartRoute(kind)) { it.missed(day).missed(day).missed(day).missed(day).missed(day) }
        }
        assertEquals(SmartRouteKind.TOR, ranked(memory = memory).first().kind)
    }

    @Test
    fun `fastest puts more weight on the ping`() {
        val direct = SmartRoute(SmartRouteKind.DIRECT)
        val chain = SmartRoute(SmartRouteKind.POW_CHAIN)
        val memory = SmartMemory.EMPTY
            .with(net, direct) { it.connected(day).measured(1_500L, 50L, day) }
            .with(net, chain) { it.connected(day).measured(200L, 20L, day) }
        assertEquals(SmartRouteKind.POW_CHAIN, ranked(goal = SmartGoal.FASTEST, memory = memory).first().kind)
    }

    @Test
    fun `every score stays within bounds`() {
        val extremes = listOf(
            null,
            RouteStats(ok = 12, pingMs = 1L, day = day),
            RouteStats(failed = 12, dropped = 9, pingMs = 60_000L, jitterMs = 60_000L, day = day),
        )
        for (kind in SmartRouteKind.entries) for (goal in SmartGoal.entries) for (stats in extremes) {
            assertTrue(SmartPolicy.score(SmartRoute(kind), goal, stats, day) in 0..100)
        }
    }

    @Test
    fun `quality is read from the pings`() {
        assertEquals(LinkGrade.GOOD, LinkQuality.of(listOf(300L, 320L, 340L)).grade)
        assertEquals(LinkGrade.FAIR, LinkQuality.of(listOf(300L, null, 340L)).grade)
        assertEquals(LinkGrade.FAIR, LinkQuality.of(listOf(900L, 950L, 1_000L)).grade)
        assertEquals(LinkGrade.POOR, LinkQuality.of(listOf(300L, null, null)).grade)
        assertEquals(LinkGrade.POOR, LinkQuality.of(listOf(2_000L, 2_400L, 1_900L)).grade)
        assertEquals(LinkGrade.POOR, LinkQuality.of(listOf(null, null, null)).grade)
        assertEquals(LinkGrade.UNKNOWN, LinkQuality.of(emptyList()).grade)
        assertEquals(30L, LinkQuality.of(listOf(300L, 320L, 280L)).jitterMs)
        assertEquals(300L, LinkQuality.of(listOf(280L, 300L, 5_000L)).pingMs)
    }

    @Test
    fun `a working connection is only given up when it is poor and something better is known`() {
        val direct = SmartRoute(SmartRouteKind.DIRECT)
        val slow = SmartMemory.EMPTY.with(net, direct) { it.connected(day).measured(4_500L, 900L, day) }
        fun better(grade: LinkGrade, memory: SmartMemory = slow, tried: Set<SmartRoute> = emptySet()) =
            SmartPolicy.betterThan(direct, grade, ranked(memory = memory), SmartGoal.BALANCED, memory, net, day, tried)

        assertNull(better(LinkGrade.GOOD))
        assertNull(better(LinkGrade.FAIR))
        assertNull(better(LinkGrade.UNKNOWN))
        assertNotNull(better(LinkGrade.POOR))
        assertNull(better(LinkGrade.POOR, tried = ranked().toSet()))
        val allSlow = SmartRouteKind.entries.fold(SmartMemory.EMPTY) { memory, kind ->
            memory.with(net, SmartRoute(kind)) { it.connected(day).measured(4_500L, 900L, day) }
        }
        assertNull(better(LinkGrade.POOR, memory = allSlow))
    }

    @Test
    fun `routes are compared once where nothing is known and again only when the best is slow and others are unknown`() {
        val good = RouteStats(ok = 1, speed = 900, day = day)
        val slow = RouteStats(ok = 1, speed = 60, day = day)
        val closed = RouteStats(failed = 1, day = day)
        assertTrue(SmartPolicy.wantsTrial(listOf(null, null, null), day))
        assertTrue(SmartPolicy.wantsTrial(listOf(closed, null, null), day))
        assertFalse(SmartPolicy.wantsTrial(listOf(good, null, null), day))
        assertTrue(SmartPolicy.wantsTrial(listOf(slow, null, null), day))
        assertFalse(SmartPolicy.wantsTrial(listOf(slow, closed, slow), day))
        assertTrue("news of last month is no news", SmartPolicy.wantsTrial(listOf(good, null, null), day + 30))
        assertFalse("there is nothing to compare with", SmartPolicy.wantsTrial(listOf(null), day))
    }

    @Test
    fun `a fast server goes before one with the same ping that crawls`() {
        val fast = SmartRoute(SmartRouteKind.POW_WARP)
        val slow = SmartRoute(SmartRouteKind.DIRECT)
        var memory = SmartMemory.EMPTY
        for ((route, kbps) in listOf(fast to 1_800L, slow to 30L)) {
            repeat(3) { memory = memory.with(net, route) { it.connected(day).measured(500, 20, day) } }
            memory = memory.with(net, route) { it.tested(kbps, day) }
        }
        for (goal in listOf(SmartGoal.BALANCED, SmartGoal.FASTEST)) {
            assertEquals(fast, ranked(goal = goal, memory = memory).first())
        }
        assertEquals(LinkGrade.POOR, LinkQuality(400, 10, 0, 4, kbps = 30).grade)
        assertEquals(LinkGrade.GOOD, LinkQuality(400, 10, 0, 4, kbps = 900).grade)
    }

    @Test
    fun `unrestricted and a chosen country never settle for an address at home`() {
        val automatic = SmartTarget.Automatic
        assertFalse(SmartPolicy.suits(automatic, SmartGoal.MORE_SITES, "IR"))
        assertFalse(SmartPolicy.suits(SmartTarget.Country("de"), SmartGoal.BALANCED, "IR"))
        assertTrue(SmartPolicy.suits(automatic, SmartGoal.MORE_SITES, "NL"))
        assertTrue(SmartPolicy.suits(automatic, SmartGoal.MORE_SITES, null))
        assertTrue(SmartPolicy.suits(automatic, SmartGoal.BALANCED, "IR"))
        assertTrue(SmartPolicy.suits(SmartTarget.Country("ir"), SmartGoal.BALANCED, "IR"))
    }

    @Test
    fun `a speed test is due once a day at home and rarely on paid data`() {
        val tested = RouteStats().tested(500, day)
        assertTrue(SmartPolicy.wantsSpeedTest(null, day, metered = true))
        assertFalse(SmartPolicy.wantsSpeedTest(tested, day, metered = false))
        assertTrue(SmartPolicy.wantsSpeedTest(tested, day + 1, metered = false))
        assertFalse(SmartPolicy.wantsSpeedTest(tested, day + 5, metered = true))
    }

    @Test
    fun `speed is kept with the rest and older notes still read`() {
        val route = SmartRoute(SmartRouteKind.DIRECT)
        val memory = SmartMemory.EMPTY.with(net, route) { it.connected(day).tested(700, day).ran(1_500, day).ran(20, day) }
        assertEquals(1_500L, SmartMemory.decode(memory.encode()).stats(net, route)?.speed)
        assertEquals(RouteStats(ok = 3, pingMs = 400, day = 20), SmartMemory.decode("$net\tdirect=3,0,0,400,0,20").stats(net, route))
    }

    @Test
    fun `the route that won on a slow line is taken the next time, however clean the others are`() {
        val warp = SmartRoute(SmartRouteKind.POW_WARP); val xray = SmartRoute(SmartRouteKind.XRAY_AUTO); val direct = SmartRoute(SmartRouteKind.DIRECT)
        val memory = SmartMemory.EMPTY
            .with(net, direct) { it.connected(day).measured(1_940L, 300L, day).tested(33L, day) }
            .with(net, warp) { it.connected(day).measured(909L, 100L, day).tested(34L, day) }
            .with(net, xray) { it.connected(day).measured(411L, 100L, day).tested(158L, day) }
        assertEquals(xray, ranked(memory = memory).first())
    }

    @Test
    fun `where all are slow the clean one stays first`() {
        val warp = SmartRoute(SmartRouteKind.POW_WARP); val xray = SmartRoute(SmartRouteKind.XRAY_AUTO)
        val memory = SmartMemory.EMPTY
            .with(net, warp) { it.connected(day).measured(600L, 100L, day).tested(34L, day) }
            .with(net, xray) { it.connected(day).measured(600L, 100L, day).tested(45L, day) }
        val order = ranked(memory = memory)
        assertTrue(order.indexOf(warp) < order.indexOf(xray))
    }
}
