package com.amyrax.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import com.amyrax.app.platform.PlatformFeatures
import com.amyrax.app.vpn.TrafficStatsStore
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlinx.coroutines.delay

/**
 * One speed as a line that is always on its way. The newest end glides towards the present speed instead of jumping
 * there, and what it has drawn wanders off at one even pace. The scale is fixed, so nothing drawn is ever moved again.
 */
internal class SpeedTrail(private val seconds: Float = SECONDS) {
    private val marks = FloatArray((seconds / MARK_SECONDS).toInt() + 3)
    private var newest = 0
    private var sinceMark = 0f
    private var near = 0f

    /** Where the living end of the line is, 0 at rest and 1 at full speed. */
    var end = 0f
        private set

    fun advance(passed: Float, bytesPerSecond: Long) {
        // Small steps, so that a late picture lands where the line would have been anyway.
        var left = passed.coerceIn(0f, 2f)
        val aim = heightOf(bytesPerSecond)
        while (left > 0f) {
            val step = minOf(left, MARK_SECONDS - sinceMark, STEP_SECONDS)
            // Twice softened: a change sets in as gently as it ends, so the line has no corner where a new speed came.
            val share = 1f - exp(-step / if (aim > end) RISE_SECONDS else FALL_SECONDS)
            near += (aim - near) * share
            end += (near - end) * share
            sinceMark += step
            left -= step
            if (sinceMark >= MARK_SECONDS - 1e-4f) {
                sinceMark = 0f
                newest = (newest + 1) % marks.size
                marks[newest] = end
            }
        }
    }

    /** The height of the line at [along]: 0 is the oldest moment in view, 1 is now. */
    fun at(along: Float): Float {
        val age = (1f - along.coerceIn(0f, 1f)) * seconds
        if (age <= sinceMark) return mix(marks[newest], end, if (sinceMark <= 0f) 1f else 1f - age / sinceMark)
        val back = (age - sinceMark) / MARK_SECONDS
        val whole = back.toInt()
        return mix(mark(whole + 1), mark(whole), 1f - (back - whole))
    }

    private fun mark(back: Int): Float = marks[Math.floorMod(newest - back.coerceAtMost(marks.size - 2), marks.size)]

    private fun mix(from: Float, to: Float, share: Float): Float = from + (to - from) * share.coerceIn(0f, 1f)

    companion object {
        const val SECONDS = 20f
        private const val MARK_SECONDS = 0.2f
        private const val STEP_SECONDS = 0.02f
        private const val RISE_SECONDS = 0.6f
        private const val FALL_SECONDS = 1.0f
        private const val QUIET = 3_000f
        private const val FULL = 12f * 1024f * 1024f

        /** Each doubling is worth the same, from a trickle to about 100 Mbit. */
        fun heightOf(bytesPerSecond: Long): Float = (ln(1f + bytesPerSecond.coerceAtLeast(0L) / QUIET) / ln(1f + FULL / QUIET)).coerceIn(0f, 1f)
    }
}

/** Download in front, filled; upload behind it as a fine line. Both swell gently even when little passes. */
@Composable
internal fun SpeedWave(paused: Boolean, motion: Boolean, down: Color, up: Color, modifier: Modifier = Modifier) {
    val received = remember { SpeedTrail() }
    val sent = remember { SpeedTrail() }
    var time by remember { mutableFloatStateOf(0f) }
    val life = remember { floatArrayOf(if (paused) 0f else 1f) }
    val still by rememberUpdatedState(paused)
    // Beside the window somebody works in, it need not be as soft.
    val aside by rememberUpdatedState(!PlatformFeatures.PHONE && !LocalWindowInfo.current.isWindowFocused)
    LaunchedEffect(motion) {
        fun step(passed: Float) {
            val now = TrafficStatsStore.stats.value
            received.advance(passed, if (still) 0L else now.downloadBytesPerSecond)
            sent.advance(passed, if (still) 0L else now.uploadBytesPerSecond)
            life[0] += ((if (still) 0f else 1f) - life[0]) * (1f - exp(-passed / 0.8f))
            // Whole turns of every swell fit in, so it starts over without a seam.
            time = (time + passed) % SWELL_TURN_SECONDS
        }
        if (!motion) while (true) {
            step(1f)
            delay(1_000)
        }
        var last = 0L
        val calm = CalmClock()
        while (true) {
            if (aside) {
                val now = calm.next(ASIDE_FRAME_MS)
                step(secondsBetween(last, now))
                last = now
            } else withFrameNanos { now ->
                // Sixty pictures a second are as soft as it gets; faster screens need not work harder for it.
                if (last == 0L) last = now
                if (now - last >= 12_000_000L) {
                    step((now - last) / 1_000_000_000f)
                    last = now
                }
            }
        }
    }
    val line = remember { Path() }
    val area = remember { Path() }
    Canvas(modifier) {
        val at = time
        trail(sent, at, life[0] * 0.075f, lag = 2.4f, line)
        drawPath(line, up.copy(alpha = 0.55f), style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        trail(received, at, life[0] * 0.11f, lag = 0f, line)
        area.reset()
        area.addPath(line)
        area.lineTo(size.width, size.height)
        area.lineTo(0f, size.height)
        area.close()
        drawPath(area, Brush.verticalGradient(listOf(down.copy(alpha = 0.30f), down.copy(alpha = 0f))))
        drawPath(line, down.copy(alpha = 0.95f), style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

private const val ASIDE_FRAME_MS = 66L
private const val SWELL_TURN_SECONDS = 60f

/** Through the middle of each pair of points, which leaves no corner anywhere. */
private fun DrawScope.trail(trail: SpeedTrail, time: Float, swell: Float, lag: Float, into: Path) {
    val steps = (size.width / 7.dp.toPx()).toInt().coerceIn(16, 90)
    val foot = size.height - 5.dp.toPx()
    val reach = size.height - 10.dp.toPx()
    val turn = 2f * PI.toFloat()
    fun height(n: Int): Float {
        val along = n / steps.toFloat()
        val level = trail.at(along)
        // Two swells of different length wander the way the line does; together they never look like a pattern.
        val long = sin(turn * (along * 2.1f - time * 7f / SWELL_TURN_SECONDS) + lag)
        val short = sin(turn * (along * 4.6f - time * 17f / SWELL_TURN_SECONDS) + lag * 1.7f)
        val wave = swell * (1f - 0.45f * level) * (0.68f * long + 0.32f * short)
        return foot - reach * (0.10f + 0.84f * level + wave).coerceIn(0f, 1f)
    }
    val step = size.width / steps
    into.reset()
    var y = height(0)
    into.moveTo(0f, y)
    for (n in 1..steps) {
        val next = height(n)
        into.quadraticTo((n - 1) * step, y, (n - 0.5f) * step, (y + next) / 2f)
        y = next
    }
    into.lineTo(size.width, y)
}
