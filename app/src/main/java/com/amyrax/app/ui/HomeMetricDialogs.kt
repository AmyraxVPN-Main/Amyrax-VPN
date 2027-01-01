// Direct integration additions.
// Copyright (c) 2026 Amyrax VPN
// SPDX-License-Identifier: AGPL-3.0-only
// Third-party rights and attributions are preserved.

package com.amyrax.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.amyrax.app.ui.theme.AmyraxColors
import com.amyrax.app.vpn.ConnectionMetrics
import com.amyrax.app.vpn.ExitIpInfoState
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay

private val DialogSurface: Color get() = if (AmyraxColors.IsLight) AmyraxColors.Background else AmyraxColors.Surface
private val DialogInnerSurface: Color get() = if (AmyraxColors.IsLight) AmyraxColors.Surface else AmyraxColors.Fill
private val DialogBorder: Color get() = AmyraxColors.CardBorder
private val DialogBlue: Color get() = AmyraxColors.Accent

@Composable
internal fun HomeCountryDialog(
    visible: Boolean,
    state: ExitIpInfoState,
    throughTor: Boolean,
    onRefresh: () -> Unit,
    onDismissRequest: () -> Unit,
    throughPow: Boolean = false,
    throughDirect: Boolean = false,
) {
    val isPersian = LocalHomePersian.current
    val localizedFont = homeLocalizedFont()
    val notReported = if (isPersian) "اعلام نشده" else "Not reported"
    AnimatedHomeMetricDialog(
        visible = visible,
        title = homeText("My IP Information", "اطلاعات IP من"),
        subtitle = when {
            throughPow -> homeText("Public exit details through PoW", "مشخصات IP خروجی از طریق PoW")
            throughTor -> homeText("Public exit details through Tor", "مشخصات IP خروجی از طریق Tor")
            throughDirect -> homeText("Public exit details through Direct", "مشخصات IP خروجی از طریق Direct")
            else -> homeText("Public exit details through Xray", "مشخصات IP خروجی از طریق Xray")
        },
        icon = Icons.Outlined.Public,
        onDismissRequest = onDismissRequest,
    ) {
        val info = state.info
        if (info == null && state.isLoading) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator(
                    color = AmyraxColors.Connected,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(28.dp),
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    homeText("Reading the active VPN exit…", "در حال دریافت IP خروجی VPN…"),
                    color = AmyraxColors.TextSecondary,
                    fontSize = 12.sp,
                    fontFamily = localizedFont,
                )
            }
        } else if (info == null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 150.dp)
                    .background(DialogInnerSurface, PanelShape)
                    .padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    homeText("Exit information is not ready", "اطلاعات IP خروجی هنوز آماده نیست"),
                    color = AmyraxColors.TextPrimary,
                    fontSize = 14.sp,
                    fontFamily = localizedFont,
                )
                state.errorMessage?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, color = AmyraxColors.Error, fontSize = 11.5.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(10.dp))
                TextButton(onClick = onRefresh) {
                    Icon(Icons.Rounded.Refresh, null, tint = DialogBlue, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.size(5.dp))
                    Text(
                        homeText("Try again", "دوباره امتحان کن"),
                        color = DialogBlue,
                        fontSize = 11.5.sp,
                        fontFamily = localizedFont,
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(DialogInnerSurface, PanelShape)
                    .border(1.dp, DialogBorder, PanelShape)
                    .padding(horizontal = 15.dp, vertical = 8.dp),
            ) {
                    MetricDetailRow(homeText("IP address", "آدرس IP"), info.ipAddress)
                    MetricDetailRow("ISP", info.isp.ifBlank { notReported })
                    MetricDetailRow(homeText("City", "شهر"), info.city.ifBlank { notReported })
                    MetricDetailRow(homeText("Region", "منطقه"), info.region.ifBlank { notReported })
                    MetricDetailRow(
                        homeText("Country", "کشور"),
                        info.country.ifBlank { info.countryCode.ifBlank { notReported } },
                    )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${info.provider} • ${formatTime(info.fetchedAtMs)} • ${when {
                        throughPow -> "PoW SOCKS"
                        throughTor -> "Tor SOCKS"
                        throughDirect -> "Direct SOCKS"
                        else -> "Xray SOCKS"
                    }}",
                    color = AmyraxColors.TextSecondary.copy(alpha = 0.78f),
                    fontSize = 11.sp,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(onClick = onRefresh, enabled = !state.isLoading) {
                    if (state.isLoading) {
                        CircularProgressIndicator(
                            color = DialogBlue,
                            strokeWidth = 1.6.dp,
                            modifier = Modifier.size(15.dp),
                        )
                    } else {
                        Icon(Icons.Rounded.Refresh, null, tint = DialogBlue, modifier = Modifier.size(17.dp))
                    }
                    Spacer(Modifier.size(5.dp))
                    Text(
                        homeText("Refresh", "بروزرسانی"),
                        color = DialogBlue,
                        fontSize = 11.5.sp,
                        fontFamily = localizedFont,
                    )
                }
            }
            state.errorMessage?.let {
                Text(
                    text = if (isPersian) "آخرین بروزرسانی: $it" else "Latest refresh: $it",
                    color = AmyraxColors.Error,
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    fontFamily = localizedFont,
                )
            }
        }
    }
}

