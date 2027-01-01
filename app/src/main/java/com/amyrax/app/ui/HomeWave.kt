package com.amyrax.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amyrax.app.core.ConnectionState
import com.amyrax.app.platform.PlatformFeatures
import com.amyrax.app.ui.theme.AmyraxColors
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay

private const val WAVES = 4
private const val WAVE_SECONDS = 4.2f
private const val BREATH_SECONDS = 5.5f
/** The quiet breath moves a quarter of a dp in the longer time: nothing on a computer, but a step on the fine screen of a phone. */
private val QUIET_FRAME_MS = if (PlatformFeatures.PHONE) 42L else 110L

/** The button and the three rings around it, as parts of the whole: always the same step from one to the next. */
private const val BUTTON = 0.43f
private val RingRadius = floatArrayOf(0.985f, 0.80f, 0.615f)
private val RingFill = floatArrayOf(0.075f, 0.10f, 0.14f)
private val RingRim = floatArrayOf(0.16f, 0.22f, 0.30f)

private enum class WaveFace { POWER, CANCEL, BUSY }

/**
 * The connect button in its waves: flat, clear rings with a fine edge, one step apart. At rest they breathe, while
 * connecting they travel outwards. All of it stays inside its own square, so it never lies under a word or a button.
 * Only the drawing runs on the clock: nothing is measured or composed again for a frame.
 */
