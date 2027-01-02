package com.amyrax.desktop.runtime

import android.content.ActivityNotFoundException
import java.io.File

object Explorer {
    fun openLink(address: String) {
        val scheme = address.substringBefore(':', "").lowercase()
        if (scheme !in setOf("http", "https", "mailto", "tg")) throw ActivityNotFoundException("Unsupported link")
        require(address.none(Char::isISOControl))
        ProcessBuilder("/usr/bin/open", address).start()
    }

    fun show(file: File) { ProcessBuilder("/usr/bin/open", "-R", file.absolutePath).start() }
    fun openFolder(folder: File) { ProcessBuilder("/usr/bin/open", folder.absolutePath).start() }
    fun downloads() = File(System.getProperty("user.home"), "Downloads")
}
