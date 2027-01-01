// Copyright (c) 2026 Amyrax VPN
// SPDX-License-Identifier: AGPL-3.0-only
// Third-party rights and attributions are preserved.

package com.amyrax.app.ui

import android.app.StatusBarManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.graphics.drawable.Icon
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AltRoute
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DashboardCustomize
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PublicOff
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VideocamOff
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amyrax.app.R
import com.amyrax.app.core.ConnectionState
import com.amyrax.app.core.ConnectionStateStore
import com.amyrax.app.core.VpnController
import com.amyrax.app.location.GpsSpoofRuntime
import com.amyrax.app.location.GpsSpoofStore
import com.amyrax.app.location.GpsSpoofTarget
import com.amyrax.app.logging.CrashReportStore
import com.amyrax.app.mci.DomesticDirect
import com.amyrax.app.mci.GeoAssets
import com.amyrax.app.platform.PlatformConnectionRows
import com.amyrax.app.platform.PlatformFeatures
import com.amyrax.app.settings.AdvancedSettingsStore
import com.amyrax.app.settings.CONNECTION_MODE_PROXY
import com.amyrax.app.settings.CONNECTION_MODE_TUNNEL
import com.amyrax.app.settings.DirectDomainWhitelist
import com.amyrax.app.settings.LanShareMode
import com.amyrax.app.settings.NetworkGuardSettings
import com.amyrax.app.settings.NetworkGuardStore
import com.amyrax.app.settings.TunBackend
import com.amyrax.app.settings.TunBackendStore
import com.amyrax.app.smart.SmartConnectStore
import com.amyrax.app.ui.theme.AmyraxColors
import com.amyrax.app.vpn.AutoConnectCoordinator
import com.amyrax.app.vpn.AutoConnectOrigin
import com.amyrax.app.vpn.ExitIpInfoRepository
import com.amyrax.app.vpn.LanSharePolicy
import com.amyrax.app.vpn.LanShareStatus
import com.amyrax.app.vpn.MonthlyTrafficStore
import com.amyrax.app.vpn.AmyraxQuickSettingsTileService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val SettingsGroupShape = RoundedCornerShape(20.dp)
private val SettingsGroupColor get() = AmyraxColors.SettingsSurface
private val SettingsRowTextInset = 62.dp
private val SettingsRowPressShape = RoundedCornerShape(12.dp)

private val LocalSettingsAdvancedStore = staticCompositionLocalOf<AdvancedSettingsStore?> { null }

@Composable
private fun settingsAdvancedStore(): AdvancedSettingsStore {
    val context = LocalContext.current
    return LocalSettingsAdvancedStore.current ?: remember(context) { AdvancedSettingsStore(context) }
}

@Composable
private fun settingsProxyMode(): Boolean {
    val state = settingsAdvancedStore().state.collectAsStateWithLifecycle()
    return remember(state) { derivedStateOf { state.value.connectionMode == CONNECTION_MODE_PROXY } }.value
}

@Composable
private fun <T> guardSetting(store: NetworkGuardStore, pick: (NetworkGuardSettings) -> T): T {
    val state = store.settings.collectAsStateWithLifecycle()
    return remember(state) { derivedStateOf { pick(state.value) } }.value
}

private enum class SettingsSection(val icon: ImageVector) {
    APPEARANCE(Icons.Outlined.Palette),
    CONNECTION(Icons.Outlined.VpnKey),
    PRIVACY(Icons.Outlined.Shield),
    ROUTES(Icons.Outlined.Hub),
    TOOLS(Icons.Outlined.Tune),
}

@Composable
internal fun SettingsScreen(
    onMenuClick: () -> Unit,
    language: DrawerLanguage,
    onLanguage: (DrawerLanguage) -> Unit,
    onAdvancedSettingsClick: () -> Unit,
    onPowSettingsClick: () -> Unit,
    onTorSettingsClick: () -> Unit,
    onDirectSettingsClick: () -> Unit = {},
) {
    var domainsOpen by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val end = if (LocalHomePersian.current) -1 else 1
    BackHandler(enabled = domainsOpen) { domainsOpen = false }
    val parked = LocalPageParked.current
    LaunchedEffect(parked) { if (parked) domainsOpen = false }

    AnimatedContent(
        targetState = domainsOpen,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            val direction = if (targetState) end else -end
            (slideInHorizontally(tween(265)) { direction * it / 6 } + fadeIn(tween(230)))
                .togetherWith(slideOutHorizontally(tween(210)) { -direction * it / 9 } + fadeOut(tween(165)))
        },
        label = "direct-domains-navigation",
    ) { showDomains ->
        if (showDomains) {
            DirectDomainsScreen(onBack = { domainsOpen = false })
        } else {
            GeneralSettingsContent(
                listState = listState,
                onMenuClick = onMenuClick,
                language = language,
                onLanguage = onLanguage,
                onAdvancedSettingsClick = onAdvancedSettingsClick,
                onPowSettingsClick = onPowSettingsClick,
                onTorSettingsClick = onTorSettingsClick,
                onDirectSettingsClick = onDirectSettingsClick,
                onDomainsClick = { domainsOpen = true },
            )
        }
    }
}

