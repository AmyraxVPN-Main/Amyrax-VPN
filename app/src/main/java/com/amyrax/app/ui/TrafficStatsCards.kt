package com.amyrax.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amyrax.app.ui.theme.AmyraxColors
import com.amyrax.app.vpn.MonthlyTrafficStore
import com.amyrax.app.vpn.TrafficStatsStore
import java.util.Locale

/** Figures keep their width, so a running number does not shake. */
internal val NumberStyle = TextStyle(fontFamily = LatinFont, fontFeatureSettings = "tnum", textDirection = TextDirection.Ltr)

@Composable
internal fun TrafficUsagePanels() {
    val context = LocalContext.current
    val stats by TrafficStatsStore.stats.collectAsState()
    val monthly by remember(context) { MonthlyTrafficStore.get(context) }.usage.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TrafficPeriodPanel(
            title = homeText("This session", "این جلسه"),
            downloadBytes = stats.downloadBytes,
            uploadBytes = stats.uploadBytes,
        )
        TrafficPeriodPanel(
            title = homeText("This month", "این ماه"),
            downloadBytes = monthly.downloadBytes,
            uploadBytes = monthly.uploadBytes,
        )
    }
}

internal fun monthlyTrafficLabel(totalBytes: Long): String = formatBytesLabel(totalBytes)

@Composable
private fun TrafficPeriodPanel(
    title: String,
    downloadBytes: Long,
    uploadBytes: Long,
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(AmyraxColors.Fill, shape)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(36.dp)
                .clip(RoundedCornerShape(50))
                .background(AmyraxColors.Connecting),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                title,
                color = AmyraxColors.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = homeLocalizedFont(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                TrafficDirectionValue(
                    icon = Icons.Rounded.ArrowDownward,
                    bytes = downloadBytes,
                    modifier = Modifier.weight(1f),
                )
                TrafficDirectionValue(
                    icon = Icons.Rounded.ArrowUpward,
                    bytes = uploadBytes,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun TrafficDirectionValue(
    icon: ImageVector,
    bytes: Long,
    modifier: Modifier,
) {
    val formatted = formatBytes(bytes)
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = AmyraxColors.Connecting, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(5.dp))
        Text(
            formatted.amount,
            color = AmyraxColors.TextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Clip,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            formatted.unit,
            color = AmyraxColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

internal data class FormattedBytes(val amount: String, val unit: String)

private fun formatBytesLabel(bytes: Long): String {
    val formatted = formatBytes(bytes)
    return "${formatted.amount} ${formatted.unit}"
}

internal fun formatBytes(bytes: Long): FormattedBytes {
    val value = bytes.coerceAtLeast(0L).toDouble()
    return when {
        value >= 1_073_741_824.0 -> FormattedBytes(
            String.format(Locale.US, if (value < 10_737_418_240.0) "%.2f" else "%.1f", value / 1_073_741_824.0),
            "GB",
        )
        value >= 1_048_576.0 -> FormattedBytes(
            String.format(Locale.US, if (value < 104_857_600.0) "%.1f" else "%.0f", value / 1_048_576.0),
            "MB",
        )
        value >= 1_024.0 -> FormattedBytes(
            String.format(Locale.US, if (value < 102_400.0) "%.1f" else "%.0f", value / 1_024.0),
            "KB",
        )
        else -> FormattedBytes(value.toLong().toString(), "B")
    }
}
