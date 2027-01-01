package com.amyrax.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.amyrax.app.settings.DirectDomainImport
import com.amyrax.app.ui.theme.AmyraxColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DirectDomainsSheet(
    title: String,
    state: SheetState,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    KitSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = AmyraxColors.Surface,
        contentColor = AmyraxColors.TextPrimary,
        dragHandle = {
            Box(
                Modifier.padding(top = 12.dp, bottom = 8.dp).size(width = 36.dp, height = 4.dp)
                    .background(AmyraxColors.TextSecondary.copy(alpha = 0.4f), CircleShape),
            )
        },
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            DirectDomainsPanelTitle(title, fontSize = 21)
            content()
        }
    }
}

@Composable
internal fun DirectDomainsActionGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(AmyraxColors.TextPrimary.copy(alpha = 0.035f)),
        content = content,
    )
}

@Composable
internal fun DirectDomainsAction(
    icon: ImageVector,
    title: String,
    accent: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DirectDomainsPanelIcon(icon, if (enabled) accent else AmyraxColors.TextSecondary, size = 36)
        Text(
            title, color = if (enabled) AmyraxColors.TextPrimary else AmyraxColors.TextSecondary,
            fontSize = 14.sp, fontWeight = FontWeight.Medium,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DirectDomainsAddSheet(
    accent: Color,
    onDismiss: () -> Unit,
    onManual: () -> Unit,
    onPaste: () -> Unit,
    onFile: () -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var choosing by remember { mutableStateOf(false) }

    fun choose(action: () -> Unit) {
        if (choosing) return
        choosing = true
        scope.launch {
            state.hide()
            onDismiss()
            action()
        }
    }

    DirectDomainsSheet(
        title = homeText("Add domains", "افزودن دامنه"),
        state = state,
        onDismiss = onDismiss,
    ) {
        DirectDomainsActionGroup {
            DirectDomainsAction(Icons.Outlined.Add, homeText("One domain", "یک دامنه"), accent, !choosing) {
                choose(onManual)
            }
            HorizontalDivider(color = AmyraxColors.TextSecondary.copy(alpha = 0.13f))
            DirectDomainsAction(
                Icons.Outlined.ContentPaste,
                homeText("Paste list", "چسباندن فهرست"),
                accent, !choosing,
            ) {
                choose(onPaste)
            }
            HorizontalDivider(color = AmyraxColors.TextSecondary.copy(alpha = 0.13f))
            DirectDomainsAction(
                Icons.Outlined.FolderOpen,
                homeText("Choose .txt file", "انتخاب فایل متنی"),
                accent, !choosing,
            ) {
                choose(onFile)
            }
        }
    }
}

@Composable
internal fun DirectDomainEditor(
    original: String,
    accent: Color,
    onDismiss: () -> Unit,
    onSave: (String) -> String?,
) {
    var value by rememberSaveable(original) { mutableStateOf(original) }
    var error by remember { mutableStateOf<String?>(null) }
    val focusRequester = remember { FocusRequester() }
    val isNew = original.isEmpty()
    fun save() {
        if (value.isNotBlank()) error = onSave(value)
    }

    DirectDomainsPanelDialog(
        title = if (isNew) homeText("Add domain", "افزودن دامنه") else homeText("Edit domain", "ویرایش دامنه"),
        icon = if (isNew) Icons.Outlined.Add else Icons.Outlined.Edit,
        accent = accent,
        onDismiss = onDismiss,
        primaryLabel = if (isNew) homeText("Add", "افزودن") else homeText("Save", "ذخیره"),
        primaryEnabled = value.isNotBlank(),
        onPrimary = { save() },
    ) {
        LaunchedEffect(Unit) { focusRequester.requestFocus() }
        KitField(
            value = value,
            onValueChange = {
                value = it
                error = null
            },
            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
            singleLine = true,
            label = { Text(homeText("Domain address", "آدرس دامنه"), fontFamily = homeLocalizedFont()) },
            placeholder = {
                Text(
                    "example.com",
                    Modifier.fillMaxWidth(),
                    style = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr, textAlign = TextAlign.Left),
                )
            },
            textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr, textAlign = TextAlign.Left),
            isError = error != null,
            supportingText = error?.let { message -> { Text(message) } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { save() }),
        )
    }
}