@Composable
private fun GeneralSettingsContent(
    listState: LazyListState,
    onMenuClick: () -> Unit,
    language: DrawerLanguage,
    onLanguage: (DrawerLanguage) -> Unit,
    onAdvancedSettingsClick: () -> Unit,
    onPowSettingsClick: () -> Unit,
    onTorSettingsClick: () -> Unit,
    onDirectSettingsClick: () -> Unit,
    onDomainsClick: () -> Unit,
) {
    val context = LocalContext.current
    val isPersian = LocalHomePersian.current
    val localizedTextStyle = homeLocalizedTextStyle().copy(textAlign = TextAlign.Start)
    val layoutDirection = if (isPersian) LayoutDirection.Rtl else LayoutDirection.Ltr
    val scope = rememberCoroutineScope()
    var tileNotice by remember { mutableStateOf<String?>(null) }
    val accent = AmyraxColors.Accent
    val tileAddedMessage = homeText("Tile added successfully", "دکمه به پنل اضافه شد")
    val tileAlreadyAddedMessage = homeText("Tile is already in Quick Settings", "این دکمه از قبل در تنظیمات سریع هست")
    val tileNotAddedMessage = homeText("Tile was not added", "دکمه اضافه نشد")
    val tileManualMessage = homeText(
        "Open Quick Settings edit mode and drag Amyrax VPN into the panel",
        "پنل تنظیمات سریع را باز کنید. در بخش ویرایش، دکمهٔ Amyrax VPN را به پنل بکشید.",
    )
    val tileErrorMessage = homeText("Could not request the tile", "درخواست افزودن دکمه انجام نشد")
    val diagnosticsOpen = remember { mutableStateOf(false) }
    val secretTaps = remember { mutableIntStateOf(0) }
    val lastSecretTapAt = remember { mutableLongStateOf(0L) }
    val advancedStore = remember(context) { AdvancedSettingsStore(context) }
    val scrolledSection = remember(listState) {
        derivedStateOf {
            settingsSectionIndex(
                firstVisibleItem = listState.firstVisibleItemIndex,
                canScrollBackward = listState.canScrollBackward,
                canScrollForward = listState.canScrollForward,
                sectionCount = SettingsSection.entries.size,
            )
        }
    }
    val tappedSection = remember { mutableStateOf<Int?>(null) }
    val tapSettledAt = remember { mutableStateOf<Int?>(null) }
    val tapCount = remember { intArrayOf(0) }
    val markedSection = remember(scrolledSection) {
        derivedStateOf {
            settingsMarkedSection(tappedSection.value, tapSettledAt.value, scrolledSection.value)
        }
    }
    LaunchedEffect(scrolledSection) {
        snapshotFlow { settingsTapIsOver(tappedSection.value, tapSettledAt.value, scrolledSection.value) }
            .collect { over ->
                if (over) {
                    tappedSection.value = null
                    tapSettledAt.value = null
                }
            }
    }
    val onSectionClick: (SettingsSection) -> Unit = remember(listState, scope, scrolledSection) {
        { section: SettingsSection ->
            val tap = ++tapCount[0]
            tappedSection.value = section.ordinal
            tapSettledAt.value = null
            scope.launch {
                try {
                    listState.animateScrollToItem(section.ordinal)
                } finally {
                    if (tapCount[0] == tap) tapSettledAt.value = scrolledSection.value
                }
            }
            Unit
        }
    }

    if (diagnosticsOpen.value) {
        RuntimeDiagnosticsScreen(onClose = { diagnosticsOpen.value = false })
        return
    }

    // In a wide window all of it is in view, in two columns and without the row to jump from one to the next.
    val wide = LocalFrame.current.wide
    val appearance: @Composable () -> Unit = {
        SettingsGroup(homeText("App appearance", "ظاهر برنامه")) {
            AppearanceRows(language, onLanguage)
        }
    }
    val connection: @Composable () -> Unit = {
        SettingsGroup(homeText("Connection and network", "اتصال و شبکه")) {
            ConnectionModeSettingsRow(showDivider = true)
            PlatformConnectionRows()
            if (PlatformFeatures.TUN_INTERFACE) TunBackendSettingsRow()
            AutoConnectSettingsRow(showDivider = true)
            LanShareSettingsRow(showDivider = true)
            if (PlatformFeatures.PACKET_FILTER) QuicBlockSettingsRow(showDivider = true)
            IranDirectSettingsRow(showDivider = true)
            ManualDirectDomainsSettingsRow(showDivider = true, onClick = onDomainsClick)
            TrafficUsageSettingsRow(showDivider = false)
        }
    }
    val privacy: @Composable () -> Unit = {
        SettingsGroup(homeText("Privacy and security", "امنیت و حریم خصوصی")) {
            KillSwitchSettingsRow(showDivider = true)
            if (PlatformFeatures.GPS_LOCATION) GpsSpoofSettingsRow(showDivider = true)
            DnsSinkholeSettingsRow(showDivider = PlatformFeatures.PACKET_FILTER)
            if (PlatformFeatures.PACKET_FILTER) WebRtcBlockSettingsRow(showDivider = true)
            if (PlatformFeatures.PACKET_FILTER) Ipv6BlockSettingsRow(showDivider = false)
        }
    }
    val routes: @Composable () -> Unit = {
        SettingsGroup(homeText("Routes · advanced", "مسیرها · پیشرفته")) {
            SettingsNavRow(
                icon = Icons.Outlined.Bolt,
                title = homeText("Direct", "Direct"),
                summary = homeText("DNS and connection options", "تنظیمات DNS و اتصال"),
                isPersian = isPersian,
                showDivider = true,
                onClick = onDirectSettingsClick,
            )
            SettingsNavRow(
                icon = Icons.Outlined.Hub,
                title = homeText("PoW", "PoW"),
                summary = homeText("Connection path and MASQUE", "مسیر اتصال و تنظیمات MASQUE"),
                isPersian = isPersian,
                showDivider = true,
                onClick = onPowSettingsClick,
            )
            SettingsNavRow(
                icon = Icons.Outlined.Tune,
                title = homeText("Xray", "Xray"),
                summary = homeText("DNS, TUN and transport options", "تنظیمات DNS، تونل و روش انتقال"),
                isPersian = isPersian,
                showDivider = true,
                onClick = onAdvancedSettingsClick,
            )
            SettingsNavRow(
                icon = Icons.Outlined.Shield,
                title = homeText("Tor", "Tor"),
                summary = homeText("Bridges and connection options", "پل‌ها و گزینه‌های اتصال"),
                isPersian = isPersian,
                showDivider = false,
                onClick = onTorSettingsClick,
            )
        }
    }
    val tools: @Composable () -> Unit = {
        SettingsGroup(homeText("Tools and maintenance", "ابزارها و نگهداری")) {
            Column(Modifier.fillMaxWidth().animateContentSize(AmyraxMotion.size)) {
                SettingsBackupRows(isPersian = isPersian)
            }
            CrashReportSettingsRow(showDivider = PlatformFeatures.HOME_SCREEN_EXTRAS)
            if (PlatformFeatures.HOME_SCREEN_EXTRAS) QuickSettingsTileRow(
                notice = tileNotice,
                onAdd = {
                    requestQuickSettingsTile(context) { result ->
                        tileNotice = when (result) {
                            TileRequestResult.ADDED -> tileAddedMessage
                            TileRequestResult.ALREADY_ADDED -> tileAlreadyAddedMessage
                            TileRequestResult.NOT_ADDED -> tileNotAddedMessage
                            TileRequestResult.ADD_MANUALLY -> tileManualMessage
                            TileRequestResult.ERROR -> tileErrorMessage
                        }
                    }
                },
            )
        }
    }
    CompositionLocalProvider(
        LocalLayoutDirection provides layoutDirection,
        LocalSettingsAdvancedStore provides advancedStore,
    ) {
        ToolPageScaffold(
            verticalSpacing = 22.dp,
            listState = listState,
            textStyle = localizedTextStyle,
            panes = true,
            header = {
                SettingsPageHeader(
                    onMenuClick = onMenuClick,
                    markedSection = markedSection,
                    onSectionClick = onSectionClick,
                )
            },
        ) {
            if (wide) item {
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(22.dp)) {
                        appearance()
                        privacy()
                        tools()
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(22.dp)) {
                        connection()
                        routes()
                    }
                }
            } else {
                item(key = SettingsSection.APPEARANCE) { appearance() }
                item(key = SettingsSection.CONNECTION) { connection() }
                item(key = SettingsSection.PRIVACY) { privacy() }
                item(key = SettingsSection.ROUTES) { routes() }
                item(key = SettingsSection.TOOLS) { tools() }
            }
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(168.dp)
                        .pointerInput(Unit) {
                            detectTapGestures {
                                val now = SystemClock.elapsedRealtime()
                                if (now - lastSecretTapAt.longValue < 500L) {
                                    secretTaps.intValue += 1
                                } else {
                                    secretTaps.intValue = 1
                                }
                                lastSecretTapAt.longValue = now
                                if (secretTaps.intValue >= 3) {
                                    secretTaps.intValue = 0
                                    diagnosticsOpen.value = true
                                }
                            }
                        },
                )
            }
        }
    }
}

