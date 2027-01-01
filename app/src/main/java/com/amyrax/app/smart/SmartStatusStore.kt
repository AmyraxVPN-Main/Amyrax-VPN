// SPDX-License-Identifier: AGPL-3.0-only

package com.amyrax.app.smart

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class SmartPhase {
    IDLE,

    /** The first route of this connect is being tried. */
    TRYING,

    /** The route before did not get through, or got too slow. */
    MOVING,

    /** Up, and the first pings are on their way. */
    MEASURING,
    UP,
}

data class SmartStatus(
    val phase: SmartPhase = SmartPhase.IDLE,
    val route: SmartRoute? = null,
    val previous: SmartRoute? = null,
    val quality: LinkQuality? = null,
    /** Something works already; the strongest is being picked. */
    val comparing: Boolean = false,
) {
    val connecting: Boolean get() = phase == SmartPhase.TRYING || phase == SmartPhase.MOVING
}

/** What the one connection is doing, for the screen, the widget and the notification. */
object SmartStatusStore {
    private val mutable = MutableStateFlow(SmartStatus())
    val status: StateFlow<SmartStatus> = mutable.asStateFlow()

    fun trying(route: SmartRoute, previous: SmartRoute?) {
        mutable.value = SmartStatus(if (previous == null) SmartPhase.TRYING else SmartPhase.MOVING, route, previous)
    }

    fun comparing() = mutable.update { it.copy(comparing = true) }

    fun up(route: SmartRoute) = mutable.update { SmartStatus(SmartPhase.MEASURING, route, it.previous) }

    fun measured(route: SmartRoute, quality: LinkQuality) = mutable.update {
        if (it.route != route || it.connecting) it else it.copy(phase = SmartPhase.UP, quality = quality)
    }

    fun clear() {
        mutable.value = SmartStatus()
    }
}
