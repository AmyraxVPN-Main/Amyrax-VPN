package com.amyrax.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The app's own signs. Lines of one weight on a grid of 24, with round ends, like the waves of the connect button. */
internal object Glyphs {
    /** The waves themselves: whatever the app decides alone. */
    val Wave: ImageVector by lazy {
        glyph("wave", filled = circle(2.6f)) {
            line(circle(6.4f), 0.8f)
            line(circle(10f), 0.42f)
        }
    }

    private class Lines {
        val all = mutableListOf<Pair<String, Float>>()
        fun line(path: String, alpha: Float = 1f) { all += path to alpha }
    }

    private fun circle(radius: Float, x: Float = 12f, y: Float = 12f) =
        "M${x - radius} ${y}a$radius $radius 0 1 0 ${radius * 2} 0a$radius $radius 0 1 0 ${-radius * 2} 0"

    private fun glyph(name: String, filled: String? = null, lines: Lines.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            val ink = SolidColor(Color.Black)
            if (filled != null) addPath(addPathNodes(filled), fill = ink)
            for ((path, alpha) in Lines().apply(lines).all) {
                addPath(
                    addPathNodes(path), stroke = ink, strokeAlpha = alpha, strokeLineWidth = 1.7f,
                    strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()
}
