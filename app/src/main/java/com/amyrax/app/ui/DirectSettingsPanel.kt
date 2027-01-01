// Copyright (c) 2026 Amyrax VPN
// SPDX-License-Identifier: AGPL-3.0-only
// Third-party rights and attributions are preserved.

package com.amyrax.app.ui

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CallSplit
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BatterySaver
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amyrax.app.core.ConnectionState
import com.amyrax.app.core.ConnectionStateStore
import com.amyrax.app.engine.direct.DirectEngineSettings
import com.amyrax.app.engine.direct.DirectEngineStore
import com.amyrax.app.engine.direct.DirectExitProvider
import com.amyrax.app.engine.direct.DirectIpStage
import com.amyrax.app.engine.direct.DirectPhase
import com.amyrax.app.engine.direct.DirectScanMode
import com.amyrax.app.engine.direct.DirectStatus
import com.amyrax.app.engine.direct.DirectStatusStore
import com.amyrax.app.platform.PlatformFeatures
import com.amyrax.app.ui.theme.AmyraxColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun DirectSettingsScreen(onBack: () -> Unit, unlocked: Boolean, onUnlock: () -> Unit) {
    val accent = DirectAccent
    val context = LocalContext.current
    val store = remember(context) { DirectEngineStore.get(context) }
    val battery = remember(context) { com.amyrax.app.settings.BatterySettingsStore.get(context) }
    val power by battery.settings.collectAsStateWithLifecycle()
    val s by store.settings.collectAsStateWithLifecycle()
    val statusState = DirectStatusStore.status.collectAsStateWithLifecycle()
    val connectionState by ConnectionStateStore.shown.collectAsStateWithLifecycle()
    val live by remember(store) { derivedStateOf { directLiveFacts(statusState.value, s, connectionState) } }
    val automaticDnsAddress = live.dnsUrl
    val scope = rememberCoroutineScope()
    var advancedOpen by rememberSaveable { mutableStateOf(false) }
    val unlockTaps = remember { FiveTapSequence() }
    fun save(value: DirectEngineSettings) = store.save(value)

    PowDirectional {
        ToolPageScaffold(
            textStyle = homeLocalizedTextStyle().copy(textAlign = TextAlign.Start),
            header = {
                PowCompactHeader(
                    onBack = onBack,
                    title = "Direct",
                    subtitle = homeText("Connection settings", "تنظیمات اتصال"),
                )
            },
        ) {
            if (!s.openRung) item {
                DirectLiveStatusCard(up = live.up, dnsLabel = live.dnsLabel)
            }
            item {
                DirectConnectionCard(
                    unlocked = unlocked,
                    settings = s,
                    routePending = live.routePending,
                    onRouteChange = { save(s.copy(wireGuardOverDirect = it,
                        exitProvider = if (it) s.exitProvider else DirectExitProvider.AUTOMATIC)) },
                    onOpenRung = { save(s.copy(openRung = it)) },
                    onCacheHours = { save(s.copy(gateCacheHours = it)) },
                    pingMs = live.pingMs,
                    onScanModeChange = { save(s.copy(scanMode = it)) },
                    dnsSummary = live.dnsLabel
                        ?.let { label ->
                            live.dnsLatencyMs?.let { ms ->
                                homeText("$label · $ms ms", "$label · $ms میلی‌ثانیه")
                            }
                        },
                    onAutoDnsChange = { save(s.copy(autoSelectDns = it)) },
                    onBlockQuicChange = { save(s.copy(blockQuic = it)) },
                )
            }
            if (s.openRung) {
                item { OpenRungNetworkCard() }
                item { OpenRungIdentityCard() }
            }
            if (!s.openRung) item {
                PowCard {
                    val actionLabel = if (advancedOpen) homeText("Collapse", "جمع کردن") else homeText("Expand", "باز کردن")
                    val arrowRotation by animateFloatAsState(
                        targetValue = if (advancedOpen) 180f else 0f,
                        animationSpec = AmyraxMotion.standard(),
                        label = "directAdvancedArrow",
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .heightIn(min = 54.dp)
                            .clickable(role = Role.Button, onClickLabel = actionLabel) { advancedOpen = !advancedOpen }
                            .padding(horizontal = PowPad, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(PowGap),
                    ) {
                        PowIconTile(Icons.Outlined.Tune, AmyraxColors.TextSecondary)
                        Column(Modifier.weight(1f)) {
                            Text(
                                homeText("Advanced settings", "تنظیمات پیشرفته"),
                                color = AmyraxColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                homeLatinDigits(homeText("DNS, packets, IPv6, routes", "DNS، بسته‌ها، IPv6، مسیرها")),
                                color = AmyraxColors.TextSecondary,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            Icons.Outlined.ExpandMore,
                            null,
                            tint = if (advancedOpen) accent else AmyraxColors.TextSecondary,
                            modifier = Modifier.size(20.dp).rotate(arrowRotation),
                        )
                    }
                }
            }
            item {
                AnimatedVisibility(
                    visible = advancedOpen && !s.openRung,
                    enter = AmyraxMotion.expandIn,
                    exit = AmyraxMotion.collapseOut,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        DirectNetworkSettings(s, ::save)
                        PowCard {
                            PowSwitchRow(Icons.Outlined.Route, homeText("Learn routes", "یادگیری مسیر"),
                                homeText("Next time, the route that worked is tried first.", "دفعهٔ بعد، مسیر موفق زودتر امتحان می‌شه"),
                                s.learnRoutes, DirectAccent) { save(s.copy(learnRoutes = it)) }
                            if (PlatformFeatures.BATTERY_MANAGEMENT) PowRowDivider()
                            if (PlatformFeatures.BATTERY_MANAGEMENT) PowSwitchRow(Icons.Outlined.BatterySaver, homeText("Balanced checks", "پایش متعادل"),
                                homeText("Uses less battery while the screen is off.", "با صفحهٔ خاموش، باتری کمتر مصرف می‌شه"),
                                power.lightDirectChecks, DirectAccent) { battery.save(power.copy(lightDirectChecks = it)) }
                            PowRowDivider()
                            PowSwitchRow(Icons.Outlined.AutoAwesome, homeText("Adaptive shaping (experimental)", "شکل‌دهی تطبیقی (آزمایشی)"),
                                homeText("Tries several send patterns on HTTP/2 and keeps the one that works here",
                                    "چند الگوی ارسال روی HTTP/2 امتحان و الگوی موفقِ این شبکه ذخیره می‌شه"),
                                s.adaptiveShaping, DirectAccent) { save(s.copy(adaptiveShaping = it)) }
                            EngineSettingsExpand(visible = !s.autoSelectDns) {
                                PowRowDivider()
                                PowSwitchRow(Icons.Outlined.Shield, homeText("Disable foreign DNS fallbacks", "غیرفعال کردن DNS جایگزین خارجی"),
                                    homeText("Disable automatic foreign DNS fallbacks.", "جایگزین‌های خودکار DNS خارجی غیرفعال می‌شوند."),
                                    s.strictDns, DirectAccent) { save(s.copy(strictDns = it)) }
                            }
                            var cleared by remember { mutableStateOf(false) }
                            var clearing by remember { mutableStateOf(false) }
                            PowButton(text = if (cleared) homeText("Network history cleared", "سابقهٔ شبکه پاک شد")
                                else homeText("Forget this network’s routes", "پاک‌کردن سابقهٔ مسیرهای این شبکه"),
                                enabled = !cleared && !clearing, accent = accent, filled = false,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = PowPad, vertical = 10.dp)) {
                                clearing = true
                                scope.launch {
                                    val done = withContext(Dispatchers.IO) {
                                        runCatching {
                                            val memory = com.amyrax.app.engine.direct.DirectPathMemory(context)
                                            memory.network()?.let { key ->
                                                memory.forget(key)
                                                com.amyrax.app.engine.direct.DirectH2Profiles.forgetDirect(context, key)
                                                com.amyrax.app.engine.pow.PowCoreConfig.forgetShaping(context, "direct")
                                                true
                                            } ?: false
                                        }.getOrDefault(false)
                                    }
                                    cleared = done
                                    clearing = false
                                }
                            }
                        }
                        PowCard {
                            Column(Modifier.padding(PowPad), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                DirectField(
                                    label = homeText("DNS for international sites", "DNS سایت‌های خارجی"),
                                    value = automaticDnsAddress ?: s.unfilteredDns,
                                    modifier = Modifier.fillMaxWidth(),
                                    readOnly = automaticDnsAddress != null,
                                    address = true,
                                ) { save(s.copy(unfilteredDns = it)) }
                                DirectField(homeText("DNS for domestic sites", "DNS سایت‌های داخلی"), s.domesticDns, Modifier.fillMaxWidth(), address = true) { save(s.copy(domesticDns = it)) }
                                PowHint(homeText("Advanced changes apply on the next connection.", "تنظیمات پیشرفته از اتصال بعدی اعمال می‌شوند."))
                            }
                        }
                        PowButton(
                            text = homeText("Reset settings", "بازنشانی تنظیمات"),
                            enabled = true,
                            accent = accent,
                            filled = false,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            store.resetToDefaults()
                        }
                    }
                }
            }
            item {
                Spacer(
                    Modifier.fillMaxWidth().height(64.dp).pointerInput(unlockTaps) {
                        detectTapGestures {
                            if (unlockTaps.tap(SystemClock.elapsedRealtime())) {
                                onUnlock()
                            }
                        }
                    },
                )
            }
        }
    }
}