@Composable
internal fun DirectDomainsImportDialog(
    preview: DirectDomainImport.Preview,
    accent: Color,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val count = preview.newHosts.size
    val addLabel = homeText(if (count == 1) "Add 1 domain" else "Add $count domains", "افزودن ${faDigits(count)} دامنه")
    DirectDomainsPanelDialog(
        title = homeText("Review domain list", "پیش‌نمایش فهرست دامنه‌ها"),
        icon = Icons.AutoMirrored.Outlined.PlaylistAdd,
        accent = accent,
        onDismiss = onDismiss,
        primaryLabel = if (count > 0) addLabel else homeText("Close", "بستن"),
        showCancel = count > 0,
        onPrimary = if (count > 0) onConfirm else onDismiss,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ImportCount(count, homeText("New", "جدید"), accent, Modifier.weight(1f))
            ImportCount(preview.duplicateCount, homeText("Duplicates", "تکراری"), AmyraxColors.TextSecondary, Modifier.weight(1f))
            val invalidTint = if (preview.invalidCount > 0) MaterialTheme.colorScheme.error else AmyraxColors.TextSecondary
            ImportCount(preview.invalidCount, homeText("Invalid", "نامعتبر"), invalidTint, Modifier.weight(1f))
        }
        if (count > 0) {
            DirectDomainsActionGroup {
                preview.newHosts.take(4).forEach { host ->
                    Text(
                        host,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
                        color = AmyraxColors.TextPrimary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr),
                    )
                }
                if (count > 4) {
                    val remaining = count - 4
                    Text(
                        homeText("and $remaining more", "و ${faDigits(remaining)} دامنهٔ دیگر"),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        color = AmyraxColors.TextSecondary, fontSize = 12.sp,
                    )
                }
            }
            DirectDomainsNotice(accent)
        } else if (preview.invalidCount > 0) {
            Text(
                homeText("Put one domain on each line, for example example.com.", "هر دامنه را در یک خط بنویسید، مثل example.com."),
                color = AmyraxColors.TextSecondary, fontSize = 13.sp,
            )
        }
    }
}

@Composable
private fun DirectDomainsPanelDialog(
    title: String,
    icon: ImageVector,
    accent: Color,
    onDismiss: () -> Unit,
    primaryLabel: String,
    onPrimary: () -> Unit,
    primaryEnabled: Boolean = true,
    showCancel: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = AmyraxColors.Surface,
        ) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DirectDomainsPanelIcon(icon, accent, size = 42)
                    DirectDomainsPanelTitle(title, fontSize = 18, modifier = Modifier.weight(1f))
                }
                content()
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showCancel) {
                        TextButton(onClick = onDismiss) {
                            Text(
                                homeText("Cancel", "لغو"),
                                color = AmyraxColors.TextSecondary,
                                style = homeLocalizedTextStyle(),
                            )
                        }
                    }
                    ActionButton(
                        onClick = onPrimary,
                        enabled = primaryEnabled,
                        modifier = Modifier.heightIn(min = 44.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(primaryLabel, style = homeLocalizedTextStyle())
                    }
                }
            }
        }
    }
}

@Composable
private fun DirectDomainsPanelTitle(title: String, fontSize: Int, modifier: Modifier = Modifier) {
    Text(
        title, modifier.semantics { heading() },
        color = AmyraxColors.TextPrimary, fontSize = fontSize.sp, fontWeight = FontWeight.SemiBold,
        lineHeight = (fontSize + 7).sp,
        textAlign = TextAlign.Start,
    )
}

@Composable
private fun DirectDomainsPanelIcon(icon: ImageVector, tint: Color, size: Int) {
    Box(
        Modifier.size(size.dp).background(tint.copy(alpha = 0.10f), RoundedCornerShape(11.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun ImportCount(count: Int, label: String, tint: Color, modifier: Modifier) {
    val shape = RoundedCornerShape(11.dp)
    Column(
        modifier.background(tint.copy(alpha = 0.07f), shape)
            .border(1.dp, AmyraxColors.CardBorder, shape).padding(horizontal = 3.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(count.toString(), color = tint, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Text(label, color = AmyraxColors.TextSecondary, fontSize = 11.sp, textAlign = TextAlign.Center)
    }
}
