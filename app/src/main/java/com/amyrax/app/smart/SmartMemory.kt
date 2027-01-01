// SPDX-License-Identifier: AGPL-3.0-only

package com.amyrax.app.smart

/** What one route did on one network so far. */
data class RouteStats(
    val ok: Int = 0,
    val failed: Int = 0,
    /** Sessions that broke down or got too slow after they had connected. */
    val dropped: Int = 0,
    val pingMs: Long = 0L,
    val jitterMs: Long = 0L,
    val day: Long = 0L,
    /** Best download seen, in KB/s, and when it was last tested. */
    val speed: Long = 0L,
    val speedDay: Long = 0L,
) {
    val tries: Int get() = ok + failed

    fun connected(today: Long): RouteStats = aged(today).let { it.copy(ok = it.ok + 1, day = today) }.capped()

    fun missed(today: Long): RouteStats = aged(today).let { it.copy(failed = it.failed + 1, day = today) }.capped()

    fun broke(today: Long): RouteStats = aged(today).let { it.copy(dropped = it.dropped + 1, day = today) }.capped()

    fun measured(ping: Long, jitter: Long, today: Long): RouteStats =
        aged(today).copy(pingMs = blend(pingMs, ping), jitterMs = blend(jitterMs, jitter), day = today)

    fun tested(kbps: Long, today: Long): RouteStats = aged(today).copy(speed = blend(speed, kbps.coerceAtLeast(1L)), speedDay = today, day = today)

    /** The user's own download was faster than any test, so the route can do at least this. */
    fun ran(kbps: Long, today: Long): RouteStats =
        if (kbps <= speed) this else aged(today).copy(speed = kbps, speedDay = today, day = today)

    /** Old news counts for less: a filter that was closed last week may be open today. */
    fun aged(today: Long): RouteStats {
        val weeks = ((today - day) / DAYS_PER_HALVING).coerceIn(0L, 8L).toInt()
        if (day <= 0L || weeks == 0) return this
        return copy(ok = ok shr weeks, failed = failed shr weeks, dropped = dropped shr weeks)
    }

    private fun capped(): RouteStats =
        if (ok + failed + dropped <= MOST_COUNTED) this else copy(ok = (ok + 1) / 2, failed = failed / 2, dropped = dropped / 2)

    private fun blend(before: Long, now: Long): Long = when {
        now <= 0L -> before
        before <= 0L -> now
        else -> (before * 2 + now * 3) / 5
    }

    private companion object {
        const val DAYS_PER_HALVING = 3L
        const val MOST_COUNTED = 12
    }
}

/** Route quality per network, kept as plain text so that every platform can store it. */
class SmartMemory private constructor(private val networks: LinkedHashMap<String, LinkedHashMap<String, RouteStats>>) {
    fun stats(network: String?, route: SmartRoute): RouteStats? = networks[network]?.get(route.key)

    fun knows(network: String?): Boolean = networks[network] != null

    fun with(network: String?, route: SmartRoute, change: (RouteStats) -> RouteStats): SmartMemory {
        if (!storable(network) || route.kind == SmartRouteKind.XRAY_OWN) return this
        val next = LinkedHashMap<String, LinkedHashMap<String, RouteStats>>()
        networks.forEach { (name, routes) -> if (name != network) next[name] = routes }
        val routes = LinkedHashMap(networks[network].orEmpty())
        val before = routes.remove(route.key) ?: RouteStats()
        routes[route.key] = change(before)
        while (routes.size > ROUTES) routes.remove(routes.keys.first())
        next[network!!] = routes
        while (next.size > NETWORKS) next.remove(next.keys.first())
        return SmartMemory(next)
    }

    fun encode(): String = networks.entries.joinToString("\n") { (network, routes) ->
        network + routes.entries.joinToString("") { (key, s) ->
            "\t$key=${s.ok},${s.failed},${s.dropped},${s.pingMs},${s.jitterMs},${s.day},${s.speed},${s.speedDay}"
        }
    }

    companion object {
        const val NETWORKS = 16
        const val ROUTES = 24
        val EMPTY = SmartMemory(LinkedHashMap())

        private fun storable(network: String?): Boolean =
            !network.isNullOrBlank() && network.none { it == '\t' || it == '\n' || it == '\r' }

        fun decode(text: String?): SmartMemory {
            val networks = LinkedHashMap<String, LinkedHashMap<String, RouteStats>>()
            text.orEmpty().lineSequence().forEach { line ->
                val parts = line.split('\t')
                if (parts.size < 2 || parts[0].isBlank()) return@forEach
                val routes = LinkedHashMap<String, RouteStats>()
                parts.drop(1).forEach { entry ->
                    val key = entry.substringBefore('=', "")
                    val n = entry.substringAfter('=', "").split(',').mapNotNull { it.toLongOrNull()?.coerceAtLeast(0L) }
                    if (SmartRouteKind.fromId(key.substringBefore(':')) == null || (n.size != 6 && n.size != 8)) return@forEach
                    routes[key] = RouteStats(n[0].toInt(), n[1].toInt(), n[2].toInt(), n[3], n[4], n[5], n.getOrElse(6) { 0L }, n.getOrElse(7) { 0L })
                }
                if (routes.isNotEmpty()) networks[parts[0]] = routes
            }
            return SmartMemory(networks)
        }
    }
}
