package com.amyrax.app.ui

import android.os.SystemClock
import androidx.compose.runtime.Composable
import kotlin.math.exp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amyrax.app.auto.AutoBootstrapStore
import com.amyrax.app.core.ConnectionState
import com.amyrax.app.engine.direct.DirectIpScan
import com.amyrax.app.engine.direct.DirectPhase
import com.amyrax.app.engine.direct.DirectStatus
import com.amyrax.app.engine.direct.DirectStatusStore
import com.amyrax.app.engine.pow.PowPhase
import com.amyrax.app.engine.pow.PowStatusStore
import com.amyrax.app.engine.tor.TorFlowState
import com.amyrax.app.engine.tor.TorLiveFlow
import kotlinx.coroutines.delay

/** How far the present attempt is, whatever route it takes: a share for the ring and one of three stages for the words. */
internal data class HomeProgress(val share: Float = 0f, val stage: Int = 0, val elapsedMs: Long = 0L) {
    companion object {
        fun of(steps: List<MiniStep>, elapsedMs: Long): HomeProgress {
            // A server of one's own reports no steps, so time has to do.
            val share = if (steps.isEmpty()) 0.9f * (1f - exp(-elapsedMs / 9_000f)) else ConnectProgressModel.progress(steps)
            val stage = when {
                share < 0.45f -> 0
                share < 0.85f -> 1
                else -> 2
            }
            return HomeProgress(share, stage, elapsedMs)
        }
    }
}

@Composable
internal fun homeProgress(state: ConnectionState): HomeProgress {
    var startedAt by remember { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(0L) }
    val connecting = state == ConnectionState.CONNECTING
    LaunchedEffect(connecting) {
        if (!connecting) return@LaunchedEffect
        startedAt = SystemClock.elapsedRealtime()
        now = startedAt
        while (true) {
            delay(1_000)
            now = SystemClock.elapsedRealtime()
        }
    }
    if (!connecting) return HomeProgress()
    val engine = rememberDisplayedEngineMode()
    val steps = when {
        engine.isTor -> TorLiveFlow.snapshot.collectAsStateWithLifecycle().value.let(ConnectProgressModel::torSteps)
        engine.isPow -> {
            val status by PowStatusStore.status.collectAsStateWithLifecycle()
            ConnectProgressModel.powSteps(status.phase, status.phase)
        }
        engine.isDirect -> DirectStatusStore.status.collectAsStateWithLifecycle().value.let(ConnectProgressModel::directSteps)
        else -> AutoBootstrapStore.snapshot.collectAsStateWithLifecycle().value.let { if (it.active) ConnectProgressModel.autoSteps(it) else emptyList() }
    }
    return HomeProgress.of(steps, (now - startedAt).coerceAtLeast(0L))
}
