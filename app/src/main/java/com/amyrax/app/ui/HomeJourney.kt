package com.amyrax.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amyrax.app.platform.PlatformFeatures
import com.amyrax.app.ui.theme.AmyraxColors

/**
 * What happens while it connects, as a small journey: from here through the tunnel to the internet. Three places and
 * the light between them say how far it is; the words stand above, under the title.
 */
@Composable
internal fun HomeJourney(stage: Int, motion: Boolean, modifier: Modifier = Modifier) {
    val clock = rememberWaveClock(running = motion, lively = true)
    Row(
        modifier.fillMaxWidth().panel(HomeTileShape).clearAndSetSemantics { }.padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        val here = if (PlatformFeatures.PHONE) Icons.Outlined.Smartphone else Icons.Outlined.Computer
        JourneyPlace(here, homeText("You", "تو"), reached = true, busy = false, clock)
        JourneyWay(clock, busy = stage == 0, done = stage > 0, Modifier.weight(1f))
        JourneyPlace(Glyphs.Wave, homeText("Tunnel", "تونل"), reached = stage > 0, busy = stage == 0, clock)
        JourneyWay(clock, busy = stage == 1, done = stage > 1, Modifier.weight(1f))
        JourneyPlace(Icons.Outlined.Public, homeText("Internet", "اینترنت"), reached = stage > 1, busy = stage == 2, clock)
    }
}

@Composable
private fun JourneyPlace(icon: ImageVector, name: String, reached: Boolean, busy: Boolean, clock: WaveClock) {
    val ink by animateColorAsState(if (reached || busy) AmyraxColors.Accent else AmyraxColors.TextSecondary, tween(420), label = "place-ink")
    val ground by animateColorAsState(if (reached) AmyraxColors.Accent.copy(alpha = 0.16f) else AmyraxColors.Fill, tween(420), label = "place-ground")
    Column(Modifier.width(56.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier.size(42.dp).drawBehind {
                if (!busy) return@drawBehind
                val at = (clock.seconds / 1.8f) % 1f
                drawCircle(ink.copy(alpha = 0.22f * (1f - at)), size.minDimension * (0.5f + 0.22f * at))
            }.background(ground, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = ink, modifier = Modifier.size(21.dp)) }
        Text(
            name, color = if (reached || busy) AmyraxColors.TextPrimary else AmyraxColors.TextSecondary, fontSize = 12.sp, lineHeight = 18.sp,
            fontWeight = FontWeight.Medium, fontFamily = homeLocalizedFont(), maxLines = 1,
        )
    }
}

/** A line of small dots. Light runs along it while something is on its way, and it stays lit afterwards. */
@Composable
private fun JourneyWay(clock: WaveClock, busy: Boolean, done: Boolean, modifier: Modifier) {
    val lit by animateFloatAsState(if (done) 1f else 0f, tween(500), label = "way-lit")
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val accent = AmyraxColors.Accent
    val quiet = AmyraxColors.TextSecondary
    Canvas(modifier.height(42.dp)) {
        val count = (size.width / 9.dp.toPx()).toInt().coerceIn(3, 24)
        val step = size.width / count
        val head = (clock.seconds / 1.3f) % 1f * (count + 4) - 2f
        for (n in 0 until count) {
            val along = (n + 0.5f) * step
            val x = if (rtl) size.width - along else along
            val light = when {
                lit > 0f && (n + 1f) / count <= lit -> 1f
                busy -> (1f - kotlin.math.abs(n - head) / 3.2f).coerceIn(0f, 1f)
                else -> 0f
            }
            drawCircle(mixed(quiet.copy(alpha = 0.28f), accent, light), 1.6.dp.toPx() + 1.0.dp.toPx() * light, Offset(x, size.height / 2f))
        }
    }
}

private fun mixed(from: Color, to: Color, share: Float): Color = androidx.compose.ui.graphics.lerp(from, to, share)

/** Short words for how far it is. The longer it takes, the calmer they get. */
internal object JourneyWords {
    fun of(persian: Boolean, stage: Int, elapsedMs: Long, moving: Boolean, comparing: Boolean = false): String = when {
        comparing -> if (persian) "دارم قوی‌ترین مسیر رو برات انتخاب می‌کنم" else "Picking the strongest way for you"
        stage <= 0 && (moving || elapsedMs > 14_000L) -> if (persian) "یه مسیر دیگه رو امتحان می‌کنم" else "Trying another way"
        stage <= 0 -> if (persian) "دنبال بهترین مسیرم" else "Finding the best way"
        stage == 1 && elapsedMs > 25_000L -> if (persian) "یه کم دیگه؛ تقریباً رسیدیم" else "Almost there, a little longer"
        stage == 1 -> if (persian) "مسیر پیدا شد؛ دارم وصلت می‌کنم" else "Found it, connecting you"
        else -> if (persian) "آخرین نگاه" else "One last look"
    }
}
