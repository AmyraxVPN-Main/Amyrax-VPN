package com.amyrax.app.ui

import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.amyrax.app.core.ConnectionState
import com.amyrax.app.ui.theme.AmyraxColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Half of the opening of the power symbol, in degrees. */
private const val GAP = 36f

/** Strokes on top of each other that make one soft shadow. */
private const val SOFT = 6

/** The colours along the ring, clockwise from its top; the last one meets the first. */
internal class RingColors(val along: List<Color>) {
    fun toward(other: RingColors, at: Float): RingColors = when {
        at <= 0f -> this
        at >= 1f -> other
        else -> RingColors(along.indices.map { lerp(along[it], other.along[it], at) })
    }

    val brush: Brush by lazy(LazyThreadSafetyMode.NONE) { Brush.sweepGradient(*Array(along.size) { STOPS[it] to along[it] }) }

    companion object {
        val STOPS = floatArrayOf(0f, 0.13f, 0.27f, 0.40f, 0.51f, 0.62f, 0.76f, 0.90f, 1f)
    }
}

private fun ring(vararg colors: Long) = RingColors(colors.map { Color(it) })

/** The ribbon of the page laid round: its end at the lower right, its beginning at the upper left. */
private fun around(ribbon: List<Color>): RingColors {
    val (first, middle, last) = ribbon
    val near = lerp(first, middle, 0.40f)
    return RingColors(
        listOf(near, middle, lerp(middle, last, 0.60f), last, lerp(middle, last, 0.55f), lerp(middle, first, 0.30f), first, lerp(first, Color.White, 0.14f), near),
    )
}

private val Mint = ring(0xFF6FF3C0, 0xFF35E3A2, 0xFF18C78A, 0xFF16B8B0, 0xFF1CC49A, 0xFF19B877, 0xFF28D592, 0xFF86F8CC, 0xFF6FF3C0)
private val Amber = ring(0xFFFFCE8A, 0xFFFFB55A, 0xFFF79A3C, 0xFFF0803C, 0xFFF7953A, 0xFFF5A23F, 0xFFFFB95C, 0xFFFFDCA4, 0xFFFFCE8A)
private val Rose = ring(0xFFFF9A9E, 0xFFFF7078, 0xFFF2505F, 0xFFD93A6B, 0xFFEE4A5C, 0xFFF55E62, 0xFFFF7C7C, 0xFFFFB4B2, 0xFFFF9A9E)
private val Grey = ring(0xFFB9BCCB, 0xFF9A9DB0, 0xFF83869A, 0xFF777A8E, 0xFF83869A, 0xFF9194A8, 0xFFA6A9BA, 0xFFCDD0DC, 0xFFB9BCCB)

internal fun ringColors(ribbon: List<Color>, state: ConnectionState, paused: Boolean): RingColors = when {
    state == ConnectionState.ERROR -> Rose
    state == ConnectionState.DISCONNECTING -> Grey
    state == ConnectionState.CONNECTED && paused -> Amber
    state == ConnectionState.CONNECTED -> Mint
    else -> around(ribbon)
}

/** What the button looks like at one moment. Read only while drawing. */
@Stable
internal class OrbLook(
    /** 1 is the power symbol, 0 the ring of the progress. */
    val open: Float,
    val progress: Float,
    val colors: RingColors,
    val glow: Color,
    val press: Float,
    val seconds: Float,
    /** How much the light on the ring runs around. */
    val lively: Float,
)

/**
 * A round sheet with the ribbon of the logo laid on it as a power symbol. Connecting pulls the
 * ribbon into the groove and lets it grow with the progress; a finished connection opens it to the symbol again.
 */
internal fun DrawScope.drawOrb(relief: Relief?, look: OrbLook) {
    val radius = size.minDimension / 2f
    val light = AmyraxColors.IsLight

    // The same sheet as the cards and the tab bar, only round and a little higher above the page.
    val fall = if (light) Color(0xFF2B2170) else Color.Black
    val down = Offset(0f, radius * 0.09f)
    drawCircle(
        Brush.radialGradient(
            0.72f to fall.copy(alpha = if (light) 0.16f else 0.42f), 0.86f to fall.copy(alpha = if (light) 0.055f else 0.16f), 1f to Color.Transparent,
            center = center + down, radius = radius * 1.22f,
        ),
        radius * 1.22f, center + down,
    )
    drawCircle(AmyraxColors.Surface, radius)
    drawCircle(
        Brush.radialGradient(
            0f to look.glow.copy(alpha = if (light) 0.13f else 0.22f), 1f to Color.Transparent,
            center = center + Offset(0f, radius * 0.95f), radius = radius * 1.25f,
        ),
        radius,
    )
    drawCircle(
        Brush.verticalGradient(
            if (light) listOf(Color.White, Color.White.copy(alpha = 0.4f), look.glow.copy(alpha = 0.16f))
            else listOf(Color.White.copy(alpha = 0.26f), Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = 0.12f)),
        ),
        radius - 0.5.dp.toPx(), style = Stroke(1.dp.toPx()),
    )

    val middle = radius * Relief.RING
    val width = radius * Relief.TUBE * 2f
    val box = Rect(center, middle)
    groove(box, width, light)

    val start = -90f + GAP * look.open
    val sweep = (360f - 2f * GAP) * look.open + 360f * look.progress * (1f - look.open)
    if (sweep > 0.5f) ribbon(relief, look, box, width, start, sweep.coerceAtMost(360f), light)
    if (look.open > 0.02f) stem(relief, look, radius, width, light)
}

