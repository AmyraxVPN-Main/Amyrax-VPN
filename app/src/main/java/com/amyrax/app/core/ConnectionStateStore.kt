package com.amyrax.app.core

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

object ConnectionStateStore {
    private val machine = ConnectionStateMachine(clock = ::elapsedMs)
    private val mutableRouteProgress = MutableStateFlow(ConnectRouteProgress.Idle)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var pendingError: Job? = null
    val state = machine.state

    /** For everything the user sees. [state] is for the code that drives the connection. */
    val shown = machine.shown

    val mending = machine.mending

    val connectedSince = machine.connectedSince
    val routeProgress: StateFlow<ConnectRouteProgress> = mutableRouteProgress.asStateFlow()
    private val mutableReconnectWait = MutableStateFlow<ReconnectWait?>(null)

    val reconnectWait: StateFlow<ReconnectWait?> = mutableReconnectWait.asStateFlow()

    private val mutableHealing = MutableStateFlow(false)

    /** Connected, but nothing comes through at the moment and the engine is getting it back. */
    val healing: StateFlow<Boolean> = mutableHealing.asStateFlow()

    fun heals(now: Boolean) {
        mutableHealing.value = mending.value || (now && state.value == ConnectionState.CONNECTED)
    }

    fun reconnectWaits(wait: ReconnectWait?) {
        mutableReconnectWait.value = wait
    }

    fun tryBeginConnect(): Boolean {
        cancelPendingError()
        val started = machine.tryBeginConnect()
        if (started) clearRouteProgress()
        return started
    }

    fun markConnecting() {
        cancelPendingError()
        clearRouteProgress()
        machine.markConnecting()
    }

    /** The session lost its route and gets it back by itself; the user stays connected meanwhile. */
    fun beginMending() {
        cancelPendingError()
        clearRouteProgress()
        machine.beginMending()
        mutableHealing.value = machine.mending.value
    }

    /** Back after a repair, however it was announced. */
    fun mended() {
        if (state.value == ConnectionState.CONNECTED) heals(false) else {
            beginMending()
            markConnected()
        }
    }

    fun markConnected(): Boolean {
        cancelPendingError()
        val connected = machine.markConnected()
        if (connected) clearRouteProgress()
        return connected
    }

    fun tryBeginDisconnect(): Boolean {
        cancelPendingError()
        val started = machine.tryBeginDisconnect()
        if (started) clearRouteProgress()
        return started
    }

    fun markDisconnected() {
        cancelPendingError()
        clearRouteProgress()
        machine.markDisconnected()
    }

    fun markError() {
        clearRouteProgress()
        if (machine.state.value != ConnectionState.CONNECTING) {
            cancelPendingError()
            machine.markError()
            return
        }
        if (pendingError?.isActive == true) return
        pendingError = scope.launch {
            delay(ERROR_HOLD_MS)
            pendingError = null
            if (machine.state.value == ConnectionState.CONNECTING) {
                machine.markError()
            }
        }
    }

    fun settlePendingError(): Boolean {
        if (pendingError?.isActive != true) return false
        cancelPendingError()
        machine.markError()
        return machine.state.value == ConnectionState.ERROR
    }

    private fun cancelPendingError() {
        pendingError?.cancel()
        pendingError = null
    }

    fun updateConnectRouteProgress(current: Int, total: Int) {
        if (state.value != ConnectionState.CONNECTING) return
        mutableRouteProgress.value = ConnectRouteProgress(
            current = current.coerceAtLeast(0),
            total = total.coerceAtLeast(0),
        )
    }

    private fun clearRouteProgress() {
        mutableRouteProgress.value = ConnectRouteProgress.Idle
        mutableReconnectWait.value = null
        mutableHealing.value = false
    }

    private fun elapsedMs(): Long =
        runCatching { SystemClock.elapsedRealtime() }.getOrElse { System.nanoTime() / 1_000_000 }

    private const val ERROR_HOLD_MS = 1_600L
}
