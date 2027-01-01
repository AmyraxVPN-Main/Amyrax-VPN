package com.amyrax.app.engine.pow

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A page and its videos must leave from one address, and a tunnel that works must not be swapped for a faster one. */
class PowKeepsAddressTest {
    @After
    fun forget() = PowStickyRoute.reset()

    @Test
    fun `a tunnel that answers stays however slow it was before`() {
        for (before in listOf(0, 1, 5, 50)) assertTrue(PowQualityPolicy.slowPathStays(PowPathSign.ANSWERS, before))
    }

    @Test
    fun `one that only receives gets several chances and one that is silent none`() {
        assertTrue(PowQualityPolicy.slowPathStays(PowPathSign.RECEIVES, PowQualityPolicy.MAX_BYTES_ONLY_STAYS - 1))
        assertFalse(PowQualityPolicy.slowPathStays(PowPathSign.RECEIVES, PowQualityPolicy.MAX_BYTES_ONLY_STAYS))
        assertFalse(PowQualityPolicy.slowPathStays(PowPathSign.SILENT, 0))
        assertTrue(PowQualityPolicy.slowPathStays(PowPathSign.SILENT, 0, coreRenews = true))
        assertFalse(PowQualityPolicy.slowPathStays(PowPathSign.SILENT, 1, coreRenews = true))
    }

    @Test
    fun `with two tunnels every bare address takes the same one`() {
        val addresses = (1..60).map { "142.250.$it.${it * 3}" } + listOf("2a00:1450:4001:82a::2004", "[2a00:1450::1]")
        assertEquals(setOf(PowStickyRoute.TUNNEL_1), addresses.map { PowStickyRoute.choose(it, tunnel2Up = true).tunnel }.toSet())
    }

    @Test
    fun `with two tunnels youtube and its videos take the same one`() {
        val hosts = listOf("www.youtube.com", "rr1---sn-abc.googlevideo.com", "i.ytimg.com")
        assertEquals(1, hosts.map { PowStickyRoute.choose(it, tunnel2Up = true).tunnel }.toSet().size)
    }

    @Test
    fun `no more servers are tried at once than the line carries`() {
        val ladders = PowPsiphonProtocols.selectedLadder(direct = false, "auto", "h2") + PowPsiphonProtocols.ladder(true) + PowPsiphonProtocols.ladder(false)
        for (strategy in ladders) for (direct in listOf(true, false)) {
            val config = org.json.JSONObject(PowPsiphonProtocols.buildConfig(1819, "/tmp", null, strategy, direct = direct))
            assertEquals(strategy.name, config.getInt("ConnectionWorkerPoolSize"), config.getInt("ConnectionWorkerPoolMaxSize"))
            assertTrue(strategy.name, config.getInt("ConnectionWorkerPoolMaxSize") <= 12)
        }
    }
}
