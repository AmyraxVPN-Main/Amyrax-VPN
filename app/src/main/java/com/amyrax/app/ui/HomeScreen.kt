package com.amyrax.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.amyrax.app.ads.AdPlace
import com.amyrax.app.core.ConnectedSession
import com.amyrax.app.core.ConnectionState
import com.amyrax.app.core.ConnectionStateStore
import com.amyrax.app.core.VpnController
import com.amyrax.app.engine.direct.DirectStatusStore
import com.amyrax.app.profiles.ProxyProfile
import com.amyrax.app.smart.SmartChoice
import com.amyrax.app.smart.SmartGoal
import com.amyrax.app.smart.SmartTarget
import com.amyrax.app.ui.theme.AmyraxColors
import com.amyrax.app.vpn.VpnPauseStore
import kotlinx.coroutines.delay

/** The home page: how it goes, the button with its waves, and only what can be chosen or read right now. */
private const val HEALING_WORD_MS = 4_000L

@Composable
internal fun HomeScreen(
    state: ConnectionState,
    profile: ProxyProfile,
    choice: SmartChoice,
    configName: String,
    motion: Boolean,
    bottomSpace: Dp,
    places: Locations,
    onPrimaryAction: () -> Unit,
    onLogs: () -> Unit,
    onLocation: () -> Unit,
    onGoal: (SmartGoal) -> Unit,
) {
    val persian = LocalHomePersian.current
    val context = LocalContext.current
    val pausedNow by VpnPauseStore.paused.collectAsStateWithLifecycle()
    val paused = pausedNow && state == ConnectionState.CONNECTED
    val healingNow by ConnectionStateStore.healing.collectAsStateWithLifecycle()
    // Most repairs are over before anyone would notice; only one that lasts is worth a word.
    var lasting by remember { mutableStateOf(false) }
    LaunchedEffect(healingNow) {
        if (healingNow) kotlinx.coroutines.delay(HEALING_WORD_MS)
        lasting = healingNow
    }
    val healing = lasting && healingNow && state == ConnectionState.CONNECTED && !paused
    val progress = homeProgress(state)
    val status = homeStatus(state, paused, progress, healing)
    val frame = LocalFrame.current
    val arrival = LocalArrival.current
    val listed = frame.home == HomeLayout.LIST_BESIDE || frame.home == HomeLayout.LIST_BELOW

    val wave: @Composable () -> Unit = {
        HomeWaveButton(state = state, paused = paused || healing, progress = progress.share, motion = motion, onClick = onPrimaryAction)
    }
    val panel: @Composable ColumnScope.(Boolean) -> Unit = { tight ->
        HomePanel(state, paused, choice, motion, progress, tight, onGoal) { VpnController.togglePause(context) }
        val chosen = SmartCopy.targetLabel(persian, choice.target, configName)
        if (state == ConnectionState.CONNECTED) HomeExitRow(
            state, paused, profile, chosen, if (listed) null else onLocation,
            onUnrestricted = if (tight || choice.goal == SmartGoal.MORE_SITES || choice.target != SmartTarget.Automatic) null else ({ onGoal(SmartGoal.MORE_SITES) }),
        )
        else if (!listed) HomeLocationCard(choice.target, chosen, onLocation)
        // Only where there is room to spare. A window with a full side bar has it there.
        if (!tight && frame.bar != FrameBar.SIDEBAR && frame.home != HomeLayout.HALVES) AdSlot(AdPlace.HOME, hidden = state == ConnectionState.CONNECTING)
    }
    val column: @Composable (Modifier) -> Unit = { modifier ->
        HomeColumn(
            bottomSpace, modifier,
            head = if (frame.bar == FrameBar.TABS) ({ HomeTopBar(onLogs, Modifier.padding(horizontal = 18.dp)) }) else null,
            status = { HomeStatusBlock(state, paused || healing, status) }, wave = wave, panel = panel,
        )
    }
    PowDirectional {
        Box(
            Modifier.fillMaxSize().background(AmyraxColors.Background).homeRemote()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)),
        ) {
            when (frame.home) {
                HomeLayout.HALVES -> HomeHalves({ HomeStatusBlock(state, paused || healing, status) }, wave, panel)
                // One arrangement with and without the list, so that the button stays the same one when the window grows.
                HomeLayout.COLUMN, HomeLayout.LIST_BESIDE -> BoxWithConstraints(Modifier.fillMaxSize()) {
                    val beside = if (frame.home == HomeLayout.LIST_BESIDE) minOf(maxWidth * 0.383f, 392.dp) else 0.dp
                    val side = if (persian) -1f else 1f
                    Row(Modifier.fillMaxSize()) {
                        column(Modifier.weight(1f).fillMaxHeight().arrives(arrival, if (beside > 0.dp) (beside - frame.bar.space) / 2 * side else 0.dp, faint = 0.35f))
                        if (beside > 0.dp) LocationPane(
                            places, columns = 1,
                            Modifier.width(beside).fillMaxHeight().arrives(arrival, 28.dp * side).bottomInset().padding(top = 12.dp, bottom = 12.dp, end = 12.dp),
                        )
                    }
                }
                HomeLayout.LIST_BELOW -> Column(Modifier.fillMaxSize()) {
                    column(Modifier.weight(1f).fillMaxWidth())
                    LocationPane(
                        places, columns = 2,
                        Modifier.fillMaxWidth().weight(0.72f).bottomInset().padding(horizontal = 24.dp).padding(bottom = 20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun Modifier.bottomInset() = windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))

/** How it goes, the button, and the choices, from top to bottom. */
@Composable
private fun HomeColumn(
    bottomSpace: Dp,
    modifier: Modifier,
    head: (@Composable () -> Unit)?,
    status: @Composable () -> Unit,
    wave: @Composable () -> Unit,
    panel: @Composable ColumnScope.(Boolean) -> Unit,
) {
    BoxWithConstraints(modifier) {
        val under = bottomSpace + WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()
        val tight = maxHeight - under < 600.dp
        val tiny = maxHeight - under < 500.dp
        WaveBetween(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = maxHeight),
            least = if (tiny) 132.dp else if (tight) 168.dp else 210.dp, gap = if (tight) 8.dp else 16.dp,
            above = {
                if (head != null) head() else Spacer(Modifier.height(if (tight) 14.dp else 34.dp))
                if (!tight && head != null) Spacer(Modifier.height(10.dp))
                status()
            },
            wave = wave,
            below = {
                Column(
                    Modifier.widthIn(max = 500.dp).fillMaxWidth().padding(horizontal = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(if (tight) 10.dp else 14.dp),
                ) {
                    panel(tight)
                    Spacer(Modifier.height(under + if (bottomSpace > 0.dp) 0.dp else 14.dp))
                }
            },
        )
    }
}

/**
 * Three parts below each other. The words and the choices get what they need, the waves become as large as the rest
 * allows, and between them there is always a gap: nothing touches anything, in any window.
 */
@Composable
private fun WaveBetween(modifier: Modifier, least: Dp, gap: Dp, above: @Composable () -> Unit, wave: @Composable () -> Unit, below: @Composable () -> Unit) {
    Layout(
        contents = listOf(
            { Column(horizontalAlignment = Alignment.CenterHorizontally) { above() } }, wave, { Column(horizontalAlignment = Alignment.CenterHorizontally) { below() } },
        ),
        modifier = modifier,
    ) { (upper, middle, lower), room ->
        val loose = room.copy(minWidth = 0, minHeight = 0)
        val top = upper.first().measure(loose)
        val bottom = lower.first().measure(loose)
        val space = gap.roundToPx()
        val left = room.minHeight - top.height - bottom.height - space * 2
        val side = left.coerceAtMost(minOf((room.maxWidth * 0.94f).toInt(), WaveMost.roundToPx())).coerceAtLeast(least.roundToPx())
        val circle = middle.first().measure(Constraints.fixed(side, side))
        val height = maxOf(room.minHeight, top.height + bottom.height + side + space * 2)
        layout(room.maxWidth, height) {
            top.place((room.maxWidth - top.width) / 2, 0)
            bottom.place((room.maxWidth - bottom.width) / 2, height - bottom.height)
            circle.place((room.maxWidth - side) / 2, top.height + (height - top.height - bottom.height - side) / 2)
        }
    }
}

private val WaveMost = 400.dp

/** A phone lying on its side has width but no height. */
@Composable
private fun HomeHalves(status: @Composable () -> Unit, wave: @Composable () -> Unit, panel: @Composable ColumnScope.(Boolean) -> Unit) {
    Row(Modifier.fillMaxSize().bottomInset().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        BoxWithConstraints(Modifier.weight(0.9f).fillMaxHeight()) {
            WaveBetween(Modifier.fillMaxWidth().heightIn(min = maxHeight), least = 150.dp, gap = 8.dp, above = { Spacer(Modifier.height(14.dp)); status() }, wave = wave, below = { Spacer(Modifier.height(6.dp)) })
        }
        Column(
            Modifier.weight(1f).widthIn(max = 460.dp).verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) { panel(false) }
    }
}

@Composable
private fun HomeStatusBlock(state: ConnectionState, paused: Boolean, status: HomeStatus) {
    val tint by animateColorAsState(
        when {
            paused -> AmyraxColors.Disconnecting
            state == ConnectionState.CONNECTED -> AmyraxColors.Connected
            state == ConnectionState.ERROR -> AmyraxColors.Error
            else -> AmyraxColors.TextPrimary
        },
        tween(420), label = "home-status",
    )
    val since by ConnectionStateStore.connectedSince.collectAsStateWithLifecycle()
    val timed = state == ConnectionState.CONNECTED && since != null
    Column(Modifier.padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AnimatedContent(
            status.title to timed, transitionSpec = { fadeIn(tween(260, 80)).togetherWith(fadeOut(tween(120))) },
            contentAlignment = Alignment.Center, label = "home-title", modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        ) { (title, small) ->
            Text(
                title, color = tint, fontSize = if (small) 14.sp else 25.sp, lineHeight = if (small) 22.sp else 36.sp, fontWeight = if (small) FontWeight.SemiBold else FontWeight.ExtraBold,
                fontFamily = homeTitleFont(), maxLines = 1, textAlign = TextAlign.Center,
            )
        }
        AnimatedVisibility(timed, enter = AmyraxMotion.expandIn, exit = AmyraxMotion.collapseOut) { HomeTimer(since ?: 0L) }
        AnimatedContent(
            status.hint,
            transitionSpec = { (fadeIn(tween(260, 60)) + slideInVertically(tween(300, easing = AmyraxMotion.Enter)) { it / 3 }).togetherWith(fadeOut(tween(120))) },
            contentAlignment = Alignment.TopCenter, label = "home-hint",
        ) { shown ->
            Text(
                shown, color = AmyraxColors.TextSecondary, fontSize = 13.5.sp, lineHeight = 21.sp, textAlign = TextAlign.Center,
                fontFamily = homeLocalizedFont(), maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 340.dp),
            )
        }
    }
}

/** Counts only while the page is on the screen. */
@Composable
private fun HomeTimer(since: Long) {
    val persian = LocalHomePersian.current
    val size = if (LocalConfiguration.current.screenHeightDp < 700) 34 else 42
    val owner = LocalLifecycleOwner.current
    var now by remember { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
    LaunchedEffect(since, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = android.os.SystemClock.elapsedRealtime()
                delay(1_000L - (now - since).coerceAtLeast(0L) % 1_000L)
            }
        }
    }
    Text(
        ConnectedSession.text((now - since).coerceAtLeast(0L), persian), color = AmyraxColors.TextPrimary, fontSize = size.sp, lineHeight = (size + 8).sp,
        fontWeight = FontWeight.ExtraBold, letterSpacing = 0.sp, maxLines = 1, fontFamily = homeLocalizedFont(), style = NumberStyle,
    )
}

@Composable
private fun ColumnScope.HomePanel(
    state: ConnectionState,
    paused: Boolean,
    choice: SmartChoice,
    motion: Boolean,
    progress: HomeProgress,
    tight: Boolean,
    onGoal: (SmartGoal) -> Unit,
    onPause: () -> Unit,
) {
    val context = LocalContext.current
    val connected = state == ConnectionState.CONNECTED
    val trying = state == ConnectionState.CONNECTING
    AnimatedContent(
        targetState = when {
            connected -> 2
            trying -> 1
            else -> 0
        },
        transitionSpec = {
            (fadeIn(tween(320, 90)) + slideInVertically(spring(0.86f, Spring.StiffnessMediumLow)) { it / 6 }).togetherWith(fadeOut(tween(140)))
        },
        contentAlignment = Alignment.BottomCenter, label = "home-panel",
    ) { shown ->
        Column(verticalArrangement = Arrangement.spacedBy(if (tight) 10.dp else 14.dp)) {
            when (shown) {
                2 -> {
                    if (directExitMissed()) {
                        HomeNotice(
                            homeText("The chosen country did not answer; another one is in use.", "کشور انتخابی جواب نداد؛ فعلاً از کشور دیگری وصلی."),
                            homeText("Try again", "تلاش دوباره"), { VpnController.applyDirectExit(context) },
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { HomePauseButton(paused, onPause) }
                    HomeLivePanel(paused, motion, tight)
                }
                1 -> HomeJourney(progress.stage, motion)
                else -> if (choice.target !is SmartTarget.OwnConfig) HomeGoalRow(choice.goal, onGoal, motion)
            }
        }
    }
}

/** The person asked for a country and Direct came out somewhere else. */
@Composable
internal fun directExitMissed(): Boolean {
    val direct by DirectStatusStore.status.collectAsStateWithLifecycle()
    return rememberDisplayedEngineMode().isDirect && direct.missedExit != null && direct.pendingExit == null
}
