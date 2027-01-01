package com.amyrax.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amyrax.app.BuildConfig
import com.amyrax.app.core.Brand
import com.amyrax.app.logging.AppLogRepository
import com.amyrax.app.logging.LogSource
import com.amyrax.app.platform.CAN_SHOW_DOWNLOADED_UPDATE
import com.amyrax.app.platform.showDownloadedUpdate
import com.amyrax.app.ui.theme.AmyraxColors
import com.amyrax.app.update.AppRelease
import com.amyrax.app.update.UpdateUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private val SupportPurple: Color get() = AmyraxColors.Accent
private val TelegramBlue = Color(0xFF37AEE2)

@Composable
internal fun SupportScreen(
    onMenuClick: () -> Unit,
    updateState: UpdateUiState,
    onCheckForUpdate: () -> Unit,
    onUpdate: (AppRelease) -> Unit,
) {
    val context = LocalContext.current
    val direction = if (LocalHomePersian.current) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        ToolPageScaffold(
            textStyle = homeLocalizedTextStyle().copy(textAlign = TextAlign.Start),
            header = {
                PageBar(
                    title = homeText("Support", "پشتیبانی"),
                    subtitle = homeText("Community, updates and project links", "ارتباط با ما، به‌روزرسانی‌ها و لینک‌های پروژه"),
                    onNavigate = onMenuClick,
                )
            },
        ) {
                item { SupportIntroCard() }
                item { SupportSectionLabel(homeText("Telegram", "تلگرام")) }
                item {
                    SupportLinkCard(
                        title = homeText("Amyrax VPN on Telegram", "تلگرام ${supportLtr(Brand.NAME)}"),
                        address = Brand.TELEGRAM_ADDRESS,
                        icon = Icons.Outlined.Send,
                        accent = TelegramBlue,
                        onClick = { openExternalLink(context, Brand.TELEGRAM_URL) },
                    )
                }
                item { SupportSectionLabel(homeText("Application", "برنامه")) }
                item {
                    VersionAndUpdateCard(
                        state = updateState,
                        onCheckForUpdate = onCheckForUpdate,
                        onUpdate = onUpdate,
                    )
                }
                item {
                    SupportLinkCard(
                        title = homeText("Project on GitHub", "پروژه در ${supportLtr("GitHub")}"),
                        address = supportLtr(Brand.REPOSITORY),
                        icon = Icons.Outlined.Code,
                        accent = SupportPurple,
                        onClick = { openExternalLink(context, Brand.REPOSITORY_URL) },
                    )
                }
                item {
                    SupportLinkCard(
                        title = homeText("Give it a star", "ستاره بده"),
                        address = homeText("Helps others find the app", "کمک می‌کنه بقیه هم پیداش کنن"),
                        icon = Icons.Outlined.StarOutline,
                        accent = SupportPurple,
                        onClick = { openExternalLink(context, Brand.REPOSITORY_URL) },
                    )
                }
                item { Spacer(Modifier.height(8.dp).navigationBarsPadding()) }
        }
    }
}

@Composable
private fun SupportSectionLabel(text: String) = SectionLabel(text)

@Composable
private fun UpdateErrorToLog(state: UpdateUiState) {
    if (state !is UpdateUiState.Error) return
    LaunchedEffect(state) {
        if (loggedUpdateError !== state) {
            loggedUpdateError = state
            AppLogRepository.warning(LogSource.APP, "Update failed: ${state.message}")
        }
    }
}

private var loggedUpdateError: UpdateUiState.Error? = null

@Composable
private fun SupportIntroCard() {
    Row(
        modifier = Modifier.fillMaxWidth().panel().padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(Icons.Outlined.SupportAgent, size = 46.dp, shape = InnerShape)
        Spacer(Modifier.size(13.dp))
        Column(Modifier.weight(1f)) {
            Text(homeText("We're here to help", "اینجاییم تا کمکت کنیم"), color = AmyraxColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(3.dp))
            Text(
                homeText(
                    "News, new versions and answers, all on our Telegram.",
                    "خبرها، نسخه‌های جدید و جواب سؤال‌هات، همه توی تلگرام ماست.",
                ),
                color = AmyraxColors.TextSecondary,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
            )
        }
    }
}

@Composable
private fun SupportLinkCard(
    title: String,
    address: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .panel()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon, size = 40.dp, tint = accent.takeIf { it != SupportPurple })
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = AmyraxColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(address, color = AmyraxColors.TextSecondary, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
            Icon(
                Icons.Outlined.OpenInNew,
                homeText("Open $title", "باز کردن $title"),
                tint = AmyraxColors.TextSecondary,
                modifier = Modifier.size(18.dp),
            )
    }
}

