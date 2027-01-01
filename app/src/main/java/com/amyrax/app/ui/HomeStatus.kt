package com.amyrax.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amyrax.app.core.ConnectionState
import com.amyrax.app.core.ConnectionStateStore
import com.amyrax.app.core.ReconnectWait
import com.amyrax.app.engine.direct.DirectStatusStore
import com.amyrax.app.engine.pow.PowLiveExit
import com.amyrax.app.engine.pow.PowStatusStore
import com.amyrax.app.engine.tor.TorExitCountry
import com.amyrax.app.engine.tor.TorStatusStore
import com.amyrax.app.platform.platformText
import com.amyrax.app.settings.AdvancedSettingsStore
import com.amyrax.app.settings.CONNECTION_MODE_PROXY
import com.amyrax.app.settings.NetworkGuardStore
import com.amyrax.app.smart.SmartPhase
import com.amyrax.app.smart.SmartStatusStore
import com.amyrax.app.vpn.XrayFailureStore

/** The two lines that say how the connection is doing. */
internal data class HomeStatus(val title: String, val hint: String)

private const val CONNECTING_ROUTE_HINT_DELAY_MS = 2_000L

@Composable
internal fun reconnectWaitText(wait: ReconnectWait?): String? = when (wait) {
    ReconnectWait.NO_NETWORK -> homeText("No internet. It connects by itself when it is back.", "اینترنت قطع است. وقتی برگردد، خودش وصل می‌شود.")
    ReconnectWait.NEXT_TRY -> homeText("Weak internet. It tries again in a moment.", "اینترنت ضعیف است. چند لحظه دیگر خودش دوباره امتحان می‌کند.")
    null -> null
}

@Composable
internal fun homeStatus(state: ConnectionState, paused: Boolean, progress: HomeProgress, healing: Boolean = false): HomeStatus {
    val persian = LocalHomePersian.current
    val context = LocalContext.current
    val engine = rememberDisplayedEngineMode()
    val advancedStore = remember(context) { AdvancedSettingsStore(context) }
    val advanced by advancedStore.state.collectAsStateWithLifecycle()
    val tor by TorStatusStore.status.collectAsStateWithLifecycle()
    val pow by PowStatusStore.status.collectAsStateWithLifecycle()
    val direct by DirectStatusStore.status.collectAsStateWithLifecycle()
    val xrayFailure by XrayFailureStore.reason.collectAsStateWithLifecycle()
    val smart by SmartStatusStore.status.collectAsStateWithLifecycle()
    val blocked by NetworkGuardStore.blocking.collectAsStateWithLifecycle()
    val wait by ConnectionStateStore.reconnectWait.collectAsStateWithLifecycle()
    val torFallback by TorStatusStore.exitFallback.collectAsStateWithLifecycle()
    val powPath by PowLiveExit.path.collectAsStateWithLifecycle()
    val shut = blocked && state == ConnectionState.ERROR

    val title = when {
        shut -> homeText("Internet blocked", "اینترنت مسدود است")
        paused -> homeText("Paused", "موقتاً متوقف")
        healing -> homeText("Holding the line…", "دارم خط رو نگه می‌دارم…")
        else -> when (state) {
            ConnectionState.DISCONNECTED -> homeText("Not connected", "وصل نیستی")
            ConnectionState.CONNECTING ->
                if (engine.isPow && pow.detail.trim().startsWith("SIM changed")) homeText("SIM changed…", "سیم‌کارت عوض شد…")
                else homeText("Connecting…", "در حال اتصال…")
            ConnectionState.CONNECTED -> homeText("Connected", "وصلی")
            ConnectionState.DISCONNECTING -> homeText("Disconnecting…", "در حال قطع…")
            ConnectionState.ERROR -> homeText("Could not connect", "وصل نشد")
        }
    }

    val secure = homeText("Your connection is secure", "اتصال شما امنه")
    // On a computer this tells why only a part of it uses the tunnel.
    val note = platformText(secure).takeIf { it != secure }
    val exit = when {
        state != ConnectionState.CONNECTED -> null
        paused -> homeText("Traffic is not going through the tunnel", "الان ترافیک از تونل نمی‌گذره")
        healing -> homeText("Weak internet. It comes back by itself", "اینترنت ضعیفه؛ خودش برمی‌گرده")
        note != null -> note
        engine.isDirect -> DirectExitCopy.homeHint(persian, direct)
        engine.isTor && torFallback.isNotEmpty() -> TorExitCountry.fallbackNotice(torFallback, persian)
        engine.isPow && powPath.warpInstead.isNotEmpty() -> homeText(powPath.warpInstead, PowStatusCopy.warpInstead())
        else -> null
    }
    val hint = exit ?: when {
        shut -> homeText("Kill switch is on · tap to reconnect", "کلید قطع اضطراری روشن است · برای وصل دوباره بزن")
        else -> when (state) {
            ConnectionState.DISCONNECTED -> homeText("One tap finds the best route for you", "با یک لمس، بهترین مسیر رو برات پیدا می‌کنم")
            ConnectionState.CONNECTING -> reconnectWaitText(wait) ?: JourneyWords.of(persian, progress.stage, progress.elapsedMs, smart.phase == SmartPhase.MOVING, smart.comparing)
            ConnectionState.CONNECTED ->
                if (advanced.connectionMode == CONNECTION_MODE_PROXY) {
                    homeText("Local SOCKS only · no device VPN", "فقط SOCKS محلی · بدون VPN دستگاه")
                } else {
                    SmartCopy.connected(persian, smart) ?: secure
                }
            ConnectionState.DISCONNECTING -> homeText("Closing the secure tunnel", "در حال بستن اتصال امن")
            ConnectionState.ERROR -> ConnectFailureCopy.text(
                persian,
                when {
                    engine.isTor -> tor.detail
                    engine.isPow -> pow.detail
                    engine.isDirect -> direct.detail
                    else -> xrayFailure
                },
            )
        }
    }
    return HomeStatus(title, hint)
}
