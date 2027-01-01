package com.amyrax.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amyrax.app.ads.AdPlace
import com.amyrax.app.ui.theme.AmyraxColors

/** Everything beside the connection itself, one tap away. */
@Composable
internal fun ToolsScreen(onOpen: (DrawerDestination) -> Unit) {
    PowDirectional {
        ToolPageScaffold(
            textStyle = homeLocalizedTextStyle().copy(textAlign = TextAlign.Start),
            header = {
                PageBar(homeText("Tools", "ابزارها"), homeText("Test, build and fine-tune", "تست، ساخت و تنظیم دقیق‌تر"), onNavigate = {})
            },
        ) {
            items(ToolPlaces.chunked(2), key = { it.first().destination }) { pair ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    // One that is left over takes the whole row, so that both sides stay even.
                    pair.forEach { place -> ToolCard(place, wide = pair.size == 1, { onOpen(place.destination) }, Modifier.weight(1f).fillMaxHeight()) }
                }
            }
            item(key = "ad") { AdSlot(AdPlace.TOOLS) }
        }
    }
}

@Composable
private fun ToolCard(place: AppPlace, wide: Boolean, onClick: () -> Unit, modifier: Modifier) {
    if (wide) {
        Row(
            modifier.panel().clickable(role = Role.Button, onClick = onClick).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            IconBadge(place.icon, size = 42.dp, shape = InnerShape)
            Column(Modifier.weight(1f)) { ToolWords(place) }
        }
        return
    }
    Column(
        modifier.heightIn(min = 130.dp).panel()
            .clickable(role = Role.Button, onClick = onClick).padding(16.dp),
    ) {
        IconBadge(place.icon, size = 42.dp, shape = InnerShape)
        Spacer(Modifier.height(12.dp).weight(1f))
        ToolWords(place)
    }
}

@Composable
private fun ToolWords(place: AppPlace) {
    Text(
        homeText(place.english, place.persian), color = AmyraxColors.TextPrimary, fontSize = 14.5.sp, lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
    )
    Text(
        homeText(place.englishDetail, place.persianDetail), color = AmyraxColors.TextSecondary, fontSize = 11.5.sp, lineHeight = 18.sp,
        maxLines = 2, overflow = TextOverflow.Ellipsis,
    )
}
