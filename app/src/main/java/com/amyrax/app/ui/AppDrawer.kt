package com.amyrax.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AltRoute
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amyrax.app.platform.PlatformFeatures
import com.amyrax.app.ui.theme.AmyraxColors

internal enum class DrawerDestination {
    HOME,
    CONFIGS,
    TOOLS,
    SNI_SCANNER,
    SNI_MAKER,
    ROUTE_SPEED_TEST,
    LIVE_LOGS,
    APP_BYPASS,
    BATTERY,
    SETTINGS,
    ADVANCED_SETTINGS,
    POW_SETTINGS,
    TOR_SETTINGS,
    DIRECT_SETTINGS,
    SUPPORT,
}

internal enum class DrawerLanguage {
    PERSIAN,
    ENGLISH,
}

/** One place of the app, as the tools page and the side bar show it. */
internal class AppPlace(
    val destination: DrawerDestination,
    val icon: ImageVector,
    val english: String,
    val persian: String,
    val englishDetail: String = "",
    val persianDetail: String = "",
)

private val Home = AppPlace(DrawerDestination.HOME, Icons.Outlined.Home, "Home", "خانه")
private val Configs = AppPlace(DrawerDestination.CONFIGS, Icons.Outlined.Dns, "My configs", "کانفیگ‌های من")
private val Settings = AppPlace(DrawerDestination.SETTINGS, Icons.Outlined.Settings, "Settings", "تنظیمات")

internal val ToolPlaces: List<AppPlace> = buildList {
    add(AppPlace(DrawerDestination.ROUTE_SPEED_TEST, Icons.Outlined.Speed, "Route speed test", "تست سرعت مسیر", "Which route is faster here", "کدوم مسیر اینجا سریع‌تره"))
    add(AppPlace(DrawerDestination.SNI_SCANNER, Icons.Outlined.Radar, "SNI scanner", "اسکنر SNI", "Finds names that still open", "اسم‌هایی که هنوز باز می‌شن"))
    add(AppPlace(DrawerDestination.SNI_MAKER, Icons.Outlined.AutoFixHigh, "Config maker", "ساخت کانفیگ", "Builds and tests configs", "کانفیگ می‌سازه و تست می‌کنه"))
    if (PlatformFeatures.PER_APP_ROUTING) {
        add(AppPlace(DrawerDestination.APP_BYPASS, Icons.Outlined.AltRoute, "App bypass", "عبور انتخابی برنامه‌ها", "Which apps skip the VPN", "کدوم برنامه‌ها از VPN رد نشن"))
    }
    if (PlatformFeatures.BATTERY_MANAGEMENT) {
        add(AppPlace(DrawerDestination.BATTERY, Icons.Outlined.BatteryChargingFull, "Battery", "مصرف باتری", "Longer life in the background", "عمر بیشتر در پس‌زمینه"))
    }
    add(AppPlace(DrawerDestination.LIVE_LOGS, Icons.Outlined.Terminal, "Logs", "لاگ‌ها", "What the app is doing", "برنامه داره چی کار می‌کنه"))
    add(AppPlace(DrawerDestination.SUPPORT, Icons.Outlined.SupportAgent, "Support", "پشتیبانی", "Telegram, help and updates", "تلگرام، راهنما و به‌روزرسانی"))
}

/** What the side bar of a big window lists. The tools are in it, so their own page is not. */
internal val SidePlaces: List<AppPlace> = listOf(Home, Configs) + ToolPlaces + Settings

/** The place in the bar that [page] belongs to. */
internal fun topPlaceOf(page: DrawerDestination, wide: Boolean): DrawerDestination = when {
    page == DrawerDestination.HOME || page == DrawerDestination.CONFIGS || page == DrawerDestination.SETTINGS || page == DrawerDestination.TOOLS -> page
    ToolPlaces.any { it.destination == page } -> if (wide) page else DrawerDestination.TOOLS
    else -> DrawerDestination.SETTINGS
}

/** Persian or English, with the same liquid mark as the tabs. */
@Composable
internal fun LanguageRow(selected: DrawerLanguage, onSelect: (DrawerLanguage) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val shape = RoundedCornerShape(16.dp)
    LiquidRow(
        count = 2, selected = selected.ordinal, onSelect = { onSelect(DrawerLanguage.entries[it]) }, enabled = enabled, corner = 13.dp,
        modifier = modifier.fillMaxWidth().height(46.dp).clip(shape).background(AmyraxColors.Fill),
    ) { index, on ->
        Text(
            if (index == DrawerLanguage.PERSIAN.ordinal) "فارسی" else "English", color = if (on) AmyraxColors.Accent else AmyraxColors.TextSecondary, fontSize = 13.5.sp,
            fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, fontFamily = if (index == DrawerLanguage.PERSIAN.ordinal) PersianFont else null, maxLines = 1,
        )
    }
}
