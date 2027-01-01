package com.amyrax.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amyrax.app.ads.AdPlace
import com.amyrax.app.ui.theme.AmyraxColors

/** The main places of a roomy window, always in view: a narrow bar, or with [wide] room the tools and their names too. */
@Composable
internal fun SideBar(
    current: DrawerDestination,
    onOpen: (DrawerDestination) -> Unit,
    wide: Boolean,
    motion: Boolean,
    modifier: Modifier = Modifier,
) = PowDirectional {
    Box(
        modifier.fillMaxHeight().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start))
            .padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
    ) {
        if (wide) FullBar(current, onOpen, motion) else NarrowBar(current, onOpen, motion)
    }
}

private val BarShape = RoundedCornerShape(26.dp)

@Composable
private fun NarrowBar(current: DrawerDestination, onOpen: (DrawerDestination) -> Unit, motion: Boolean) {
    BoxWithConstraints(Modifier.width(FrameBar.RAIL.space - 24.dp).fillMaxHeight().panel(BarShape), contentAlignment = Alignment.Center) {
        val step = minOf(64.dp, (maxHeight - 12.dp) / HomeTab.entries.size)
        if (maxHeight >= 440.dp) BrandMark(36.dp, Modifier.align(Alignment.TopCenter).padding(top = 18.dp))
        val chosen = topPlaceOf(current, wide = false)
        LiquidRow(
            count = HomeTab.entries.size,
            selected = HomeTab.entries.indexOfFirst { it.destination == chosen },
            onSelect = { onOpen(HomeTab.entries[it].destination) },
            motion = motion, corner = 20.dp, inset = 3.dp, vertical = true, heavy = true,
            modifier = Modifier.width(68.dp).height(step * HomeTab.entries.size),
        ) { index, selected -> TabFace(HomeTab.entries[index], selected) }
    }
}

@Composable
private fun FullBar(current: DrawerDestination, onOpen: (DrawerDestination) -> Unit, motion: Boolean) {
    val places = remember { SidePlaces }
    val chosen = topPlaceOf(current, wide = true)
    Column(Modifier.width(FrameBar.SIDEBAR.space - 24.dp).fillMaxHeight().panel(BarShape).padding(10.dp)) {
        BrandName(Modifier.padding(start = 8.dp, end = 8.dp, top = 10.dp, bottom = 18.dp))
        LiquidRow(
            count = places.size, selected = places.indexOfFirst { it.destination == chosen }, onSelect = { onOpen(places[it].destination) },
            motion = motion, corner = 14.dp, inset = 1.dp, vertical = true, heavy = true,
            modifier = Modifier.fillMaxWidth().height(46.dp * places.size),
        ) { index, selected ->
            val place = places[index]
            val ink = if (selected) AmyraxColors.Accent else AmyraxColors.TextSecondary
            Row(
                Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(place.icon, null, tint = ink, modifier = Modifier.size(20.dp))
                Text(
                    homeText(place.english, place.persian), color = if (selected) AmyraxColors.TextPrimary else AmyraxColors.TextSecondary,
                    fontSize = 14.sp, lineHeight = 22.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    fontFamily = homeLocalizedFont(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).padding(top = 10.dp), contentAlignment = Alignment.BottomCenter) {
            if (maxHeight >= 96.dp) AdSlot(AdPlace.HOME, shape = AdShape.STANDING, roomy = maxHeight >= 220.dp)
        }
    }
}
