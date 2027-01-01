package com.amyrax.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** True while a page is only built ahead of time. It must not start any work of its own then. */
internal val LocalWarming = staticCompositionLocalOf { false }

private var warmed = false

/**
 * The first visit to a page costs many times what a later one does, since its code and its texts are met for the first
 * time. So each page of the bar is built and measured once, out of sight, while the home page rests. [busy] is when
 * something else needs the time.
 */
@Composable
internal fun WarmPages(busy: Boolean, wide: (@Composable () -> Unit)?, page: @Composable (DrawerDestination) -> Unit) {
    var building by remember { mutableStateOf<DrawerDestination?>(null) }
    var widening by remember { mutableStateOf(false) }
    val widens by rememberUpdatedState(wide != null)
    val waits by rememberUpdatedState(busy)
    LaunchedEffect(Unit) {
        if (warmed) return@LaunchedEffect
        if (widens) {
            delay(500)
            snapshotFlow { waits }.first { !it }
            widening = true
            repeat(2) { withFrameNanos { } }
            widening = false
        }
        for (tab in listOf(HomeTab.CONFIGS, HomeTab.SETTINGS, HomeTab.TOOLS)) {
            delay(650)
            snapshotFlow { waits }.first { !it }
            building = tab.destination
            repeat(2) { withFrameNanos { } }
            building = null
        }
        warmed = true
    }
    if (building == null && !widening) return
    CompositionLocalProvider(LocalWarming provides true) {
        Box(Modifier.clearAndSetSemantics { }.layout { inside, room -> inside.measure(room); layout(0, 0) { } }) { building?.let { page(it) } ?: wide?.invoke() }
    }
}
