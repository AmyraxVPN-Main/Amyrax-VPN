package com.amyrax.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.amyrax.app.smart.SmartGoal
import com.amyrax.app.smart.SmartTarget
import com.amyrax.app.ui.theme.AmyraxColors

internal val HomeTileShape = PanelShape

internal val SmartGoal.icon: ImageVector
    get() = when (this) {
        SmartGoal.BALANCED -> Glyphs.Wave
        SmartGoal.FASTEST -> Icons.Rounded.Bolt
        SmartGoal.MORE_SITES -> Icons.Rounded.Public
    }

/** An amount with a smaller unit behind it. */
internal fun homeRate(amount: String, unit: String): AnnotatedString = buildAnnotatedString {
    append(amount)
    withStyle(SpanStyle(color = AmyraxColors.TextSecondary, fontSize = 0.58f.em, fontWeight = FontWeight.Medium)) { append(" $unit") }
}

/** Where to appear. It says the present choice, so nobody has to open it to know. */
@Composable
internal fun HomeLocationCard(target: SmartTarget, targetName: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val automatic = target == SmartTarget.Automatic
    Row(
        modifier
            .fillMaxWidth()
            .height(68.dp)
            .clip(HomeTileShape)
            .background(AmyraxColors.Surface)
            .border(1.dp, AmyraxColors.CardBorder, HomeTileShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AnimatedContent(
            target,
            transitionSpec = { (fadeIn(tween(260)) + scaleIn(spring(0.6f, Spring.StiffnessMediumLow), 0.6f)).togetherWith(fadeOut(tween(120)) + scaleOut(tween(160), 0.7f)) },
            label = "home-flag",
        ) { shown -> LocationMark(shown, 40.dp) }
        Column(Modifier.weight(1f)) {
            Text(
                homeText("Location", "لوکیشن"), color = AmyraxColors.TextSecondary, fontSize = 12.sp, lineHeight = 18.sp,
                fontFamily = homeLocalizedFont(), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            AnimatedContent(
                if (automatic) homeText("Automatic · best server", "خودکار · بهترین سرور") else targetName,
                transitionSpec = { (fadeIn(tween(220)) + slideInVertically(tween(260)) { it / 3 }).togetherWith(fadeOut(tween(100))) },
                label = "home-place",
            ) { shown ->
                Text(
                    shown, color = AmyraxColors.TextPrimary, fontSize = 15.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold,
                    fontFamily = homeLocalizedFont(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(Icons.Rounded.UnfoldMore, null, tint = AmyraxColors.TextSecondary, modifier = Modifier.size(22.dp))
    }
}

/** What matters most, chosen with one tap or by sliding the drop. */
@Composable
internal fun HomeGoalRow(goal: SmartGoal, onGoal: (SmartGoal) -> Unit, motion: Boolean, modifier: Modifier = Modifier, detail: Boolean = true) {
    val persian = LocalHomePersian.current
    val narrow = LocalConfiguration.current.screenWidthDp < 380
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        LiquidRow(
            count = SmartGoal.entries.size,
            selected = goal.ordinal,
            onSelect = { index -> SmartGoal.entries[index].let { if (it != goal) onGoal(it) } },
            motion = motion,
            corner = 16.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .clip(HomeTileShape)
                .background(AmyraxColors.Surface)
                .border(1.dp, AmyraxColors.CardBorder, HomeTileShape),
        ) { index, selected ->
            val choice = SmartGoal.entries[index]
            val ink = if (selected) AmyraxColors.Accent else AmyraxColors.TextSecondary
            Row(
                Modifier.padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (!narrow) Icon(choice.icon, null, tint = ink, modifier = Modifier.size(17.dp))
                Text(
                    SmartCopy.goalShort(persian, choice), color = ink, fontSize = 12.5.sp, lineHeight = 19.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    fontFamily = homeLocalizedFont(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (detail) {
            AnimatedContent(
                goal, transitionSpec = { fadeIn(tween(240, 60)).togetherWith(fadeOut(tween(100))) }, label = "goal-detail",
            ) { shown ->
                Text(
                    SmartCopy.goalDetail(persian, shown), color = AmyraxColors.TextSecondary, fontSize = 12.sp, lineHeight = 18.sp,
                    fontFamily = homeLocalizedFont(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** A round flag, a globe for "anywhere", or a server for an own config. */
@Composable
internal fun LocationMark(target: SmartTarget, size: Dp) {
    val flag = (target as? SmartTarget.Country)?.let { CountryFlagResources.drawableFor(it.code) }
    if (flag != null) {
        RoundFlag(flag, size)
        return
    }
    Box(
        Modifier.size(size).background(AmyraxColors.Accent.copy(alpha = 0.14f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (target is SmartTarget.OwnConfig) Icons.Outlined.Dns else Glyphs.Wave,
            contentDescription = null, tint = AmyraxColors.Accent, modifier = Modifier.size(size * 0.56f),
        )
    }
}

@Composable
internal fun RoundFlag(drawable: Int, size: Dp) {
    Image(
        painterResource(drawable), null, contentScale = ContentScale.Crop,
        modifier = Modifier.size(size).clip(CircleShape).border(1.dp, AmyraxColors.CardBorder, CircleShape),
    )
}

/** One sentence that needs an answer, with its button. */
@Composable
internal fun HomeNotice(text: String, action: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector = Icons.Rounded.Refresh) {
    Row(
        modifier.fillMaxWidth().clip(HomeTileShape).background(AmyraxColors.Accent.copy(alpha = 0.10f))
            .padding(start = 14.dp, end = 7.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text, color = AmyraxColors.TextPrimary, fontSize = 12.sp, lineHeight = 19.sp,
            fontFamily = homeLocalizedFont(), modifier = Modifier.weight(1f),
        )
        Row(
            Modifier.height(36.dp).clip(RoundedCornerShape(14.dp)).background(AmyraxColors.Accent.copy(alpha = 0.18f))
                .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, null, tint = AmyraxColors.Accent, modifier = Modifier.size(16.dp))
            Text(action, color = AmyraxColors.Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, fontFamily = homeLocalizedFont(), maxLines = 1)
        }
    }
}
