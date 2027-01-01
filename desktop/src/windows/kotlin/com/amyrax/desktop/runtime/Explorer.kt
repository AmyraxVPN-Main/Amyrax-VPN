package com.amyrax.desktop.runtime

import android.content.ActivityNotFoundException
import com.sun.jna.platform.win32.KnownFolders
import com.sun.jna.platform.win32.Shell32Util
import java.io.File

object Explorer {
    private val schemes = setOf("http", "https", "mailto", "tg")

    fun openLink(address: String) {
        run(linkCommand(address))
    }

    fun show(file: File) = run(listOf(program, "/select,", file.absolutePath))

    fun openFolder(folder: File) = run(listOf(program, "\"${folder.absolutePath}\""))

    fun downloads(): File = File(Shell32Util.getKnownFolderPath(KnownFolders.FOLDERID_Downloads))

    internal fun linkCommand(address: String): List<String> {
        val scheme = address.substringBefore(':', "").lowercase()
        if (scheme !in schemes) throw ActivityNotFoundException("No Activity found to handle $scheme: links")
        val clean = address.replace("\"", "%22").replace(" ", "%20")
        require(clean.none { it.isISOControl() }) { "Link with control characters" }
        return listOf(program, "\"$clean\"")
    }

    private val program = File(System.getenv("SystemRoot") ?: "C:\\Windows", "explorer.exe").path

    private fun run(command: List<String>) {
        ProcessBuilder(command).start()
    }
}
