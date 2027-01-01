package com.amyrax.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amyrax.app.ui.theme.AppTheme
import com.amyrax.app.ui.theme.AppThemeStore
import com.amyrax.app.ui.theme.ThemeLook
import com.amyrax.app.ui.theme.ThemeMode
import com.amyrax.app.ui.theme.AmyraxColors
import com.amyrax.app.ui.theme.AmyraxPalette
import com.amyrax.app.ui.theme.paletteFor

/** How bright, in which colour and in which language. Every choice shows itself before it is taken. */
@Composable
internal fun AppearanceRows(language: DrawerLanguage, onLanguage: (DrawerLanguage) -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { AppThemeStore.get(context) }
    val theme by store.theme.collectAsStateWithLifecycle()
    val mode by store.mode.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            ThemeMode.entries.forEach { choice -> ModeChoice(choice, theme, choice == mode, { store.set(choice) }, Modifier.weight(1f)) }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                homeText("Colour", "رنگ"), color = AmyraxColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AppTheme.entries.forEach { choice -> ColourChoice(choice, choice == theme) { store.set(choice) } }
            }
        }
        LanguageRow(language, onLanguage)
    }
}

@Composable
private fun ModeChoice(mode: ThemeMode, theme: AppTheme, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val shape = RoundedCornerShape(18.dp)
    val ring by animateColorAsState(if (selected) AmyraxColors.Accent else AmyraxColors.CardBorder, tween(260), label = "mode-ring")
    val ink by animateColorAsState(if (selected) AmyraxColors.Accent else AmyraxColors.TextSecondary, tween(260), label = "mode-ink")
    val light = remember(theme) { paletteFor(theme, ThemeLook.LIGHT) }
    val dark = remember(theme) { paletteFor(theme, ThemeLook.DARK) }
    val own = remember(theme, mode) { if (mode == ThemeMode.SYSTEM) null else paletteFor(theme, mode.look(true)) }
    Column(
        modifier.clip(shape).selectable(selected, role = Role.RadioButton, onClick = onClick).padding(3.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Canvas(Modifier.fillMaxWidth().height(92.dp).clip(RoundedCornerShape(15.dp)).border(if (selected) 2.dp else 1.dp, ring, RoundedCornerShape(15.dp))) {
            if (own != null) {
                tinyHome(own)
            } else {
                tinyHome(light)
                clipRect(left = size.width / 2f) { tinyHome(dark) }
            }
        }
        Text(
            when (mode) {
                ThemeMode.SYSTEM -> homeText("Auto", "خودکار")
                ThemeMode.LIGHT -> homeText("Light", "روشن")
                ThemeMode.DIM -> homeText("Dim", "میانه")
                ThemeMode.DARK -> homeText("Dark", "تاریک")
            },
            color = ink, fontSize = 12.sp, lineHeight = 18.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1,
        )
    }
}

/** The home page in a few strokes: the waves, the button and the bar. */
private fun DrawScope.tinyHome(palette: AmyraxPalette) {
    drawRect(palette.background)
    val middle = Offset(size.width / 2f, size.height * 0.42f)
    val unit = size.width * 0.13f
    for (ring in 3 downTo 1) drawCircle(palette.accent.copy(alpha = 0.13f), unit * (1f + ring * 0.62f), middle)
    drawCircle(Brush.linearGradient(listOf(palette.accent, palette.accentEnd), middle - Offset(unit, unit), middle + Offset(unit, unit)), unit, middle)
    val bar = Size(size.width * 0.72f, size.height * 0.11f)
    drawRoundRect(palette.surface, Offset((size.width - bar.width) / 2f, size.height * 0.81f), bar, CornerRadius(bar.height / 2f))
    drawRoundRect(
        palette.accent.copy(alpha = 0.35f), Offset((size.width - bar.width) / 2f + bar.height * 0.2f, size.height * 0.81f + bar.height * 0.2f),
        Size(bar.width * 0.24f, bar.height * 0.6f), CornerRadius(bar.height / 2f),
    )
}

@Composable
private fun ColourChoice(theme: AppTheme, selected: Boolean, onClick: () -> Unit) {
    val palette = paletteFor(theme, if (AmyraxColors.IsLight) ThemeLook.LIGHT else ThemeLook.DARK)
    val grown by animateFloatAsState(if (selected) 1f else 0.78f, spring(0.55f, Spring.StiffnessMediumLow), label = "colour")
    Box(
        Modifier.size(44.dp).clip(CircleShape).selectable(selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            Modifier.size(34.dp).graphicsLayer {
                scaleX = grown
                scaleY = grown
            },
        ) { drawCircle(Brush.linearGradient(listOf(palette.accent, palette.accentEnd))) }
        if (selected) Icon(Icons.Rounded.Check, null, tint = palette.onAccent, modifier = Modifier.size(19.dp))
    }
}
