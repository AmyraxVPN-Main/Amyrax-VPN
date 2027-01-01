package com.amyrax.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

/** Every colour of one look. All of them keep their words readable: see ThemePaletteTest. */
@Immutable
internal data class AmyraxPalette(
    val light: Boolean,
    val background: Color,
    val surface: Color,
    val settingsSurface: Color,
    val drawerSurface: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val cardBorder: Color,
    val divider: Color,
    val fill: Color,
    val accent: Color,
    val accentEnd: Color,
    val onAccent: Color,
    /** The ribbon of the logo: three colours, for the ring of the connect button only. */
    val ribbon: List<Color>,
    /** Buttons and what is switched on. [onAccent] can be read on it. */
    val action: Color,
    val connected: Color,
    val connectedEnd: Color,
    val onConnected: Color,
    val disconnecting: Color,
    val error: Color,
    val fair: Color,
    val secondaryAccent: Color,
    val tertiaryAccent: Color,
)

private class Accent(val main: Color, val end: Color, val on: Color, val ribbon: List<Color>, val action: Color)

private fun colors(vararg values: Long): List<Color> = values.map { Color(it) }

private fun accentFor(theme: AppTheme, light: Boolean): Accent = when (theme) {
    AppTheme.CLASSIC ->
        if (light) Accent(Color(0xFF5B45F0), Color(0xFF7C66FF), Color.White, colors(0xFF7A3FF2, 0xFF4F62F6, 0xFF1693C9), Color(0xFF5B45F0))
        else Accent(Color(0xFF9384FF), Color(0xFF6A54F5), Color.White, colors(0xFFB48CFF, 0xFF7F90FF, 0xFF45D3EA), Color(0xFF6A54F5))
    AppTheme.NEON ->
        if (light) Accent(Color(0xFF467F00), Color(0xFF5E9E0C), Color.White, colors(0xFF5B8200, 0xFF2F8A2A, 0xFF07876B), Color(0xFF467F00))
        else Accent(Color(0xFFC6F545), Color(0xFF9BDD1E), Color(0xFF141B02), colors(0xFFDDFB6A, 0xFF9CEB45, 0xFF3FDCA0), Color(0xFFC6F545))
    AppTheme.SOLARIS ->
        if (light) Accent(Color(0xFFC93F1C), Color(0xFFEB6239), Color.White, colors(0xFFC94A12, 0xFFD23A4E, 0xFFB23A9A), Color(0xFFC93F1C))
        else Accent(Color(0xFFFF8562), Color(0xFFF75F3C), Color(0xFF2A0B02), colors(0xFFFFB074, 0xFFFF7D78, 0xFFF07AC0), Color(0xFFFF8562))
}

private class Ground(val background: Color, val surface: Color, val settings: Color, val drawer: Color, val muted: Color, val line: Float)

private val DarkGround = Ground(
    background = Color(0xFF0A0A0F), surface = Color(0xFF17181F), settings = Color(0xFF13141A),
    drawer = Color(0xFF0F1015), muted = Color(0xFF9B9DAE), line = 0.08f,
)

private val DimGround = Ground(
    background = Color(0xFF22242E), surface = Color(0xFF30333F), settings = Color(0xFF2A2D38),
    drawer = Color(0xFF262833), muted = Color(0xFFB1B4C5), line = 0.10f,
)

internal fun paletteFor(theme: AppTheme, look: ThemeLook): AmyraxPalette {
    val light = look == ThemeLook.LIGHT
    val accent = accentFor(theme, light)
    if (light) {
        val ink = Color(0xFF14151C)
        return AmyraxPalette(
            light = true,
            background = Color(0xFFF4F5FA),
            surface = Color.White,
            settingsSurface = Color.White,
            drawerSurface = Color(0xFFFCFCFE),
            textPrimary = ink,
            textSecondary = Color(0xFF626577),
            cardBorder = ink.copy(alpha = 0.08f),
            divider = ink.copy(alpha = 0.07f),
            fill = ink.copy(alpha = 0.045f),
            accent = accent.main,
            accentEnd = accent.end,
            onAccent = accent.on,
            ribbon = accent.ribbon,
            action = accent.action,
            connected = Color(0xFF0B8455),
            connectedEnd = Color(0xFF1FB67A),
            onConnected = Color.White,
            disconnecting = Color(0xFFA85A08),
            error = Color(0xFFCF3038),
            fair = Color(0xFF9A6500),
            secondaryAccent = Color(0xFF1A72B8),
            tertiaryAccent = Color(0xFFB03579),
        )
    }
    val ground = if (look == ThemeLook.DIM) DimGround else DarkGround
    return AmyraxPalette(
        light = false,
        background = ground.background,
        surface = ground.surface,
        settingsSurface = ground.settings,
        drawerSurface = ground.drawer,
        textPrimary = Color(0xFFF5F5FA),
        textSecondary = ground.muted,
        cardBorder = Color.White.copy(alpha = ground.line),
        divider = Color.White.copy(alpha = ground.line * 0.8f),
        fill = Color.White.copy(alpha = 0.06f),
        accent = accent.main,
        accentEnd = accent.end,
        onAccent = accent.on,
        ribbon = accent.ribbon,
        action = accent.action,
        connected = Color(0xFF3FE0A0),
        connectedEnd = Color(0xFF12B97C),
        onConnected = Color(0xFF032417),
        disconnecting = Color(0xFFF7B267),
        error = Color(0xFFFF7A7F),
        fair = Color(0xFFFFCB66),
        secondaryAccent = Color(0xFF74C3FF),
        tertiaryAccent = Color(0xFFFF9FCB),
    )
}

/** What [this] looks like on [ground], for things that must not let anything shine through. */
internal fun Color.solidOn(ground: Color): Color = compositeOver(ground)