@Composable
private fun SettingsPageHeader(
    onMenuClick: () -> Unit,
    markedSection: State<Int>,
    onSectionClick: (SettingsSection) -> Unit,
) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PageBar(homeText("Settings", "تنظیمات"), null, onMenuClick)
            if (!LocalFrame.current.wide) LiquidRow(
                count = SettingsSection.entries.size,
                selected = markedSection.value,
                onSelect = { onSectionClick(SettingsSection.entries[it]) },
                corner = 16.dp,
                modifier = Modifier.fillMaxWidth().height(56.dp).panel(),
            ) { index, chosen ->
                val section = SettingsSection.entries[index]
                val ink = if (chosen) AmyraxColors.Accent else AmyraxColors.TextSecondary
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Icon(section.icon, null, tint = ink, modifier = Modifier.size(19.dp))
                    Text(
                        when (section) {
                            SettingsSection.APPEARANCE -> homeText("Look", "ظاهر")
                            SettingsSection.CONNECTION -> homeText("Connection", "اتصال")
                            SettingsSection.PRIVACY -> homeText("Security", "امنیت")
                            SettingsSection.ROUTES -> homeText("Routes", "مسیرها")
                            SettingsSection.TOOLS -> homeText("Backup", "پشتیبان")
                        },
                        color = ink, fontSize = 11.sp, lineHeight = 16.sp,
                        fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium, maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun TunBackendSettingsRow() {
    val context = LocalContext.current
    val store = remember(context) { TunBackendStore(context) }
    var selected by remember(store) { mutableStateOf(store.selected()) }
    var open by remember { mutableStateOf(false) }
    val title = homeText("TUN engine", "موتور تونل (TUN)")
    val reconnect = homeText(
        "Reconnect the VPN to apply this change.",
        "برای اعمال تغییر، VPN را قطع و دوباره وصل کنید.",
    )
    val choices = listOf(
        PowMenuChoice(
            TunBackend.HEV.id,
            homeText("HEV (Default)", "HEV (پیش‌فرض)"),
            homeText("Uses the stable tunnel implementation.", "از پیاده‌سازی پایدار تونل استفاده می‌کند."),
        ),
        PowMenuChoice(
            TunBackend.ZEPTUN.id,
            homeText("Zeptun (Experimental)", "Zeptun (آزمایشی)"),
            homeText(
                "Uses Zeptun to process VPN traffic.",
                "ترافیک VPN را با Zeptun پردازش می‌کند.",
            ),
        ),
    )
    val current = choices.first { it.id == selected.id }
    SettingsNavRow(
        icon = Icons.Outlined.VpnKey,
        title = title,
        summary = current.title,
        isPersian = LocalHomePersian.current,
        showDivider = true,
        onClick = { open = true },
    )
    if (open) {
        PowChoiceSheet(
            title = title,
            choices = choices,
            selectedId = selected.id,
            accent = AmyraxColors.Accent,
            onSelect = { id ->
                val next = TunBackend.fromId(id)
                if (next != selected) {
                    store.select(next)
                    selected = next
                    val state = ConnectionStateStore.state.value
                    if (state == ConnectionState.CONNECTED || state == ConnectionState.CONNECTING) {
                        android.widget.Toast.makeText(context, reconnect, android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            },
            onDismiss = { open = false },
        )
    }
}

@Composable
private fun ConnectionModeSettingsRow(showDivider: Boolean) {
    val store = settingsAdvancedStore()
    val advanced by store.state.collectAsStateWithLifecycle()
    val proxy = advanced.connectionMode == CONNECTION_MODE_PROXY
    var open by remember { mutableStateOf(false) }
    val modes = listOf(
        PowMenuChoice(
            CONNECTION_MODE_TUNNEL,
            homeText("Tunnel (VPN)", "تونل (VPN)"),
            homeText("Routes device traffic through the VPN, subject to your app routing rules.",
                "ترافیک دستگاه طبق تنظیمات مسیریابی برنامه‌ها از VPN عبور می‌کند."),
        ),
        PowMenuChoice(
            CONNECTION_MODE_PROXY,
            homeText("Proxy only", "فقط پروکسی"),
            homeText("Apps that you configure to use the proxy connect through it.",
                "برنامه‌هایی که برای استفاده از پروکسی تنظیم کرده‌اید از آن عبور می‌کنند."),
        ),
    )
    val current = modes.firstOrNull { it.id == advanced.connectionMode } ?: modes.first()
    Column(modifier = Modifier.fillMaxWidth()) {
        SettingsNavRow(
            icon = Icons.Outlined.VpnKey,
            title = homeText("Connection mode", "حالت اتصال"),
            summary = if (proxy) {
                homeText("Proxy only, port ${advanced.socksPort}", "فقط پروکسی روی پورت ${advanced.socksPort}")
            } else {
                current.title
            },
            isPersian = LocalHomePersian.current,
            showDivider = false,
            onClick = { open = true },
        )
        AnimatedVisibility(visible = proxy, enter = AmyraxMotion.expandIn, exit = AmyraxMotion.collapseOut) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = SettingsRowTextInset, end = 14.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    homeLatinDigits(homeText(
                        "Set apps to 127.0.0.1 and this port. Applies to the next connection.",
                        "در برنامه‌ها، آدرس 127.0.0.1 و پورت زیر را وارد کنید. تغییر از اتصال بعدی اعمال می‌شود.",
                    )),
                    color = AmyraxColors.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                )
                SocksPortField(advanced.socksPort) { port ->
                    store.update { it.copy(socksPort = port) }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            homeText("UDP", "UDP"),
                            color = AmyraxColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            homeText("Needed for voice calls and games.", "برای تماس صوتی و بعضی بازی‌ها لازم است."),
                            color = AmyraxColors.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                    GlassSwitch(
                        checked = advanced.socksUdp,
                        onCheckedChange = { enabled -> store.update { it.copy(socksUdp = enabled) } },
                    )
                }
            }
        }
        if (showDivider) SettingsHairline()
    }
    if (open) {
        PowChoiceSheet(
            title = homeText("Connection mode", "حالت اتصال برنامه‌ها"),
            choices = modes,
            selectedId = current.id,
            accent = AmyraxColors.Accent,
            onSelect = { id ->
                if (id != advanced.connectionMode) store.update { it.copy(connectionMode = id) }
            },
            onDismiss = { open = false },
        )
    }
}

@Composable
private fun SocksPortField(value: Int, onValid: (Int) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    val valid = text.toIntOrNull()?.let { it in 1024..65535 } == true
    KitField(
        value = text,
        onValueChange = { raw ->
            text = raw.filter(Char::isDigit).take(5)
            text.toIntOrNull()?.takeIf { it in 1024..65535 && it != value }?.let(onValid)
        },
        modifier = Modifier.fillMaxWidth(),
        textStyle = LocalTextStyle.current.copy(
            textDirection = TextDirection.Ltr,
            textAlign = TextAlign.Left,
            fontFamily = LatinFont,
        ),
        label = { Text(homeText("SOCKS port", "پورت SOCKS"), fontSize = 11.sp) },
        singleLine = true,
        isError = !valid,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

@Composable
private fun KillSwitchSettingsRow(showDivider: Boolean) {
    val context = LocalContext.current
    val store = remember(context) { NetworkGuardStore.get(context) }
    val killSwitch = guardSetting(store) { it.killSwitch }
    val blocking by NetworkGuardStore.blocking.collectAsStateWithLifecycle()
    val connectionState = ConnectionStateStore.shown.collectAsStateWithLifecycle()
    val connected by remember(connectionState) {
        derivedStateOf { connectionState.value == ConnectionState.CONNECTED }
    }
    val proxyMode = settingsProxyMode()
    val onCheckedChange = remember(store, context) {
        { checked: Boolean ->
            store.setKillSwitch(checked)
            VpnController.applyNetworkGuard(context)
        }
    }
    val summary = when {
        proxyMode -> homeText("Tunnel mode only", "فقط حالت تونل")
        blocking -> homeText("Internet access blocked", "دسترسی به اینترنت مسدود است")
        killSwitch && connected ->
            homeText("Armed", "فعال")
        killSwitch -> homeText("On", "روشن")
        else -> homeText("Off", "خاموش")
    }
    SettingsToggleRow(
        icon = Icons.Outlined.Block,
        title = homeText("Kill switch", "کلید قطع اضطراری"),
        summary = summary,
        enabled = killSwitch,
        summaryColor = when {
            blocking -> AmyraxColors.Disconnecting
            killSwitch -> AmyraxColors.Connected
            else -> AmyraxColors.TextSecondary
        },
        help = homeText(
            "If the VPN drops, other apps stay offline until you reconnect or turn this off. Tunnel mode only.",
            "اگر VPN قطع شود، دسترسی برنامه‌ها به اینترنت بسته می‌شود. برای برقراری دسترسی، VPN را دوباره وصل کنید یا این گزینه را خاموش کنید. فقط در حالت تونل فعال است.",
        ),
        showDivider = showDivider,
        onCheckedChange = onCheckedChange,
    )
}

@Composable
private fun AutoConnectSettingsRow(showDivider: Boolean) {
    val context = LocalContext.current
    val store = remember(context) { NetworkGuardStore.get(context) }
    val autoConnect = guardSetting(store) { it.autoConnect }
    val onCheckedChange = remember(store, context) {
        { checked: Boolean ->
            store.setAutoConnect(checked)
            if (checked) {
                AutoConnectCoordinator.ensureWatching(context)
                AutoConnectCoordinator.tryStart(context, AutoConnectOrigin.SETTING)
            }
        }
    }
    SettingsToggleRow(
        icon = Icons.Outlined.Bolt,
        title = homeText("Auto connect", "اتصال خودکار"),
        summary = if (autoConnect) homeText("On", "روشن") else homeText("Off", "خاموش"),
        enabled = autoConnect,
        help = homeText(
            "Connects after reboot and when the app opens, if VPN permission is already granted.",
            "اگر مجوز VPN را داده باشید، پس از روشن شدن دستگاه یا باز کردن برنامه، اتصال به‌طور خودکار برقرار می‌شود.",
        ),
        showDivider = showDivider,
        onCheckedChange = onCheckedChange,
    )
}

@Composable
private fun LanShareSettingsRow(showDivider: Boolean) {
    val context = LocalContext.current
    val store = remember(context) { NetworkGuardStore.get(context) }
    val settings by store.settings.collectAsStateWithLifecycle()
    val connection by ConnectionStateStore.shown.collectAsStateWithLifecycle()
    val endpoint by LanShareStatus.endpoint.collectAsStateWithLifecycle()
    val port = settings.lanSharePort
    val currentEndpoint = endpoint.port == port && endpoint.mode == settings.lanShareMode
    val ip = endpoint.address?.takeIf {
        endpoint.listening && currentEndpoint && it.isNotBlank()
    }
    val unavailablePort = currentEndpoint && endpoint.detail == LanSharePolicy.PORT_UNAVAILABLE
    val ready = ip != null
    val summary = when {
        !settings.lanShare -> homeText("Off", "خاموش")
        connection != ConnectionState.CONNECTED -> homeText("Waiting for VPN", "در انتظار اتصال VPN")
        ready -> {
            val address = "$ip:$port"
            val label = if (settings.lanShareMode == LanShareMode.PLAYSTATION_5) "PS5 · $address" else address
            homeText(label, homeLtr(label))
        }
        unavailablePort -> homeText("Port unavailable", "پورت در دسترس نیست")
        currentEndpoint && endpoint.detail == "no lan" -> homeText("Needs Wi‑Fi", "وای‌فای لازم است")
        else -> homeText("Starting…", "در حال شروع…")
    }
    SettingsToggleRow(
        icon = Icons.Outlined.WifiTethering,
        title = homeText("Share VPN on local network", "اشتراک VPN در شبکهٔ محلی"),
        summary = summary,
        enabled = settings.lanShare,
        help = homeText(
            "Choose SOCKS5 for compatible devices, or PlayStation 5 for the console's HTTP proxy. Both devices must be on the same network. Trusted networks only, no password.",
            "برای دستگاه‌های سازگار، SOCKS5 را انتخاب کنید. کنسول PlayStation 5 از پروکسی HTTP استفاده می‌کند. چون این اتصال رمز ورود ندارد، هر دو دستگاه را به یک شبکهٔ مطمئن وصل کنید.",
        ),
        extra = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LanSharePortEditor(port) {
                    store.setLanSharePort(it)
                    if (store.snapshot().lanShare) VpnController.applyNetworkGuard(context)
                }
                if (settings.lanShare) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LanShareMode.entries.forEach { mode ->
                            val selected = settings.lanShareMode == mode
                            TextButton(
                                onClick = {
                                    if (store.snapshot().lanShareMode != mode) {
                                        store.setLanShareMode(mode)
                                        VpnController.applyNetworkGuard(context)
                                    }
                                },
                                modifier = Modifier.weight(1f)
                                    .semantics { this.selected = selected; role = Role.RadioButton }
                                    .background(if (selected) AmyraxColors.Connected.copy(alpha = 0.12f) else Color.Transparent, RoundedCornerShape(10.dp))
                                    .border(1.dp, if (selected) AmyraxColors.Connected else AmyraxColors.TextSecondary.copy(alpha = 0.3f), RoundedCornerShape(10.dp)),
                            ) {
                                Text(if (mode == LanShareMode.PLAYSTATION_5) "PlayStation 5" else "SOCKS5",
                                    color = if (selected) AmyraxColors.TextPrimary else AmyraxColors.TextSecondary, fontSize = 12.sp)
                            }
                        }
                    }
                    LanShareEndpointPanel(
                        ip = ip,
                        port = port,
                        connected = connection == ConnectionState.CONNECTED,
                        needsWifi = currentEndpoint && endpoint.detail == "no lan",
                        unavailablePort = unavailablePort,
                        mode = settings.lanShareMode,
                    )
                    if (settings.lanShareMode == LanShareMode.PLAYSTATION_5) {
                        Text(homeText(
                            "On PS5, go to Settings, Network, Settings, then Set Up Internet Connection. Select your network and open Advanced Settings. Set Proxy Server to Use and enter the address and port separately.",
                            "در PS5، از منوی Settings وارد Network شوید. در بخش Settings گزینهٔ Set Up Internet Connection را بزنید. شبکهٔ خود را انتخاب کنید و Advanced Settings را باز کنید. در Proxy Server گزینهٔ Use را بزنید و آدرس و پورت را جداگانه وارد کنید.",
                        ), color = AmyraxColors.TextSecondary, fontSize = 12.sp, lineHeight = 19.sp)
                        Text(homeText(
                            "HTTP/HTTPS proxy for compatible console services and downloads. UDP game traffic, voice chat and NAT are not tunneled by this mode.",
                            "این پروکسی برای دانلودها و سرویس‌های سازگار کنسول است. ترافیک UDP بازی، گفت‌وگوی صوتی و NAT از آن عبور نمی‌کنند.",
                        ), color = AmyraxColors.TextSecondary, fontSize = 12.sp, lineHeight = 19.sp)
                    }
                }
            }
        },
        autoExpand = settings.lanShare,
        showDivider = showDivider,
        onCheckedChange = { checked ->
            store.setLanShare(checked)
            VpnController.applyNetworkGuard(context)
        },
    )
}

