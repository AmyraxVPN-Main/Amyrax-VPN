package com.amyrax.app.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ListAlt
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amyrax.app.logging.AppLogEntry
import com.amyrax.app.logging.AppLogRepository
import com.amyrax.app.logging.LogLevel
import com.amyrax.app.logging.LogSource
import com.amyrax.app.ui.theme.AmyraxColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val LogSurface: Color get() = AmyraxColors.Surface
private val LogBorder: Color get() = AmyraxColors.CardBorder
private val LogBlue: Color get() = AmyraxColors.Accent

@Composable
internal fun LiveLogsScreen(onMenuClick: () -> Unit) {
    val logs by AppLogRepository.entries.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val persian = LocalHomePersian.current
    val wordsFont = homeLocalizedFont()
    val wordsAlign = if (persian) TextAlign.Right else TextAlign.Start
    var autoScroll by remember { mutableStateOf(true) }
    var exportVisible by remember { mutableStateOf(false) }
    var selectedSource by remember { mutableStateOf<LogSource?>(null) }
    val visibleLogs = remember(logs, selectedSource) {
        selectedSource?.let { source -> logs.filter { it.source == source } } ?: logs
    }

    LaunchedEffect(visibleLogs.lastOrNull()?.id, autoScroll) {
        if (autoScroll && visibleLogs.isNotEmpty()) {
            listState.animateScrollToItem(visibleLogs.lastIndex)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AmyraxColors.Background)
            .padding(WindowInsets.safeDrawing.asPaddingValues()),
    ) {
        PageColumn(
            panes = true,
            header = {
                LogsHeader(onMenuClick = onMenuClick)
            },
        ) {
            LogSummaryBar(
                count = visibleLogs.size,
                autoScroll = autoScroll,
                onAutoScroll = { autoScroll = !autoScroll },
                onCopy = {
                    scope.launch {
                        val text = withContext(Dispatchers.Default) { AppLogRepository.snapshotText() }
                        clipboard.setText(AnnotatedString(text))
                        AppLogRepository.info(LogSource.APP, "Log snapshot copied")
                    }
                },
                onClear = { AppLogRepository.clear() },
                onExport = { exportVisible = true },
            )
            Spacer(Modifier.height(10.dp))
            SourceFilters(selectedSource = selectedSource, onSelect = { selectedSource = it })
            Spacer(Modifier.height(10.dp))

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(PanelShape)
                    .background(LogSurface)
                    .border(1.dp, LogBorder, PanelShape),
            ) {
                Crossfade(
                    targetState = visibleLogs.isEmpty(),
                    animationSpec = AmyraxMotion.standard(),
                    label = "logList",
                ) { empty ->
                    if (empty) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ListAlt,
                                contentDescription = null,
                                tint = AmyraxColors.TextSecondary.copy(alpha = 0.55f),
                                modifier = Modifier.size(34.dp),
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                homeText("No log entries", "هنوز لاگی نیست"),
                                color = AmyraxColors.TextSecondary,
                                fontSize = 13.sp,
                                fontFamily = wordsFont,
                            )
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(10.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            items(visibleLogs, key = { it.id }) { entry -> LogRow(entry) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(7.dp))
            Text(
                text = homeText(
                    "Memory buffer • newest ${logs.size}/2000 entries",
                    "حافظهٔ موقت • ${homeLtr("${logs.size}/2000")} مورد آخر",
                ),
                color = AmyraxColors.TextSecondary.copy(alpha = 0.72f),
                fontSize = 11.sp,
                fontFamily = wordsFont,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
    if (exportVisible) {
        LogExportSheet(onDismiss = { exportVisible = false })
    }
}

@Composable
private fun LogsHeader(onMenuClick: () -> Unit) {
    PageBar(
        title = homeText("Live logs", "لاگ‌های زنده"),
        subtitle = homeText("What the app and the connection do right now", "کارهای برنامه و اتصال، لحظه به لحظه"),
        onNavigate = onMenuClick,
    ) {
        Row(
            Modifier.background(AmyraxColors.Connected.copy(alpha = 0.13f), CircleShape).padding(horizontal = 11.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.size(7.dp).background(AmyraxColors.Connected, CircleShape))
            Text(homeText("LIVE", "زنده"), color = AmyraxColors.Connected, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, fontFamily = homeLocalizedFont())
        }
    }
}

@Composable
private fun LogSummaryBar(
    count: Int,
    autoScroll: Boolean,
    onAutoScroll: () -> Unit,
    onCopy: () -> Unit,
    onClear: () -> Unit,
    onExport: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PanelShape)
            .background(AmyraxColors.Surface)
            .border(1.dp, LogBorder, PanelShape)
            .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            val font = homeLocalizedFont()
            Text(
                homeText("EVENT STREAM", "رویدادها"),
                color = LogBlue,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = font,
            )
            Text(
                homeText("$count entries", "$count مورد"),
                color = AmyraxColors.TextSecondary,
                fontSize = 11.5.sp,
                fontFamily = font,
            )
        }
        LogActionButton(
            icon = if (autoScroll) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            description = if (autoScroll) {
                homeText("Pause auto-scroll", "نگه‌داشتن صفحه")
            } else {
                homeText("Resume auto-scroll", "دنبال کردن لاگ‌های جدید")
            },
            active = autoScroll,
            onClick = onAutoScroll,
        )
        LogActionButton(Icons.Rounded.IosShare, homeText("Export log file", "ذخیرهٔ فایل لاگ"), onClick = onExport)
        LogActionButton(Icons.Rounded.ContentCopy, homeText("Copy logs", "کپی لاگ‌ها"), onClick = onCopy)
        LogActionButton(Icons.Rounded.DeleteSweep, homeText("Clear logs", "پاک کردن لاگ‌ها"), onClick = onClear)
    }
}

@Composable
private fun LogActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    RemoteIconButton(onClick = onClick, modifier = Modifier.size(38.dp)) {
        val tint by animateColorAsState(
            targetValue = if (active) LogBlue else AmyraxColors.TextSecondary,
            animationSpec = AmyraxMotion.quick(),
            label = "logAction",
        )
        Icon(icon, description, tint = tint, modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun SourceFilters(selectedSource: LogSource?, onSelect: (LogSource?) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        LogFilterChip(homeText("ALL", "همه"), selectedSource == null, { onSelect(null) }, homeLocalizedFont())
        LogSource.entries.forEach { source ->
            LogFilterChip(source.label, selectedSource == source, { onSelect(source) })
        }
    }
}

@Composable
private fun LogFilterChip(label: String, selected: Boolean, onClick: () -> Unit, font: FontFamily = homeLocalizedFont()) {
    val fill by animateColorAsState(
        targetValue = if (selected) LogBlue.copy(alpha = 0.13f) else AmyraxColors.Surface,
        animationSpec = AmyraxMotion.quick(),
        label = "logFilterFill",
    )
    val edge by animateColorAsState(
        targetValue = if (selected) Color.Transparent else LogBorder,
        animationSpec = AmyraxMotion.quick(),
        label = "logFilterEdge",
    )
    val ink by animateColorAsState(
        targetValue = if (selected) LogBlue else AmyraxColors.TextSecondary,
        animationSpec = AmyraxMotion.quick(),
        label = "logFilterInk",
    )
    androidx.compose.material3.Surface(
        onClick = onClick,
        modifier = Modifier.height(34.dp),
        shape = CircleShape,
        color = fill,
        border = androidx.compose.foundation.BorderStroke(1.dp, edge),
    ) {
        Box(
            modifier = Modifier.fillMaxHeight().widthIn(min = 38.dp).padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                color = ink,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontFamily = font,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun LogRow(entry: AppLogEntry) {
    val levelColor = when (entry.level) {
        LogLevel.DEBUG -> AmyraxColors.TextSecondary
        LogLevel.INFO -> AmyraxColors.Accent
        LogLevel.SUCCESS -> AmyraxColors.Connected
        LogLevel.WARNING -> AmyraxColors.Fair
        LogLevel.ERROR -> AmyraxColors.Error
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 4.dp)
                .size(5.dp)
                .background(levelColor, CircleShape),
        )
        Spacer(Modifier.size(7.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    entry.timestamp,
                    color = AmyraxColors.TextSecondary.copy(alpha = 0.78f),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                )
                Spacer(Modifier.size(7.dp))
                Text(
                    entry.source.label,
                    color = levelColor,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                entry.message,
                color = AmyraxColors.TextPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                maxLines = 8,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
