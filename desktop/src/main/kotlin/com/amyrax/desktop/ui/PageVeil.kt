package com.amyrax.desktop.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import com.amyrax.app.ui.theme.AmyraxColors
import kotlinx.coroutines.flow.first

private const val WIDER_THAN_ANY_SCREEN = 20_000f

/**
 * Hides the page while the window jumps to another size: arranging a page anew takes a moment, and the old picture would
 * lie in the corner until then. While [down], the page keeps its old size out of sight, so that the first picture in the
 * new size is only its plain ground and is there at once. The next one is the page.
 */
@OptIn(ExperimentalComposeUiApi::class)
internal class PageVeil {
    var down by mutableStateOf(false)

    private var before: Constraints? = null

    @Composable
    fun Over(page: @Composable () -> Unit) {
        val window = LocalWindowInfo.current
        val shown = remember(window) {
            object : WindowInfo by window {
                override val containerSize: IntSize
                    get() = before?.takeIf { down }?.let { IntSize(it.maxWidth, it.maxHeight) } ?: window.containerSize
            }
        }
        LaunchedEffect(down) {
            if (!down) return@LaunchedEffect
            val old = shown.containerSize
            snapshotFlow { window.containerSize }.first { it != old }
            repeat(2) { withFrameNanos { } }
            down = false
        }
        Box(
            Modifier
                .drawWithContent {
                    // A picture of the old size can still land in the larger window, and what it does not cover is white.
                    drawRect(AmyraxColors.Background, size = Size(WIDER_THAN_ANY_SCREEN, WIDER_THAN_ANY_SCREEN))
                    if (!down) drawContent()
                }
                .layout { inside, room ->
                    val placed = inside.measure(before?.takeIf { down } ?: room.also { before = it })
                    layout(room.maxWidth, room.maxHeight) { placed.place(0, 0) }
                },
            propagateMinConstraints = true,
        ) { CompositionLocalProvider(LocalWindowInfo provides shown, page) }
    }
}
