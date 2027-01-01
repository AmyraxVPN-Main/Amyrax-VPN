package com.amyrax.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Where the main places of the app stand. */
internal enum class FrameBar(val space: Dp) {
    /** Floating at the bottom, under the thumb. */
    TABS(0.dp),

    /** A narrow bar at the side where reading begins. */
    RAIL(100.dp),

    /** The same bar with room for the tools and their names. */
    SIDEBAR(236.dp),
}

/** How the home page uses its room. */
internal enum class HomeLayout {
    /** All in one column, as on a phone. */
    COLUMN,

    /** Button on one side and choices on the other, for a phone lying on its side. */
    HALVES,

    /** The locations stay in view beside the button. */
    LIST_BESIDE,

    /** The locations stay in view under the button, for an upright tablet. */
    LIST_BELOW,
}

/** What follows from the size of the window. It changes only when the layout does, not with every pixel. */
internal data class WindowFrame(val bar: FrameBar, val home: HomeLayout, val low: Boolean) {
    /** Sheets become windows in the middle, and pages keep a readable width. */
    val roomy: Boolean get() = bar != FrameBar.TABS

    /** Room for two things beside each other on every page. */
    val wide: Boolean get() = bar == FrameBar.SIDEBAR

    companion object {
        /** A page wider than this is hard to read. */
        val PAGE_MAX = 680.dp

        /** The same for a page of a wide window, and for one that stands in two columns there. */
        val PAGE_WIDE = 800.dp
        val PAGE_PANES = 1120.dp

        fun of(width: Dp, height: Dp): WindowFrame {
            val low = height < 480.dp && width > height
            val bar = when {
                width >= 1200.dp && height >= 640.dp -> FrameBar.SIDEBAR
                width >= 600.dp || low -> FrameBar.RAIL
                else -> FrameBar.TABS
            }
            val page = width - bar.space
            val home = when {
                low -> HomeLayout.HALVES
                height >= 1000.dp && height > width && page >= 600.dp -> HomeLayout.LIST_BELOW
                page >= 740.dp -> HomeLayout.LIST_BESIDE
                else -> HomeLayout.COLUMN
            }
            return WindowFrame(bar, home, low)
        }
    }
}

internal val LocalFrame = compositionLocalOf { WindowFrame(FrameBar.TABS, HomeLayout.COLUMN, low = false) }

@Composable
internal fun rememberFrame(): WindowFrame {
    val window = LocalConfiguration.current
    return WindowFrame.of(window.screenWidthDp.dp, window.screenHeightDp.dp)
}

/** The space between a page and the edge of the window. */
internal val pageMargin: Dp
    @Composable get() = if (LocalFrame.current.roomy) 24.dp else 18.dp

/** The header and the body of a page share one column in the middle, so their edges meet at every width. With [panes] it may be wider. */
@Composable
internal fun PageColumn(
    modifier: Modifier = Modifier,
    panes: Boolean = false,
    header: @Composable () -> Unit,
    body: @Composable ColumnScope.() -> Unit,
) {
    val maxWidth = when {
        !LocalFrame.current.wide -> WindowFrame.PAGE_MAX
        panes -> WindowFrame.PAGE_PANES
        else -> WindowFrame.PAGE_WIDE
    }
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.fillMaxHeight().widthIn(max = maxWidth + pageMargin * 2).fillMaxWidth().padding(horizontal = pageMargin)) {
            Box(Modifier.fillMaxWidth().padding(top = if (LocalFrame.current.wide) 20.dp else 10.dp, bottom = 12.dp)) { header() }
            body()
        }
    }
}

/** What is chosen and what comes of it: below each other, and beside each other in a wide window. */
@Composable
internal fun ColumnScope.PagePanes(choices: @Composable ColumnScope.() -> Unit, results: @Composable ColumnScope.() -> Unit) {
    if (!LocalFrame.current.wide) {
        choices()
        results()
        return
    }
    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(Modifier.weight(0.42f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 16.dp), content = choices)
        Column(Modifier.weight(0.58f).fillMaxHeight(), content = results)
    }
}
