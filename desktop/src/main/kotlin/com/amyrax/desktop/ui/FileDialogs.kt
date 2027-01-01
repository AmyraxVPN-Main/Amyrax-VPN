package com.amyrax.desktop.ui

import com.amyrax.app.logging.AppLogRepository
import com.amyrax.app.logging.LogSource
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal interface FilePicker {
    fun save(fileName: String, filter: FileFilter): File?
    fun open(filter: FileFilter): File?
}

internal data class FileFilter(val patterns: List<String>, val extension: String?) {
    companion object {
        const val ALL = "*.*"

        fun of(mimeTypes: List<String>): FileFilter {
            val known = mimeTypes.mapNotNull { mime ->
                when (mime) {
                    "text/plain" -> "*.txt"
                    "text/*" -> "*.txt;*.conf;*.json;*.yaml;*.yml;*.csv;*.log"
                    "application/json" -> "*.json"
                    else -> null
                }
            }
            val patterns = if ("application/octet-stream" in mimeTypes) listOf(ALL) + known else known + ALL
            return FileFilter(patterns, known.firstOrNull()?.substringAfter("*.")?.substringBefore(';'))
        }
    }
}

internal object FileDialogs {
    @Volatile
    var picker: FilePicker = SystemFilePicker

    suspend fun save(fileName: String, mimeType: String): File? =
        withContext(Dispatchers.IO) { picker.save(safeName(fileName), FileFilter.of(listOf(mimeType))) }

    suspend fun open(mimeTypes: List<String>): File? =
        withContext(Dispatchers.IO) { picker.open(FileFilter.of(mimeTypes)) }

    suspend fun openProgram(): File? = withContext(Dispatchers.IO) {
        runCatching { picker.open(SystemFilePicker.PROGRAMS) }
            .onFailure { AppLogRepository.warning(LogSource.APP, "The dialog for picking a program failed", it) }
            .getOrNull()?.takeIf(SystemFilePicker::isProgram)
    }

    fun safeName(name: String): String =
        name.map { if (it < ' ' || it in "<>:\"/\\|?*") '_' else it }.joinToString("").trim(' ', '.')
}