@Composable
internal fun HomePingDialog(
    visible: Boolean,
    metrics: ConnectionMetrics,
    throughTor: Boolean,
    onRefresh: () -> Unit,
    onDismissRequest: () -> Unit,
    throughPow: Boolean = false,
    throughDirect: Boolean = false,
) {
    val isPersian = LocalHomePersian.current
    val localizedFont = homeLocalizedFont()

    AnimatedHomeMetricDialog(
        visible = visible,
        title = homeText("Ping details", "جزئیات پینگ"),
        subtitle = when {
            throughPow -> homeText("Live HTTPS measurement through PoW", "سنجش زنده مسیر HTTPS از PoW")
            throughDirect -> homeText("Live HTTPS measurement through Direct", "سنجش زنده مسیر HTTPS از Direct")
            throughTor -> homeText("Live HTTPS measurement through Tor", "سنجش زنده مسیر HTTPS از Tor")
            else -> homeText("Live HTTPS route measurement", "سنجش زنده مسیر HTTPS")
        },
        icon = Icons.Outlined.Speed,
        onDismissRequest = onDismissRequest,
    ) {
        val latency = metrics.latencyMs

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    DialogInnerSurface,
                    RoundedCornerShape(16.dp),
                )
                .border(
                    1.dp,
                    DialogBorder,
                    RoundedCornerShape(16.dp),
                )
                .padding(16.dp),
        ) {
            RemoteIconButton(
                onClick = onRefresh,
                enabled = !metrics.isMeasuringLatency,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .offset(y = 2.dp)
                    .size(34.dp)
                    .background(
                        color = DialogBlue.copy(
                            alpha = if (metrics.isMeasuringLatency) 0.05f else 0.10f,
                        ),
                        shape = CircleShape,
                    ),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = homeText(
                        "Refresh ping",
                        "بروزرسانی پینگ",
                    ),
                    tint = if (metrics.isMeasuringLatency) {
                        AmyraxColors.TextSecondary.copy(alpha = 0.55f)
                    } else {
                        DialogBlue
                    },
                    modifier = Modifier.size(18.dp),
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (metrics.isMeasuringLatency) {
                    CircularProgressIndicator(
                        color = DialogBlue,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(28.dp),
                    )

                    Spacer(Modifier.height(9.dp))

                    Text(
                        text = homeText(
                            "Testing route…",
                            "در حال تست مسیر…",
                        ),
                        color = DialogBlue,
                        fontSize = 12.sp,
                        fontFamily = localizedFont,
                    )
                } else {
                    Text(
                        text = latency?.let { "$it ms" } ?: "—",
                        color = latencyColorForDialog(latency),
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                    )

                    Text(
                        text = latencyQualityForDialog(
                            latency,
                            isPersian,
                        ),
                        color = AmyraxColors.TextSecondary,
                        fontSize = 11.5.sp,
                        fontFamily = localizedFont,
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    DialogInnerSurface,
                    RoundedCornerShape(16.dp),
                )
                .padding(
                    horizontal = 15.dp,
                    vertical = 7.dp,
                ),
        ) {
            MetricDetailRow(
                homeText("Average", "میانگین"),
                metrics.averageLatencyMs.asMillis(),
            )

            MetricDetailRow(
                homeText("Minimum", "کمترین"),
                metrics.minimumLatencyMs.asMillis(),
            )

            MetricDetailRow(
                homeText("Maximum", "بیشترین"),
                metrics.maximumLatencyMs.asMillis(),
            )

            MetricDetailRow(
                homeText("Jitter", "نوسان"),
                metrics.jitterMs.asMillis(),
            )

            MetricDetailRow(
                homeText("Samples", "تعداد تست"),
                metrics.sampleCount
                    .takeIf { it > 0 }
                    ?.toString()
                    ?: "—",
            )

            MetricDetailRow(
                homeText("Measured", "زمان سنجش"),
                metrics.measuredAtMs
                    ?.let(::formatTime)
                    ?: homeText(
                        "Waiting for sample",
                        "در انتظار نتیجه",
                    ),
            )

            MetricDetailRow(
                homeText("Method", "روش تست"),
                when {
                    throughPow -> homeText(
                        "HTTPS payload through PoW SOCKS",
                        "ارسال HTTPS از SOCKS مربوط به PoW",
                    )
                    throughDirect -> homeText(
                        "HTTPS payload through Direct SOCKS",
                        "ارسال HTTPS از SOCKS مربوط به Direct",
                    )
                    throughTor -> homeText(
                        "HTTPS payload through Tor SOCKS",
                        "ارسال HTTPS از SOCKS مربوط به Tor",
                    )
                    else -> homeText(
                        "HTTPS payload through Xray tunnel",
                        "ارسال HTTPS از تونل Xray",
                    )
                },
            )
        }
    }
}

