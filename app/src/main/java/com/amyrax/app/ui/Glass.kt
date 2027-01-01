package com.amyrax.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.amyrax.app.ui.theme.AmyraxColors
import kotlin.math.roundToInt

/** How much of the glass is real: bent and blurred, only blurred, or a plain sheet that costs nothing. */
internal enum class GlassTier { LIQUID, FROSTED, PLAIN }

/**
 * Bends what lies behind near the edge, like the rim of a thick drop. The middle stays calm, so words on it are easy to read.
 * The same text runs as AGSL on Android 13+ and as SkSL on computers.
 */
internal const val GLASS_LENS = """
uniform shader content;
uniform float2 size;
uniform float corner;
uniform float depth;
uniform float bend;

half4 main(float2 at) {
    float2 middle = size * 0.5;
    float2 p = at - middle;
    float2 q = abs(p) - middle + corner;
    float inside = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - corner;
    float edge = clamp(1.0 + inside / depth, 0.0, 1.0);
    if (edge <= 0.0) return content.eval(at);
    float2 away = q.x > 0.0 && q.y > 0.0 ? normalize(q) : (q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
    away *= float2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0);
    float curve = 1.0 - sqrt(max(0.0, 1.0 - edge * edge));
    half4 color = content.eval(at - away * curve * bend);
    return half4(color.rgb * (1.0 + 0.10 * curve), color.a);
}
"""

/** Watches whether the drawing keeps up. Once it does not, the page falls back to the plain sheet for good. */
@Stable
internal class GlassState(start: GlassTier) {
    var tier by mutableStateOf(start)
        private set
    private var slow = 0
    private var seen = 0

    /** [frameMs] is the time between two pictures that should have followed each other directly. */
    fun saw(frameMs: Float) {
        if (tier == GlassTier.PLAIN) return
        seen++
        if (frameMs > 26f) slow++
        if (seen < WINDOW) return
        if (slow > WINDOW / 4) tier = if (tier == GlassTier.LIQUID) GlassTier.FROSTED else GlassTier.PLAIN
        seen = 0
        slow = 0
    }

    private companion object {
        const val WINDOW = 90
    }
}

internal val LocalGlass = staticCompositionLocalOf { GlassState(GlassTier.PLAIN) }

@Composable
internal fun rememberGlassState(): GlassState {
    val context = LocalContext.current
    return remember(context) { GlassState(platformGlassTier(context)) }
}

/** Counts the pictures while the drop of the tab bar moves to another page; a device that cannot keep up gets simpler glass. */
@Composable
internal fun WatchGlass(glass: GlassState, page: Any) {
    val first = remember { page }
    LaunchedEffect(page) {
        // The start of the app is slow everywhere and tells nothing.
        if (page == first || glass.tier == GlassTier.PLAIN) return@LaunchedEffect
        var last = 0L
        repeat(34) { index ->
            withFrameNanos { now ->
                if (index > 4) glass.saw((now - last) / 1_000_000f)
                last = now
            }
        }
    }
}

/** The page behind a glass sheet. */
@Stable
internal class GlassBackdrop(val layer: GraphicsLayer) {
    var at by mutableStateOf(Offset.Zero)
}

@Composable
internal fun rememberGlassBackdrop(): GlassBackdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { GlassBackdrop(layer) }
}

/** Remembers the picture of this content so that a glass sheet above can show it. Nothing is drawn twice unless a sheet asks. */
@Composable
internal fun Modifier.glassBackdrop(backdrop: GlassBackdrop, tier: GlassTier): Modifier =
    if (tier == GlassTier.PLAIN) this
    else onGloballyPositioned { backdrop.at = it.positionInRoot() }.drawWithContent {
        backdrop.layer.record { this@drawWithContent.drawContent() }
        drawLayer(backdrop.layer)
    }

/** A sheet of glass over [backdrop]: the blurred page, a veil that keeps words readable, and light along the rim. */
internal fun Modifier.glassSheet(backdrop: GlassBackdrop?, tier: GlassTier, corner: Dp): Modifier = composed {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(corner)
    val light = AmyraxColors.IsLight
    val surface = AmyraxColors.Surface
    val rim = Brush.verticalGradient(
        if (light) listOf(Color.White, Color.White.copy(alpha = 0.35f), AmyraxColors.TextPrimary.copy(alpha = 0.10f))
        else listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = 0.14f)),
    )
    if (backdrop == null || tier == GlassTier.PLAIN) {
        return@composed this.clip(shape).background(surface).border(1.dp, rim, shape)
    }
    val own = rememberGraphicsLayer()
    val lens = remember { GlassLens() }
    var at by remember { mutableStateOf(Offset.Zero) }
    val seen = remember { LensCache() }
    this
        .onGloballyPositioned { at = it.positionInRoot() }
        .clip(shape)
        .drawBehind {
            val round = corner.toPx().coerceAtMost(size.minDimension / 2f)
            val effect = seen.of(tier, size, round) {
                lens.effect(tier, size, round, blur = 14.dp.toPx(), depth = 22.dp.toPx(), bend = 26.dp.toPx())
            }
            // On a desktop even the same effect, set once more, asks for the next picture, and so on without an end.
            if (own.renderEffect !== effect) own.renderEffect = effect
            own.record(size = IntSize(size.width.roundToInt(), size.height.roundToInt())) {
                drawRect(AmyraxColors.Background)
                translate(backdrop.at.x - at.x, backdrop.at.y - at.y) { drawLayer(backdrop.layer) }
            }
            drawLayer(own)
            drawRect(surface.copy(alpha = if (light) 0.62f else 0.58f))
        }
        .border(1.dp, rim, shape)
}

/** The effect depends on the size only, so it is made once and not for every picture. */
private class LensCache {
    private var tier: GlassTier? = null
    private var size = Size.Unspecified
    private var effect: androidx.compose.ui.graphics.RenderEffect? = null

    fun of(tier: GlassTier, size: Size, corner: Float, make: () -> androidx.compose.ui.graphics.RenderEffect?): androidx.compose.ui.graphics.RenderEffect? {
        if (this.tier != tier || this.size != size) {
            this.tier = tier
            this.size = size
            effect = make()
        }
        return effect
    }
}
