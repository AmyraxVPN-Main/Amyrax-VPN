package com.amyrax.desktop.ui

/** Not a test: shows the file windows of the desktop, one after the other. */
internal object WindowProbe {
    @JvmStatic
    fun main(arguments: Array<String>) {
        println("chosen: ${SystemFilePicker.open(FileFilter(listOf("*.json;*.txt", FileFilter.ALL), null))}")
        println("place: ${SystemFilePicker.save("amyrax-backup.json", FileFilter(listOf("*.json"), null))}")
    }
}
