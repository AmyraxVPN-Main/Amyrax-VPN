package com.amyrax.app.platform

import com.amyrax.desktop.runtime.Explorer
import java.io.File

internal const val CAN_SHOW_DOWNLOADED_UPDATE = true

internal fun showDownloadedUpdate(fileName: String) {
    runCatching {
        val folder = Explorer.downloads()
        val target = downloadedUpdateTarget(folder, fileName)
        if (target.isDirectory) Explorer.openFolder(target) else Explorer.show(target)
    }
}

internal fun downloadedUpdateTarget(folder: File, fileName: String): File {
    val file = File(folder, File(fileName).name)
    return if (fileName.isNotBlank() && file.isFile) file else folder
}
