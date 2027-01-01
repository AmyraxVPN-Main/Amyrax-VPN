// Copyright (c) 2026 Amyrax VPN
// SPDX-License-Identifier: AGPL-3.0-only
// Third-party rights and attributions are preserved.

package com.amyrax.app.core

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.amyrax.app.settings.NetworkGuardStore
import com.amyrax.app.vpn.AmyraxVpnService

object VpnController {
    fun start(context: Context) {
        val intent = Intent(context, AmyraxVpnService::class.java).setAction(AmyraxVpnService.ACTION_CONNECT)
        ContextCompat.startForegroundService(context, intent)
    }

    fun stop(context: Context) {
        val intent = Intent(context, AmyraxVpnService::class.java).setAction(AmyraxVpnService.ACTION_DISCONNECT)
        context.startService(intent)
    }

    fun close(context: Context) {
        val intent = Intent(context, AmyraxVpnService::class.java).setAction(AmyraxVpnService.ACTION_CLOSE)
        context.startService(intent)
    }

    fun togglePause(context: Context) {
        if (ConnectionStateStore.state.value != ConnectionState.CONNECTED) return
        val intent = Intent(context, AmyraxVpnService::class.java).setAction(AmyraxVpnService.ACTION_PAUSE_TOGGLE)
        context.startService(intent)
    }

    /** Another location, own config or goal was picked. A connection that is up or on its way follows it. */
    fun applySmart(context: Context) {
        val state = ConnectionStateStore.state.value
        if (state != ConnectionState.CONNECTED && state != ConnectionState.CONNECTING) return
        val intent = Intent(context, AmyraxVpnService::class.java).setAction(AmyraxVpnService.ACTION_APPLY_SMART)
        context.startService(intent)
    }

    fun applyDirectExit(context: Context) {
        val state = ConnectionStateStore.state.value
        if (state != ConnectionState.CONNECTED && state != ConnectionState.CONNECTING) return
        val intent = Intent(context, AmyraxVpnService::class.java).setAction(AmyraxVpnService.ACTION_APPLY_DIRECT_EXIT)
        context.startService(intent)
    }

    fun applyNetworkGuard(context: Context) {
        val state = ConnectionStateStore.state.value
        val live = state == ConnectionState.CONNECTED ||
            state == ConnectionState.CONNECTING ||
            state == ConnectionState.DISCONNECTING ||
            NetworkGuardStore.blocking.value
        if (!live) return
        val intent = Intent(context, AmyraxVpnService::class.java).setAction(AmyraxVpnService.ACTION_APPLY_NETWORK_GUARD)
        context.startService(intent)
    }

    fun applyDirectWhitelist(context: Context) {
        if (ConnectionStateStore.state.value != ConnectionState.CONNECTED) return
        val intent = Intent(context, AmyraxVpnService::class.java)
            .setAction(AmyraxVpnService.ACTION_APPLY_DIRECT_WHITELIST)
        context.startService(intent)
    }
}