internal val DirectAccent: Color get() = AmyraxColors.Accent

@Composable
private fun DirectConnectionCard(
    unlocked: Boolean,
    settings: DirectEngineSettings,
    routePending: Boolean,
    pingMs: Long?,
    onRouteChange: (Boolean) -> Unit,
    onOpenRung: (Boolean) -> Unit,
    onCacheHours: (Int) -> Unit,
    onScanModeChange: (DirectScanMode) -> Unit,
    dnsSummary: String?,
    onAutoDnsChange: (Boolean) -> Unit,
    onBlockQuicChange: (Boolean) -> Unit,
) {
    PowCard {
        if ((com.amyrax.app.BuildConfig.OPENRUNG_TEST || com.amyrax.app.BuildConfig.DEBUG)) {
            val method = homeText("Connection method", "روش اتصال")
            PowPickerRow(icon = Icons.Outlined.NetworkCheck, label = method, sheetTitle = method,
                choices = listOf(
                    PowMenuChoice("openrung", "OpenDirect", homeText("Experimental", "آزمایشی")),
                    PowMenuChoice("existing", if (settings.wireGuardOverDirect) "Direct" else homeText("Direct to sites", "اتصال به سایت")),
                ),
                selectedId = if (settings.openRung) "openrung" else "existing",
                subtitle = when {
                    routePending -> homeText("Reconnect to apply.", "با اتصال دوباره اعمال می‌شود.")
                    settings.openRung -> homeText("Experimental", "آزمایشی")
                    else -> null
                },
                accent = DirectAccent, onSelect = { onOpenRung(it == "openrung") })
            PowRowDivider()
        }
        if (settings.openRung) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = PowPad, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(Icons.Outlined.Shield, null, tint = AmyraxColors.TextSecondary, modifier = Modifier.size(16.dp))
                Text(
                    homeText("OpenDirect may retain connection metadata for up to seven days.",
                        "OpenDirect ممکن است اطلاعات اتصال را تا هفت روز نگه دارد."),
                    modifier = Modifier.weight(1f),
                    color = AmyraxColors.TextSecondary,
                    fontSize = 11.sp,
                    lineHeight = 18.sp,
                )
            }
            return@PowCard
        }
        if (unlocked) {
            Column(Modifier.padding(PowPad), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    homeText("Connection mode", "روش اتصال"),
                    color = AmyraxColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DirectModeChoice(
                        label = homeText("Direct to sites", "اتصال به سایت"),
                        icon = Icons.Outlined.Bolt,
                        selected = !settings.wireGuardOverDirect,
                        modifier = Modifier.weight(1f),
                        onSelect = { onRouteChange(false) },
                    )
                    DirectModeChoice(
                        label = "Direct",
                        icon = Icons.Outlined.Cloud,
                        selected = settings.wireGuardOverDirect,
                        modifier = Modifier.weight(1f),
                        onSelect = { onRouteChange(true) },
                    )
                }
                if (routePending) {
                    PowHint(homeText("The new mode applies on the next connection.", "روش جدید از اتصال بعدی اعمال می‌شود."))
                }
            }
        }
        val refresh = homeText("VPN Gate server list", "فهرست سرورهای VPN Gate")
        PowPickerRow(icon = Icons.Outlined.Refresh, label = refresh, sheetTitle = refresh,
            subtitle = homeText("On connection. Volunteer relays log connections.", "هنگام اتصال. سرورهای داوطلب اطلاعات اتصال را ثبت می‌کنند."),
            choices = listOf(1, 6, 24).map { PowMenuChoice(it.toString(), homeText("$it h", "${faDigits(it)} ساعت")) },
            selectedId = settings.gateCacheHours.toString(), accent = DirectAccent, onSelect = { onCacheHours(it.toInt()) })
        PowRowDivider()
        if (settings.wireGuardOverDirect) {
            val scanLabel = homeText("Search mode", "حالت جست‌وجو")
            PowPickerRow(
                icon = Icons.Outlined.TravelExplore,
                label = scanLabel,
                sheetTitle = scanLabel,
                choices = listOf(
                    PowMenuChoice(
                        DirectScanMode.TURBO.id,
                        homeText("Turbo", "توربو"),
                        homeText("Checks a short list for faster startup.", "برای اتصال سریع، چند مسیر را بررسی می‌کند."),
                    ),
                    PowMenuChoice(
                        DirectScanMode.BALANCED.id,
                        homeText("Balanced", "متعادل"),
                        homeText("Checks a sample of addresses for lower ping.", "نمونه‌ای از آدرس‌ها را برای پینگ کمتر بررسی می‌کند."),
                    ),
                    PowMenuChoice(
                        DirectScanMode.DEEP.id,
                        homeText("Deep", "عمیق"),
                        homeText("Checks the full address range. Takes longer.", "تمام آدرس‌های محدوده را بررسی می‌کند و بیشتر طول می‌کشد."),
                    ),
                ),
                subtitle = pingMs?.let {
                    homeText("Current route ping: $it ms", "پینگ مسیر فعلی: $it میلی‌ثانیه")
                },
                selectedId = settings.scanMode.id,
                accent = DirectAccent,
                onSelect = { onScanModeChange(DirectScanMode.fromStored(it)) },
            )
        }
        if (unlocked || settings.wireGuardOverDirect) PowRowDivider()
        PowSwitchRow(
            icon = Icons.Outlined.Dns,
            title = homeText("Choose DNS automatically", "انتخاب خودکار DNS"),
            subtitle = dnsSummary ?: homeText("Finds the best DNS on its own.", "بهترین DNS رو خودش پیدا می‌کنه"),
            checked = settings.autoSelectDns,
            accent = DirectAccent,
            onCheckedChange = onAutoDnsChange,
        )
        PowRowDivider()
        PowSwitchRow(
            icon = Icons.Outlined.Language,
            title = homeText("Browser compatibility", "سازگاری مرورگرها"),
            subtitle = homeText("Sites open more smoothly in browsers.", "سایت‌ها توی مرورگر روون‌تر باز می‌شن"),
            checked = settings.blockQuic,
            accent = DirectAccent,
            onCheckedChange = onBlockQuicChange,
        )
    }
}