@Composable
private fun LanSharePortEditor(port: Int, onSave: (Int) -> Unit) {
    var text by rememberSaveable(port) { mutableStateOf(port.toString()) }
    val nextPort = text.toIntOrNull()?.takeIf(LanSharePolicy::isValidPort)
    val canSave = nextPort != null && nextPort != port
    val focus = LocalFocusManager.current
    fun save() {
        if (canSave && nextPort != null) {
            onSave(nextPort)
            focus.clearFocus()
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        KitField(
            value = text,
            onValueChange = { text = it.filter(Char::isDigit) },
            modifier = Modifier.weight(1f),
            label = { Text(homeText("Sharing port", "پورت اشتراک")) },
            singleLine = true,
            isError = text.isNotEmpty() && nextPort == null,
            supportingText = if (text.isNotEmpty() && nextPort == null) {
                { Text(homeText("Enter a number from 1 to 65535.", "عددی از ۱ تا ۶۵۵۳۵ وارد کنید.")) }
            } else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { save() }),
        )
        TextButton(enabled = canSave, onClick = ::save) {
            Text(homeText("Save", "ذخیره"))
        }
    }
}

@Composable
private fun IranDirectSettingsRow(showDivider: Boolean) {
    val context = LocalContext.current
    val isPersian = LocalHomePersian.current
    val store = remember(context) { NetworkGuardStore.get(context) }
    val iranDirect = guardSetting(store) { it.iranDirect }
    val onCheckedChange = remember(store) { { checked: Boolean -> store.setIranDirect(checked) } }
    val scope = rememberCoroutineScope()
    var statusText by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    fun pick(en: String, fa: String) = if (isPersian) fa else en
    suspend fun refreshStatus() {
        val st = withContext(Dispatchers.IO) { runCatching { GeoAssets.status(context) }.getOrNull() }
        statusText = if (st == null) {
            pick("Not ready yet", "هنوز آماده نیست")
        } else {
            val day = runCatching {
                SimpleDateFormat("d MMM", if (isPersian) Locale("fa") else Locale.US)
                    .format(Date(st.updatedAtMs))
            }.getOrNull()
            when {
                st.tag.startsWith("latest@") && day != null ->
                    pick("Updated · $day", "به‌روز · $day")
                day != null ->
                    pick("Ready · $day", "آماده · $day")
                else ->
                    pick("Ready", "آماده")
            }
        }
    }
    LaunchedEffect(Unit) { refreshStatus() }
    SettingsToggleRow(
        icon = Icons.AutoMirrored.Outlined.AltRoute,
        title = homeText("Direct access to Iranian sites", "دسترسی مستقیم به سایت‌های ایرانی"),
        summary = if (iranDirect) homeText("On", "روشن") else homeText("Off", "خاموش"),
        enabled = iranDirect,
        help = homeText(
            "Traffic to Iranian sites uses your regular internet connection.",
            "ترافیک سایت‌های ایرانی از اتصال عادی اینترنت عبور می‌کند.",
        ),
        extra = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    statusText,
                    color = AmyraxColors.TextSecondary.copy(alpha = 0.9f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = {
                        if (busy) return@TextButton
                        busy = true
                        notice = null
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                runCatching {
                                    GeoAssets.updateFromNetwork(context)
                                    DomesticDirect.reloadFromFiles(context)
                                }
                            }
                            busy = false
                            result.onSuccess {
                                notice = pick("Updated", "به‌روز شد")
                                refreshStatus()
                            }.onFailure { err ->
                                notice = pick(
                                    "Failed",
                                    "ناموفق",
                                )
                            }
                        }
                    },
                    enabled = !busy,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) {
                    Icon(
                        Icons.Outlined.CloudDownload,
                        contentDescription = null,
                        tint = AmyraxColors.Connected,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (busy) {
                            homeText("Updating…", "در حال به‌روزرسانی…")
                        } else {
                            homeText("Update", "به‌روزرسانی")
                        },
                        color = AmyraxColors.Connected,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            notice?.let {
                Text(it, color = AmyraxColors.Connected, fontSize = 11.sp)
            }
        },
        showDivider = showDivider,
        onCheckedChange = onCheckedChange,
    )
}

