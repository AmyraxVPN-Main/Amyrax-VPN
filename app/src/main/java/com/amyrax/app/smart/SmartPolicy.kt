// SPDX-License-Identifier: AGPL-3.0-only

package com.amyrax.app.smart

import kotlin.math.abs
import kotlin.math.ln

/** What a handful of pings through the tunnel said. */
data class LinkQuality(val pingMs: Long?, val jitterMs: Long, val lost: Int, val asked: Int, val kbps: Long? = null) {
    val grade: LinkGrade
        get() = when {
            asked == 0 -> LinkGrade.UNKNOWN
            pingMs == null -> LinkGrade.POOR
            lost * 2 >= asked && asked > 1 -> LinkGrade.POOR
            pingMs > SmartPolicy.POOR_PING_MS -> LinkGrade.POOR
            kbps != null && kbps < SmartPolicy.POOR_KBPS -> LinkGrade.POOR
            pingMs > SmartPolicy.GOOD_PING_MS || lost > 0 -> LinkGrade.FAIR
            else -> LinkGrade.GOOD
        }

    companion object {
        fun of(samples: List<Long?>): LinkQuality {
            val heard = samples.filterNotNull()
            val jitter = heard.zipWithNext { a, b -> abs(a - b) }.takeIf { it.isNotEmpty() }?.average()?.toLong() ?: 0L
            return LinkQuality(heard.sorted().getOrNull((heard.size - 1) / 2), jitter, samples.size - heard.size, samples.size)
        }
    }
}

enum class LinkGrade { GOOD, FAIR, POOR, UNKNOWN }

/** Picks routes. Pure logic: no Android, no clock, no storage. */
object SmartPolicy {
    const val GOOD_PING_MS = 700L
    const val POOR_PING_MS = 1_600L

    /** Slower than this and not even a small video plays. */
    const val POOR_KBPS = 45L
    private const val FAST_KBPS = 3_000L

    /** A test costs data, so a route is tested once a day where data is free and twice a month where it is not. */
    fun wantsSpeedTest(stats: RouteStats?, today: Long, metered: Boolean): Boolean =
        stats == null || stats.speed <= 0L || today - stats.speedDay >= if (metered) 15L else 1L

    /**
     * Whether the first routes should be compared before one is taken: when none was ever measured here, or when the best
     * is a slow one and some were not looked at for two weeks.
     */
    fun wantsTrial(stats: List<RouteStats?>, today: Long): Boolean {
        val first = stats.take(SmartTrial.MOST)
        if (first.size < 2) return false
        val fresh = first.filter { it != null && today - it.day < TRIAL_DAYS && (it.speed > 0L || it.failed > 0) }
        val best = fresh.filter { it!!.ok > 0 }.maxOfOrNull { it!!.speed } ?: return true
        return best < SmartTrial.EXCELLENT_KBPS && fresh.size < first.size
    }

    private const val TRIAL_DAYS = 14L

    /** A running connection is only given up for a route expected to be this much better. */
    const val WORTH_SWITCHING = 8

    fun candidates(target: SmartTarget, goal: SmartGoal, catalog: SmartCatalog): List<SmartRoute> {
        fun route(kind: SmartRouteKind, country: String = "") = SmartRoute(kind, country)
        return when (target) {
            is SmartTarget.OwnConfig -> listOf(SmartRoute(SmartRouteKind.XRAY_OWN, profileId = target.profileId))
            is SmartTarget.Country -> buildList {
                val code = target.code
                if (catalog.openDirect != null) {
                    if (code in catalog.openDirect) add(route(SmartRouteKind.DIRECT, code))
                } else {
                    if (code in catalog.psiphon) add(route(SmartRouteKind.POW_PSIPHON, code))
                    if (code in catalog.riseup) add(route(SmartRouteKind.DIRECT_RISEUP, code))
                    if (code in catalog.psiphon) add(route(SmartRouteKind.DIRECT_PSIPHON, code))
                }
                if (code in catalog.psiphon) {
                    if (catalog.openDirect != null) add(route(SmartRouteKind.POW_PSIPHON, code))
                    add(route(SmartRouteKind.POW_CHAIN, code))
                }
                if (catalog.openDirect == null && code in catalog.gate) add(route(SmartRouteKind.DIRECT_GATE, code))
                add(route(SmartRouteKind.TOR, code))
            }
            SmartTarget.Automatic -> if (goal == SmartGoal.MORE_SITES) {
                buildList {
                    // The lighter ones first. An exit service inside a tunnel is a stream in a stream, and the two hold each other up.
                    add(route(SmartRouteKind.POW_PSIPHON))
                    add(route(SmartRouteKind.POW_DOUBLE))
                    if (catalog.openDirect == null) {
                        if (catalog.openVpn) add(route(SmartRouteKind.DIRECT_RISEUP))
                        add(route(SmartRouteKind.DIRECT_PSIPHON))
                    } else {
                        add(route(SmartRouteKind.DIRECT))
                    }
                    add(route(SmartRouteKind.POW_CHAIN))
                    if (catalog.openVpn) add(route(SmartRouteKind.TOR_RISEUP))
                }
            } else {
                listOf(
                    route(SmartRouteKind.DIRECT),
                    route(SmartRouteKind.POW_WARP),
                    route(SmartRouteKind.XRAY_AUTO),
                    route(SmartRouteKind.POW_PSIPHON),
                    route(SmartRouteKind.POW_CHAIN),
                    route(SmartRouteKind.TOR),
                )
            }
        }
    }

