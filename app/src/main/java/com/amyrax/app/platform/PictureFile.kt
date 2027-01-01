package com.amyrax.app.platform

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File

/** A picture that came over the network. Null when it is none, or when it would take a lot of memory. */
internal fun readPicture(file: File, mostSide: Int): ImageBitmap? = runCatching {
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, size)
    if (size.outWidth !in 1..mostSide || size.outHeight !in 1..mostSide) null else BitmapFactory.decodeFile(file.path)?.asImageBitmap()
}.getOrNull()
