package com.amyrax.app.engine.tor

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TorKeepsAddressTest {
    private fun lines(settings: TorEngineSettings) =
        TorRcWriter.render(settings, File("/tmp/tor"), webtunnelPlugin = null, bridges = emptyList()).lines()

    @Test
    fun `circuits are told apart by service and not by address`() {
        for (many in listOf(true, false)) {
            val socks = lines(TorEngineSettings(multiCircuit = many)).single { it.startsWith("SocksPort ") }
            assertTrue(socks, "IsolateSOCKSAuth" in socks && "KeepAliveIsolateSOCKSAuth" in socks)
            assertFalse(socks, "IsolateDest" in socks)
        }
    }

    @Test
    fun `an exit is kept for longer than a film`() {
        val kept = lines(TorEngineSettings()).single { it.startsWith("MaxCircuitDirtiness ") }.substringAfter(' ').toInt()
        assertTrue("$kept s", kept >= 2 * 60 * 60)
    }

    @Test
    fun `a slow circuit is not swapped unless the user asks for it`() {
        assertEquals(false, TorEngineSettings().slowCircuitSwap)
    }
}
