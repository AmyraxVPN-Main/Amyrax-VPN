package com.amyrax.desktop.apps

import com.amyrax.desktop.shell.AppFolders
import com.amyrax.app.core.Brand
import java.io.File
import java.util.Locale

/** [path] is a full path, or `app:<name of its desktop entry>` for a program out of the menu. */
internal data class Program(val name: String, val path: String)

internal object Programs {
    const val APP = "app:"

    private val finder by lazy {
        ProgramFinder(
            folders = ProgramFinder.usualFolders(),
            running = { ProcessHandle.allProcesses().toList().mapNotNull { it.info().command().orElse(null) } },
            own = listOfNotNull(AppFolders.find().programs, ProcessHandle.current().info().command().orElse(null)?.let(::File)),
        )
    }

    fun list(): List<Program> = finder.list()
    fun of(path: String): Program = finder.of(path)
    fun key(path: String): String = path
    fun entry(path: String): DesktopEntry? = if (path.startsWith(APP)) finder.entry(path.removePrefix(APP)) else null
    fun executable(path: String): String? = entry(path)?.program
    fun shown(path: String): String = path.removePrefix(APP)
    fun exists(path: String): Boolean = if (path.startsWith(APP)) entry(path) != null else File(path).isFile

    /** What the user may type for it besides the name. */
    fun fileName(path: String): String =
        (entry(path)?.program ?: path.removePrefix(APP)).substringAfterLast('/').lowercase()
}

internal class DesktopEntry(val id: String, val name: String, val program: String?, val icon: String?)

internal class ProgramFinder(
    private val folders: List<File>,
    private val running: () -> List<String>,
    private val own: List<File>,
    private val languages: List<String> = languagesOf(Locale.getDefault()),
) {
    @Volatile
    private var entries: Map<String, DesktopEntry> = emptyMap()

    fun list(): List<Program> {
        val now = LinkedHashMap<String, DesktopEntry>()
        for (folder in folders) {
            folder.walkTopDown().maxDepth(MAX_DEPTH).filter { it.extension == "desktop" && it.isFile }.forEach { file ->
                // Folders below count in the name, and the first place with a name wins.
                val id = file.relativeTo(folder).path.removeSuffix(".desktop").replace('/', '-')
                if (id !in now) read(id, file)?.let { now[id] = it }
            }
        }
        entries = now
        val menu = now.values.filter { it.name.isNotEmpty() && !it.id.startsWith(Brand.APP_ID) }
        val started = menu.mapNotNullTo(HashSet()) { it.program }
        val others = runCatching(running).getOrDefault(emptyList()).asSequence().distinct()
            .filter { path -> path !in started && OTHER_PLACES.any(path::startsWith) && own.none { path.isIn(it) } }
            .map { Program(File(it).name, it) }
        return menu.map { Program(it.name, Programs.APP + it.id) } + others
    }

    fun entry(id: String): DesktopEntry? {
        if (entries.isEmpty()) list()
        return entries[id]
    }

    fun of(path: String): Program {
        if (path.startsWith(Programs.APP)) return Program(entry(path.removePrefix(Programs.APP))?.name?.ifEmpty { null } ?: path.removePrefix(Programs.APP), path)
        val real = runCatching { File(path).toPath().toRealPath().toString() }.getOrDefault(path)
        return Program(File(path).name.removeSuffix(".AppImage"), real)
    }

    private fun read(id: String, file: File): DesktopEntry? {
        val values = HashMap<String, String>()
        try {
            file.useLines { lines ->
                var inside = false
                for (line in lines) {
                    if (line.startsWith("[")) {
                        if (inside) break
                        inside = line.trim() == "[Desktop Entry]"
                    } else if (inside && '=' in line && !line.startsWith("#")) {
                        values[line.substringBefore('=').trim()] = line.substringAfter('=').trim()
                    }
                }
            }
        } catch (_: java.io.IOException) {
            return null
        }
        // An entry that hides itself takes the place of the one in the system.
        val hidden = values["Type"] != "Application" || values["NoDisplay"] == "true" || values["Hidden"] == "true" || values["Terminal"] == "true"
        val name = if (hidden) "" else languages.firstNotNullOfOrNull { values["Name[$it]"] } ?: values["Name"].orEmpty()
        return DesktopEntry(id, name, values["Exec"]?.let(::program), values["Icon"])
    }

    /** The file an entry really runs, when that can be told and is not shared by many programs. */
    private fun program(command: String): String? {
        val words = WORDS.findAll(command).map { it.groupValues[1].ifEmpty { it.groupValues[2] } }.toList()
        val first = words.dropWhile { it == "env" || ('=' in it && !it.startsWith("/")) }.firstOrNull() ?: return null
        val file = if (first.startsWith("/")) File(first) else PATH.map { File(it, first) }.firstOrNull { it.canExecute() } ?: return null
        val real = runCatching { file.toPath().toRealPath().toFile() }.getOrNull()?.takeIf { it.isFile && it.canRead() } ?: return null
        val isScript = runCatching { real.inputStream().use { it.readNBytes(2) } }.getOrNull().contentEquals("#!".toByteArray())
        return real.path.takeUnless { isScript || SHARED.matches(real.name) }
    }

    private fun String.isIn(place: File) = this == place.path || startsWith(place.path.trimEnd('/') + "/")

    companion object {
        private const val MAX_DEPTH = 4
        private val WORDS = Regex("\"([^\"]*)\"|(\\S+)")
        private val PATH = System.getenv("PATH").orEmpty().split(':').filter { it.startsWith("/") }
        private val SHARED = Regex("(electron|python|perl|java|bash|dash|zsh|sh|busybox|node|flatpak|snap|gjs|wine|wine64|ruby|kioclient|kde-open)[0-9.]*")

        /** Programs that were put in place by hand; those of the system without an entry are not for users. */
        private val OTHER_PLACES = listOf("/opt/", "/usr/local/", "${System.getProperty("user.home")}/")

        fun usualFolders(): List<File> {
            val home = System.getenv("XDG_DATA_HOME")?.takeIf { it.startsWith("/") } ?: "${System.getProperty("user.home")}/.local/share"
            val system = System.getenv("XDG_DATA_DIRS")?.ifEmpty { null } ?: "/usr/local/share:/usr/share"
            val packed = listOf("$home/flatpak/exports/share", "/var/lib/flatpak/exports/share", "/var/lib/snapd/desktop")
            return (listOf(home) + system.split(':') + packed).filter { it.startsWith("/") }.map { File(it.trimEnd('/'), "applications") }.distinct().filter { it.isDirectory }
        }

        fun languagesOf(locale: Locale) = listOf("${locale.language}_${locale.country}", locale.language)
    }
}
