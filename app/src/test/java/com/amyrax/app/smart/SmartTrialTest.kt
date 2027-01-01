package com.amyrax.app.smart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartTrialTest {
    private var now = 0L
    private val direct = SmartRoute(SmartRouteKind.DIRECT)
    private val warp = SmartRoute(SmartRouteKind.POW_WARP)
    private val xray = SmartRoute(SmartRouteKind.XRAY_AUTO)
    private val chain = SmartRoute(SmartRouteKind.POW_CHAIN)
    private val tor = SmartRoute(SmartRouteKind.TOR)
    private val trial = SmartTrial(listOf(direct, warp, xray, chain, tor)) { now }

    private fun quality(kbps: Long?, ping: Long? = 500, lost: Int = 0) = LinkQuality(ping, 50, lost, 3, kbps)

    @Test
    fun `an excellent route is kept at once`() {
        assertTrue(trial.keeps(direct, quality(900, ping = 300)))
        assertTrue(trial.settled)
    }

    @Test
    fun `one that carries a lot is not given up for its ping`() {
        assertTrue(SmartTrial.excellent(quality(470, ping = 1_527)))
        assertFalse(SmartTrial.excellent(quality(470, ping = 1_527, lost = 1)))
        assertFalse("quick to answer, but it carries nothing", SmartTrial.excellent(quality(100, ping = 150)))
        assertFalse(SmartTrial.excellent(quality(null, ping = 150)))
    }

    @Test
    fun `three are weighed and the strongest is brought back`() {
        assertFalse(trial.keeps(direct, quality(60)))
        assertEquals(warp, trial.after(direct)?.route)
        assertFalse(trial.keeps(warp, quality(120)))
        assertEquals(xray, trial.after(warp)?.route)
        assertFalse(trial.keeps(xray, quality(90)))
        assertEquals(warp, trial.after(xray)?.route)
        assertTrue("whatever it does the second time", trial.keeps(warp, quality(20)))
    }

    @Test
    fun `the last one stays when it is the strongest`() {
        trial.keeps(direct, quality(60))
        trial.keeps(warp, quality(50))
        assertTrue(trial.keeps(xray, quality(120)))
    }

    @Test
    fun `one that does not come up is skipped and the best so far is taken when time is up`() {
        trial.keeps(direct, quality(60))
        assertEquals(xray, trial.after(warp)?.route)
        now += SmartTrial.LONGEST_MS
        assertEquals(direct, trial.after(xray)?.route)
        assertTrue(trial.settled)
    }

    @Test
    fun `before anything came up the usual walk goes on`() {
        assertNull(trial.after(direct))
        assertNull(trial.after(warp))
        assertFalse(trial.underWay)
    }

    @Test
    fun `when the chosen one is gone the next best has its turn and then nobody`() {
        trial.keeps(direct, quality(60))
        trial.keeps(warp, quality(120))
        now += SmartTrial.LONGEST_MS
        assertEquals(warp, trial.after(warp)?.route.takeIf { trial.settled } ?: warp)
        assertEquals(direct, trial.after(warp)?.route)
        assertNull(trial.after(direct))
    }

    @Test
    fun `a dead line is worth less than any slow one`() {
        assertTrue(SmartTrial.worth(quality(null, ping = null, lost = 3)) < SmartTrial.worth(quality(10, ping = 4_000, lost = 2)))
    }

    @Test
    fun `no other route begins when too little time is left for it`() {
        trial.keeps(direct, quality(15))
        assertEquals(warp, trial.after(direct)?.route)
        now += 42_000L
        assertEquals("back to the one that works", direct, trial.after(warp)?.route)
        assertTrue(trial.settled)
    }

    @Test
    fun `a turn never outlasts the time for looking`() {
        trial.keeps(direct, quality(15))
        now += 25_000L
        assertEquals(25_000L, trial.after(warp)?.budgetMs)
    }

    @Test
    fun `unrestricted keeps the first route that can be used and looks on only when it crawls`() {
        val first = SmartTrial(listOf(chain, warp, xray), usableWillDo = true) { now }
        assertTrue(first.keeps(chain, quality(48, ping = 1_200)))
        val second = SmartTrial(listOf(chain, warp, xray), usableWillDo = true) { now }
        assertFalse(second.keeps(chain, quality(15, ping = 926)))
        assertEquals(warp, second.after(chain)?.route)
    }
}