@Composable
private fun VersionAndUpdateCard(
    state: UpdateUiState,
    onCheckForUpdate: () -> Unit,
    onUpdate: (AppRelease) -> Unit,
) {
    val availableRelease = when (state) {
        is UpdateUiState.Available -> state.release
        is UpdateUiState.Error -> state.release
        else -> null
    }
    val status = when (state) {
        UpdateUiState.Idle -> homeText(
            "Automatic GitHub release checks are enabled",
            "بررسی خودکار نسخه‌های جدید در ${supportLtr("GitHub")} فعاله",
        )
        UpdateUiState.Checking -> homeText(
            "Checking GitHub Releases…",
            "در حال بررسی ${supportLtr("GitHub Releases")}…",
        )
        UpdateUiState.UpToDate -> homeText("You are using the latest release", "از آخرین نسخه استفاده می‌کنی")
        is UpdateUiState.Available -> homeText(
            "Version ${state.release.version} is ready",
            "نسخه ${supportLtr(state.release.version)} آماده‌ست",
        )
        is UpdateUiState.Downloading -> state.progress?.let {
            homeText("Downloading update… $it%", "در حال دانلود به‌روزرسانی… ${supportLtr("$it%")}")
        } ?: homeText("Downloading update…", "در حال دانلود به‌روزرسانی…")
        is UpdateUiState.Ready -> homeText(
            "Downloaded. Open your Downloads folder and install the file.",
            "دانلود شد. به پوشهٔ دانلودها برو و فایل رو نصب کن.",
        )
        is UpdateUiState.Error -> updateErrorText(state.message, LocalHomePersian.current)
    }
    UpdateErrorToLog(state)
    val readyFile = (state as? UpdateUiState.Ready)?.fileName?.takeIf { CAN_SHOW_DOWNLOADED_UPDATE }
    val scope = rememberCoroutineScope()
    val statusColor by animateColorAsState(
        targetValue = when (state) {
            UpdateUiState.UpToDate -> AmyraxColors.Connected
            is UpdateUiState.Available -> SupportPurple
            is UpdateUiState.Error -> AmyraxColors.Error
            else -> AmyraxColors.TextSecondary
        },
        animationSpec = AmyraxMotion.standard(),
        label = "updateStatusColor",
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .panel()
            .animateContentSize(AmyraxMotion.size)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BrandMark(40.dp)
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(homeText("Current version", "نسخه فعلی"), color = AmyraxColors.TextSecondary, fontSize = 11.5.sp)
                Text(
                    homeLatinDigits(homeLtr("v${BuildConfig.VERSION_NAME}")),
                    color = AmyraxColors.TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (state == UpdateUiState.Checking) {
                CircularProgressIndicator(modifier = Modifier.size(21.dp), color = SupportPurple, strokeWidth = 2.dp)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            homeLatinDigits(status),
            modifier = Modifier.fillMaxWidth(),
            color = statusColor,
            fontSize = 11.5.sp,
            textAlign = if (LocalHomePersian.current) TextAlign.Right else TextAlign.Start,
            style = LocalTextStyle.current.copy(
                textDirection = if (LocalHomePersian.current) TextDirection.Rtl else TextDirection.Content,
            ),
        )
        Spacer(Modifier.height(12.dp))
        ActionButton(
            onClick = {
                when {
                    readyFile != null -> scope.launch(Dispatchers.IO) { showDownloadedUpdate(readyFile) }
                    availableRelease != null -> onUpdate(availableRelease)
                    else -> onCheckForUpdate()
                }
            },
            enabled = state !is UpdateUiState.Downloading && state != UpdateUiState.Checking,
            modifier = Modifier.fillMaxWidth().height(43.dp),
            shape = RoundedCornerShape(13.dp),
        ) {
            Icon(
                when {
                    readyFile != null -> Icons.Outlined.FolderOpen
                    availableRelease != null -> Icons.Outlined.Download
                    else -> Icons.Outlined.NewReleases
                },
                null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.size(7.dp))
            Text(
                when {
                    readyFile != null -> homeText("Open folder", "باز کردن پوشه")
                    availableRelease != null -> homeText("Update now", "همین حالا به‌روزرسانی کن")
                    else -> homeText("Check for updates", "بررسی نسخه جدید")
                },
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

internal fun supportLtr(value: String): String = "\u2066$value\u2069"

internal fun openExternalLink(context: Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

