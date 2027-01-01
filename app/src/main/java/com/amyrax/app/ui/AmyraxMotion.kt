package com.amyrax.app.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.IntSize

internal object AmyraxMotion {
    const val QUICK_MS = 120

    const val STANDARD_MS = 220

    const val PAGE_MS = 280

    val Standard: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    val Enter: Easing = CubicBezierEasing(0f, 0f, 0f, 1f)

    val Exit: Easing = CubicBezierEasing(0.3f, 0f, 1f, 1f)

    fun <T> quick(): FiniteAnimationSpec<T> = tween(QUICK_MS, easing = Standard)

    fun <T> standard(): FiniteAnimationSpec<T> = tween(STANDARD_MS, easing = Standard)

    fun <T> page(): FiniteAnimationSpec<T> = tween(PAGE_MS, easing = Standard)

    val size: FiniteAnimationSpec<IntSize> =
        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)

    val expandIn: EnterTransition =
        expandVertically(tween(STANDARD_MS, easing = Standard), expandFrom = Alignment.Top) +
            fadeIn(tween(STANDARD_MS, easing = Enter))

    val collapseOut: ExitTransition =
        shrinkVertically(tween(STANDARD_MS, easing = Standard), shrinkTowards = Alignment.Top) +
            fadeOut(tween(QUICK_MS, easing = Exit))

    const val PAGE_SLIDE_DP = 20

    /** From one place of the bar to the next: there at once, with just enough of a fade not to flicker. */
    val placeEnter: EnterTransition = fadeIn(tween(90, easing = Enter), initialAlpha = 0.35f)
    val placeExit: ExitTransition = fadeOut(tween(1))

    fun pageEnter(offsetPx: Int): EnterTransition =
        fadeIn(tween(PAGE_MS - PAGE_LEAVES_MS, delayMillis = PAGE_LEAVES_MS, easing = Enter)) +
            slideInHorizontally(tween(PAGE_MS, easing = Enter)) { offsetPx }

    /** The old page is gone before the new one can be read, so that two pages never lie on each other. */
    private const val PAGE_LEAVES_MS = 70
    val pageExit: ExitTransition = fadeOut(tween(PAGE_LEAVES_MS, easing = Exit))

    val dialogIn: EnterTransition =
        fadeIn(tween(STANDARD_MS, easing = Enter)) +
            scaleIn(tween(PAGE_MS, easing = Enter), initialScale = 0.96f)

    val dialogOut: ExitTransition =
        fadeOut(tween(QUICK_MS, easing = Exit)) +
            scaleOut(tween(QUICK_MS, easing = Exit), targetScale = 0.98f)
}
