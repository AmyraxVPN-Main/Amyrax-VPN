package com.amyrax.desktop.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.scene.CanvasLayersComposeScene
import androidx.compose.ui.unit.IntSize
import com.amyrax.app.ui.theme.AmyraxColors
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Color
import org.jetbrains.skia.PictureRecorder
import org.jetbrains.skia.Rect
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(InternalComposeUiApi::class)
class PageVeilTest {
    /** The window puts a picture on a white ground of its present size, also one that was made for the size before. */
    private fun cornerWithPictureOfOldSize(down: Boolean): Int {
        val veil = PageVeil().also { it.down = down }
        val scene = CanvasLayersComposeScene(size = IntSize(400, 800))
        val recorder = PictureRecorder()
        try {
            scene.setContent { veil.Over { Box(Modifier.fillMaxSize()) } }
            scene.render(recorder.beginRecording(Rect.makeWH(400f, 800f)).asComposeCanvas(), 0)
            val window = Bitmap().apply { allocN32Pixels(1900, 1000) }
            Canvas(window).apply { clear(Color.WHITE); drawPicture(recorder.finishRecordingAsPicture()) }
            return window.getColor(1890, 990)
        } finally {
            scene.close()
            recorder.close()
        }
    }

    @Test
    fun `nothing stays white when a picture of the old size meets a larger window`() {
        assertEquals(AmyraxColors.Background.toArgb(), cornerWithPictureOfOldSize(down = true))
        assertEquals(AmyraxColors.Background.toArgb(), cornerWithPictureOfOldSize(down = false))
    }
}
