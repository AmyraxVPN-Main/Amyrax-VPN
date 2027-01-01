package com.amyrax.app.engine.pow

import com.amyrax.app.core.SiteGroups
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

internal object PowStickyRoute {
    const val TUNNEL_1 = 0
    const val TUNNEL_2 = 1
    private const val MAX_PINS = 4096
    private const val MAX_LOG_LINES = 40

    data class Choice(val tunnel: Int, val group: String, val fresh: Boolean, val moved: Boolean)

    private val FIXED_TUNNEL = mapOf("meta" to TUNNEL_2, "google" to TUNNEL_1, SiteGroups.BARE_ADDRESS to TUNNEL_1)

    private val pins = ConcurrentHashMap<String, Int>()
    private val logLines = AtomicInteger(0)
    @Volatile private var pinning = false

    val active: Boolean get() = pinning

    fun preferredFor(group: String): Int {
        FIXED_TUNNEL[group]?.let { return it }
        var hash = 0x811c9dc5.toInt()
        for (ch in group) {
            hash = hash xor ch.code
            hash *= 0x01000193
        }
        return Math.floorMod(hash, 2)
    }

    fun choose(target: String, tunnel2Up: Boolean): Choice {
        val group = SiteGroups.of(target)
        if (tunnel2Up) pinning = true
        if (!pinning) return Choice(TUNNEL_1, group, fresh = false, moved = false)
        val pinned = pins[group]
        if (pinned != null) {
            if (pinned == TUNNEL_2 && !tunnel2Up) {
                pins[group] = TUNNEL_1
                return Choice(TUNNEL_1, group, fresh = false, moved = true)
            }
            return Choice(pinned, group, fresh = false, moved = false)
        }
        val pick = if (tunnel2Up) preferredFor(group) else TUNNEL_1
        if (pins.size >= MAX_PINS) return Choice(pick, group, fresh = false, moved = false)
        val prior = pins.putIfAbsent(group, pick)
        return if (prior == null) {
            Choice(pick, group, fresh = true, moved = false)
        } else {
            Choice(prior, group, fresh = false, moved = false)
        }
    }

    fun moveTo(group: String, tunnel: Int) {
        if (pinning) pins[group] = tunnel
    }

    fun shouldLog(): Boolean = logLines.incrementAndGet() <= MAX_LOG_LINES

    fun pinnedCount(): Int = pins.size

    fun reset() {
        pins.clear()
        pinning = false
        logLines.set(0)
    }
}
