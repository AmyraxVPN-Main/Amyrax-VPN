package com.amyrax.desktop.shell

import java.awt.AlphaComposite
import java.awt.Color
import java.awt.Image
import java.awt.RenderingHints
import java.awt.geom.Ellipse2D
import java.awt.image.BufferedImage
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.imageio.ImageIO

internal object AppIcon {
    val SIZES = listOf(16, 20, 24, 32, 40, 48, 64, 128, 256)

    fun windowImages(): List<Image> = SIZES.map(::picture)

    /** The logo, with a green light in its corner while the connection is up. */
    fun tray(size: Int, connected: Boolean): BufferedImage {
        val image = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        val graphics = image.createGraphics()
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        graphics.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        graphics.drawImage(picture(SIZES.firstOrNull { it >= size } ?: SIZES.last()), 0, 0, size, size, null)
        if (connected) {
            graphics.scale(size / GRID, size / GRID)
            graphics.composite = AlphaComposite.Clear
            graphics.fill(Ellipse2D.Double(8.4, 8.4, 7.6, 7.6))
            graphics.composite = AlphaComposite.SrcOver
            graphics.color = Color(0x22C58B)
            graphics.fill(Ellipse2D.Double(9.4, 9.4, 6.2, 6.2))
        }
        graphics.dispose()
        return image
    }

    private fun picture(size: Int): BufferedImage =
        checkNotNull(javaClass.getResource("/icon/amyrax-$size.png")) { "Icon $size is missing" }.let(ImageIO::read)

    fun iconBits(image: BufferedImage): ByteArray {
        val size = image.width
        val maskRow = (size + 31) / 32 * 4
        val out = ByteBuffer.allocate(40 + size * size * 4 + maskRow * size).order(ByteOrder.LITTLE_ENDIAN)
        out.putInt(40).putInt(size).putInt(size * 2).putShort(1).putShort(32).putInt(0)
            .putInt(size * size * 4).putInt(0).putInt(0).putInt(0).putInt(0)
        for (y in size - 1 downTo 0) for (x in 0 until size) out.putInt(image.getRGB(x, y))
        for (y in size - 1 downTo 0) {
            val row = ByteArray(maskRow)
            for (x in 0 until size) {
                if (image.getRGB(x, y) ushr 24 == 0) row[x / 8] = (row[x / 8].toInt() or (0x80 shr x % 8)).toByte()
            }
            out.put(row)
        }
        return out.array()
    }

    private const val GRID = 16.0
}