@Composable
internal fun HomeWaveButton(
    state: ConnectionState,
    paused: Boolean,
    progress: Float,
    motion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val connecting = state == ConnectionState.CONNECTING
    val travelling = animateFloatAsState(if (connecting) 1f else 0f, tween(if (motion) 900 else 0), label = "wave-travel")
    val travel by travelling
    val moving by remember { derivedStateOf { travelling.value > 0.001f } }
    val clock = rememberWaveClock(running = motion, lively = connecting || moving)
    val top by animateColorAsState(waveColor(state, paused, end = false), tween(600), label = "wave-top")
    val bottom by animateColorAsState(waveColor(state, paused, end = true), tween(600), label = "wave-bottom")
    val relief = rememberRelief(AmyraxColors.IsLight)
    val ribbon = AmyraxColors.Ribbon
    val colors = remember { RingBlend(ringColors(ribbon, state, paused)) }
    val blend = remember { Animatable(1f) }
    LaunchedEffect(ribbon, state, paused) {
        if (!colors.aim(ringColors(ribbon, state, paused), blend.value)) return@LaunchedEffect
        blend.snapTo(0f)
        blend.animateTo(1f, tween(if (motion) 700 else 200))
    }
    // The ribbon: open as the power symbol, or a ring that grows with the progress.
    val open = remember { Animatable(if (connecting) 0f else 1f) }
    val filled = remember { Animatable(if (connecting) progress else 0f) }
    LaunchedEffect(connecting, motion) {
        when {
            !motion -> open.snapTo(if (connecting) 0f else 1f)
            connecting -> open.animateTo(0f, spring(dampingRatio = 0.9f, stiffness = 120f))
            else -> {
                if (state == ConnectionState.CONNECTED) {
                    filled.animateTo(1f, tween(360, easing = LinearOutSlowInEasing))
                    delay(260)
                }
                open.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 150f))
            }
        }
        if (!connecting) filled.snapTo(0f)
    }
    LaunchedEffect(connecting, progress) {
        // Never empty, so that the ribbon can be seen from the first moment.
        if (connecting) filled.animateTo(progress.coerceIn(0.03f, 1f), spring(Spring.DampingRatioNoBouncy, Spring.StiffnessVeryLow))
    }

    val burst = remember { Animatable(1f) }
    val shake = remember { Animatable(0f) }
    val before = remember { Box2(state) }
    LaunchedEffect(state) {
        val was = before.value
        before.value = state
        if (was != ConnectionState.CONNECTING) return@LaunchedEffect
        when (state) {
            ConnectionState.CONNECTED -> {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                if (motion) {
                    burst.snapTo(0f)
                    burst.animateTo(1f, tween(1_400, easing = LinearOutSlowInEasing))
                }
            }
            ConnectionState.ERROR -> if (motion) {
                for (to in floatArrayOf(-1f, 0.8f, -0.5f, 0.25f, 0f)) shake.animateTo(to, tween(70))
            }
            else -> Unit
        }
    }

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(
        if (pressed) 1f else 0f,
        spring(dampingRatio = 0.52f, stiffness = Spring.StiffnessMediumLow), label = "wave-press",
    )
    var touch by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(interaction) {
        interaction.interactions.collect { if (it is PressInteraction.Press) touch = it.pressPosition }
    }

    val face = when (state) {
        ConnectionState.CONNECTING -> WaveFace.CANCEL
        ConnectionState.DISCONNECTING -> WaveFace.BUSY
        else -> WaveFace.POWER
    }
    val label = when (state) {
        ConnectionState.DISCONNECTED -> homeText("Connect", "اتصال")
        ConnectionState.ERROR -> homeText("Try again", "تلاش دوباره")
        ConnectionState.CONNECTING -> homeText("Cancel", "لغو")
        ConnectionState.CONNECTED -> homeText("Disconnect", "قطع اتصال")
        ConnectionState.DISCONNECTING -> homeText("Disconnecting…", "در حال قطع…")
    }
    val light = AmyraxColors.IsLight

    BoxWithConstraints(
        modifier
            .aspectRatio(1f)
            .graphicsLayer { translationX = shake.value * 9.dp.toPx() }
            .drawBehind { drawWaves(clock.seconds, travel, press, burst.value, bottom, if (light) 1f else 1.25f) },
        contentAlignment = Alignment.Center,
    ) {
        val diameter = maxWidth * BUTTON
        Box(
            Modifier
                .size(diameter)
                // The button leans a little towards the finger.
                .graphicsLayer {
                    val scale = 1f - 0.055f * press
                    scaleX = scale
                    scaleY = scale
                    val lean = 5.dp.toPx() * press
                    translationX = (touch.x / size.width - 0.5f).coerceIn(-0.5f, 0.5f) * 2f * lean
                    translationY = (touch.y / size.height - 0.5f).coerceIn(-0.5f, 0.5f) * 2f * lean
                }
                .drawBehind {
                    drawOrb(
                        relief,
                        OrbLook(open.value.coerceIn(0f, 1.05f), filled.value, colors.at(blend.value), if (light) bottom else top, press, clock.seconds, travel),
                    )
                }
                .clip(CircleShape)
                .semantics { contentDescription = label }
                .homeRemoteConnect()
                .clickable(
                    interactionSource = interaction,
                    indication = androidx.compose.foundation.LocalIndication.current,
                    enabled = state != ConnectionState.DISCONNECTING,
                    role = Role.Button,
                ) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                face,
                transitionSpec = {
                    (fadeIn(tween(260, 90)) + scaleIn(tween(320, 60), 0.72f)).togetherWith(fadeOut(tween(130)) + scaleOut(tween(160), 0.8f))
                },
                contentAlignment = Alignment.Center,
                label = "wave-face",
            ) { shown ->
                if (shown == WaveFace.CANCEL) WaveCancel({ filled.value }, AmyraxColors.TextPrimary, diameter)
            }
        }
    }
}

private class Box2(var value: ConnectionState)

/** Goes from the present colours of the ribbon to the next ones, also when it is still on its way. */
private class RingBlend(private var to: RingColors) {
    private var from = to
    private var seen = to
    private var seenAt = 1f

    fun aim(next: RingColors, now: Float): Boolean {
        if (next.along == to.along) return false
        from = at(now)
        to = next
        seenAt = -1f
        return true
    }

    fun at(now: Float): RingColors {
        if (now != seenAt) {
            seen = from.toward(to, now)
            seenAt = now
        }
        return seen
    }
}

