package com.amyrax.app.ui

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amyrax.app.core.ConnectionState
import com.amyrax.app.engine.direct.DirectStatusStore
import com.amyrax.app.engine.pow.PowEngineStore
import com.amyrax.app.engine.pow.PowLiveExit
import com.amyrax.app.engine.tor.TorEngineStore
import com.amyrax.app.profiles.CountryMetadata
import com.amyrax.app.profiles.ProxyProfile
import com.amyrax.app.smart.SmartTarget
import com.amyrax.app.ui.theme.AmyraxColors
import com.amyrax.app.vpn.ConnectionMetricsStore
import com.amyrax.app.vpn.ExitIpInfoRepository
import com.amyrax.app.vpn.ExitIpInfoState
import com.amyrax.app.vpn.TrafficStatsStore
import com.amyrax.app.vpn.AmyraxVpnService
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What passes through the connection right now: down, up, how fast it answers, and the shape of the last half minute. */
@Composable
internal fun HomeLivePanel(paused: Boolean, motion: Boolean, tight: Boolean, modifier: Modifier = Modifier) {
    val lines = when {
        !tight -> 50.dp
        LocalConfiguration.current.screenHeightDp < 600 -> 14.dp
        else -> 30.dp
    }
    val context = LocalContext.current.applicationContext
    val engine = rememberDisplayedEngineMode()
    val stats by TrafficStatsStore.stats.collectAsStateWithLifecycle()
    val metrics by ConnectionMetricsStore.metrics.collectAsStateWithLifecycle()
    var ping by remember { mutableStateOf(false) }
    LifecycleStartEffect(Unit) {
        TrafficStatsStore.look(begins = true)
        onStopOrDispose { TrafficStatsStore.look(begins = false) }
    }
    val down = if (paused) AmyraxColors.TextSecondary else AmyraxColors.Connected
    val up = if (paused) AmyraxColors.TextSecondary else AmyraxColors.SecondaryAccent
    Box(modifier.fillMaxWidth().panel(HomeTileShape)) {
        SpeedWave(paused, motion, down, up, Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(lines))
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = lines - 2.dp)) {
            val received = formatBytes(stats.downloadBytesPerSecond)
            val sent = formatBytes(stats.uploadBytesPerSecond)
            LiveFigure(homeText("Download", "دانلود"), received.amount, received.unit + "/s", Icons.Rounded.ArrowDownward, down, Modifier.weight(1f))
            LiveFigure(homeText("Upload", "آپلود"), sent.amount, sent.unit + "/s", Icons.Rounded.ArrowUpward, up, Modifier.weight(1f))
            val latency = metrics.latencyMs.takeUnless { paused }
            LiveFigure(
                homeText("Ping", "پینگ"), latency?.toString() ?: if (paused) "—" else "…", if (latency == null) "" else "ms", null,
                latencyColor(latency), Modifier.weight(1f).clip(InnerShape).clickable(enabled = !paused, role = Role.Button) { ping = true },
            )
        }
    }
    HomePingDialog(
        visible = ping, metrics = metrics, throughTor = engine.isTor, throughPow = engine.isPow, throughDirect = engine.isDirect,
        onRefresh = { context.startService(Intent(context, AmyraxVpnService::class.java).setAction(AmyraxVpnService.ACTION_REFRESH_LATENCY)) },
        onDismissRequest = { ping = false },
    )
}

