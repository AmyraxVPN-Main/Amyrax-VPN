package com.amyrax.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp

/**
 * When a window becomes so wide or so narrow that its parts stand elsewhere, they do not jump there: what stays moves
 * over from the middle and what is new comes in from its own side. From 0, the moment of the change, to 1.
 */
internal class Arrival(private val at: Animatable<Float, *>) {
    val share: Float get() = at.value
}

internal val LocalArrival = staticCompositionLocalOf { Arrival(Animatable(1f)) }

private const val ARRIVAL_MS = 380

@Composable
internal fun rememberArrival(frame: WindowFrame, motion: Boolean): Arrival {
    val seen = remember { arrayOfNulls<WindowFrame>(1) }
    val at = remember(frame) {
        val known = seen[0] != null
        seen[0] = frame
        Animatable(if (known && motion) 0f else 1f)
    }
    LaunchedEffect(at) { at.animateTo(1f, tween(ARRIVAL_MS, easing = AmyraxMotion.Enter)) }
    return remember(at) { Arrival(at) }
}

/** Comes in over [from], which is measured to the right. */
internal fun Modifier.arrives(arrival: Arrival, from: Dp, faint: Float = 0f): Modifier = graphicsLayer {
    val left = 1f - arrival.share
    alpha = 1f - left * (1f - faint)
    translationX = from.toPx() * left
}
