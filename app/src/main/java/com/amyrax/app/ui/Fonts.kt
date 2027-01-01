package com.amyrax.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.amyrax.app.R

/** Persian text. Its figures are Persian too. */
internal val PersianFont = FontFamily(
    Font(R.font.vazirmatn_ui_fd_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_ui_fd_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_ui_fd_semibold, FontWeight.SemiBold),
    Font(R.font.vazirmatn_ui_fd_bold, FontWeight.Bold),
)

/** Persian headings and large figures: wider and heavier than the text under them. */
internal val PersianTitleFont = FontFamily(
    Font(R.font.estedad_fd_semibold, FontWeight.SemiBold),
    Font(R.font.estedad_fd_bold, FontWeight.Bold),
    Font(R.font.estedad_fd_extrabold, FontWeight.ExtraBold),
)

/** English in every weight, and addresses, units and figures that stay Latin inside Persian. */
internal val LatinFont = FontFamily(
    Font(R.font.jakarta_regular, FontWeight.Normal),
    Font(R.font.jakarta_medium, FontWeight.Medium),
    Font(R.font.jakarta_semibold, FontWeight.SemiBold),
    Font(R.font.jakarta_bold, FontWeight.Bold),
    Font(R.font.jakarta_extrabold, FontWeight.ExtraBold),
)

@Composable
internal fun homeLocalizedFont(): FontFamily = if (LocalHomePersian.current) PersianFont else LatinFont

@Composable
internal fun homeTitleFont(): FontFamily = if (LocalHomePersian.current) PersianTitleFont else LatinFont

/** Gives every part of the app the fonts of its language, also those that name none themselves. */
@Composable
internal fun LocalizedFonts(content: @Composable () -> Unit) {
    val family = homeLocalizedFont()
    val before = MaterialTheme.typography
    val typography = remember(family, before) { before.with(family) }
    MaterialTheme(MaterialTheme.colorScheme, MaterialTheme.shapes, typography, content)
}

private fun Typography.with(family: FontFamily) = Typography(
    displayLarge.copy(fontFamily = family), displayMedium.copy(fontFamily = family), displaySmall.copy(fontFamily = family),
    headlineLarge.copy(fontFamily = family), headlineMedium.copy(fontFamily = family), headlineSmall.copy(fontFamily = family),
    titleLarge.copy(fontFamily = family), titleMedium.copy(fontFamily = family), titleSmall.copy(fontFamily = family),
    bodyLarge.copy(fontFamily = family), bodyMedium.copy(fontFamily = family), bodySmall.copy(fontFamily = family),
    labelLarge.copy(fontFamily = family), labelMedium.copy(fontFamily = family), labelSmall.copy(fontFamily = family),
)
