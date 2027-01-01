package com.amyrax.app.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.amyrax.desktop.ui.AndroidHost
import com.amyrax.app.core.ConnectionState
import com.amyrax.app.core.ConnectionStateStore
import com.amyrax.app.core.VpnController
import com.amyrax.app.settings.NetworkGuardStore
import com.amyrax.app.ui.theme.AmyraxTheme
import com.amyrax.app.vpn.AutoConnectCoordinator
import com.amyrax.app.vpn.AutoConnectOrigin
import com.amyrax.app.vpn.ConnectionMetricsStore
import com.amyrax.app.vpn.LivePing
import com.amyrax.app.vpn.MonthlyTrafficStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    fun start() {
        NetworkGuardStore.get(this)
        MonthlyTrafficStore.get(this)
        AutoConnectCoordinator.ensureWatching(this)
        AutoConnectCoordinator.tryStart(this, AutoConnectOrigin.APP_START)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { runForegroundPingLoop() }
        }
    }

    @Composable
    fun Content(onMinimize: () -> Unit, onCloseApp: () -> Unit) {
        AndroidHost(this) {
            val state = ConnectionStateStore.shown.collectAsStateWithLifecycle().value
            AmyraxTheme {
                TvFocusProvider {
                    MainScreen(
                        state = state,
                        onConnect = ::beginConnect,
                        onDisconnect = ::beginDisconnect,
                        onChoiceChanged = ::applyChoice,
                        onMinimize = onMinimize,
                        onCloseApp = onCloseApp,
                    )
                }
            }
        }
    }

    private suspend fun runForegroundPingLoop() = coroutineScope {
        var awaitingFirst = true
        while (isActive) {
            if (ConnectionStateStore.state.value != ConnectionState.CONNECTED) {
                awaitingFirst = true
                ConnectionStateStore.state.first { it == ConnectionState.CONNECTED }
                continue
            }
            if (awaitingFirst) {
                delay(LivePing.SETTLE_MS)
                if (ConnectionStateStore.state.value != ConnectionState.CONNECTED) continue
                awaitingFirst = false
            }
            LivePing.awaitChipSlot(this@MainActivity) {
                isActive && ConnectionStateStore.state.value == ConnectionState.CONNECTED
            }
            if (!isActive || ConnectionStateStore.state.value != ConnectionState.CONNECTED) continue
            if (ConnectionMetricsStore.metrics.value.latencyMs == null) {
                ConnectionMetricsStore.beginLatencyMeasurement()
            }
            val sample = withContext(Dispatchers.IO) {
                runCatching { LivePing.measure(this@MainActivity) }.getOrNull()
            }
            if (sample != null) {
                ConnectionMetricsStore.publishLivePing(sample)
            } else if (ConnectionMetricsStore.metrics.value.latencyMs == null) {
                ConnectionMetricsStore.finishLatencyMeasurement()
            }
            delay(LivePing.INTERVAL_MS)
        }
    }

    fun beginConnect() {
        if (!ConnectionStateStore.tryBeginConnect()) return
        try {
            VpnController.start(this)
        } catch (_: Throwable) {
            ConnectionStateStore.markError()
        }
    }

    fun beginDisconnect() {
        if (!ConnectionStateStore.tryBeginDisconnect()) return
        try {
            VpnController.stop(this)
        } catch (_: Throwable) {
            ConnectionStateStore.markDisconnected()
        }
    }

    private fun applyChoice() {
        try {
            VpnController.applySmart(this)
        } catch (_: Throwable) {
            ConnectionStateStore.markError()
        }
    }
}