@Composable
private fun ManualDirectDomainsSettingsRow(showDivider: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { DirectDomainWhitelist.get(context) }
    val domains by store.domains.collectAsStateWithLifecycle()
    val isPersian = LocalHomePersian.current
    val count = directDomainsCount(domains.size)
    SettingsNavRow(
        icon = Icons.Outlined.Link,
        title = homeText("My direct domains", "دامنه‌های مستقیم من"),
        summary = if (isPersian) settingsPersianDigits(count) else count,
        isPersian = isPersian,
        showDivider = showDivider,
        onClick = onClick,
    )
}

@Composable
private fun QuicBlockSettingsRow(showDivider: Boolean) {
    val context = LocalContext.current
    val store = remember(context) { NetworkGuardStore.get(context) }
    val quicBlock = guardSetting(store) { it.quicBlock }
    val proxyMode = settingsProxyMode()
    val onCheckedChange = remember(store, context) {
        { checked: Boolean ->
            store.setQuicBlock(checked)
            VpnController.applyNetworkGuard(context)
        }
    }
    val summary = when {
        proxyMode -> homeText("Tunnel mode only", "فقط حالت تونل")
        quicBlock -> homeText("On", "روشن")
        else -> homeText("Off", "خاموش")
    }
    SettingsToggleRow(
        icon = Icons.Outlined.Speed,
        title = homeText("Block QUIC", "مسدود کردن QUIC"),
        summary = summary,
        enabled = quicBlock,
        help = homeText(
            "Blocks UDP 443 so apps like YouTube, Instagram, and browsers fall back to TCP. That often fixes slow or stuck video loading.",
            "ترافیک UDP روی پورت 443 مسدود می‌شود تا برنامه‌های سازگار به TCP برگردند. این گزینه ممکن است به رفع مشکل بارگذاری ویدیو کمک کند.",
        ),
        showDivider = showDivider,
        onCheckedChange = onCheckedChange,
    )
}