@Composable
private fun LiveFigure(label: String, amount: String, unit: String, icon: ImageVector?, tint: Color, modifier: Modifier) {
    Column(modifier.padding(start = 6.dp, end = 6.dp, top = 12.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            if (icon != null) Icon(icon, null, tint = tint, modifier = Modifier.size(14.dp))
            else Box(Modifier.size(7.dp).background(tint, CircleShape))
            Text(label, color = AmyraxColors.TextSecondary, fontSize = 12.sp, lineHeight = 18.sp, fontFamily = homeLocalizedFont(), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(
            homeRate(amount, unit), color = AmyraxColors.TextPrimary, fontSize = 19.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Clip, style = NumberStyle,
        )
    }
}

/**
 * Where the connection comes out. [onChange] leads to the list of places; without one the list is in view already and
 * the row shows the details of the address, as the round button does.
 */
@Composable
internal fun HomeExitRow(state: ConnectionState, paused: Boolean, profile: ProxyProfile, choice: String, onChange: (() -> Unit)?, modifier: Modifier = Modifier, onUnrestricted: (() -> Unit)? = null) {
    val context = LocalContext.current.applicationContext
    val engine = rememberDisplayedEngineMode()
    val torSettings by remember(context) { TorEngineStore.get(context) }.settings.collectAsStateWithLifecycle()
    val powSettings by remember(context) { PowEngineStore.get(context) }.settings.collectAsStateWithLifecycle()
    val repository = remember(context) { ExitIpInfoRepository.get(context) }
    val lookup by repository.state.collectAsStateWithLifecycle()
    val powWarpOnly by PowLiveExit.warpOnlyState.collectAsStateWithLifecycle()
    val direct by DirectStatusStore.status.collectAsStateWithLifecycle()
    val lookupId = ExitIpInfoRepository.lookupId(
        profile.id,
        torEngine = engine.isTor,
        exitCountryCode = when {
            engine.isTor -> torSettings.exitCountryCode
            engine.isPow && !powWarpOnly -> powSettings.exitCountryCode
            else -> ""
        },
        powEngine = engine.isPow,
        powWarpOnly = engine.isPow && powWarpOnly,
        directModeKey = direct.exitLookupKey.takeIf { engine.isDirect },
    )
    val exit = if (lookup.profileId == lookupId) lookup else ExitIpInfoState(profileId = lookupId, isLoading = true)
    val directExit = direct.exitCountryCode.takeIf { engine.isDirect && it.isNotEmpty() }
    val country = directExit?.let { CountryMetadata.resolve(it, null) }
        ?: exit.info?.let { CountryMetadata.resolve(it.countryCode, it.country) }?.takeIf { it.isKnown }
        ?: if (engine.isXray) profile.country else CountryMetadata.UNKNOWN
    val scope = rememberCoroutineScope()
    val persian = LocalHomePersian.current
    var open by remember { mutableStateOf(false) }

    LaunchedEffect(state, paused, lookupId) {
        if (state != ConnectionState.CONNECTED || paused) {
            open = false
            return@LaunchedEffect
        }
        if (engine.isTor || engine.isPow) delay(8_000)
        repository.refresh(profile.id, force = engine.isTor || engine.isPow)
    }
    val showDetails = {
        open = true
        scope.launch { repository.refresh(profile.id) }
        Unit
    }
    val name = homeCountryName(country, persian)
    val address = exit.info?.ipAddress?.takeIf { it.isNotBlank() }
    // Some sites turn this address away. Say so before the user finds out, together with the way round it.
    AnimatedVisibility(onUnrestricted != null && !paused && country.countryCode.equals("IR", ignoreCase = true), enter = AmyraxMotion.expandIn, exit = AmyraxMotion.collapseOut) {
        HomeNotice(
            homeText("This address counts as Iranian; Gemini and a few sites stay closed", "این IP ایران حساب می‌شه؛ جمینای و بعضی سایت‌ها باز نمی‌شن"),
            homeText("Unrestricted", "بدون محدودیت"), onClick = { onUnrestricted?.invoke() }, icon = Icons.Outlined.Public,
        )
    }
    Row(
        modifier.fillMaxWidth().height(68.dp).panel(HomeTileShape)
            .clickable(role = Role.Button, onClickLabel = if (onChange != null) homeText("Change the location", "تغییر لوکیشن") else homeText("Details", "جزئیات"), onClick = onChange ?: showDetails)
            .padding(start = 14.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val flag = if (paused) null else CountryFlagResources.drawableFor(country.countryCode)
        if (flag != null) RoundFlag(flag, 40.dp) else LocationMark(SmartTarget.Automatic, 40.dp)
        Column(Modifier.weight(1f)) {
            Text(
                when {
                    paused -> homeText("Without VPN for now", "فعلاً بدون VPN")
                    name != null -> name
                    exit.isLoading -> homeText("Checking…", "در حال بررسی…")
                    else -> choice
                },
                color = AmyraxColors.TextPrimary, fontSize = 15.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold,
                fontFamily = homeLocalizedFont(), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                homeLatinDigits(address?.takeUnless { paused }?.let(::homeLtr) ?: homeText("Location", "لوکیشن")), color = AmyraxColors.TextSecondary, fontSize = 12.sp, lineHeight = 18.sp,
                fontFamily = homeLocalizedFont(), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            Modifier.size(44.dp).clip(CircleShape).clickable(enabled = !paused, role = Role.Button, onClick = showDetails)
                .semantics { contentDescription = if (persian) "مشخصات IP" else "Address details" },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Outlined.Info, null, tint = AmyraxColors.TextSecondary, modifier = Modifier.size(20.dp)) }
        if (onChange != null) Icon(Icons.Rounded.UnfoldMore, null, tint = AmyraxColors.TextSecondary, modifier = Modifier.size(22.dp))
    }
    HomeCountryDialog(
        visible = open, state = exit, throughTor = engine.isTor, throughPow = engine.isPow, throughDirect = engine.isDirect,
        onRefresh = { scope.launch { repository.refresh(profile.id, force = true) } }, onDismissRequest = { open = false },
    )
}

internal fun latencyColor(latencyMs: Long?) = when {
    latencyMs == null -> AmyraxColors.TextSecondary
    latencyMs <= 250L -> AmyraxColors.Connected
    latencyMs <= 500L -> AmyraxColors.Fair
    else -> AmyraxColors.Error
}
