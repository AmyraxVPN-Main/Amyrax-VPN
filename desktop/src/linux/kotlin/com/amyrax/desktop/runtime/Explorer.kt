package com.amyrax.desktop.runtime

import android.content.ActivityNotFoundException
import java.io.File

object Explorer {
    private val schemes = setOf("http", "https", "mailto", "tg")

    fun openLink(address: String) = run(linkCommand(address))

    /** Opens the folder with the file chosen, else only the folder. */
    fun show(file: File) {
        val shown = runCatching {
            ProcessBuilder(
                "gdbus", "call", "--session", "--timeout", "4", "--dest", "org.freedesktop.FileManager1",
                "--object-path", "/org/freedesktop/FileManager1", "--method", "org.freedesktop.FileManager1.ShowItems",
                "['${file.toURI().toString().replace("file:/", "file:///").replace("'", "%27")}']", "",
            ).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor() == 0
        }.getOrDefault(false)
        if (!shown) openFolder(file.absoluteFile.parentFile)
    }

    fun openFolder(folder: File) = run(listOf("xdg-open", folder.absolutePath))

    fun downloads(): File {
        val home = File(System.getProperty("user.home"))
        val settings = File(System.getenv("XDG_CONFIG_HOME")?.takeIf { it.startsWith("/") } ?: "$home/.config", "user-dirs.dirs")
        val named = runCatching { settings.readLines().firstNotNullOfOrNull { DOWNLOADS.matchEntire(it.trim())?.groupValues?.get(1) } }.getOrNull()
        val folder = named?.replace("\$HOME", home.path)?.let(::File)?.takeIf { it.isAbsolute && it != home }
        return folder ?: File(home, "Downloads")
    }

    internal fun linkCommand(address: String): List<String> {
        val scheme = address.substringBefore(':', "").lowercase()
        if (scheme !in schemes) throw ActivityNotFoundException("No Activity found to handle $scheme: links")
        val clean = address.replace("\"", "%22").replace(" ", "%20")
        require(clean.none { it.isISOControl() }) { "Link with control characters" }
        return listOf("xdg-open", clean)
    }

    private val DOWNLOADS = Regex("""XDG_DOWNLOAD_DIR="([^"]+)"""")

    private fun run(command: List<String>) {
        // The own libraries of the app are not for the programs of the user.
        val builder = ProcessBuilder(command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD)
        builder.environment().keys.removeAll(setOf("LD_PRELOAD", "LD_LIBRARY_PATH"))
        builder.start()
    }
}
