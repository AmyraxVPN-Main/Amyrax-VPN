// SPDX-License-Identifier: AGPL-3.0-only

package com.amyrax.app.smart

/** Tells from a failed connect whether another route could do better. */
object SmartMissReader {
    fun read(
        message: String,
        timeUp: Boolean = false,
        noNetwork: Boolean = false,
        noVpnPermission: Boolean = false,
        localPortBusy: Boolean = false,
        clockWrong: Boolean = false,
        networkChanged: Boolean = false,
    ): SmartMiss = when {
        noNetwork || noVpnPermission || localPortBusy || clockWrong || networkChanged -> SmartMiss.HOPELESS
        noNewKey(message) -> SmartMiss.NO_NEW_KEY
        timeUp -> SmartMiss.TIMED_OUT
        else -> SmartMiss.FAILED
    }

    fun noNewKey(message: String): Boolean =
        message.contains("too many registrations", ignoreCase = true) || message.contains("429 Too Many", ignoreCase = true)
}
