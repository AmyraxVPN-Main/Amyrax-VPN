package com.amyrax.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amyrax.app.ui.theme.AmyraxColors
import kotlin.math.abs

/*
 * The parts that every page is made of. One material (a quiet sheet with a hairline), one accent (the ribbon of the
 * logo, from violet over blue to cyan) and one set of sizes, so that no page looks as if it came from elsewhere.
 */

internal val PanelShape = RoundedCornerShape(20.dp)
internal val InnerShape = RoundedCornerShape(14.dp)
internal val BadgeShape = RoundedCornerShape(12.dp)

/** The sheet that everything lies on. */
internal fun Modifier.panel(shape: Shape = PanelShape): Modifier =
    clip(shape).background(AmyraxColors.Surface).border(1.dp, AmyraxColors.CardBorder, shape)

/** The icon in front of a row or on a card. [quiet] is for what is switched off or only leads somewhere. */
@Composable
internal fun IconBadge(icon: ImageVector, modifier: Modifier = Modifier, size: Dp = 36.dp, tint: Color? = null, quiet: Boolean = false, shape: Shape = BadgeShape) {
    val ink = tint ?: if (quiet) AmyraxColors.TextSecondary else AmyraxColors.Accent
    val ground by animateColorAsState(if (quiet) AmyraxColors.Fill else ink.copy(alpha = if (AmyraxColors.IsLight) 0.09f else 0.14f), tween(220), label = "badge")
    Box(modifier.size(size).background(ground, shape), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = ink, modifier = Modifier.size(size * 0.54f))
    }
}

/** The one button of a page that does something. It takes the place of the Material button. */
@Composable
internal fun ActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = InnerShape,
    minHeight: Dp = 46.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 1f else 0f, spring(0.55f, Spring.StiffnessMediumLow), label = "button-press")
    Row(
        modifier
            .graphicsLayer {
                scaleX = 1f - 0.025f * press
                scaleY = scaleX
            }
            .clip(shape)
            .then(if (enabled) Modifier.background(AmyraxColors.Action) else Modifier.background(AmyraxColors.Fill))
            .clickable(interaction, LocalIndication.current, enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = minHeight)
            .padding(contentPadding),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val ink = if (enabled) AmyraxColors.OnAccent else AmyraxColors.TextSecondary
        CompositionLocalProvider(
            LocalContentColor provides ink,
            LocalTextStyle provides LocalTextStyle.current.merge(homeLocalizedTextStyle()).copy(color = ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
        ) { content() }
    }
}

/** A second choice beside the [ActionButton]. */
@Composable
internal fun QuietButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = InnerShape,
    minHeight: Dp = 46.dp,
    ink: Color = AmyraxColors.Accent,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val color = if (enabled) ink else AmyraxColors.TextSecondary.copy(alpha = 0.7f)
    Row(
        modifier.clip(shape).background(if (enabled) ink.copy(alpha = if (AmyraxColors.IsLight) 0.09f else 0.14f) else AmyraxColors.Fill)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).heightIn(min = minHeight).padding(contentPadding),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(
            LocalContentColor provides color,
            LocalTextStyle provides LocalTextStyle.current.merge(homeLocalizedTextStyle()).copy(color = color, fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
        ) { content() }
    }
}

/**
 * A switch with a drop of glass: it swells under the finger, stretches on its way and settles softly.
 * Without [onCheckedChange] it only shows, and the row around it is what gets touched.
 */
@Composable
internal fun GlassSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val to = if (checked) 1f else 0f
    val front = animateFloatAsState(to, spring(0.70f, 520f), label = "switch-front")
    val back = animateFloatAsState(to, spring(0.86f, 260f), label = "switch-back")
    val grip = animateFloatAsState(if (pressed) 1f else 0f, spring(0.55f, Spring.StiffnessMediumLow), label = "switch-grip")
    val off = AmyraxColors.TextSecondary.copy(alpha = if (AmyraxColors.IsLight) 0.24f else 0.30f)
    val on = AmyraxColors.Action
    val ring = AmyraxColors.Accent
    Box(
        modifier
            .then(
                if (onCheckedChange == null) Modifier
                else Modifier.minimumInteractiveComponentSize()
                    .toggleable(checked, interaction, indication = null, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange),
            )
            .size(50.dp, 30.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .drawBehind { drawSwitch(front.value, back.value, grip.value, off, on, if (focused) ring else null) },
    )
}

private fun DrawScope.drawSwitch(front: Float, back: Float, grip: Float, off: Color, on: Color, focus: Color?) {
    val round = CornerRadius(size.height / 2f)
    val filled = front.coerceIn(0f, 1f)
    if (filled < 1f) drawRoundRect(off, cornerRadius = round, alpha = 1f - filled)
    if (filled > 0f) drawRoundRect(on, cornerRadius = round, alpha = filled)
    if (focus != null) {
        val gap = 3.dp.toPx()
        drawRoundRect(focus, Offset(-gap, -gap), Size(size.width + gap * 2, size.height + gap * 2), CornerRadius(size.height / 2f + gap), style = Stroke(2.dp.toPx()))
    }
    val inset = 3.dp.toPx()
    val drop = size.height - inset * 2
    val way = size.width - inset * 2 - drop
    val swell = 1.5.dp.toPx() * grip
    val thin = drop * 0.10f * abs(front - back)
    val wide = 4.dp.toPx() * grip
    val from = minOf(front, back) * way
    val to = maxOf(front, back) * way + drop
    // Under the finger it grows towards the middle and not out of its track.
    val left = from - wide * filled
    val right = to + wide * (1f - filled)
    val area = Size(right - left + swell * 2, drop - thin * 2 + swell * 2)
    val x = inset - swell + if (layoutDirection == LayoutDirection.Rtl) size.width - inset * 2 - right else left
    val at = Offset(x, inset + thin - swell)
    val corner = CornerRadius(area.height / 2f)
    for (step in 1..3) {
        val soft = step * 0.7f.dp.toPx()
        drawRoundRect(Color.Black.copy(alpha = 0.055f), at + Offset(-soft * 0.4f, soft * 0.5f), Size(area.width + soft * 0.8f, area.height + soft * 0.8f), CornerRadius(area.height / 2f + soft * 0.4f))
    }
    drawRoundRect(Color.White.copy(alpha = 1f - 0.22f * grip), at, area, corner)
    if (grip > 0.01f) drawRoundRect(Color.White.copy(alpha = 0.8f * grip), at, area, corner, style = Stroke(1.dp.toPx()))
}

/** For what cannot be taken back. */
@Composable
internal fun DangerButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) = QuietButton(onClick, modifier, enabled, ink = AmyraxColors.Error, content = content)