internal data class DirectLiveFacts(
    val up: Boolean,
    val dnsUrl: String?,
    val dnsLabel: String?,
    val dnsLatencyMs: Long?,
    val routePending: Boolean,
    val pingMs: Long?,
)

internal fun directLiveFacts(
    status: DirectStatus,
    settings: DirectEngineSettings,
    connection: ConnectionState,
): DirectLiveFacts {
    val up = connection == ConnectionState.CONNECTED && status.phase == DirectPhase.CONNECTED
    val dnsUrl = status.selectedDnsUrl.takeIf { up && settings.autoSelectDns }
    return DirectLiveFacts(
        up = up,
        dnsUrl = dnsUrl,
        dnsLabel = status.selectedDnsLabel.takeIf { dnsUrl != null },
        dnsLatencyMs = status.selectedDnsLatencyMs,
        routePending = up &&
            (status.openRung != settings.openRung || (!settings.openRung && status.usingWireGuard != settings.wireGuardOverDirect)),
        pingMs = status.ipScan?.selectedPingMs.takeIf { connection == ConnectionState.CONNECTED },
    )
}

@Composable
private fun DirectLiveStatusCard(up: Boolean, dnsLabel: String?) {
    val status by DirectStatusStore.status.collectAsStateWithLifecycle()
    DirectStatusCard(status = status, up = up, dnsLabel = dnsLabel)
}

