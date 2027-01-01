package com.amyrax.app.vpn

/**
 * Tells from the traffic whether a connection that is up still carries anything. An engine can stand and say so
 * while nothing comes back; then the user must not read "connected".
 *
 * It only counts bytes, and has a page asked for when that looks bad: something was sent and hardly anything came
 * back. An idle connection is left alone, so this costs no data and no battery.
 *
 * A repair breaks what is open, so it takes proof. A slow line is given the time it usually needs and more, and
 * whatever really arrives meanwhile counts for it.
 */
internal class LinkJudge {
    /** Nothing comes through at the moment. */
    var healing = false
        private set

    /** Something looks wrong, so the next look should not wait. */
    val doubts: Boolean get() = misses > 0

    private var sent = -1L
    private var received = -1L
    private var silent = 0
    private var misses = 0
    private var trusted = 0
    private var usualMs = 0L

    /** How long a page usually takes here. */
    fun learn(ms: Long) {
        if (ms > 0L) usualMs = if (usualMs <= 0L) ms else (usualMs * 3 + ms) / 4
    }

    /** How long the next page may take: several times the usual, and longer with every miss. */
    fun patienceMs(): Int =
        ((usualMs * TIMES_USUAL).coerceIn(SHORTEST_MS, LONGEST_MS) * (2 + misses.coerceAtMost(MISSES)) / 2).toInt()

    /** True when a page should be asked for now. [engineDown] is what the engine knows itself: it has no tunnel. */
    fun look(engineDown: Boolean, sentNow: Long, receivedNow: Long): Boolean {
        val first = sent < 0L || sentNow < sent || receivedNow < received
        val out = if (first) 0L else sentNow - sent
        val back = if (first) 0L else receivedNow - received
        sent = sentNow
        received = receivedNow
        if (engineDown) {
            healing = true
            silent = 0
            return false
        }
        // The tunnel answers the phone's own packets by itself, so a few bytes back mean nothing.
        if (back >= REAL_ANSWER && back * 2 >= out) {
            works()
            return false
        }
        if (healing) return true
        if (trusted > 0) {
            trusted--
            return false
        }
        silent = if (out >= REAL_QUESTION) silent + 1 else 0
        return silent >= SILENT_LOOKS || misses > 0
    }

    /** What became of the page, and what else arrived while it was waited for. True when the route needs repair now. */
    fun answered(tookMs: Long?, receivedNow: Long = received): Boolean {
        val arrived = received >= 0L && receivedNow - received >= REAL_ANSWER
        if (tookMs != null || arrived) {
            tookMs?.let(::learn)
            works()
            trusted = TRUSTED_LOOKS
            return false
        }
        misses++
        healing = healing || misses >= MISSES
        return misses >= MISSES_FOR_REPAIR && (misses - MISSES_FOR_REPAIR) % MISSES_PER_REPAIR == 0
    }

    fun reset() {
        sent = -1L
        received = -1L
        trusted = 0
        works()
    }

    private fun works() {
        healing = false
        silent = 0
        misses = 0
    }

    companion object {
        const val REAL_ANSWER = 1_500L
        const val REAL_QUESTION = 256L
        const val SILENT_LOOKS = 2
        const val MISSES = 2
        const val MISSES_FOR_REPAIR = 3
        const val MISSES_PER_REPAIR = 5
        const val TIMES_USUAL = 5L
        const val SHORTEST_MS = 3_000L
        const val LONGEST_MS = 9_000L

        /** After a page came, a pure upload is not asked about again for this many looks. */
        const val TRUSTED_LOOKS = 10
    }
}
