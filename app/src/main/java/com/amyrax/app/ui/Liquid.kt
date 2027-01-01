package com.amyrax.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.amyrax.app.ui.theme.AmyraxColors
import kotlin.math.abs
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The drop that marks the chosen place. It is one body on one spring: how far it is drawn out follows from how fast
 * it moves, so no part of it ever lags behind. Positions are counted in places, not pixels.
 */
@Stable
private class LiquidDrop(start: Int) {
    private val at = Animatable(start.toFloat())
    val place: Float get() = at.value
    val stretch: Float get() = (abs(at.velocity) * 0.030f).coerceAtMost(0.42f)

    suspend fun flowTo(place: Int, motion: Boolean) {
        if (motion) at.animateTo(place.toFloat(), spring(dampingRatio = 0.82f, stiffness = 520f)) else at.snapTo(place.toFloat())
    }

    suspend fun jumpTo(place: Int) {
        at.snapTo(place.toFloat())
    }

    suspend fun follow(place: Float) {
        at.animateTo(place, spring(dampingRatio = 0.95f, stiffness = 1_800f))
    }
}

/**
 * Places in a row, or in a column when [vertical], with a liquid mark. A tap puts the mark there at once. A drag
 * along them carries it, and then it flows and stretches like a drop. With [selected] below zero none of them is chosen and there is no mark. [heavy] is for places that lead to another page.
 * Everything that moves is read while drawing, so a change costs no layout and no recomposition per picture.
 */
@Composable
internal fun LiquidRow(
    count: Int,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    motion: Boolean = true,
    enabled: Boolean = true,
    corner: Dp = 18.dp,
    inset: Dp = 4.dp,
    vertical: Boolean = false,
    heavy: Boolean = false,
    drop: Brush = SolidDrop(),
    place: @Composable BoxScope.(index: Int, selected: Boolean) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val shown = selected.coerceAtMost(count - 1)
    val liquid = remember { LiquidDrop(shown.coerceAtLeast(0)) }
    val there by animateFloatAsState(if (shown < 0) 0f else 1f, tween(200), label = "liquid-there")
    var held by remember { mutableStateOf(false) }
    val grip by animateFloatAsState(if (held) 1f else 0f, spring(0.6f, Spring.StiffnessMediumLow), label = "liquid-grip")
    val choose by rememberUpdatedState(onSelect)
    // Where the finger said, before the page has followed.
    var aimed by remember { mutableIntStateOf(shown) }
    val real by rememberUpdatedState(shown)
    LaunchedEffect(shown) { aimed = shown }
    LaunchedEffect(aimed, held) { if (!held && aimed >= 0) liquid.flowTo(aimed, motion) }
    val tap: (Int) -> Unit = { index ->
        if (index != aimed) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        aimed = index
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            liquid.jumpTo(index)
            // The mark is on the screen before a page that takes long to build keeps everything waiting.
            if (heavy) repeat(2) { withFrameNanos { } }
            if (aimed == index) choose(index)
            // A choice that was not taken lets the mark return.
            delay(700)
            if (aimed == index) aimed = real
        }
    }
    val rim = Color.White.copy(alpha = if (AmyraxColors.IsLight) 0.55f else 0.20f)
    val touch = if (!enabled) Modifier else Modifier.pointerInput(count, rtl, vertical) {
        fun placeAt(change: PointerInputChange): Float {
            val along = (if (vertical) change.position.y / size.height else change.position.x / size.width).coerceIn(0f, 0.9999f)
            return (if (rtl && !vertical) 1f - along else along) * count - 0.5f
        }
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val drag = (
                if (vertical) awaitVerticalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                else awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                ) ?: return@awaitEachGesture
            held = true
            var at = placeAt(drag)
            var over = Math.round(at).coerceIn(0, count - 1)
            val move: (PointerInputChange) -> Unit = { change ->
                change.consume()
                at = placeAt(change).coerceIn(0f, count - 1f)
                val now = Math.round(at).coerceIn(0, count - 1)
                if (now != over) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                over = now
                scope.launch { liquid.follow(at) }
            }
            val finished = if (vertical) verticalDrag(drag.id, move) else horizontalDrag(drag.id, move)
            held = false
            if (finished) {
                aimed = over
                choose(over)
            }
        }
    }
    val frame = modifier
        .selectableGroup()
        .drawBehind {
            if (there > 0f) drawDrop(liquid.place, liquid.stretch, grip, count, rtl, vertical, there, inset.toPx(), corner.toPx(), drop, rim)
        }
        .then(touch)
    val item: @Composable (Int, Modifier) -> Unit = { index, room ->
        Box(
            room
                .clip(RoundedCornerShape(corner))
                .selectable(
                    selected = index == shown,
                    interactionSource = remember { MutableInteractionSource() },
                    // The mark itself answers the touch; a second shape under the finger would only disturb it.
                    indication = KeyboardRingOnly,
                    enabled = enabled,
                    role = Role.Tab,
                    onClick = { tap(index) },
                ),
            contentAlignment = Alignment.Center,
        ) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { place(index, index == aimed) } }
    }
    if (vertical) {
        Column(frame) { for (index in 0 until count) item(index, Modifier.weight(1f).fillMaxWidth()) }
    } else {
        Row(frame, verticalAlignment = Alignment.CenterVertically) { for (index in 0 until count) item(index, Modifier.weight(1f).fillMaxHeight()) }
    }
}

@Composable
internal fun SolidDrop(): Brush = Brush.verticalGradient(
    listOf(AmyraxColors.Accent.copy(alpha = if (AmyraxColors.IsLight) 0.14f else 0.24f), AmyraxColors.Accent.copy(alpha = if (AmyraxColors.IsLight) 0.10f else 0.15f)),
)

private fun DrawScope.drawDrop(
    at: Float,
    drawnOut: Float,
    grip: Float,
    count: Int,
    rtl: Boolean,
    vertical: Boolean,
    alpha: Float,
    inset: Float,
    corner: Float,
    paint: Brush,
    rim: Color,
) {
    val length = if (vertical) size.height else size.width
    val thickness = if (vertical) size.width else size.height
    val step = length / count
    val from = ((at - drawnOut / 2f) * step).coerceAtLeast(0f)
    val to = ((at + 1f + drawnOut / 2f) * step).coerceAtMost(length)
    // What it gains in length it loses in thickness, like a drop does.
    val thin = thickness * 0.14f * drawnOut - thickness * 0.04f * grip
    val grow = inset * 0.7f * grip
    val along = (if (rtl && !vertical) length - to else from) + inset - grow
    val long = (to - from - inset * 2 + grow * 2).coerceAtLeast(1f)
    val thick = (thickness - inset * 2 - thin * 2).coerceAtLeast(1f)
    val topLeft = if (vertical) Offset(inset + thin, along) else Offset(along, inset + thin)
    val area = if (vertical) Size(thick, long) else Size(long, thick)
    val round = CornerRadius(minOf(corner + thickness * 0.2f * drawnOut, area.minDimension / 2f))
    drawRoundRect(paint, topLeft, area, round, alpha = alpha)
    drawRoundRect(
        Brush.verticalGradient(listOf(rim, rim.copy(alpha = 0f)), topLeft.y, topLeft.y + area.height * 0.7f),
        topLeft + Offset(0.5f, 0.5f), Size(area.width - 1f, area.height - 1f), round, alpha = alpha, style = Stroke(1.dp.toPx()),
    )
}
