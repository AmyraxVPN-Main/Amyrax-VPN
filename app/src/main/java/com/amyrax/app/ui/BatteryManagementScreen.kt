// Copyright (c) 2026 Amyrax VPN
// SPDX-License-Identifier: AGPL-3.0-only
// Third-party rights and attributions are preserved.

package com.amyrax.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amyrax.app.engine.pow.PowEngineStore
import com.amyrax.app.settings.BatteryPreset
import com.amyrax.app.settings.BatterySettings
import com.amyrax.app.settings.BatterySettingsStore
import com.amyrax.app.ui.theme.AmyraxColors

@Composable
internal fun BatteryManagementScreen(onMenuClick: () -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { BatterySettingsStore.get(context) }
    val settings by store.settings.collectAsStateWithLifecycle()
    val powStore = remember(context) { PowEngineStore.get(context) }
    val powSettings by powStore.settings.collectAsStateWithLifecycle()
    val lightChecks = settings.lightDirectChecks && powSettings.optimizedMode
    fun save(next: BatterySettings) {
        store.save(next)
        val pow = powStore.snapshot()
        if (pow.optimizedMode != next.lightDirectChecks) powStore.save(pow.copy(optimizedMode = next.lightDirectChecks))
    }
    val accent = AmyraxColors.Accent

    PowDirectional {
        ToolPageScaffold(
            textStyle = homeLocalizedTextStyle().copy(textAlign = TextAlign.Start),
            header = {
                PageBar(
                    title = homeText("Battery Management", "مدیریت مصرف باتری"),
                    subtitle = homeText("Changes save automatically", "تغییرات خودکار ذخیره می‌شوند"),
                    onNavigate = onMenuClick,
                )
            },
        ) {
            item { BatteryScore(settings.score(lightChecks), 4, accent) }
            item {
                PowCard {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        BatterySectionTitle(homeText("Power mode", "حالت مصرف"))
                        Row(
                            modifier = Modifier.fillMaxWidth().selectableGroup(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            BatteryPreset.entries.forEach { preset ->
                                val selected = settings.copy(lightDirectChecks = lightChecks) == preset.settings
                                val shape = InnerShape
                                // The mark moves softly from one mode to the other.
                                val fill by animateColorAsState(
                                    targetValue = if (selected) accent.copy(alpha = 0.10f) else AmyraxColors.Surface,
                                    animationSpec = AmyraxMotion.quick(),
                                    label = "battery-mode-fill",
                                )
                                val edge by animateColorAsState(
                                    targetValue = if (selected) accent.copy(alpha = 0.38f) else AmyraxColors.CardBorder,
                                    animationSpec = AmyraxMotion.quick(),
                                    label = "battery-mode-edge",
                                )
                                Box(
                                    modifier = Modifier.weight(1f)
                                        .heightIn(min = 48.dp)
                                        .clip(shape)
                                        .background(fill)
                                        .border(1.dp, edge, shape)
                                        .selectable(selected, role = Role.RadioButton) {
                                            save(preset.settings)
                                        }
                                        .padding(horizontal = 5.dp, vertical = 8.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = when (preset) {
                                            BatteryPreset.BALANCED -> homeText("Balanced", "متعادل")
                                            BatteryPreset.SAVER -> homeText("Saver", "کم‌مصرف")
                                            BatteryPreset.MAX_SAVER -> homeText("Max saver", "فوق‌کم‌مصرف")
                                        },
                                        color = if (selected) accent else AmyraxColors.TextPrimary,
                                        textAlign = TextAlign.Center,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BatterySectionTitle(homeText("Battery-saving settings", "گزینه‌های صرفه‌جویی"))
                    PowCard {
                        PowSwitchRow(
                            icon = Icons.Outlined.NetworkCheck,
                            title = homeText("Lighter connection checks", "بررسی سبک اتصال"),
                            subtitle = homeText(
                                "Checks the connection less often while the screen is off.",
                                "با صفحهٔ خاموش، اتصال کمتر بررسی می‌شود.",
                            ),
                            checked = lightChecks,
                            accent = accent,
                            onCheckedChange = { save(settings.copy(lightDirectChecks = it)) },
                        )
                        PowRowDivider()
                        PowSwitchRow(
                            icon = Icons.Outlined.BarChart,
                            title = homeText("Background traffic stats", "آمار در پس‌زمینه"),
                            subtitle = homeText(
                                "Refreshes traffic stats less often with the screen off.",
                                "وقتی صفحه خاموش است، آمار مصرف دیرتر تازه می‌شود.",
                            ),
                            checked = settings.slowBackgroundStats,
                            accent = accent,
                            onCheckedChange = { store.save(settings.copy(slowBackgroundStats = it)) },
                        )
                        PowRowDivider()
                        PowSwitchRow(
                            icon = Icons.Outlined.NotificationsNone,
                            title = homeText("Lighter VPN notification", "اعلان کم‌مصرف"),
                            subtitle = homeText(
                                "Refreshes the speed in the VPN notification less often.",
                                "عدد سرعت در اعلان اتصال دیرتر تازه می‌شود.",
                            ),
                            checked = settings.slowNotification,
                            accent = accent,
                            onCheckedChange = { store.save(settings.copy(slowNotification = it)) },
                        )
                        PowRowDivider()
                        PowSwitchRow(
                            icon = Icons.Outlined.AutoAwesome,
                            title = homeText("Still home effects", "جلوه‌های ثابت خانه"),
                            subtitle = homeText(
                                "Keeps the dots on the home screen still.",
                                "نقطه‌های پایین صفحهٔ خانه ثابت می‌مانند.",
                            ),
                            checked = settings.staticHomeEffects,
                            accent = accent,
                            onCheckedChange = { store.save(settings.copy(staticHomeEffects = it)) },
                        )
                    }
                }
            }
            item { Box(Modifier.height(4.dp)) }
        }
    }
}

@Composable
private fun BatteryScore(score: Int, segments: Int, accent: Color) {
    PowCard {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PowIconTile(Icons.Outlined.BatteryChargingFull, accent)
                Box(Modifier.weight(1f)) {
                    BatterySectionTitle(homeText("Optimization level", "میزان بهینه‌سازی"))
                }
                Text(
                    text = homeText("$score%", homeLtr("$score٪")),
                    color = accent,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().progressSemantics(score / 100f),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                repeat(segments) { index ->
                    Box(
                        Modifier.weight(1f).height(6.dp).background(
                            color = if (score >= (index + 1) * 100 / segments) accent else AmyraxColors.CardBorder,
                            shape = RoundedCornerShape(3.dp),
                        ),
                    )
                }
            }
            Text(
                text = homeText(
                    "This score shows how many battery-saving settings are on.",
                    "این درصد بر اساس گزینه‌های صرفه‌جوییِ روشن محاسبه می‌شود.",
                ),
                color = AmyraxColors.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 18.sp,
            )
        }
    }
}

@Composable
private fun BatterySectionTitle(text: String) {
    Text(text, color = AmyraxColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
}
