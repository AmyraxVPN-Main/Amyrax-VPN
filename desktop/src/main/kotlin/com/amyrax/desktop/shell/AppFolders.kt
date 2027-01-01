package com.amyrax.desktop.shell

import com.amyrax.desktop.system.OwnPrograms
import java.io.File

internal class AppFolders(val data: File, val programs: File) {
    fun missing(): List<String> = ENGINES.filterNot { File(programs, it).isFile }

    val noEngines: Boolean get() = missing().size == ENGINES.size

    companion object {
        val ENGINES = OwnPrograms.ALL

        fun find(
            property: (String) -> String? = System::getProperty,
            environment: (String) -> String? = System::getenv,
            workingDir: File = File("").absoluteFile,
            program: File? = ProcessHandle.current().info().command().orElse(null)?.let(::File),
        ): AppFolders {
            val data = property("amyrax.dataDir")?.takeIf { it.isNotBlank() }?.let(::File)
                ?: OwnPrograms.dataFolder(property, environment)
            val packaged = property("compose.application.resources.dir")?.let(::File)
            val besideProgram = program?.parentFile?.let { folder -> listOf("app/resources", "../lib/app/resources").map { File(folder, it).normalize() } }.orEmpty()
            val fromSources = listOf("runtime/${OwnPrograms.FOLDER}", "desktop/runtime/${OwnPrograms.FOLDER}").map { File(workingDir, it) }
            val candidates = listOfNotNull(packaged) + besideProgram + fromSources
            val programs = candidates.firstOrNull { folder -> ENGINES.any { File(folder, it).isFile } }
                ?: candidates.first()
            return AppFolders(data.absoluteFile, programs.absoluteFile)
        }
    }
}