/** The bed that the ribbon lies in: a quiet track, as below every other line of progress. */
private fun DrawScope.groove(box: Rect, width: Float, light: Boolean) =
    arc(if (light) Color(0xFF1B1452).copy(alpha = 0.05f) else Color.White.copy(alpha = 0.055f), box, width, 0f, 360f, StrokeCap.Butt)

private fun DrawScope.ribbon(relief: Relief?, look: OrbLook, box: Rect, width: Float, start: Float, sweep: Float, light: Boolean) {
    val whole = sweep >= 359.5f
    val cap = if (whole) StrokeCap.Butt else StrokeCap.Round
    // The shadow on the glass, and the colour that shines into it.
    val fall = if (light) Color(0xFF2A1C86) else Color.Black
    for (step in 0 until SOFT) {
        arc(fall.copy(alpha = if (light) 0.032f else 0.085f), box.translate(width * 0.07f, width * (0.13f + 0.035f * step)), width * (0.86f + 0.105f * step), start, sweep, cap)
    }
    if (!light) for (step in 0 until SOFT) arc(look.glow.copy(alpha = 0.030f), box, width * (1.05f + 0.14f * step), start, sweep, cap)
    rotate(-90f, box.center) {
        drawArc(look.colors.brush, start + 90f, sweep, false, box.topLeft, box.size, style = Stroke(width, cap = cap))
    }
    if (relief != null) {
        val side = box.width / Relief.RING
        if (whole) {
            picture(relief.ring, box.center, Size(side, side))
        } else {
            val slice = Path().apply {
                moveTo(box.center.x, box.center.y)
                arcTo(Rect(box.center, side), start, sweep, false)
                close()
            }
            clipPath(slice) { picture(relief.ring, box.center, Size(side, side)) }
            end(relief.ball, box, width, start, outward = -1f)
            end(relief.ball, box, width, start + sweep, outward = 1f)
        }
    }
    // A drop of light runs along the ribbon and is gone before it reaches an end.
    val reach = min(34f, sweep * 0.3f)
    val at = (look.seconds * (0.11f + 0.25f * look.lively)) % 1f
    val strength = (0.18f + 0.30f * look.lively) * (sin(at * PI.toFloat()) * 1.5f).coerceAtMost(1f)
    val from = start + (sweep - 2f * reach) * at
    val share = reach / 360f
    rotate(from, box.center) {
        drawArc(
            Brush.sweepGradient(
                0f to Color.White.copy(alpha = 0f), share to Color.White.copy(alpha = strength), share * 2f to Color.White.copy(alpha = 0f), 1f to Color.White.copy(alpha = 0f),
                center = box.center,
            ),
            0f, reach * 2f, false, box.topLeft, box.size, style = Stroke(width * 0.86f),
        )
    }
}

/** The round end of the ribbon: half a ball whose light continues that of the ring. */
private fun DrawScope.end(ball: ImageBitmap, box: Rect, width: Float, degrees: Float, outward: Float) {
    val turn = degrees * PI.toFloat() / 180f
    val out = Offset(cos(turn), sin(turn))
    val along = Offset(-out.y, out.x) * outward
    val at = box.center + out * (box.width / 2f)
    val half = Path().apply {
        val side = out * width
        val far = along * width
        moveTo(at.x - side.x, at.y - side.y)
        lineTo(at.x + side.x, at.y + side.y)
        lineTo(at.x + side.x + far.x, at.y + side.y + far.y)
        lineTo(at.x - side.x + far.x, at.y - side.y + far.y)
        close()
    }
    clipPath(half) { picture(ball, at, Size(width, width) * Relief.margin(ball.width)) }
}

private fun DrawScope.stem(relief: Relief?, look: OrbLook, radius: Float, width: Float, light: Boolean) {
    // While the ribbon goes into its groove the stem sinks towards the middle and dissolves.
    val open = look.open
    val at = center + Offset(0f, radius * (Relief.STEM_AT * open - 0.12f * (1f - open)))
    val half = radius * Relief.STEM_HALF
    val shown = ((open - 0.25f) / 0.75f).coerceIn(0f, 1f)
    if (shown <= 0f) return
    scale(0.55f + 0.45f * open, at) {
        val top = at - Offset(0f, half)
        val bottom = at + Offset(0f, half)
        val fall = if (light) Color(0xFF2A1C86) else Color.Black
        for (step in 0 until SOFT) {
            val down = Offset(width * 0.07f, width * (0.13f + 0.035f * step))
            drawLine(fall.copy(alpha = (if (light) 0.032f else 0.085f) * shown), top + down, bottom + down, width * (0.86f + 0.105f * step), StrokeCap.Round)
        }
        drawLine(
            Brush.verticalGradient(listOf(look.colors.along[0], look.colors.along[1], look.colors.along[2]), top.y - width / 2f, bottom.y + width / 2f),
            top, bottom, width, StrokeCap.Round, alpha = shown,
        )
        relief?.let { picture(it.stem, at, Relief.stemSize(it.stem, width), shown) }
    }
}

private fun DrawScope.arc(color: Color, box: Rect, width: Float, start: Float, sweep: Float, cap: StrokeCap) =
    drawArc(color, start, sweep, false, box.topLeft, box.size, style = Stroke(width, cap = cap))

private fun DrawScope.picture(image: ImageBitmap, center: Offset, size: Size, alpha: Float = 1f) {
    drawImage(
        image, IntOffset.Zero, IntSize(image.width, image.height),
        IntOffset((center.x - size.width / 2f).roundToInt(), (center.y - size.height / 2f).roundToInt()),
        IntSize(size.width.roundToInt(), size.height.roundToInt()), alpha = alpha, filterQuality = FilterQuality.Medium,
    )
}
