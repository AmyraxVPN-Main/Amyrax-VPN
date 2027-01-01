// SPDX-License-Identifier: AGPL-3.0-only

package com.amyrax.app.smart

import kotlin.math.ln

/**
 * The first connect on a network nobody has measured: up to three routes are brought up one after the other and
 * weighed, and the strongest is kept. It ends at once when one is so good that nobody would notice a better one.
 *
 * All of this happens before "connected" is said. Afterwards a session is never given up for a faster route.
 */
class SmartTrial(
    ranked: List<SmartRoute>,
    /** For "Unrestricted": the first route abroad that can be used is kept, since the others there are slower to come up and seldom better. */
    private val usableWillDo: Boolean = false,
    private val clock: () -> Long,
) {
    private val waiting = ArrayDeque(
        ranked.filterNot { it.kind.volunteer || it.kind == SmartRouteKind.TOR || it.kind == SmartRouteKind.XRAY_OWN }.take(MOST),
    )
    private val weighed = LinkedHashMap<SmartRoute, LinkQuality>()
    private var firstUpAt = -1L

    /** The choice is made; whatever comes up now is kept. */
    var settled = false
        private set

    val underWay: Boolean get() = weighed.isNotEmpty() && !settled

    /** True when [route], up and measured, is to be kept. */
    @Synchronized
    fun keeps(route: SmartRoute, quality: LinkQuality): Boolean {
        waiting.remove(route)
        if (settled) return true
        if (firstUpAt < 0L) firstUpAt = clock()
        weighed[route] = quality
        val over = waiting.isEmpty() || timeLeft() < LEAST_TURN_MS
        if (!excellent(quality) && !(usableWillDo && usable(quality)) && !(over && best() == route)) return false
        settled = true
        return true
    }

    /**
     * Whose turn it is after [route] was set aside or did not come up. Null while no route has come up at all: then the
     * usual walk through all of them goes on.
     */
    @Synchronized
    fun after(route: SmartRoute): SmartTry? {
        waiting.remove(route)
        if (settled) weighed.remove(route)
        if (weighed.isEmpty()) return null
        val left = timeLeft()
        if (!settled && waiting.isNotEmpty() && left >= LEAST_TURN_MS) return SmartTry(waiting.first(), minOf(TURN_MS, left))
        settled = true
        return best()?.let { SmartTry(it, it.kind.budgetMs) }
    }

    private fun timeLeft(): Long = LONGEST_MS - (clock() - firstUpAt)

    private fun best(): SmartRoute? = weighed.maxByOrNull { worth(it.value) }?.key

    companion object {
        const val MOST = 3

        /** Once something works, looking for something better may take this long. */
        const val LONGEST_MS = 50_000L
        const val TURN_MS = 30_000L

        /** With less than this left no other route would come up, and one that works is waiting. */
        const val LEAST_TURN_MS = 15_000L

        /** What about 250 KB/s at a second's ping are worth: a sharp video and quick pages. Nobody should wait longer for more than that. */
        const val EXCELLENT = 6.5
        const val EXCELLENT_PING_MS = 2_000L

        /** Slower than this a route may answer as quickly as it likes. */
        const val EXCELLENT_KBPS = 120L

        fun excellent(quality: LinkQuality): Boolean = quality.pingMs != null && quality.pingMs <= EXCELLENT_PING_MS &&
            quality.lost == 0 && (quality.kbps ?: 0L) > EXCELLENT_KBPS && worth(quality) >= EXCELLENT

        fun usable(quality: LinkQuality): Boolean = quality.grade == LinkGrade.GOOD || quality.grade == LinkGrade.FAIR && quality.kbps != null

        /** What it carries counts most, each doubling the same; then how quickly and how surely it answers. */
        fun worth(quality: LinkQuality): Double {
            val ping = quality.pingMs ?: return -1_000.0
            val speed = ln((quality.kbps ?: 0L).coerceAtLeast(4L).toDouble()) / ln(2.0)
            return speed - ping / 700.0 - 1.5 * quality.lost / quality.asked.coerceAtLeast(1)
        }
    }
}