    /**
     * Whether an exit in [country] is what was asked for. "Unrestricted" and a chosen country both mean an address
     * abroad; a connection that comes out at home would open none of the sites it was meant for.
     */
    fun suits(target: SmartTarget, goal: SmartGoal, country: String?): Boolean = when {
        country == null -> true
        target is SmartTarget.OwnConfig -> true
        target is SmartTarget.Country -> !country.equals(HOME, ignoreCase = true) || target.code.equals(HOME, ignoreCase = true)
        else -> goal != SmartGoal.MORE_SITES || !country.equals(HOME, ignoreCase = true)
    }

    private const val HOME = "ir"

    /**
     * Best first. Routes of equal worth keep the order of [candidates]. Volunteer servers come last, however
     * fast they are, unless the country has nothing else but Tor.
     */
    fun ranked(
        target: SmartTarget,
        goal: SmartGoal,
        catalog: SmartCatalog,
        memory: SmartMemory,
        network: String?,
        today: Long,
    ): List<SmartRoute> = candidates(target, goal, catalog)
        .sortedByDescending { score(it, goal, memory.stats(network, it), today) }
        .let { sorted -> if (onlyVolunteers(sorted)) sorted else sorted.sortedBy { it.kind.volunteer } }

    /** True when the country is reached through volunteer servers or Tor only. */
    fun onlyVolunteers(routes: List<SmartRoute>): Boolean =
        routes.any { it.kind.volunteer } && routes.all { it.kind.volunteer || it.kind == SmartRouteKind.TOR }

    /**
     * 0..100: how good this route is expected to be on this network. A route is worth what it delivers once it
     * is up, times how likely it is to come up: one that never gets through here is not saved by a good ping
     * elsewhere, and one that worked here goes before one nobody has tried.
     */
    fun score(route: SmartRoute, goal: SmartGoal, stats: RouteStats?, today: Long): Int {
        val now = stats?.aged(today) ?: RouteStats()
        val weight = Weights.of(goal)
        // One try more on each side: a single lucky or unlucky connect does not decide.
        val reliable = (now.ok + 1.0) / (now.tries + 2.0)
        val ping = if (now.pingMs > 0L) now.pingMs else route.kind.expectedPingMs
        val answers = (1.0 - (ping - BEST_PING_MS).toDouble() / (WORST_PING_MS - BEST_PING_MS)).coerceIn(0.0, 1.0)
        // Servers with the same ping differ tenfold in what they carry. Each doubling is worth the same.
        val quick = if (now.speed <= 0L) answers else answers * 0.4 + 0.6 *
            (ln(now.speed.toDouble() / POOR_KBPS) / ln(FAST_KBPS.toDouble() / POOR_KBPS)).coerceIn(0.0, 1.0)
        val steady = (1.0 - now.dropped * 0.3 - (now.jitterMs / 1_500.0).coerceAtMost(0.5)).coerceIn(0.0, 1.0)
        val clean = when (route.kind.risk) {
            ExitRisk.LOW -> 1.0
            ExitRisk.MEDIUM, ExitRisk.UNKNOWN -> 0.5
            ExitRisk.HIGH -> 0.0
        }
        val worth = weight.quick * quick + weight.steady * steady + weight.clean * clean
        // Known to be too slow for anything but text: a clean address is of no use there.
        val crawls = if (now.speed in 1 until SmartTrial.EXCELLENT_KBPS) CRAWLS * (1.0 - now.speed.toDouble() / SmartTrial.EXCELLENT_KBPS) else 0.0
        return (weight.reliable * reliable + worth * (0.5 + reliable) / 1.5 - crawls).toInt().coerceAtLeast(0)
    }

    /**
     * A better route to move to while [current] is up but [grade] poor, or null to stay.
     * [tried] holds the routes that already had their turn in this session. A volunteer server is never the reason to move.
     */
    fun betterThan(
        current: SmartRoute,
        grade: LinkGrade,
        ranked: List<SmartRoute>,
        goal: SmartGoal,
        memory: SmartMemory,
        network: String?,
        today: Long,
        tried: Set<SmartRoute>,
    ): SmartRoute? {
        if (grade != LinkGrade.POOR) return null
        val now = score(current, goal, memory.stats(network, current), today)
        return ranked.firstOrNull {
            it != current && it !in tried && !it.kind.volunteer && score(it, goal, memory.stats(network, it), today) >= now + WORTH_SWITCHING
        }
    }

    private class Weights(val reliable: Int, val quick: Int, val steady: Int, val clean: Int) {
        companion object {
            fun of(goal: SmartGoal) = when (goal) {
                SmartGoal.BALANCED -> Weights(reliable = 40, quick = 25, steady = 15, clean = 20)
                SmartGoal.FASTEST -> Weights(reliable = 35, quick = 45, steady = 15, clean = 5)
                SmartGoal.MORE_SITES -> Weights(reliable = 40, quick = 35, steady = 20, clean = 5)
            }
        }
    }

    /** Less than this and nobody has begun anything on the connection yet. */
    const val UNUSED_BYTES = 2L * 1024 * 1024

    /** What a route loses that carries next to nothing, more than the cleanest address gains it. */
    private const val CRAWLS = 24.0

    private const val BEST_PING_MS = 150L
    private const val WORST_PING_MS = 2_500L
}
