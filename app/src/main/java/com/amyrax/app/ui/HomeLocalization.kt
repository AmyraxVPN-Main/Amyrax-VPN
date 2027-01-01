package com.amyrax.app.ui

import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import com.amyrax.app.platform.platformText

internal val LocalHomePersian = staticCompositionLocalOf { false }

private const val RLM = '\u200F'

private const val LRI = '\u2068'
private const val PDI = '\u2069'

@Composable
internal fun homeText(english: String, persian: String): String =
    if (LocalHomePersian.current) localizePersian(platformText(persian)) else platformText(english)

@Composable
internal fun homeLocalizedTextStyle(base: TextStyle = LocalTextStyle.current): TextStyle {
    val persian = LocalHomePersian.current
    val font = homeLocalizedFont()
    return base.copy(
        fontFamily = font,
        textDirection = if (persian) TextDirection.Rtl else base.textDirection,
        // The start of a Persian line is its right side.
        textAlign = if (persian) TextAlign.Start else base.textAlign,
    )
}

/** The direction of a name somebody typed: what its first letter says, whatever flags or signs stand before it. */
internal fun nameDirection(name: String): TextDirection {
    var at = 0
    while (at < name.length) {
        val sign = name.codePointAt(at)
        if (Character.isLetter(sign)) {
            val way = Character.getDirectionality(sign)
            val rtl = way == Character.DIRECTIONALITY_RIGHT_TO_LEFT || way == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC
            return if (rtl) TextDirection.Rtl else TextDirection.Ltr
        }
        at += Character.charCount(sign)
    }
    return TextDirection.Content
}

/** A figure that stands alone. In Persian it is written with Persian digits. */
@Composable
internal fun homePercent(percent: Int): String = if (LocalHomePersian.current) "$percent٪" else "$percent%"

internal fun homeLtr(value: String): String = "$LRI$value$PDI"

internal fun homeLatinDigits(text: String): AnnotatedString = buildAnnotatedString {
    append(text)
    val latin = SpanStyle(fontFamily = LatinFont)
    var depth = 0
    var runStart = -1
    text.forEachIndexed { index, char ->
        when (char) {
            '\u2066', '\u2068' -> {
                if (depth == 0) runStart = index
                depth++
            }
            '\u2067' -> depth++
            '\u2069' -> {
                depth = (depth - 1).coerceAtLeast(0)
                if (depth == 0 && runStart >= 0) {
                    if ((runStart..index).any { text[it] in '0'..'9' }) addStyle(latin, runStart, index + 1)
                    runStart = -1
                }
            }
        }
    }
}

internal fun localizePersian(text: String): String {
    val isolated = isolateUnwrappedLtrRuns(text.replace("\u200C", "\u2060\u200C\u2060"))
    return if (isolated.startsWith(RLM) || isolated.startsWith('\u2067') || isolated.startsWith('\u202B')) {
        isolated
    } else {
        "$RLM$isolated"
    }
}

internal fun isolateUnwrappedLtrRuns(text: String): String {
    val output = StringBuilder(text.length + 12)
    var explicitIsolationDepth = 0
    var index = 0
    while (index < text.length) {
        val char = text[index]
        when (char) {
            '\u2066', '\u2067', '\u2068' -> {
                explicitIsolationDepth++
                output.append(char)
                index++
            }
            '\u2069' -> {
                explicitIsolationDepth = (explicitIsolationDepth - 1).coerceAtLeast(0)
                output.append(char)
                index++
            }
            else -> {
                if (explicitIsolationDepth == 0 && char.isAsciiLetterOrDigit()) {
                    val start = index
                    index++
                    while (index < text.length) {
                        val next = text[index]
                        if (next.isAsciiTechnicalChar()) {
                            index++
                            continue
                        }
                        if (next == ' ') {
                            var lookAhead = index + 1
                            while (lookAhead < text.length && text[lookAhead] == ' ') lookAhead++
                            if (lookAhead < text.length && text[lookAhead].isAsciiLetterOrDigit()) {
                                index = lookAhead
                                continue
                            }
                        }
                        break
                    }
                    output.append(LRI).append(text, start, index).append(PDI)
                } else {
                    output.append(char)
                    index++
                }
            }
        }
    }
    return output.toString()
}

private fun Char.isAsciiLetterOrDigit(): Boolean =
    this in 'A'..'Z' || this in 'a'..'z' || this in '0'..'9'

private fun Char.isAsciiTechnicalChar(): Boolean =
    isAsciiLetterOrDigit() || this in "/+_#@%&=\\|-'\""
