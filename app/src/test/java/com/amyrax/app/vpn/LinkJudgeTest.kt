package com.amyrax.app.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkJudgeTest {
    private val judge = LinkJudge()
    private var out = 0L
    private var back = 0L

    private fun look(sent: Long = 0, received: Long = 0, down: Boolean = false): Boolean {
        out += sent
        back += received
        return judge.look(down, out, back)
    }

    @Test
    fun `an idle connection is never asked about`() {
        repeat(50) { assertFalse(look()) }
        assertFalse(judge.healing)
    }

    @Test
    fun `one that receives is never asked about`() {
        repeat(50) { assertFalse(look(sent = 900, received = 40_000)) }
    }

    @Test
    fun `sending without an answer has a page asked for and two misses mean trouble but not yet a repair`() {
        look()
        assertFalse(look(sent = 700, received = 120))
        assertTrue(look(sent = 700, received = 120))
        assertFalse(judge.answered(null))
        assertFalse(judge.healing)
        assertTrue(look())
        assertFalse(judge.answered(null))
        assertTrue(judge.healing)
        assertTrue(look())
        assertTrue(judge.answered(null))
    }

    @Test
    fun `a slow line gets the time it needs and a quick one is found out soon`() {
        assertEquals(LinkJudge.SHORTEST_MS.toInt(), judge.patienceMs())
        repeat(8) { judge.learn(300) }
        assertEquals(LinkJudge.SHORTEST_MS.toInt(), judge.patienceMs())
        repeat(20) { judge.learn(2_400) }
        assertEquals(LinkJudge.LONGEST_MS.toInt(), judge.patienceMs())
        val before = judge.patienceMs()
        judge.answered(null)
        assertTrue(judge.patienceMs() > before)
    }

    @Test
    fun `a page that was missed does not count when something else arrived meanwhile`() {
        look()
        repeat(2) { look(sent = 700) }
        repeat(6) { assertFalse(judge.answered(null, receivedNow = back + 4_000)) }
        assertFalse(judge.healing)
    }

    @Test
    fun `real traffic ends the trouble by itself`() {
        look()
        repeat(2) { look(sent = 700) }
        repeat(2) { judge.answered(null) }
        assertTrue(judge.healing)
        look(sent = 700, received = 9_000)
        assertFalse(judge.healing)
    }

    @Test
    fun `an upload counts as working once a page came and is then left alone`() {
        look()
        repeat(2) { look(sent = 500_000, received = 4_000) }
        assertFalse(judge.answered(400L))
        repeat(LinkJudge.TRUSTED_LOOKS) { assertFalse(look(sent = 500_000, received = 4_000)) }
        assertFalse(judge.healing)
    }

    @Test
    fun `an engine without a tunnel is trouble at once and a page proves it is over`() {
        look()
        assertFalse(look(down = true))
        assertTrue(judge.healing)
        assertTrue(look())
        assertFalse(judge.answered(400L))
        assertFalse(judge.healing)
    }

    @Test
    fun `a repair is asked for again only after a while`() {
        look()
        repeat(2) { look(sent = 700) }
        val repairs = (1..14).count { judge.answered(null) }
        assertEquals(3, repairs)
    }
}