private fun waveColor(state: ConnectionState, paused: Boolean, end: Boolean): Color = when {
    state == ConnectionState.ERROR -> if (end) AmyraxColors.Error else AmyraxColors.Error
    state == ConnectionState.DISCONNECTING -> AmyraxColors.TextSecondary
    state == ConnectionState.CONNECTED && paused -> AmyraxColors.Disconnecting
    state == ConnectionState.CONNECTED -> if (end) AmyraxColors.ConnectedEnd else AmyraxColors.Connected
    AmyraxColors.IsLight -> if (end) AmyraxColors.Accent else AmyraxColors.AccentEnd
    else -> if (end) AmyraxColors.AccentEnd else AmyraxColors.Accent
}

@Composable
private fun WaveCancel(progress: () -> Float, ink: Color, diameter: Dp) {
    val percent by remember { derivedStateOf { (progress() * 100).roundToInt() } }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (percent < 1) {
            Icon(Icons.Rounded.Close, null, tint = ink, modifier = Modifier.size(diameter * 0.22f))
        } else {
            Text(
                homePercent(percent), color = ink, fontFamily = homeLocalizedFont(), fontSize = (diameter.value * 0.18f).sp, lineHeight = (diameter.value * 0.205f).sp,
                fontWeight = FontWeight.Bold, style = NumberStyle, maxLines = 1,
            )
        }
        Text(
            homeText("Cancel", "لغو"), color = ink.copy(alpha = 0.72f), fontSize = 11.5.sp, lineHeight = 16.sp,
            fontWeight = FontWeight.Medium, fontFamily = homeLocalizedFont(), maxLines = 1,
        )
    }
}

private fun DrawScope.drawWaves(seconds: Float, travel: Float, press: Float, burst: Float, color: Color, strength: Float) {
    val full = size.minDimension / 2f
    val edge = 1.dp.toPx()
    fun ring(radius: Float, fill: Float, rim: Float) {
        if (fill <= 0.002f) return
        drawCircle(color.copy(alpha = (fill * strength).coerceAtMost(1f)), radius)
        drawCircle(color.copy(alpha = (rim * strength).coerceAtMost(1f)), radius - edge / 2f, style = Stroke(edge))
    }
    if (travel < 0.999f) {
        for (n in RingRadius.indices) {
            val breath = (sin((seconds / BREATH_SECONDS + n * 0.12f) * 2f * PI.toFloat()) - 1f) / 2f
            val radius = full * (RingRadius[n] + 0.022f * breath - 0.012f * (3 - n) * press)
            ring(radius, RingFill[n] * (1f - travel), RingRim[n] * (1f - travel))
        }
    }
    if (travel > 0.001f) {
        for (wave in 0 until WAVES) {
            val at = (seconds / WAVE_SECONDS + wave.toFloat() / WAVES) % 1f
            val seen = travel * (1f - at) * (at * 8f).coerceAtMost(1f)
            ring(full * (BUTTON + (0.985f - BUTTON) * at), 0.17f * seen, 0.42f * seen)
        }
    }
    if (burst < 1f) {
        val gone = 1f - burst
        ring(full * (BUTTON + (0.985f - BUTTON) * burst), 0.34f * gone * gone, 0.7f * gone)
    }
}

/** Seconds that only pass while something should move. */
@Stable
internal class WaveClock {
    var seconds by mutableFloatStateOf(0f)
}

@Composable
internal fun rememberWaveClock(running: Boolean, lively: Boolean): WaveClock {
    val clock = remember { WaveClock() }
    val fast by rememberUpdatedState(lively)
    val glass by rememberUpdatedState(LocalGlass.current)
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        var last = 0L
        var dense = false
        val calm = CalmClock()
        fun step(now: Long) {
            clock.seconds = (clock.seconds + secondsBetween(last, now)) % 3_740f
            last = now
        }
        while (true) {
            if (fast) {
                withFrameNanos { now ->
                    if (dense) glass.saw((now - last) / 1_000_000f)
                    step(now)
                }
                dense = true
            } else {
                dense = false
                step(calm.next(QUIET_FRAME_MS))
            }
        }
    }
    return clock
}