@Composable
internal fun AnimatedHomeMetricDialog(
    visible: Boolean,
    title: String,
    subtitle: String,
    icon: ImageVector,
    onDismissRequest: () -> Unit,
    expanded: Boolean = false,
    panelModifier: Modifier = Modifier.fillMaxWidth(),
    initialFocus: FocusRequester? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val localizedFont = homeLocalizedFont()
    var mounted by remember { mutableStateOf(visible) }
    var panelVisible by remember { mutableStateOf(false) }
    LaunchedEffect(visible) {
        if (visible) {
            mounted = true
            delay(16L)
            panelVisible = true
        } else if (mounted) {
            panelVisible = false
            delay(DIALOG_EXIT_MS.toLong())
            if (!visible) mounted = false
        }
    }
    if (!mounted) return

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = edgeToEdgeDialog(),
    ) {
        val scrimAlpha by animateFloatAsState(
            targetValue = if (panelVisible) 0.74f else 0f,
            animationSpec = tween(if (panelVisible) AmyraxMotion.STANDARD_MS else DIALOG_EXIT_MS),
            label = "home-metric-scrim",
        )
        LaunchedEffect(panelVisible, initialFocus) {
            if (!panelVisible || initialFocus == null) return@LaunchedEffect
            delay(80)
            runCatching { initialFocus.requestFocus() }
        }
        val wide = LocalFrame.current.roomy
        val shape = if (wide) RoundedCornerShape(28.dp) else RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind { drawRect(Color.Black, alpha = scrimAlpha) }
                .pointerInput(onDismissRequest) {
                    detectTapGestures { onDismissRequest() }
                }
                .windowInsetsPadding(if (wide) WindowInsets.safeDrawing else WindowInsets.statusBars)
                .padding(if (wide) 20.dp else 0.dp),
            contentAlignment = if (wide) Alignment.Center else Alignment.BottomCenter,
        ) {
            AnimatedVisibility(
                visible = panelVisible,
                enter = if (wide) AmyraxMotion.dialogIn else slideInVertically(spring(0.86f, Spring.StiffnessMediumLow)) { it },
                exit = if (wide) AmyraxMotion.dialogOut else slideOutVertically(tween(DIALOG_EXIT_MS)) { it },
            ) {
                Surface(
                    modifier = panelModifier
                        .widthIn(max = if (wide) 420.dp else 560.dp)
                        .pointerInput(Unit) { detectTapGestures { } },
                    shape = shape,
                    color = DialogSurface,
                    border = if (wide) BorderStroke(1.dp, DialogBorder) else null,
                ) {
                    Column(
                        modifier = (if (expanded) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                            .then(if (wide) Modifier else Modifier.windowInsetsPadding(WindowInsets.navigationBars))
                            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp, top = if (wide) 18.dp else 10.dp),
                    ) {
                        if (!wide) SheetHandle(onDismissRequest)
                        PowDirectional {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconBadge(icon, size = 40.dp, shape = CircleShape)
                            Spacer(Modifier.size(11.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    title,
                                    color = AmyraxColors.TextPrimary,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = localizedFont,
                                )
                                Text(
                                    subtitle,
                                    color = AmyraxColors.TextSecondary,
                                    fontSize = 11.5.sp,
                                    fontFamily = localizedFont,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            RemoteIconButton(onClick = onDismissRequest, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    Icons.Rounded.Close,
                                    homeText("Close", "بستن"),
                                    tint = AmyraxColors.TextSecondary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        }
                        Spacer(Modifier.height(14.dp))
                        content()
                    }
                }
            }
        }
    }
}

/** Shows that the sheet can go, and takes it away when it is pulled down. */
@Composable
private fun SheetHandle(onDismissRequest: () -> Unit) {
    var pulled by remember { mutableFloatStateOf(0f) }
    Box(
        Modifier
            .fillMaxWidth()
            .height(22.dp)
            .draggable(
                rememberDraggableState { pulled += it }, Orientation.Vertical,
                onDragStarted = { pulled = 0f },
                onDragStopped = { velocity -> if (pulled > 60f || velocity > 900f) onDismissRequest() },
            ),
        contentAlignment = Alignment.TopCenter,
    ) { Box(Modifier.size(38.dp, 4.dp).background(AmyraxColors.TextSecondary.copy(alpha = 0.35f), CircleShape)) }
}

@Composable
private fun MetricDetailRow(label: String, value: String) {
    val localizedFont = homeLocalizedFont()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 38.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            color = AmyraxColors.TextSecondary,
            fontSize = 11.5.sp,
            fontFamily = localizedFont,
            modifier = Modifier.weight(0.38f),
        )
        Text(
            text = value,
            color = AmyraxColors.TextPrimary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = localizedFont,
            modifier = Modifier.weight(0.62f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun Long?.asMillis(): String = this?.let { "$it ms" } ?: "—"

private fun formatTime(timestampMs: Long): String =
    DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(timestampMs))

private fun latencyQualityForDialog(latencyMs: Long?, isPersian: Boolean): String = when {
    latencyMs == null -> if (isPersian) "هنوز نتیجه موفقی ثبت نشده" else "No successful sample yet"
    latencyMs <= 120L -> if (isPersian) "عالی" else "Excellent"
    latencyMs <= 250L -> if (isPersian) "خوب" else "Good"
    latencyMs <= 500L -> if (isPersian) "متوسط" else "Fair"
    else -> if (isPersian) "کند" else "Slow"
}

private fun latencyColorForDialog(latencyMs: Long?): Color = when {
    latencyMs == null -> AmyraxColors.TextSecondary
    latencyMs <= 250L -> AmyraxColors.Connected
    latencyMs <= 500L -> AmyraxColors.Fair
    else -> AmyraxColors.Error
}

private const val DIALOG_EXIT_MS = AmyraxMotion.QUICK_MS
