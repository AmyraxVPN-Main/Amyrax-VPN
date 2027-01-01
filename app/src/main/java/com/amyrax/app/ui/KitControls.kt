package com.amyrax.app.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amyrax.app.ui.theme.AmyraxColors

/** The one text field of the app: a soft well that gets an accent line while it is typed in. */
@Composable
internal fun KitField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = LocalTextStyle.current,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
) = OutlinedTextField(
    value, onValueChange, modifier, enabled, readOnly, textStyle, label, placeholder, leadingIcon, trailingIcon,
    supportingText = supportingText, isError = isError, visualTransformation = visualTransformation,
    keyboardOptions = keyboardOptions, keyboardActions = keyboardActions, singleLine = singleLine, maxLines = maxLines,
    minLines = minLines, shape = InnerShape,
    colors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = AmyraxColors.TextPrimary, unfocusedTextColor = AmyraxColors.TextPrimary, errorTextColor = AmyraxColors.TextPrimary,
        focusedContainerColor = AmyraxColors.Fill, unfocusedContainerColor = AmyraxColors.Fill,
        disabledContainerColor = AmyraxColors.Fill, errorContainerColor = AmyraxColors.Fill,
        cursorColor = AmyraxColors.Accent, errorCursorColor = AmyraxColors.Error,
        focusedBorderColor = AmyraxColors.Accent.copy(alpha = 0.7f), unfocusedBorderColor = AmyraxColors.CardBorder,
        disabledBorderColor = AmyraxColors.CardBorder, errorBorderColor = AmyraxColors.Error.copy(alpha = 0.7f),
        focusedLabelColor = AmyraxColors.Accent, unfocusedLabelColor = AmyraxColors.TextSecondary,
        focusedPlaceholderColor = AmyraxColors.TextSecondary, unfocusedPlaceholderColor = AmyraxColors.TextSecondary,
        focusedLeadingIconColor = AmyraxColors.TextSecondary, unfocusedLeadingIconColor = AmyraxColors.TextSecondary,
        focusedTrailingIconColor = AmyraxColors.TextSecondary, unfocusedTrailingIconColor = AmyraxColors.TextSecondary,
        focusedSupportingTextColor = AmyraxColors.TextSecondary, unfocusedSupportingTextColor = AmyraxColors.TextSecondary,
    ),
)

/** A question that must be answered before anything else. */
@Composable
internal fun KitAlert(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
) {
    val words = homeLocalizedTextStyle()
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        dismissButton = dismissButton,
        icon = icon,
        title = title?.let { { Styled(words.copy(fontSize = 17.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold), it) } },
        text = text?.let { { Styled(words.copy(fontSize = 13.5.sp, lineHeight = 22.sp), it) } },
        shape = RoundedCornerShape(26.dp),
        containerColor = if (AmyraxColors.IsLight) AmyraxColors.Background else AmyraxColors.Surface,
        titleContentColor = AmyraxColors.TextPrimary,
        textContentColor = AmyraxColors.TextSecondary,
        iconContentColor = AmyraxColors.Accent,
        tonalElevation = 0.dp,
    )
}

@Composable
private fun Styled(style: TextStyle, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalTextStyle provides LocalTextStyle.current.merge(style), content = content)

@Composable
internal fun KitMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) = DropdownMenu(
    expanded, onDismissRequest, modifier, shape = RoundedCornerShape(18.dp), containerColor = AmyraxColors.Surface,
    tonalElevation = 0.dp, shadowElevation = 10.dp, border = BorderStroke(1.dp, AmyraxColors.CardBorder), content = content,
)

