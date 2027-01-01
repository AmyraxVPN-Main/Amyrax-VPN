package com.amyrax.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amyrax.app.R
import com.amyrax.app.ui.theme.AmyraxColors

/** The logo as it stands on the present page. */
@Composable
internal fun BrandMark(size: Dp, modifier: Modifier = Modifier) {
    Image(
        painterResource(if (AmyraxColors.IsLight) R.drawable.amyrax_mark_light else R.drawable.amyrax_mark), contentDescription = null, modifier = modifier.size(size),
    )
}

/** The logo and the name, which read from left to right in every language. */
@Composable
internal fun BrandName(modifier: Modifier = Modifier) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            BrandMark(34.dp)
            Spacer(Modifier.size(9.dp))
            Text("Amyrax", color = AmyraxColors.TextPrimary, fontFamily = LatinFont, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp)
            Text(" VPN", color = AmyraxColors.TextSecondary, fontFamily = LatinFont, fontWeight = FontWeight.Medium, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-0.2).sp)
        }
    }
}

@Composable
internal fun HomeTopBar(onLogs: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(60.dp), verticalAlignment = Alignment.CenterVertically) {
        BrandName()
        Spacer(Modifier.weight(1f))
        RoundTool(Icons.Outlined.Terminal, homeText("Logs", "لاگ‌ها"), onLogs)
    }
}

/** A round button for an action beside a title. */
@Composable
internal fun RoundTool(
    icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    tint: Color = AmyraxColors.TextPrimary, enabled: Boolean = true, busy: Boolean = false,
) {
    Box(
        modifier.size(42.dp).panel(CircleShape).semantics { contentDescription = label }
            .clickable(enabled = enabled && !busy, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(19.dp), color = AmyraxColors.Accent, strokeWidth = 2.dp)
        else Icon(icon, null, tint = if (enabled) tint else AmyraxColors.TextSecondary.copy(alpha = 0.4f), modifier = Modifier.size(20.dp))
    }
}

/** The four main places of the app. */
internal enum class HomeTab(val destination: DrawerDestination, val english: String, val persian: String, val icon: ImageVector, val chosen: ImageVector) {
    HOME(DrawerDestination.HOME, "Home", "خانه", Icons.Outlined.Home, Icons.Rounded.Home),
    CONFIGS(DrawerDestination.CONFIGS, "Configs", "کانفیگ‌ها", Icons.Outlined.Dns, Icons.Rounded.Dns),
    TOOLS(DrawerDestination.TOOLS, "Tools", "ابزارها", Icons.Outlined.GridView, Icons.Rounded.GridView),
    SETTINGS(DrawerDestination.SETTINGS, "Settings", "تنظیمات", Icons.Outlined.Settings, Icons.Rounded.Settings),
}

internal val TabBarHeight = 66.dp
internal val TabBarMargin = 12.dp

/** Floats over the page as a sheet of liquid glass. */
@Composable
internal fun HomeTabBar(current: HomeTab, onTab: (HomeTab) -> Unit, backdrop: GlassBackdrop?, motion: Boolean, modifier: Modifier = Modifier) {
    val glass = LocalGlass.current
    PowDirectional {
    LiquidRow(
        count = HomeTab.entries.size,
        selected = current.ordinal,
        onSelect = { onTab(HomeTab.entries[it]) },
        motion = motion,
        corner = TabBarHeight / 2,
        inset = 5.dp,
        heavy = true,
        modifier = modifier.widthIn(max = 460.dp).fillMaxWidth().height(TabBarHeight).glassSheet(backdrop, glass.tier, TabBarHeight / 2),
    ) { index, selected ->
        TabFace(HomeTab.entries[index], selected)
    }
    }
}

/** The picture and the name of a place in the bar. */
@Composable
internal fun TabFace(tab: HomeTab, selected: Boolean) {
    val ink = if (selected) AmyraxColors.Accent else AmyraxColors.TextSecondary
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Icon(
            if (selected) tab.chosen else tab.icon, null, tint = ink,
            modifier = Modifier.size(23.dp),
        )
        Text(
            homeText(tab.english, tab.persian), color = ink, fontSize = 11.sp, lineHeight = 16.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, fontFamily = homeLocalizedFont(), maxLines = 1,
        )
    }
}