@Composable
private fun DirectStatusCard(status: DirectStatus, up: Boolean, dnsLabel: String?) {
    val connecting = !up && status.phase in setOf(
        DirectPhase.BUILDING, DirectPhase.SCANNING, DirectPhase.STARTING, DirectPhase.CHECKING,
    )
    val failed = status.phase == DirectPhase.FAILED
    val idle = !up && !failed && !connecting
    val tone by animateColorAsState(
        when {
            up -> AmyraxColors.Connected
            failed -> AmyraxColors.Error
            connecting -> AmyraxColors.Disconnecting
            else -> AmyraxColors.TextSecondary
        },
        AmyraxMotion.standard(),
        label = "directStatusTone",
    )
    val title = when {
        up && status.plainRoute -> homeText("Connected · simple mode", "متصل · حالت ساده")
        up -> homeText("Connected", "متصل")
        failed -> homeText("Connection failed", "اتصال ناموفق")
        connecting -> homeText("Connecting…", "در حال اتصال…")
        else -> homeText("Not connected", "متصل نیست")
    }
    val selected = status.ipScan?.checks?.firstOrNull { it.stage == DirectIpStage.SELECTED }.takeIf { up }
    val route = selected?.let { check ->
        listOfNotNull(check.transport?.label, check.address, check.pingMs?.let { "$it ms" }).joinToString(" · ")
    }
    val dns = dnsLabel?.takeIf { up }?.let { label ->
        "DNS · $label" + (status.selectedDnsLatencyMs?.let { " · $it ms" } ?: "")
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PowShape)
            .background(AmyraxColors.Surface)
            .border(1.dp, AmyraxColors.CardBorder, PowShape)
            .padding(horizontal = PowPad, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PowGap),
    ) {
        Box(Modifier.size(28.dp).background(tone.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) {
            Box(Modifier.size(10.dp).background(tone, CircleShape))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                title,
                color = if (idle) AmyraxColors.TextPrimary else tone,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            if (!route.isNullOrBlank()) {
                Text(
                    homeLatinDigits(homeLtr(route)),
                    color = AmyraxColors.TextPrimary.copy(alpha = 0.82f),
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (dns != null) {
                Text(
                    homeLatinDigits(homeLtr(dns)),
                    color = AmyraxColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun DirectModeChoice(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    modifier: Modifier,
    onSelect: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    val fill by animateColorAsState(
        if (selected) DirectAccent.copy(alpha = 0.14f) else AmyraxColors.Fill,
        AmyraxMotion.quick(),
        label = "directModeFill",
    )
    val edge by animateColorAsState(
        if (selected) DirectAccent.copy(alpha = 0.38f) else AmyraxColors.CardBorder,
        AmyraxMotion.quick(),
        label = "directModeEdge",
    )
    Row(
        modifier = modifier
            .heightIn(min = 54.dp)
            .clip(shape)
            .background(fill)
            .border(1.dp, edge, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, tint = if (selected) DirectAccent else AmyraxColors.TextSecondary, modifier = Modifier.size(18.dp))
        Text(label, Modifier.weight(1f), color = AmyraxColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        KitRadio(
            selected = selected,
            onClick = null,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun DirectNetworkSettings(s: DirectEngineSettings, save: (DirectEngineSettings) -> Unit) {
    PowCard {
        PowSwitchRow(Icons.Outlined.Lan, homeText("IPv6 support", "پشتیبانی از IPv6"), "", s.ipv6, DirectAccent) {
            save(s.copy(ipv6 = it))
        }
        PowRowDivider()
        PowSwitchRow(Icons.AutoMirrored.Outlined.Send, homeText("Send extra packets", "ارسال بسته‌های کمکی"), "", s.udpNoise, DirectAccent) {
            save(s.copy(udpNoise = it))
        }
        PowRowDivider()
        PowSwitchRow(Icons.AutoMirrored.Outlined.CallSplit, homeText("Split other packets", "تقسیم بسته‌های دیگر"), "", s.tcpFragmentEnabled, DirectAccent) {
            save(s.copy(tcpFragmentEnabled = it))
        }
        EngineSettingsExpand(visible = s.tcpFragmentEnabled) {
            DirectPacketFields(s.tcpLengths, s.tcpDelays, s.tcpMaxSplit,
                { save(s.copy(tcpLengths = it)) }, { save(s.copy(tcpDelays = it)) }, { save(s.copy(tcpMaxSplit = it)) })
        }
    }
}

@Composable
private fun DirectPacketFields(
    lengths: String,
    delays: String,
    limit: Int,
    onLengthsChange: (String) -> Unit,
    onDelaysChange: (String) -> Unit,
    onLimitChange: (Int) -> Unit,
) {
    Row(Modifier.padding(PowPad), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DirectField(homeText("Size", "اندازه"), lengths, Modifier.weight(1f), onChange = onLengthsChange)
        DirectField(homeText("Delay (ms)", "مکث"), delays, Modifier.weight(1f), onChange = onDelaysChange)
        DirectNumber(homeText("Max parts", "سقف بخش‌ها"), limit, Modifier.weight(1f), onLimitChange)
    }
}

@Composable
private fun DirectField(
    label: String,
    value: String,
    modifier: Modifier,
    readOnly: Boolean = false,
    address: Boolean = false,
    onChange: (String) -> Unit,
) {
    KitField(
        value = value,
        onValueChange = onChange,
        modifier = modifier,
        readOnly = readOnly,
        textStyle = if (address) LocalTextStyle.current.copy(fontFamily = LatinFont) else LocalTextStyle.current,
        label = { Text(label, fontSize = 11.sp) },
        singleLine = true,
    )
}

@Composable
private fun DirectNumber(label: String, value: Int, modifier: Modifier, onChange: (Int) -> Unit) {
    KitField(
        value = value.toString(),
        onValueChange = { raw -> raw.filter(Char::isDigit).take(4).toIntOrNull()?.let(onChange) },
        modifier = modifier,
        label = { Text(label, fontSize = 11.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

/** Five quick taps open the options for testers. */
internal class FiveTapSequence {
    private var lastTapAt = 0L
    private var count = 0

    fun tap(now: Long): Boolean {
        if (now - lastTapAt >= 500L) reset()
        lastTapAt = now
        count++
        if (count < 5) return false
        reset()
        return true
    }

    fun reset() {
        count = 0
    }
}