@Composable
private fun TrafficUsageSettingsRow(showDivider: Boolean) {
    val context = LocalContext.current
    val monthly by remember(context) { MonthlyTrafficStore.get(context) }.usage.collectAsStateWithLifecycle()
    val monthTotal = monthlyTrafficLabel(monthly.totalBytes)
    SettingsToggleRow(
        icon = Icons.Outlined.Schedule,
        title = homeText("Traffic usage", "مصرف ترافیک"),
        summary = homeText("$monthTotal this month", "مصرف این ماه ${homeLtr(monthTotal)}"),
        softSummary = false,
        enabled = false,
        help = homeText(
            "VPN traffic on this phone. Session resets when you disconnect.",
            "مصرف VPN همین دستگاه. شمارندهٔ هر اتصال با قطع VPN بازنشانی می‌شود.",
        ),
        extra = { TrafficUsagePanels() },
        showDivider = showDivider,
        onCheckedChange = null,
    )
}

@Composable
private fun DnsSinkholeSettingsRow(showDivider: Boolean) {
    val context = LocalContext.current
    val store = remember(context) { NetworkGuardStore.get(context) }
    val dnsSinkhole = guardSetting(store) { it.dnsSinkhole }
    val proxyMode = settingsProxyMode()
    val onCheckedChange = remember(store, context) {
        { checked: Boolean ->
            store.setDnsSinkhole(checked)
            VpnController.applyNetworkGuard(context)
        }
    }
    val summary = when {
        proxyMode -> homeText("Tunnel mode only", "فقط حالت تونل")
        dnsSinkhole -> homeText("On", "روشن")
        else -> homeText("Off", "خاموش")
    }
    SettingsToggleRow(
        icon = Icons.Outlined.Dns,
        title = homeText("Block Trackers & Ads", "مسدودسازی ردیاب و تبلیغات"),
        summary = summary,
        enabled = dnsSinkhole,
        help = homeText(
            "DNS Sinkhole. Locally blocks known tracker domains to improve speed and privacy.",
            "درخواست‌های DNS برای دامنه‌های شناخته‌شدهٔ تبلیغاتی و ردیاب‌ها روی دستگاه مسدود می‌شوند.",
        ),
        showDivider = showDivider,
        onCheckedChange = onCheckedChange,
    )
}

@Composable
private fun WebRtcBlockSettingsRow(showDivider: Boolean) {
    val context = LocalContext.current
    val store = remember(context) { NetworkGuardStore.get(context) }
    val webRtcBlock = guardSetting(store) { it.webRtcBlock }
    val proxyMode = settingsProxyMode()
    val onCheckedChange = remember(store, context) {
        { checked: Boolean ->
            store.setWebRtcBlock(checked)
            VpnController.applyNetworkGuard(context)
        }
    }
    val summary = when {
        proxyMode -> homeText("Tunnel mode only", "فقط حالت تونل")
        webRtcBlock -> homeText("On", "روشن")
        else -> homeText("Off", "خاموش")
    }
    SettingsToggleRow(
        icon = Icons.Outlined.VideocamOff,
        title = homeText("Prevent WebRTC IP Leak", "جلوگیری از نشت IP در WebRTC"),
        summary = summary,
        enabled = webRtcBlock,
        help = homeText(
            "Drops STUN/TURN packets so WebRTC cannot leak your real IP. May break in-browser voice/video calls such as Google Meet.",
            "با مسدود کردن بسته‌های STUN و TURN از افشای آدرس IP در WebRTC جلوگیری می‌کند. ممکن است تماس‌های تحت وب، مثل Google Meet، دچار اختلال شوند.",
        ),
        showDivider = showDivider,
        onCheckedChange = onCheckedChange,
    )
}

@Composable
private fun Ipv6BlockSettingsRow(showDivider: Boolean) {
    val context = LocalContext.current
    val store = remember(context) { NetworkGuardStore.get(context) }
    val ipv6Block = guardSetting(store) { it.ipv6Block }
    val proxyMode = settingsProxyMode()
    val onCheckedChange = remember(store, context) {
        { checked: Boolean ->
            store.setIpv6Block(checked)
            VpnController.applyNetworkGuard(context)
        }
    }
    val summary = when {
        proxyMode -> homeText("Tunnel mode only", "فقط حالت تونل")
        ipv6Block -> homeText("On", "روشن")
        else -> homeText("Off", "خاموش")
    }
    SettingsToggleRow(
        icon = Icons.Outlined.PublicOff,
        title = homeText("Prevent IPv6 Leak", "جلوگیری از نشت IPv6"),
        summary = summary,
        enabled = ipv6Block,
        help = homeText(
            "Drops all IPv6 on the tunnel so your real IPv6 address cannot leak.",
            "ترافیک IPv6 در تونل مسدود می‌شود تا آدرس واقعی IPv6 دستگاه فاش نشود.",
        ),
        showDivider = showDivider,
        onCheckedChange = onCheckedChange,
    )
}

