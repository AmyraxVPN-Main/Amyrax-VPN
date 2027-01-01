package com.amyrax.app.smart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartPassTest {
    private val direct = SmartRoute(SmartRouteKind.DIRECT)
    private val warp = SmartRoute(SmartRouteKind.POW_WARP)
    private val xray = SmartRoute(SmartRouteKind.XRAY_AUTO)
    private val tor = SmartRoute(SmartRouteKind.TOR)

    @Test
    fun `routes come in order and then it ends`() {
        val pass = SmartPass(listOf(direct, xray, tor))
        assertEquals(direct, pass.current.route)
        assertEquals(xray, pass.next(SmartMiss.FAILED)?.route)
        assertEquals(tor, pass.next(SmartMiss.FAILED)?.route)
        assertNull(pass.next(SmartMiss.FAILED))
    }

    @Test
    fun `the first turn is limited while others wait`() {
        val pass = SmartPass(listOf(direct, tor))
        assertNotNull(pass.current.budgetMs)
        assertNotNull(pass.next(SmartMiss.FAILED)?.budgetMs)
    }

    @Test
    fun `a single route takes the time it needs`() {
        val pass = SmartPass(listOf(tor))
        assertNull(pass.current.budgetMs)
        assertNull(pass.next(SmartMiss.FAILED))
    }

    @Test
    fun `one that ran out of time gets a second turn without a limit`() {
        val pass = SmartPass(listOf(direct, xray))
        assertEquals(xray, pass.next(SmartMiss.TIMED_OUT)?.route)
        assertEquals(SmartTry(direct, null), pass.next(SmartMiss.FAILED))
        assertNull(pass.next(SmartMiss.FAILED))
    }

    @Test
    fun `without a Cloudflare key only the routes that need none are left`() {
        val pass = SmartPass(listOf(direct, warp, xray, tor))
        assertEquals(xray, pass.next(SmartMiss.NO_NEW_KEY)?.route)
        assertEquals(tor, pass.next(SmartMiss.FAILED)?.route)
        assertNull(pass.next(SmartMiss.FAILED))
    }

    @Test
    fun `no other route is tried when none can help`() {
        assertNull(SmartPass(listOf(direct, xray)).next(SmartMiss.HOPELESS))
    }

    @Test
    fun `bringing a session back never ends`() {
        val pass = SmartPass(listOf(direct, xray, tor), endless = true)
        val seen = (1..30).map { pass.next(if (it % 3 == 0) SmartMiss.TIMED_OUT else SmartMiss.FAILED)!!.route }
        assertTrue(seen.toSet().containsAll(setOf(direct, xray, tor)))
        assertEquals(direct, SmartPass(listOf(direct), endless = true).next(SmartMiss.FAILED)?.route)
    }

    @Test
    fun `an endless pass waits on the same route while there is no network`() {
        val pass = SmartPass(listOf(direct, xray), endless = true)
        assertEquals(direct, pass.next(SmartMiss.HOPELESS)?.route)
    }

    @Test
    fun `an endless pass asks for a key again in a later round`() {
        val pass = SmartPass(listOf(direct, xray), endless = true)
        assertEquals(xray, pass.next(SmartMiss.NO_NEW_KEY)?.route)
        assertEquals(xray, pass.next(SmartMiss.FAILED)?.route)
        assertEquals(direct, pass.next(SmartMiss.FAILED)?.route)
    }

    @Test
    fun `an endless pass with only key routes keeps going`() {
        val pass = SmartPass(listOf(direct, warp), endless = true)
        assertNotNull(pass.next(SmartMiss.NO_NEW_KEY))
        assertNotNull(pass.next(SmartMiss.NO_NEW_KEY))
    }
}
