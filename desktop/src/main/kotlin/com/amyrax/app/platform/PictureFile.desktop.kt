package com.amyrax.app.platform

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.io.File
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image

/** A picture that came over the network. Null when it is none, or when it would take a lot of memory. */
internal fun readPicture(file: File, mostSide: Int): ImageBitmap? = runCatching {
    val bytes = file.readBytes()
    val fits = Data.makeFromBytes(bytes).use { data -> Codec.makeFromData(data).use { it.width in 1..mostSide && it.height in 1..mostSide } }
    if (fits) Image.makeFromEncoded(bytes).use { it.toComposeImageBitmap() } else null
}.getOrNull()