@Composable
private fun GpsSpoofSettingsRow(showDivider: Boolean) {
    val context = LocalContext.current
    val isPersian = LocalHomePersian.current
    val store = remember(context) { GpsSpoofStore.get(context) }
    val enabled by store.enabled.collectAsStateWithLifecycle()
    val connection by ConnectionStateStore.shown.collectAsStateWithLifecycle()
    val choice by remember(context) { SmartConnectStore.get(context) }.choice.collectAsStateWithLifecycle()
    val exitState by remember(context) { ExitIpInfoRepository.get(context) }.state.collectAsStateWithLifecycle()
    val chosenCountry by produceState<String?>(initialValue = null, choice, connection) {
        value = withContext(Dispatchers.IO) { runCatching { GpsSpoofTarget.chosen(context, choice.target) }.getOrNull() }
    }
    val countryCode = GpsSpoofTarget.countryCode(chosenCountry, exitState.info?.countryCode)
    val countryName = GpsSpoofTarget.displayName(countryCode, isPersian)
    val lifecycleOwner = LocalLifecycleOwner.current
    var mockAllowed by remember { mutableStateOf(GpsSpoofRuntime.isMockLocationAllowed(context)) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                mockAllowed = GpsSpoofRuntime.isMockLocationAllowed(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val needsSetup = enabled && !mockAllowed
    val summary = when {
        !enabled -> homeText("Off", "خاموش")
        needsSetup -> homeText("Needs setup", "نیاز به تنظیم")
        connection != ConnectionState.CONNECTED -> homeText("Waiting for VPN", "در انتظار اتصال VPN")
        countryName.isNotBlank() -> homeText(countryName, countryName)
        else -> homeText("Waiting for location", "در انتظار موقعیت خروجی")
    }
    SettingsToggleRow(
        icon = Icons.Outlined.MyLocation,
        title = homeText("GPS location", "موقعیت GPS"),
        summary = summary,
        enabled = enabled,
        summaryColor = when {
            needsSetup -> AmyraxColors.Disconnecting
            enabled && connection == ConnectionState.CONNECTED && mockAllowed && countryCode != null ->
                AmyraxColors.Connected
            enabled -> AmyraxColors.TextSecondary
            else -> AmyraxColors.TextSecondary
        },
        help = homeText(
            "Apps see the selected country, not your real location.",
            "موقعیت GPS که به برنامه‌ها گزارش می‌شود بر اساس کشور خروجی VPN تنظیم می‌شود.",
        ),
        extra = if (needsSetup) {
            {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(AmyraxColors.Disconnecting.copy(alpha = 0.10f))
                        .clickable { GpsSpoofRuntime.openDeveloperSettings(context) }
                        .defaultMinSize(minHeight = 48.dp)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Outlined.WarningAmber,
                        contentDescription = null,
                        tint = AmyraxColors.Disconnecting,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        homeText("Select the mock location app", "انتخاب برنامهٔ موقعیت مکانی آزمایشی"),
                        color = AmyraxColors.TextPrimary,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        } else null,
        autoExpand = needsSetup,
        showDivider = showDivider,
        onCheckedChange = { store.setEnabled(it) },
    )
}

@Composable
private fun LanShareEndpointPanel(
    ip: String?,
    port: Int,
    connected: Boolean,
    needsWifi: Boolean,
    unavailablePort: Boolean,
    mode: LanShareMode,
) {
    val context = LocalContext.current
    var copied by remember(ip, port, mode) { mutableStateOf(false) }
    val ready = !ip.isNullOrBlank()
    val copyValue = if (!ready) null else if (mode == LanShareMode.PLAYSTATION_5) ip else "$ip:$port"
    val ipText = ip ?: when {
        !connected -> homeText("Connect VPN first", "ابتدا VPN را وصل کنید")
        needsWifi -> homeText("Needs Wi‑Fi", "وای‌فای لازم است")
        unavailablePort -> homeText("Choose another port", "پورت دیگری انتخاب کنید")
        else -> homeText("Waiting…", "منتظر…")
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        LanShareValueRow(homeText("Type", "نوع"), mode.proxyType, ready = true)
        LanShareValueRow(homeText("IP", "آی‌پی"), ipText, ready = ready)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(AmyraxColors.Fill)
                .clickable(enabled = copyValue != null) {
                    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                        as android.content.ClipboardManager
                    clipboard.setPrimaryClip(
                        android.content.ClipData.newPlainText("Amyrax VPN ${mode.proxyType}", copyValue),
                    )
                    copied = true
                }
                .defaultMinSize(minHeight = 48.dp)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                Icons.Outlined.ContentCopy,
                contentDescription = null,
                tint = if (ready) AmyraxColors.Connected else AmyraxColors.TextSecondary,
                modifier = Modifier.size(16.dp),
            )
            Text(
                when {
                    !ready -> homeText("IP appears after connecting", "آدرس IP پس از اتصال نمایش داده می‌شود")
                    copied -> homeText("Copied to clipboard", "در حافظهٔ موقت کپی شد")
                    mode == LanShareMode.PLAYSTATION_5 -> homeText("Copy IP address", "کپی آدرس IP")
                    else -> homeText("Copy address and port", "کپی آدرس و پورت")
                },
                color = AmyraxColors.TextPrimary,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun LanShareValueRow(
    caption: String,
    value: String,
    ready: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            caption,
            color = AmyraxColors.TextSecondary,
            fontSize = 12.sp,
            modifier = Modifier.width(52.dp),
        )
        Text(
            value,
            color = if (ready) AmyraxColors.TextPrimary else AmyraxColors.TextSecondary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = if (ready) FontFamily.Monospace else homeLocalizedFont(),
            textAlign = TextAlign.Start,
            style = if (ready) LocalTextStyle.current.copy(textDirection = TextDirection.Ltr) else LocalTextStyle.current,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            title,
            color = AmyraxColors.TextSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 20.sp,
            modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 7.dp).semantics { heading() },
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(SettingsGroupShape)
                .background(SettingsGroupColor)
                .border(1.dp, AmyraxColors.CardBorder, SettingsGroupShape),
            content = content,
        )
    }
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    summary: String,
    enabled: Boolean,
    help: String,
    showDivider: Boolean,
    extra: (@Composable () -> Unit)? = null,
    autoExpand: Boolean = false,
    summaryColor: Color? = null,
    softSummary: Boolean = true,
    onCheckedChange: ((Boolean) -> Unit)? = null,
) {
    var expanded by rememberSaveable { mutableStateOf(autoExpand) }
    LaunchedEffect(autoExpand) {
        if (autoExpand) expanded = true
    }
    val statusColor = animateColorAsState(
        targetValue = summaryColor ?: if (enabled) AmyraxColors.Accent else AmyraxColors.TextSecondary,
        animationSpec = AmyraxMotion.quick(),
        label = "settings-status-colour",
    )
    // One arrow that turns in the time the row needs to open.
    val arrowTurn = animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = AmyraxMotion.standard(),
        label = "settings-arrow",
    )
    val detailsAction = if (expanded) homeText("Hide details", "بستن توضیحات") else homeText("Show details", "نمایش توضیحات")
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 10.dp, top = 3.dp, bottom = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(SettingsRowPressShape)
                    .clickable(role = Role.Button, onClickLabel = detailsAction) { expanded = !expanded }
                    .defaultMinSize(minHeight = 60.dp)
                    .padding(start = 8.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SettingsRowIcon(icon, enabled)
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        color = AmyraxColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 22.sp,
                    )
                    if (softSummary) {
                        Crossfade(
                            targetState = summary,
                            animationSpec = AmyraxMotion.quick(),
                            label = "settings-status",
                        ) { text ->
                            SettingsStatusLine(text, statusColor)
                        }
                    } else {
                        SettingsStatusLine(summary, statusColor)
                    }
                }
                Spacer(Modifier.size(4.dp))
                Box(
                    modifier = Modifier.size(22.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.ExpandMore,
                        contentDescription = null,
                        tint = AmyraxColors.TextSecondary.copy(alpha = 0.72f),
                        modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = arrowTurn.value },
                    )
                }
            }
            if (onCheckedChange != null) {
                GlassSwitch(
                    checked = enabled,
                    onCheckedChange = onCheckedChange,
                    modifier = Modifier.semantics { contentDescription = title },
                )
            }
        }
        AnimatedVisibility(visible = expanded, enter = AmyraxMotion.expandIn, exit = AmyraxMotion.collapseOut) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(AmyraxMotion.size)
                    .padding(start = SettingsRowTextInset, end = 14.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    homeLatinDigits(help),
                    color = AmyraxColors.TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 21.sp,
                    modifier = Modifier.fillMaxWidth(),
                )
                extra?.invoke()
            }
        }
        if (showDivider) SettingsHairline()
    }
}

