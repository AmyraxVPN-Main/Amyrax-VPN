package com.amyrax.desktop.ui

import com.amyrax.app.core.Brand
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

internal object SystemFilePicker : FilePicker {
    val PROGRAMS = FileFilter(listOf("*.app"), null)
    fun isProgram(file: File) = file.isDirectory && file.extension == "app" || file.isFile && file.canExecute()

    override fun save(fileName: String, filter: FileFilter) = choose(FileDialog.SAVE, fileName)
    override fun open(filter: FileFilter) = choose(FileDialog.LOAD, null)

    private fun choose(mode: Int, name: String?): File? {
        val dialog = FileDialog(null as Frame?, Brand.NAME, mode)
        return try {
            dialog.file = name
            dialog.isVisible = true
            dialog.files.firstOrNull()
        } finally {
            dialog.dispose()
        }
    }
}
