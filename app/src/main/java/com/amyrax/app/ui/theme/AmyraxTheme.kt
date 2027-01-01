package com.amyrax.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.graphics.Color
import com.amyrax.app.core.ConnectionState
import com.amyrax.app.ui.ProvideFixedFontScale

/** What is on the screen now. The choice itself is kept by [AppThemeStore]. */
internal object AmyraxThemeState {
    var theme by mutableStateOf(AppTheme.CLASSIC)
    var mode by mutableStateOf(ThemeMode.SYSTEM)
    var systemDark by mutableStateOf(true)
    val look by derivedStateOf(structuralEqualityPolicy()) { mode.look(systemDark) }
    val palette by derivedStateOf(structuralEqualityPolicy()) { paletteFor(theme, look) }
}

object AmyraxColors {
    private val now get() = AmyraxThemeState.palette

    val IsLight: Boolean get() = now.light
    val Background: Color get() = now.background
    val Surface: Color get() = now.surface
    val SettingsSurface: Color get() = now.settingsSurface
    val DrawerSurface: Color get() = now.drawerSurface

    /** The one colour that asks to be touched. */
    val Accent: Color get() = now.accent
    val AccentEnd: Color get() = now.accentEnd
    val OnAccent: Color get() = now.onAccent

    /** The ribbon of the logo, for lines, icons and marks. */
    val Ribbon: List<Color> get() = now.ribbon

    /** Buttons and what is switched on; carries words in [OnAccent]. */
    val Action: Color get() = now.action
    val Connecting: Color get() = now.accent
    val Connected: Color get() = now.connected
    val ConnectedEnd: Color get() = now.connectedEnd
    val OnConnected: Color get() = now.onConnected
    val Disconnecting: Color get() = now.disconnecting
    val Error: Color get() = now.error
    val TextPrimary: Color get() = now.textPrimary
    val TextSecondary: Color get() = now.textSecondary
    val CardBorder: Color get() = now.cardBorder
    val Divider: Color get() = now.divider
    val SecondaryAccent: Color get() = now.secondaryAccent
    val TertiaryAccent: Color get() = now.tertiaryAccent

    /** A slow but working value, between [Connected] and [Error]. */
    val Fair: Color get() = now.fair

    /** A quiet fill on a card: fields, tiles, unselected chips. */
    val Fill: Color get() = now.fill

    /** The shade behind dialogs and the drawer. */
    val Scrim: Color get() = Color.Black.copy(alpha = if (now.light) 0.34f else 0.62f)
}

data class UiStateColors(val accent: Color)

fun colorsFor(state: ConnectionState): UiStateColors = when (state) {
    ConnectionState.DISCONNECTED -> UiStateColors(AmyraxColors.Accent)
    ConnectionState.CONNECTING -> UiStateColors(AmyraxColors.Connecting)
    ConnectionState.CONNECTED -> UiStateColors(AmyraxColors.Connected)
    ConnectionState.DISCONNECTING -> UiStateColors(AmyraxColors.Disconnecting)
    ConnectionState.ERROR -> UiStateColors(AmyraxColors.Error)
}

@Composable
fun AmyraxTheme(content: @Composable () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    remember(context) { AppThemeStore.get(context) }
    val dark = isSystemInDarkTheme()
    // Before the first frame, or a light phone would see one dark picture.
    remember(dark) { AmyraxThemeState.systemDark = dark }
    SideEffect { AmyraxThemeState.systemDark = dark }
    val palette = AmyraxThemeState.palette
    val base = if (palette.light) lightColorScheme() else darkColorScheme()
    val scheme = base.copy(
        primary = palette.accent,
        onPrimary = palette.onAccent,
        primaryContainer = palette.accent.copy(alpha = 0.16f).solidOn(palette.surface),
        onPrimaryContainer = palette.accent,
        secondary = palette.secondaryAccent,
        onSecondary = palette.background,
        secondaryContainer = palette.accent.copy(alpha = 0.16f).solidOn(palette.surface),
        onSecondaryContainer = palette.accent,
        background = palette.background,
        onBackground = palette.textPrimary,
        surface = palette.surface,
        onSurface = palette.textPrimary,
        surfaceVariant = palette.settingsSurface,
        onSurfaceVariant = palette.textSecondary,
        surfaceContainer = palette.surface,
        surfaceContainerHigh = palette.surface,
        surfaceContainerHighest = palette.surface,
        surfaceContainerLow = palette.settingsSurface,
        surfaceTint = Color.Transparent,
        outline = palette.textSecondary.copy(alpha = 0.55f),
        outlineVariant = palette.divider,
        error = palette.error,
    )
    ProvideFixedFontScale {
        MaterialTheme(
            colorScheme = scheme,
            content = content,
        )
    }
}
