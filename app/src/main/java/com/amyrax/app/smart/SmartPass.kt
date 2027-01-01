// SPDX-License-Identifier: AGPL-3.0-only

package com.amyrax.app.smart

/** One turn of one route. [budgetMs] is null when the route may take as long as it needs. */
data class SmartTry(val route: SmartRoute, val budgetMs: Long?)

enum class SmartMiss {
    /** The route itself did not get through. */
    FAILED,

    /** Its time was up, though it may still have come. */
    TIMED_OUT,

    /** Cloudflare hands out no new key right now, so every route that needs one is pointless. */
    NO_NEW_KEY,

    /** No network, no VPN permission, a wrong clock: no route could do better. */
    HOPELESS,
}

/**
 * Walks through the ranked routes of one connect. Each gets a limited first turn, so one that hangs
 * does not hold up the rest; those that ran out of time get a second turn without a limit.
 *
 * With [endless] the walk starts over instead of ending: a dropped session is brought back however
 * long the network stays closed.
 */
class SmartPass(
    ranked: List<SmartRoute>,
    private val endless: Boolean = false,
    /** A shorter first turn, for a route that is only tried because the present one is poor. */
    firstBudgetMs: Long? = null,
) {
    private val all = ranked
    private val waiting = ArrayDeque<SmartTry>()
    private val slow = LinkedHashSet<SmartRoute>()
    var round = 1
        private set
    private var noKey = false

    var current: SmartTry
        private set

    init {
        require(ranked.isNotEmpty()) { "no route to try" }
        val limited = ranked.size > 1
        ranked.mapTo(waiting) { SmartTry(it, if (limited) it.kind.budgetMs else null) }
        current = waiting.removeFirst().let { if (limited && firstBudgetMs != null) it.copy(budgetMs = firstBudgetMs) else it }
    }

    @Synchronized
    fun next(miss: SmartMiss): SmartTry? {
        if (miss == SmartMiss.HOPELESS) return if (endless) current else null
        if (miss == SmartMiss.NO_NEW_KEY) {
            noKey = true
            waiting.removeAll { it.route.kind.needsCloudflareKey }
        }
        if (miss == SmartMiss.TIMED_OUT && current.budgetMs != null) slow += current.route
        if (waiting.isEmpty()) refill()
        current = waiting.removeFirstOrNull() ?: return null
        return current
    }

    /** Gives [turn] the next go, whatever the order was. */
    @Synchronized
    fun turnTo(turn: SmartTry) {
        waiting.removeAll { it.route == turn.route }
        current = turn
    }

    private fun refill() {
        round++
        if (endless) {
            // The key limit is over after a while, so a later round asks again.
            all.filterTo(ArrayList()) { !(noKey && it.kind.needsCloudflareKey) }.ifEmpty { all }
                .mapTo(waiting) { SmartTry(it, if (all.size > 1) it.kind.budgetMs * 2 else null) }
            noKey = false
        } else if (round == 2) {
            slow.filterNot { noKey && it.kind.needsCloudflareKey }.mapTo(waiting) { SmartTry(it, null) }
        }
    }
}
