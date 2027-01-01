package com.amyrax.app.ui

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Light and shade of the connect button, worked out once like in a 3D program and kept as pictures without
 * a colour of their own. The colours below them can then change freely, and a frame costs no more than
 * drawing a few pictures, on every device alike.
 */
@Immutable
internal class Relief(val ring: ImageBitmap, val ball: ImageBitmap, val stem: ImageBitmap) {
    companion object {
        /** In radii of the button: the middle of the ring, half its width, and the middle and half length of the stem. */
        const val RING = 0.575f
        const val TUBE = 0.106f
        const val STEM_AT = -0.475f
        const val STEM_HALF = 0.20f

        private const val SIZE = 420
        private var dark: Relief? = null
        private var light: Relief? = null

        /** How much larger the picture of an end is than the end itself. */
        fun margin(pixels: Int): Float = pixels / (TUBE * SIZE)

        fun stemSize(stem: ImageBitmap, width: Float): Size = Size(stem.width.toFloat(), stem.height.toFloat()) * (width / (TUBE * SIZE))

        fun ready(onLight: Boolean): Relief? = if (onLight) light else dark

        fun make(onLight: Boolean): Relief {
            ready(onLight)?.let { return it }
            val shade = if (onLight) Shade(0x2A, 0x14, 0x86, 0.40f) else Shade(0x0E, 0x06, 0x3A, 0.62f)
            val half = SIZE / 2f
            val tube = TUBE * half
            val made = Relief(
                ring = lit(SIZE, SIZE, shade) { x, y, out ->
                    val far = max(hypot(x, y), 0.001f)
                    out.tube((far - RING * half) / tube, x / far, y / far, tube)
                },
                ball = lit((tube * 2).toInt() + 2, (tube * 2).toInt() + 2, shade) { x, y, out ->
                    val far = max(hypot(x, y), 0.001f)
                    out.tube(far / tube, x / far, y / far, tube)
                },
                stem = lit((tube * 2).toInt() + 2, ((STEM_HALF * half + tube) * 2).toInt() + 2, shade) { x, y, out ->
                    val over = y - y.coerceIn(-STEM_HALF * half, STEM_HALF * half)
                    val far = max(hypot(x, over), 0.001f)
                    out.tube(far / tube, x / far, over / far, tube)
                },
            )
            if (onLight) light = made else dark = made
            return made
        }
    }
}

/** The pictures for the present page; null for the moment they are being made. */
@Composable
internal fun rememberRelief(onLight: Boolean): Relief? {
    val relief by produceState(Relief.ready(onLight), onLight) {
        value = Relief.ready(onLight) ?: withContext(Dispatchers.Default) { Relief.make(onLight) }
    }
    return relief
}

private data class Shade(val red: Int, val green: Int, val blue: Int, val depth: Float)

/** Which way the surface looks at one point and how much of the point it covers. */
private class Surface {
    var x = 0f
    var y = 0f
    var z = 1f
    var cover = 0f

    /** A soft ribbon: nearly flat along its middle, round at its edges. */
    fun tube(across: Float, dirX: Float, dirY: Float, half: Float) {
        val d = abs(across)
        cover = ((1f - d) * half + 0.5f).coerceIn(0f, 1f)
        if (cover == 0f) return
        val inside = min(d, 0.985f)
        val power = inside.pow(BEND)
        val slope = inside.pow(BEND - 1f) * (1f - power).pow(1f / BEND - 1f) * if (across < 0f) -1f else 1f
        val long = sqrt(slope * slope + 1f)
        x = dirX * slope / long
        y = dirY * slope / long
        z = 1f / long
    }

    private companion object {
        const val BEND = 2.35f
    }
}

private fun lit(width: Int, height: Int, shade: Shade, surface: (Float, Float, Surface) -> Unit): ImageBitmap {
    val pixels = IntArray(width * height)
    val at = Surface()
    // The lamp stands above the left shoulder.
    val lampX = -0.424f
    val lampY = -0.636f
    val lampZ = 0.645f
    val halfLength = sqrt(lampX * lampX + lampY * lampY + (lampZ + 1f) * (lampZ + 1f))
    val halfX = lampX / halfLength
    val halfY = lampY / halfLength
    val halfZ = (lampZ + 1f) / halfLength
    for (row in 0 until height) {
        for (column in 0 until width) {
            at.cover = 0f
            surface(column + 0.5f - width / 2f, row + 0.5f - height / 2f, at)
            if (at.cover == 0f) continue
            val facing = max(0f, at.x * lampX + at.y * lampY + at.z * lampZ)
            val mirror = max(0f, at.x * halfX + at.y * halfY + at.z * halfZ)
            val edge = 1f - at.z
            // Light that comes back from the page below, on the side away from the lamp.
            val bounce = max(0f, -(at.x * lampX + at.y * lampY)) * edge * 0.42f
            val glow = ((mirror.pow(6f) * 0.20f + mirror.pow(24f) * 0.26f + mirror.pow(110f) * 0.20f) + bounce).coerceIn(0f, 0.92f)
            val dark = ((0.66f - facing) * 1.05f + edge * edge * 0.22f - bounce).coerceIn(0f, 1f) * shade.depth
            val rest = dark * (1f - glow)
            val alpha = (glow + rest) * at.cover
            if (alpha <= 0.002f) continue
            // Bitmap.setPixels wants colours that are not multiplied by their alpha.
            val white = glow / (glow + rest)
            fun channel(value: Int) = (255f * white + value * (1f - white)).toInt().coerceIn(0, 255)
            pixels[row * width + column] = ((alpha * 255f).toInt().coerceIn(0, 255) shl 24) or
                (channel(shade.red) shl 16) or (channel(shade.green) shl 8) or channel(shade.blue)
        }
    }
    return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { setPixels(pixels, 0, width, 0, 0, width, height) }.asImageBitmap()
}
