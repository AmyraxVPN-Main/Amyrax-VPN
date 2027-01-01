package com.amyrax.app.ui

import android.app.ActivityManager
import android.content.Context
import android.graphics.RenderEffect as SystemEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect

/** What this phone can draw without dropping frames. Android older than 12 cannot blur what lies behind. */
internal fun platformGlassTier(context: Context): GlassTier {
    val activity = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    val small = activity == null || activity.isLowRamDevice || activity.memoryClass < 192
    return when {
        small || power?.isPowerSaveMode == true -> GlassTier.PLAIN
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> GlassTier.LIQUID
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> GlassTier.FROSTED
        else -> GlassTier.PLAIN
    }
}

/** False when the person turned animations off for the whole phone. */
internal fun platformAnimates(context: Context): Boolean =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f

internal class GlassLens {
    @get:RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private val shader by lazy(LazyThreadSafetyMode.NONE) { RuntimeShader(GLASS_LENS) }

    fun effect(tier: GlassTier, size: Size, corner: Float, blur: Float, depth: Float, bend: Float): RenderEffect? {
        if (tier == GlassTier.PLAIN || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        val soft = SystemEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)
        if (tier != GlassTier.LIQUID || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return soft.asComposeRenderEffect()
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("corner", corner)
        shader.setFloatUniform("depth", depth)
        shader.setFloatUniform("bend", bend)
        return SystemEffect.createChainEffect(SystemEffect.createRuntimeShaderEffect(shader, "content"), soft).asComposeRenderEffect()
    }
}

/** A dialog that may draw below the system bars, as a sheet from the lower edge does. */
internal fun edgeToEdgeDialog() = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
