package com.amyrax.app.ui

import android.content.Context
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder

private val softwareDrawing: Boolean =
    System.getProperty("skiko.renderApi")?.startsWith("SOFTWARE") == true || System.getenv("SKIKO_RENDER_API")?.startsWith("SOFTWARE") == true

/** Without a graphics card the bar stays a plain sheet. */
@Suppress("UNUSED_PARAMETER")
internal fun platformGlassTier(context: Context): GlassTier = if (softwareDrawing) GlassTier.PLAIN else GlassTier.LIQUID

@Suppress("UNUSED_PARAMETER")
internal fun platformAnimates(context: Context): Boolean = true

internal class GlassLens {
    private val lens by lazy(LazyThreadSafetyMode.NONE) { runCatching { RuntimeEffect.makeForShader(GLASS_LENS) }.getOrNull() }

    fun effect(tier: GlassTier, size: Size, corner: Float, blur: Float, depth: Float, bend: Float): RenderEffect? {
        if (tier == GlassTier.PLAIN) return null
        val soft = ImageFilter.makeBlur(blur / 2f, blur / 2f, FilterTileMode.CLAMP)
        val effect = lens.takeIf { tier == GlassTier.LIQUID } ?: return soft.asComposeRenderEffect()
        val shader = RuntimeShaderBuilder(effect).apply {
            uniform("size", size.width, size.height)
            uniform("corner", corner)
            uniform("depth", depth)
            uniform("bend", bend)
        }
        return ImageFilter.makeRuntimeShader(shader, "content", soft).asComposeRenderEffect()
    }
}

/** A dialog that may draw below the system bars, as a sheet from the lower edge does. */
internal fun edgeToEdgeDialog() = DialogProperties(usePlatformDefaultWidth = false)
