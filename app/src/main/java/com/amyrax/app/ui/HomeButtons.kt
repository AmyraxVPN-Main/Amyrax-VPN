package com.amyrax.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amyrax.app.ui.theme.AmyraxColors

/** Lets traffic pass beside the tunnel for a while without closing it. */
@Composable
internal fun HomePauseButton(paused: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val fill by animateColorAsState(if (paused) AmyraxColors.Accent else AmyraxColors.Surface, tween(300), label = "home-pause")
    val ink by animateColorAsState(if (paused) AmyraxColors.OnAccent else AmyraxColors.TextPrimary, tween(300), label = "home-pause-ink")
    AnimatedContent(
        paused, transitionSpec = { fadeIn(tween(220, 60)).togetherWith(fadeOut(tween(110))) },
        modifier = modifier.height(40.dp).clip(CircleShape).background(fill)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center, label = "home-pause-face",
    ) { shown ->
        Row(
            Modifier.padding(start = 13.dp, end = 17.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(if (shown) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, null, tint = ink, modifier = Modifier.size(19.dp))
            Text(
                if (shown) homeText("Resume", "ادامه") else homeText("Pause", "توقف موقت"), color = ink, fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold, fontFamily = homeLocalizedFont(), maxLines = 1,
            )
        }
    }
}
