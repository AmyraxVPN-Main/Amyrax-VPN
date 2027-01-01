// SPDX-License-Identifier: AGPL-3.0-only

package com.amyrax.app.smart

import android.content.Context
import com.amyrax.app.engine.EngineMode
import com.amyrax.app.engine.direct.DirectEngineSettings
import com.amyrax.app.engine.direct.DirectEngineStore
import com.amyrax.app.engine.direct.DirectExitProvider
import com.amyrax.app.engine.pow.PowEngineSettings
import com.amyrax.app.engine.pow.PowEngineStore
import com.amyrax.app.engine.tor.TorEngineSettings
import com.amyrax.app.engine.tor.TorEngineStore
import com.amyrax.app.profiles.ProfileStore
import com.amyrax.app.profiles.ProxyProfile

/**
 * Turns a route into the settings its engine reads. Only the exit is touched; transport, DNS, bridges
 * and every other setting stay as the user left them.
 */
internal object SmartRouteSettings {
    fun direct(now: DirectEngineSettings, route: SmartRoute): DirectEngineSettings = when (route.kind) {
        SmartRouteKind.DIRECT ->
            if (now.openRung) now.copy(openRungCountry = route.country) else now.copy(exitProvider = DirectExitProvider.AUTOMATIC)
        SmartRouteKind.DIRECT_RISEUP ->
            now.withProviderOnAutomaticCountry(DirectExitProvider.RISEUP).copy(riseupCountry = route.country)
        SmartRouteKind.DIRECT_PSIPHON ->
            now.withProviderOnAutomaticCountry(DirectExitProvider.PSIPHON).copy(exitCountryCode = route.country)
        SmartRouteKind.DIRECT_GATE ->
            now.withProviderOnAutomaticCountry(DirectExitProvider.VPN_GATE).copy(gateCountry = route.country)
        else -> now
    }.validated()

    fun pow(now: PowEngineSettings, route: SmartRoute): PowEngineSettings = when (route.kind) {
        SmartRouteKind.POW_WARP -> now.copy(exitMode = PowEngineSettings.EXIT_WARP, exitCountryCode = "", twoLayers = false)
        SmartRouteKind.POW_DOUBLE -> now.copy(exitMode = PowEngineSettings.EXIT_WARP, exitCountryCode = "", twoLayers = true)
        SmartRouteKind.POW_PSIPHON ->
            now.copy(exitMode = PowEngineSettings.EXIT_PSIPHON, exitCountryCode = route.country, twoLayers = false)
        SmartRouteKind.POW_CHAIN -> now.copy(exitMode = PowEngineSettings.EXIT_CHAIN, exitCountryCode = route.country, twoLayers = false)
        else -> now
    }.validated()

    fun tor(now: TorEngineSettings, route: SmartRoute, goal: SmartGoal): TorEngineSettings = when (route.kind) {
        SmartRouteKind.TOR, SmartRouteKind.TOR_RISEUP -> now.copy(
            exitCountryCode = route.country,
            exitStrict = route.country.isNotEmpty(),
            fastExit = goal == SmartGoal.FASTEST && route.country.isEmpty(),
            riseupExit = route.kind == SmartRouteKind.TOR_RISEUP,
        )
        else -> now
    }.validated()

    fun apply(context: Context, route: SmartRoute, goal: SmartGoal) {
        when (route.engine) {
            EngineMode.DIRECT -> DirectEngineStore.get(context).let { store ->
                val now = store.snapshot()
                val next = direct(now, route)
                if (next != now) store.save(next)
            }
            EngineMode.POW -> PowEngineStore.get(context).let { store ->
                val now = store.snapshot()
                val next = pow(now, route)
                if (next != now) store.save(next)
            }
            EngineMode.TOR_WEBTUNNEL -> TorEngineStore.get(context).let { store ->
                val now = store.snapshot()
                val next = tor(now, route, goal)
                if (next != now) store.save(next)
            }
            EngineMode.XRAY_CF -> ProfileStore(context).let { store ->
                val id = route.profileId.ifEmpty { ProxyProfile.AUTO_ID }
                if (store.snapshot().selectedId != id) store.select(id)
            }
        }
    }
}
