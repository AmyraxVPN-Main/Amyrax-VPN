package com.amyrax.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionStateMachineTest {
    private var now = 1_000L
    private val machine = ConnectionStateMachine(clock = { now })

    private fun up() {
        machine.tryBeginConnect()
        machine.markConnected()
    }

    @Test
    fun `a session that mends itself stays connected for the user and keeps its clock`() {
        up()
        now += 60_000
        machine.beginMending()
        assertEquals(ConnectionState.CONNECTING, machine.state.value)
        assertEquals(ConnectionState.CONNECTED, machine.shown.value)
        machine.beginMending()
        assertTrue(machine.mending.value)
        now += 20_000
        assertTrue(machine.markConnected())
        assertFalse(machine.mending.value)
        assertEquals(1_000L, machine.connectedSince.value)
    }

    @Test
    fun `one that never came up is only connecting`() {
        machine.tryBeginConnect()
        machine.beginMending()
        assertFalse(machine.mending.value)
        assertEquals(ConnectionState.CONNECTING, machine.shown.value)
        assertNull(machine.connectedSince.value)
    }

    @Test
    fun `what the user asks for is shown and ends the mending`() {
        up()
        machine.beginMending()
        machine.markConnecting()
        assertEquals(ConnectionState.CONNECTING, machine.shown.value)
        assertFalse(machine.mending.value)
        machine.markConnected()
        machine.beginMending()
        assertTrue(machine.tryBeginDisconnect())
        assertEquals(ConnectionState.DISCONNECTING, machine.shown.value)
        machine.beginMending()
        assertEquals(ConnectionState.DISCONNECTING, machine.shown.value)
        machine.markDisconnected()
        assertNull(machine.connectedSince.value)
        assertFalse(machine.mending.value)
    }

    @Test
    fun `giving up is said`() {
        up()
        machine.beginMending()
        machine.markError()
        assertEquals(ConnectionState.ERROR, machine.shown.value)
        assertFalse(machine.mending.value)
    }
}
