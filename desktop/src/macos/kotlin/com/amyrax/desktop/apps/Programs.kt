package com.amyrax.desktop.apps

import androidx.compose.ui.graphics.ImageBitmap
import java.io.File

internal data class Program(val name: String, val path: String)

internal object Programs {
    fun list() = listOf(File("/Applications"), File("/System/Applications"), File(System.getProperty("user.home"), "Applications"))
        .flatMap { it.listFiles().orEmpty().filter { app -> app.extension == "app" } }
        .map { of(it.absolutePath) }

    fun of(path: String) = Program(File(path).nameWithoutExtension, path)
    fun key(path: String) = path
    fun shown(path: String) = path
    fun exists(path: String) = File(path).exists()
    fun fileName(path: String) = File(path).name.lowercase()
    fun executable(path: String) = File(path, "Contents/MacOS").listFiles()?.firstOrNull { it.canExecute() }?.path
}

internal object ProgramIcons {
    fun load(@Suppress("UNUSED_PARAMETER") path: String): ImageBitmap? = null
}
