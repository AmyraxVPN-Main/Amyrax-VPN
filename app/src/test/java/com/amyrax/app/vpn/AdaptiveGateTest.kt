package com.amyrax.app.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveGateTest {
    private fun gate(latencyMs: Long?, dns: Boolean, patient: Boolean) = decideAdaptiveGate(
        http = ProbeResult(success = true, latencyMs = latencyMs, detail = "", succeededTargets = 2, attemptedTargets = 3, totalBytes = 28_910),
        dns = DnsProbeResult(success = dns, server = "1.1.1.1", detail = ""),
        tun = null, score = 69, patient = patient,
    )

    @Test
    fun `a server that needs ten seconds for a page is not a connection`() {
        for (patient in listOf(true, false)) assertFalse(gate(9_803, dns = false, patient).accepted)
        assertEquals("too-slow", gate(9_803, dns = false, patient = true).mode)
    }

    @Test
    fun `a slow one is passed over while others wait and taken when it is the last`() {
        assertFalse(gate(5_000, dns = true, patient = false).accepted)
        assertTrue(gate(5_000, dns = true, patient = true).accepted)
        assertFalse(gate(2_500, dns = false, patient = false).accepted)
    }

    @Test
    fun `a good one is taken at once`() {
        assertTrue(gate(600, dns = true, patient = false).accepted)
        assertTrue(gate(600, dns = false, patient = false).accepted)
    }
}
