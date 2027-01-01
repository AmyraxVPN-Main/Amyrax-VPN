import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** The library with all icons is larger than the app; the package keeps those that are used. */
fun keepUsedIcons(app: File) {
    val icons = app.listFiles().orEmpty().single { it.name.startsWith("material-icons-extended") && it.extension == "jar" }
    val name = Regex("androidx/compose/material/icons/[A-Za-z0-9_/]+")
    val used = HashSet<String>()
    app.listFiles { file -> file.extension == "jar" && file != icons }.orEmpty().forEach { jar ->
        ZipFile(jar).use { zip ->
            zip.entries().asSequence().filter { it.name.endsWith(".class") }.forEach { entry ->
                val text = zip.getInputStream(entry).readBytes().toString(Charsets.ISO_8859_1)
                if ("androidx/compose/material/icons/" in text) name.findAll(text).forEach { used += it.value }
            }
        }
    }
    val small = File(app, "icons.tmp")
    var kept = 0
    ZipFile(icons).use { zip ->
        ZipOutputStream(small.outputStream().buffered()).use { target ->
            zip.entries().asSequence().filter { !it.isDirectory }.forEach { entry ->
                val type = entry.name.removeSuffix(".class")
                if (entry.name.endsWith(".class") && type !in used) return@forEach
                if (entry.name.endsWith(".class")) kept++
                target.putNextEntry(ZipEntry(entry.name).apply { time = entry.time })
                zip.getInputStream(entry).copyTo(target)
            }
        }
    }
    check(kept > 0 || used.isEmpty()) { "No icon was found in ${icons.name}" }
    icons.setWritable(true)
    check(icons.delete() && small.renameTo(icons)) { "${icons.name} could not be replaced" }
    logger.lifecycle("Icons kept: $kept")
}

extra["amyraxKeepUsedIcons"] = ::keepUsedIcons