@Composable
private fun SettingsStatusLine(text: String, color: State<Color>) {
    Text(
        homeLatinDigits(text),
        color = color.value,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
internal fun SettingsNavRow(
    icon: ImageVector,
    title: String,
    summary: String,
    isPersian: Boolean,
    showDivider: Boolean,
    actionIcon: ImageVector = if (isPersian) Icons.Outlined.ChevronLeft else Icons.Outlined.ChevronRight,
    onClick: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 3.dp)
                .clip(SettingsRowPressShape)
                .clickable(role = Role.Button, onClick = onClick)
                .defaultMinSize(minHeight = 60.dp)
                .padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SettingsRowIcon(icon, enabled = false)
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    color = AmyraxColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 22.sp,
                )
                Text(
                    homeLatinDigits(summary),
                    color = AmyraxColors.TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
            }
            Icon(
                actionIcon,
                contentDescription = null,
                tint = AmyraxColors.TextSecondary.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp),
            )
        }
        if (showDivider) SettingsHairline()
    }
}

@Composable
private fun CrashReportSettingsRow(showDivider: Boolean) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var copied by remember { mutableStateOf(false) }
    var hasReport by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(context) {
        hasReport = withContext(Dispatchers.IO) { CrashReportStore.hasReport(context) }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                scope.launch {
                    hasReport = withContext(Dispatchers.IO) { CrashReportStore.hasReport(context) }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    SettingsNavRow(
        icon = Icons.Outlined.ContentCopy,
        title = homeText("Copy crash report", "کپی گزارش خطا"),
        summary = when {
            copied -> homeText("Copied. You can paste it in a message.", "گزارش کپی شد. می‌توانید آن را در پیام جای‌گذاری کنید.")
            hasReport -> homeText("Copy the most recent report.", "آخرین گزارش آمادهٔ کپی است.")
            else -> homeText("No crash report yet", "هنوز گزارشی ثبت نشده است")
        },
        isPersian = LocalHomePersian.current,
        showDivider = showDivider,
        onClick = {
            scope.launch {
                val payload = withContext(Dispatchers.IO) { CrashReportStore.copyPayload(context) }
                if (payload.isNullOrBlank()) {
                    hasReport = false
                    copied = false
                } else {
                    context.getSystemService(ClipboardManager::class.java)
                        ?.setPrimaryClip(ClipData.newPlainText("Amyrax VPN crash report", payload))
                    hasReport = true
                    copied = true
                }
            }
        },
    )
}

@Composable
private fun QuickSettingsTileRow(
    notice: String?,
    onAdd: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().animateContentSize(AmyraxMotion.size)) {
        SettingsNavRow(
            icon = Icons.Outlined.DashboardCustomize,
            title = homeText("Add a Quick Settings button", "افزودن دکمه به تنظیمات سریع"),
            summary = homeText("Connect or disconnect from the Android panel.", "از پنل اندروید VPN را وصل یا قطع کنید."),
            isPersian = LocalHomePersian.current,
            showDivider = false,
            actionIcon = Icons.Outlined.Add,
            onClick = onAdd,
        )
        notice?.let { message ->
            Text(
                message,
                color = AmyraxColors.TextSecondary,
                fontSize = 13.sp,
                lineHeight = 21.sp,
                modifier = Modifier.padding(start = SettingsRowTextInset, end = 14.dp, bottom = 12.dp),
            )
        }
    }
}

@Composable
private fun SettingsRowIcon(icon: ImageVector, enabled: Boolean) = IconBadge(icon, quiet = !enabled)

@Composable
private fun SettingsHairline() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = SettingsRowTextInset, end = 14.dp)
            .height(1.dp)
            .background(AmyraxColors.Divider),
    )
}

private enum class TileRequestResult { ADDED, ALREADY_ADDED, NOT_ADDED, ADD_MANUALLY, ERROR }

private fun requestQuickSettingsTile(
    context: android.content.Context,
    onResult: (TileRequestResult) -> Unit,
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        onResult(TileRequestResult.ADD_MANUALLY)
        return
    }
    runCatching {
        val statusBarManager = context.getSystemService(StatusBarManager::class.java)
            ?: error("StatusBarManager unavailable")
        statusBarManager.requestAddTileService(
            ComponentName(context, AmyraxQuickSettingsTileService::class.java),
            context.getString(R.string.quick_settings_tile_label),
            Icon.createWithResource(context, R.drawable.ic_stat_vpn),
            context.mainExecutor,
        ) { result ->
            onResult(
                when (result) {
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> TileRequestResult.ADDED
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> TileRequestResult.ALREADY_ADDED
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> TileRequestResult.NOT_ADDED
                    else -> TileRequestResult.ERROR
                },
            )
        }
    }.onFailure { onResult(TileRequestResult.ERROR) }
}
