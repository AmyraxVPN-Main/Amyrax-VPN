package com.amyrax.app.smart

import org.junit.Assert.assertEquals
import org.junit.Test

class SmartMissReaderTest {
    @Test
    fun `what no route can help comes before everything else`() {
        assertEquals(SmartMiss.HOPELESS, SmartMissReader.read("429 Too Many Requests", timeUp = true, noNetwork = true))
        assertEquals(SmartMiss.HOPELESS, SmartMissReader.read("", noVpnPermission = true))
        assertEquals(SmartMiss.HOPELESS, SmartMissReader.read("", localPortBusy = true))
        assertEquals(SmartMiss.HOPELESS, SmartMissReader.read("", clockWrong = true))
        assertEquals(SmartMiss.HOPELESS, SmartMissReader.read("", networkChanged = true))
    }

    @Test
    fun `a refused key and a late route are told apart from a plain failure`() {
        assertEquals(SmartMiss.NO_NEW_KEY, SmartMissReader.read("register: Too many registrations today"))
        assertEquals(SmartMiss.TIMED_OUT, SmartMissReader.read("the route took too long", timeUp = true))
        assertEquals(SmartMiss.FAILED, SmartMissReader.read("connection reset"))
    }
}
