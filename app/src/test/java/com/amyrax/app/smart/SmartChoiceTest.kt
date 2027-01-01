// SPDX-License-Identifier: AGPL-3.0-only

package com.amyrax.app.smart

import com.amyrax.app.engine.EngineMode
import com.amyrax.app.engine.direct.DirectEngineSettings
import com.amyrax.app.engine.direct.DirectExitProvider
import com.amyrax.app.engine.pow.PowEngineSettings
import com.amyrax.app.engine.tor.TorEngineSettings
import com.amyrax.app.profiles.ProxyProfile
import org.junit.Assert.assertEquals
import org.junit.Test

class SmartChoiceTest {
    private fun choice(
        engine: EngineMode,
        direct: DirectEngineSettings = DirectEngineSettings(),
        pow: PowEngineSettings = PowEngineSettings(),
        tor: TorEngineSettings = TorEngineSettings(),
        config: String? = ProxyProfile.AUTO_ID,
    ) = SmartChoice.ofEngines(engine, direct, pow, tor, config)

    @Test
    fun `untouched settings become the automatic choice`() {
        for (engine in EngineMode.entries) assertEquals(SmartChoice(), choice(engine))
        assertEquals(SmartChoice(), choice(EngineMode.XRAY_CF, config = null))
    }

    @Test
    fun `the country of the engine in use carries over`() {
        val pow = PowEngineSettings(exitCountryCode = "DE")
        val tor = TorEngineSettings(exitCountryCode = "nl")
        assertEquals(SmartTarget.Country("de"), choice(EngineMode.POW, pow = pow, tor = tor).target)
        assertEquals(SmartTarget.Country("nl"), choice(EngineMode.TOR_WEBTUNNEL, pow = pow, tor = tor).target)
        assertEquals(SmartTarget.Automatic, choice(EngineMode.DIRECT, pow = pow, tor = tor).target)
    }

    @Test
    fun `direct uses the country of the exit it had`() {
        val direct = DirectEngineSettings(
            exitProvider = DirectExitProvider.PSIPHON, exitCountryCode = "FR", riseupCountry = "US", gateCountry = "JP",
        )
        assertEquals(SmartTarget.Country("fr"), choice(EngineMode.DIRECT, direct).target)
        val gate = direct.copy(exitProvider = DirectExitProvider.VPN_GATE)
        assertEquals(SmartTarget.Country("jp"), choice(EngineMode.DIRECT, gate).target)
    }

    @Test
    fun `an own config counts only where it was in use`() {
        assertEquals(SmartTarget.OwnConfig("mine"), choice(EngineMode.XRAY_CF, config = "mine").target)
        assertEquals(SmartTarget.Automatic, choice(EngineMode.DIRECT, config = "mine").target)
    }

    @Test
    fun `the old site and speed switches become the goal`() {
        val riseup = DirectEngineSettings(exitProvider = DirectExitProvider.RISEUP)
        assertEquals(SmartGoal.MORE_SITES, choice(EngineMode.DIRECT, riseup).goal)
        assertEquals(SmartGoal.MORE_SITES, choice(EngineMode.TOR_WEBTUNNEL, tor = TorEngineSettings(riseupExit = true)).goal)
        assertEquals(SmartGoal.FASTEST, choice(EngineMode.TOR_WEBTUNNEL, tor = TorEngineSettings(fastExit = true)).goal)
        assertEquals(SmartGoal.BALANCED, choice(EngineMode.POW, riseup, tor = TorEngineSettings(fastExit = true)).goal)
    }
}
