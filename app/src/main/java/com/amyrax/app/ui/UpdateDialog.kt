package com.amyrax.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amyrax.app.BuildConfig
import com.amyrax.app.platform.CAN_SHOW_DOWNLOADED_UPDATE
import com.amyrax.app.platform.showDownloadedUpdate
import com.amyrax.app.ui.theme.AmyraxColors
import com.amyrax.app.update.AppRelease
import com.amyrax.app.update.ReleaseNotes
import com.amyrax.app.update.UpdateUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** A new version: what is new in it, and the way to get it. */
@Composable
internal fun AppUpdateDialog(state: UpdateUiState, visible: Boolean, onUpdate: (AppRelease) -> Unit, onDismiss: () -> Unit) {
    val now = when (state) {
        is UpdateUiState.Available -> state.release
        is UpdateUiState.Downloading -> state.release
        is UpdateUiState.Ready -> state.release
        is UpdateUiState.Error -> state.release
        else -> null
    }
    // It keeps its words while it leaves.
    val kept = remember { arrayOfNulls<AppRelease>(1) }
    if (now != null) kept[0] = now
    val release = kept[0] ?: return
    val persian = LocalHomePersian.current
    val scope = rememberCoroutineScope()
    val readyFile = (state as? UpdateUiState.Ready)?.fileName?.takeIf { CAN_SHOW_DOWNLOADED_UPDATE }
    val notes = remember(release, persian) { ReleaseNotes.lines(release.notes, persian) }
    AnimatedHomeMetricDialog(
        visible = visible && now != null,
        title = when (state) {
            is UpdateUiState.Downloading -> homeText("Downloading", "در حال دانلود")
            is UpdateUiState.Ready -> homeText("Ready to install", "آمادهٔ نصب")
            is UpdateUiState.Error -> homeText("Download stopped", "دانلود متوقف شد")
            else -> homeText("New version", "نسخهٔ جدید")
        },
        subtitle = "${supportLtr(BuildConfig.VERSION_NAME)}  ${if (persian) "←" else "→"}  ${supportLtr(release.version)}",
        icon = Icons.Outlined.Download,
        onDismissRequest = onDismiss,
    ) {
        PowDirectional {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when (state) {
                    is UpdateUiState.Error -> Words(updateErrorText(state.message, persian), AmyraxColors.Error)
                    is UpdateUiState.Ready -> {
                        Words(homeText("Open Downloads and install this file:", "پوشهٔ دانلودها رو باز کن و این فایل رو نصب کن:"))
                        Text(
                            homeLatinDigits(supportLtr(state.fileName)), color = AmyraxColors.TextPrimary, fontSize = 13.sp, lineHeight = 20.sp,
                            textAlign = TextAlign.Left, modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    else -> Column(
                        Modifier.fillMaxWidth().heightIn(max = 260.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (notes.isEmpty()) Words(homeText("Fixes and improvements.", "رفع اشکال و بهبود برنامه."))
                        notes.forEach { Note(it) }
                    }
                }
                if (state is UpdateUiState.Downloading) {
                    val part = state.progress
                    KitProgress(Modifier.fillMaxWidth(), progress = if (part == null) null else ({ part / 100f }))
                    if (part != null) Words(homeText("$part%", "${homeLtr("$part")}٪"))
                } else {
                    ActionButton(
                        onClick = {
                            when {
                                readyFile != null -> scope.launch(Dispatchers.IO) { showDownloadedUpdate(readyFile) }
                                state is UpdateUiState.Ready -> onDismiss()
                                else -> onUpdate(release)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            when {
                                readyFile != null -> homeText("Open folder", "باز کردن پوشه")
                                state is UpdateUiState.Ready -> homeText("Got it", "متوجه شدم")
                                state is UpdateUiState.Error -> homeText("Try again", "دوباره امتحان کن")
                                else -> homeText("Update", "به‌روزرسانی")
                            },
                        )
                    }
                    if (state !is UpdateUiState.Ready) {
                        QuietButton(onDismiss, Modifier.fillMaxWidth(), ink = AmyraxColors.TextSecondary) { Text(homeText("Later", "بعداً")) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Words(text: String, color: androidx.compose.ui.graphics.Color = AmyraxColors.TextSecondary) {
    Text(
        text, color = color, fontSize = 13.sp, lineHeight = 21.sp, fontFamily = homeLocalizedFont(),
        textAlign = TextAlign.Start, modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun Note(line: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.padding(top = 9.dp).size(5.dp).background(AmyraxColors.Accent, CircleShape), Alignment.Center) {}
        Text(
            if (LocalHomePersian.current) localizePersian(line) else line, color = AmyraxColors.TextPrimary, fontSize = 13.5.sp, lineHeight = 22.sp,
            fontWeight = FontWeight.Normal, fontFamily = homeLocalizedFont(), textAlign = TextAlign.Start, modifier = Modifier.weight(1f),
        )
    }
}
