package com.amyrax.app.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class ConnectionStateMachine(
    initial: ConnectionState = ConnectionState.DISCONNECTED,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private val mutableState = MutableStateFlow(initial)
    val state: StateFlow<ConnectionState> = mutableState.asStateFlow()

    private val mutableConnectedSince = MutableStateFlow<Long?>(null)

    val connectedSince: StateFlow<Long?> = mutableConnectedSince.asStateFlow()

    private val mutableMending = MutableStateFlow(false)

    /** The session is up as far as the user is concerned; behind it a route is being brought back or replaced. */
    val mending: StateFlow<Boolean> = mutableMending.asStateFlow()

    private val mutableShown = MutableStateFlow(initial)

    /** What the user is told. Unlike [state] it stays on connected while the session mends itself. */
    val shown: StateFlow<ConnectionState> = mutableShown.asStateFlow()

    private fun enter(next: ConnectionState, mends: Boolean = false) {
        val keepsClock = mends || (next == ConnectionState.CONNECTED && mutableMending.value)
        if (!keepsClock) mutableConnectedSince.value = if (next == ConnectionState.CONNECTED) clock() else null
        mutableMending.value = mends
        mutableState.value = next
        mutableShown.value = if (mends) ConnectionState.CONNECTED else next
    }

    /** A session that was up is repaired. One that never came up is simply still connecting. */
    @Synchronized
    fun beginMending() {
        if (mutableState.value == ConnectionState.DISCONNECTING) return
        enter(ConnectionState.CONNECTING, mends = mutableMending.value || mutableState.value == ConnectionState.CONNECTED)
    }

    @Synchronized
    fun tryBeginConnect(): Boolean {
        if (mutableState.value !in setOf(ConnectionState.DISCONNECTED, ConnectionState.ERROR)) {
            return false
        }
        enter(ConnectionState.CONNECTING)
        return true
    }

    @Synchronized
    fun markConnecting() {
        if (mutableState.value != ConnectionState.DISCONNECTING) {
            enter(ConnectionState.CONNECTING)
        }
    }

    @Synchronized
    fun markConnected(): Boolean {
        if (mutableState.value == ConnectionState.CONNECTED) return true
        if (mutableState.value != ConnectionState.CONNECTING) return false
        enter(ConnectionState.CONNECTED)
        return true
    }

    @Synchronized
    fun tryBeginDisconnect(): Boolean {
        if (mutableState.value !in setOf(ConnectionState.CONNECTING, ConnectionState.CONNECTED)) {
            return false
        }
        enter(ConnectionState.DISCONNECTING)
        return true
    }

    @Synchronized
    fun markDisconnected() {
        enter(ConnectionState.DISCONNECTED)
    }

    @Synchronized
    fun markError() {
        if (mutableState.value != ConnectionState.DISCONNECTING) {
            enter(ConnectionState.ERROR)
        }
    }
}