/** Without [onCheckedChange] it only shows, and the row around it is what gets touched. */
@Composable
internal fun KitCheck(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val on by animateFloatAsState(if (checked) 1f else 0f, spring(0.62f, 700f), label = "check")
    val rim = AmyraxColors.TextSecondary.copy(alpha = 0.6f)
    val full = AmyraxColors.Action
    val ink = AmyraxColors.OnAccent
    val touch = if (onCheckedChange == null) Modifier else Modifier.minimumInteractiveComponentSize().clip(CircleShape).toggleable(checked, enabled, Role.Checkbox, onCheckedChange)
    Mark(modifier.then(touch), 22.dp, enabled) {
        val inset = 1.dp.toPx()
        val area = Size(size.width - 2 * inset, size.height - 2 * inset)
        val round = CornerRadius(7.dp.toPx())
        val seen = on.coerceIn(0f, 1f)
        if (seen < 1f) drawRoundRect(rim, Offset(inset, inset), area, round, Stroke(1.6.dp.toPx()), alpha = 1f - seen)
        if (seen > 0f) {
            drawRoundRect(full, Offset(inset, inset), area, round, alpha = seen)
            val tick = Path().apply {
                moveTo(size.width * 0.29f, size.height * 0.52f)
                lineTo(size.width * 0.44f, size.height * 0.67f)
                lineTo(size.width * 0.72f, size.height * 0.36f)
            }
            drawPath(tick, ink, alpha = seen, style = Stroke(2.1.dp.toPx() * on, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
internal fun KitRadio(selected: Boolean, onClick: (() -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val on by animateFloatAsState(if (selected) 1f else 0f, spring(0.58f, Spring.StiffnessMediumLow), label = "radio")
    val rim = AmyraxColors.TextSecondary.copy(alpha = 0.6f)
    val full = AmyraxColors.Action
    val touch = if (onClick == null) Modifier else Modifier.minimumInteractiveComponentSize().clip(CircleShape).selectable(selected, enabled, Role.RadioButton, onClick)
    Mark(modifier.then(touch), 20.dp, enabled) {
        val seen = on.coerceIn(0f, 1f)
        val wide = size.minDimension
        drawCircle(rim, wide / 2f - 1.dp.toPx(), style = Stroke(1.6.dp.toPx()), alpha = 1f - seen)
        // The ring grows inwards until only the light in its middle is left.
        val line = wide * (0.08f + 0.22f * on)
        drawCircle(full, (wide - line) / 2f - 0.4.dp.toPx(), style = Stroke(line), alpha = seen)
    }
}

/** Keeps its own size, whatever room the page gives it. */
@Composable
private fun Mark(modifier: Modifier, size: Dp, enabled: Boolean, draw: DrawScope.() -> Unit) {
    Box(modifier.defaultMinSize(size, size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.requiredSize(size).graphicsLayer { alpha = if (enabled) 1f else 0.45f }, draw)
    }
}

/** How far something is; without [progress] a light runs along the line. */
@Composable
internal fun KitProgress(modifier: Modifier = Modifier, color: Color? = null, progress: (() -> Float)? = null) {
    val track = AmyraxColors.TextSecondary.copy(alpha = if (AmyraxColors.IsLight) 0.16f else 0.20f)
    val ink = color ?: AmyraxColors.Accent
    val shown = animateFloatAsState(progress?.invoke()?.coerceIn(0f, 1f) ?: 0f, tween(AmyraxMotion.STANDARD_MS), label = "progress")
    val clock = rememberWaveClock(running = progress == null, lively = true)
    Box(
        modifier.defaultMinSize(minWidth = 60.dp).height(5.dp).clip(CircleShape).background(track)
            .semantics { progressBarRangeInfo = progress?.let { ProgressBarRangeInfo(it().coerceIn(0f, 1f), 0f..1f) } ?: ProgressBarRangeInfo.Indeterminate },
    ) {
        Canvas(Modifier.fillMaxWidth().height(5.dp)) {
            val round = CornerRadius(size.height / 2f)
            val part: Float
            val from: Float
            if (progress != null) {
                part = shown.value * size.width
                from = 0f
            } else {
                val at = (clock.seconds / 1.35f) % 1f
                part = size.width * 0.38f
                from = -part + (size.width + part) * at * at * (3f - 2f * at)
            }
            if (part <= 0f) return@Canvas
            val start = if (layoutDirection == LayoutDirection.Rtl) size.width - from - part else from
            drawRoundRect(ink, Offset(start, 0f), Size(part, size.height), round)
        }
    }
}
