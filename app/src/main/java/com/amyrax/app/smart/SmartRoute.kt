// SPDX-License-Identifier: AGPL-3.0-only

package com.amyrax.app.smart

import com.amyrax.app.engine.EngineMode

/** What the user wants from the one connect button. The route itself is picked by the app. */
enum class SmartGoal(val id: String) {
    /** Stability, speed and a clean exit address, weighed together. */
    BALANCED("balanced"),

    /** The lowest ping first. */
    FASTEST("fastest"),

    /** Gemini and other sites that refuse Cloudflare's shared addresses. */
    MORE_SITES("more_sites");

    companion object {
        fun fromStored(id: String?): SmartGoal = entries.firstOrNull { it.id == id } ?: BALANCED
    }
}

/** Where the connection should come out. */
sealed interface SmartTarget {
    data object Automatic : SmartTarget
    data class Country(val code: String) : SmartTarget

    /** One of the user's own configs. Nothing else is tried. */
    data class OwnConfig(val profileId: String) : SmartTarget
}

/** How likely other sites are to distrust the exit address. An estimate, never a promise. */
enum class ExitRisk { LOW, MEDIUM, HIGH, UNKNOWN }

/** One way out: an engine together with the exit it is asked to use. */
enum class SmartRouteKind(
    val id: String,
    val engine: EngineMode,
    val risk: ExitRisk,
    /** Ping to expect before this network has been measured. */
    internal val expectedPingMs: Long,
    /** Time a first try may take while other routes are still waiting. */
    internal val budgetMs: Long,
    internal val needsCloudflareKey: Boolean = false,
    /** Run by volunteers who keep connection logs, so never taken without the user having been told. */
    val volunteer: Boolean = false,
) {
    DIRECT("direct", EngineMode.DIRECT, ExitRisk.LOW, 450L, 70_000L, needsCloudflareKey = true),
    DIRECT_RISEUP("direct_riseup", EngineMode.DIRECT, ExitRisk.MEDIUM, 1_500L, 110_000L, needsCloudflareKey = true),
    DIRECT_PSIPHON("direct_psiphon", EngineMode.DIRECT, ExitRisk.MEDIUM, 1_300L, 110_000L, needsCloudflareKey = true),
    DIRECT_GATE("direct_gate", EngineMode.DIRECT, ExitRisk.MEDIUM, 1_200L, 80_000L, needsCloudflareKey = true, volunteer = true),
    POW_WARP("pow_warp", EngineMode.POW, ExitRisk.LOW, 520L, 70_000L, needsCloudflareKey = true),

    /** WARP inside WARP. The second one is asked for from Cloudflare's own network, so it comes out in another country. */
    POW_DOUBLE("pow_double", EngineMode.POW, ExitRisk.LOW, 950L, 100_000L, needsCloudflareKey = true),

    /** Psiphon on its own: the one way abroad that needs nothing of Cloudflare. */
    POW_PSIPHON("pow_psiphon", EngineMode.POW, ExitRisk.MEDIUM, 700L, 100_000L),
    POW_CHAIN("pow_chain", EngineMode.POW, ExitRisk.MEDIUM, 1_300L, 100_000L, needsCloudflareKey = true),
    XRAY_AUTO("xray_auto", EngineMode.XRAY_CF, ExitRisk.MEDIUM, 600L, 75_000L),
    XRAY_OWN("xray_own", EngineMode.XRAY_CF, ExitRisk.UNKNOWN, 600L, 75_000L),
    TOR("tor", EngineMode.TOR_WEBTUNNEL, ExitRisk.HIGH, 2_200L, 120_000L),
    TOR_RISEUP("tor_riseup", EngineMode.TOR_WEBTUNNEL, ExitRisk.MEDIUM, 2_400L, 130_000L);

    companion object {
        fun fromId(id: String?): SmartRouteKind? = entries.firstOrNull { it.id == id }
    }
}

data class SmartRoute(
    val kind: SmartRouteKind,
    val country: String = "",
    val profileId: String = "",
) {
    val engine: EngineMode get() = kind.engine

    /** Name of this route in the quality memory. Own configs stay out of it. */
    val key: String get() = if (country.isEmpty()) kind.id else "${kind.id}:$country"
}

/** Countries each exit service offers right now. */
data class SmartCatalog(
    val riseup: Set<String> = emptySet(),
    val psiphon: Set<String> = emptySet(),
    val gate: Set<String> = emptySet(),
    val tor: Set<String> = emptySet(),
    /** Set while the user has OpenDirect switched on: Direct then leaves through its relays only. */
    val openDirect: Set<String>? = null,
    val openVpn: Boolean = true,
) {
    /** What the location list shows. An exit in Iran helps nobody here, though VPN Gate has some. */
    val countries: Set<String> get() = riseup + psiphon + gate + tor + openDirect.orEmpty() - "ir"
}
