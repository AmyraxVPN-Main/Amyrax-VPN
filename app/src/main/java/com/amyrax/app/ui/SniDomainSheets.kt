package com.amyrax.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amyrax.app.engine.sni.SniRow
import com.amyrax.app.engine.sni.SniSample
import com.amyrax.app.ui.theme.AmyraxColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SniSheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val style = LocalTextStyle.current
    val direction = LocalLayoutDirection.current
    KitSheet(onDismissRequest = onDismiss, containerColor = AmyraxColors.SettingsSurface,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        CompositionLocalProvider(LocalTextStyle provides style, LocalLayoutDirection provides direction) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), color = AmyraxColors.TextPrimary,
                        fontSize = 19.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, homeText("Close", "بستن"), tint = scannerMuted)
                    }
                }
                content()
            }
        }
    }
}

@Composable
private fun ScanMetric(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 13.sp, lineHeight = 21.sp, color = scannerMuted)
        Spacer(Modifier.width(10.dp))
        Text(value, Modifier.weight(1.3f, fill = false), color = AmyraxColors.TextPrimary,
            fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SniSampleDetails(sample: SniSample, heading: String?) {
    Column(Modifier.fillMaxWidth().background(AmyraxColors.Surface, RoundedCornerShape(16.dp))
        .padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (heading != null) {
            Text(heading, color = scannerAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        sample.peer?.let { ScanMetric(homeText("Gateway", "درگاه"), homeLtr(it)) }
        sample.status?.let { ScanMetric("CONNECT-IP", homeLtr("HTTP $it")) }
        if (sample.attempts > 0) {
            ScanMetric(homeText("Web checks", "درخواست‌های موفق وب"),
                homeText("${sample.passed} of ${sample.attempts}", "${sample.passed} از ${sample.attempts}"))
        }
        sample.latency?.let { ScanMetric(homeText("Web ping", "پینگ وب"), homeLtr("$it ms")) }
        ScanMetric(homeText("Duration", "زمان بررسی"), homeLtr("${sample.elapsed} ms"))
        if (sample.reopened) {
            Text(homeText("Tunnel reopened", "تونل دوباره باز شد"), color = scannerMuted, fontSize = 13.sp)
        }
        if (!sample.passedRound) {
            HorizontalDivider(color = AmyraxColors.Divider)
            val note = if (sample.status != null && sample.status in 200..299 && sample.attempts > 0 &&
                sample.passed == 0 && sample.stage != "closed" && !sample.timedOut && !sample.error) {
                homeText("The tunnel opened, but none of the web checks returned HTTP 204.",
                    "تونل باز شد، اما هیچ‌کدام از درخواست‌های وب پاسخ ۲۰۴ نگرفتند.")
            } else sniReason(sample)
            Text(note, color = AmyraxColors.Disconnecting, fontSize = 13.sp, lineHeight = 21.sp)
        }
    }
}

@Composable
internal fun SniResultSheet(name: String, result: SniRow, onDismiss: () -> Unit,
                            onSelect: () -> Unit, selected: Boolean, gatewayAnswered: Boolean = false) {
    SniSheet(homeText("Scan details", "جزئیات اسکن"), onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            DomainName(name, Modifier.fillMaxWidth(), lines = Int.MAX_VALUE, large = true)
            SniOutcomeLabel(result)
            SniNameRefusedNote(result, gatewayAnswered)
            if (!gatewayAnswered && sniStoppedAtTls(result)) SniNoAnswerNote(listOf(result), running = false)
        }
        result.first?.let {
            SniSampleDetails(it, if (result.singleRound) null else homeText("Round 1", "دور اول"))
        }
        result.second?.let { SniSampleDetails(it, homeText("Round 2", "دور دوم")) }
        if (result.first?.passedRound == true && result.second?.passedRound == true &&
            result.first.peer != result.second.peer) {
            Text(homeText("The gateway changed between rounds.", "درگاه دو دور یکسان نبود."),
                color = AmyraxColors.Disconnecting, fontSize = 13.sp)
        }
        if (!selected) {
            ScannerAction(homeText("Select domain", "انتخاب دامنه"), Icons.Outlined.Check, onSelect, Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun SniAddSheet(onDismiss: () -> Unit, onAdd: (String) -> Int) {
    var draft by rememberSaveable { mutableStateOf("") }
    var invalid by rememberSaveable { mutableStateOf(false) }
    SniSheet(homeText("Add domains", "افزودن دامنه"), onDismiss) {
        Text(homeText("Type or paste one domain per line.", "هر دامنه را در یک خط بنویسید یا بچسبانید."),
            color = scannerMuted, fontSize = 14.sp, lineHeight = 22.sp)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            KitField(
                value = draft, onValueChange = { draft = it; invalid = false },
                modifier = Modifier.fillMaxWidth(), minLines = 3, maxLines = 5, isError = invalid,
                textStyle = LocalTextStyle.current.copy(fontFamily = LatinFont, textDirection = TextDirection.Ltr),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                placeholder = { Text("example.com", fontFamily = LatinFont, color = scannerMuted) },
            )
        }
        if (invalid) {
            Text(homeText("Enter a valid domain that is new to the list.", "دامنه نامعتبر است یا قبلاً در فهرست بوده."),
                color = AmyraxColors.Error, fontSize = 13.sp)
        }
        ScannerAction(homeText("Add to list", "افزودن به فهرست"), Icons.Outlined.Add,
            onClick = { if (onAdd(draft) > 0) onDismiss() else invalid = true },
            modifier = Modifier.fillMaxWidth(), enabled = draft.isNotBlank())
    }
}

@Composable
internal fun SniRemoveDialog(name: String, onDismiss: () -> Unit, onRemove: () -> Unit) {
    KitAlert(
        onDismissRequest = onDismiss,
        title = { Text(homeText("Remove domain?", "دامنه از فهرست حذف شود؟"),
            color = AmyraxColors.TextPrimary, fontFamily = homeLocalizedFont(), fontSize = 18.sp) },
        text = { DomainName(name, Modifier.fillMaxWidth(), lines = Int.MAX_VALUE) },
        confirmButton = {
            TextButton(onClick = onRemove) {
                Text(homeText("Remove", "حذف"), color = AmyraxColors.Error, fontFamily = homeLocalizedFont())
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(homeText("Cancel", "لغو"), color = AmyraxColors.TextPrimary, fontFamily = homeLocalizedFont())
            }
        },
    )
}
