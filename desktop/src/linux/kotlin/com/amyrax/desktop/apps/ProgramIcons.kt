package com.amyrax.desktop.apps

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.io.File
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Data
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.svg.SVGDOM
import org.jetbrains.skia.svg.SVGLength
import org.jetbrains.skia.svg.SVGLengthUnit

/** The icon of a program as the desktop shows it. */
internal object ProgramIcons {
    private const val SIZE = 64
    private const val LIMIT = 300
    private const val LARGEST = 4L * 1024 * 1024

    private val pictures = object : LinkedHashMap<String, ImageBitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, ImageBitmap>) = size > LIMIT
    }

    private val index by lazy { IconIndex(IconIndex.usualPlaces(), IconIndex.themes()) }

    fun load(path: String): ImageBitmap? {
        synchronized(pictures) { pictures[path] }?.let { return it }
        val icon = Programs.entry(path)?.icon ?: return null
        val file = (if (icon.startsWith("/")) File(icon) else index.find(icon))?.takeIf { it.isFile && it.length() < LARGEST } ?: return null
        val picture = runCatching { draw(file) }.getOrNull() ?: return null
        return synchronized(pictures) { pictures.getOrPut(path) { picture } }
    }

    internal fun draw(file: File): ImageBitmap {
        val bitmap = Bitmap().apply { allocN32Pixels(SIZE, SIZE) }
        val canvas = Canvas(bitmap)
        val bytes = file.readBytes()
        if (file.extension.lowercase() == "svg") {
            SVGDOM(Data.makeFromBytes(bytes)).use { drawing ->
                val root = checkNotNull(drawing.root)
                if (root.viewBox == null && root.width.unit != SVGLengthUnit.PERCENTAGE) root.viewBox = Rect.makeWH(root.width.value, root.height.value)
                root.width = SVGLength(100f, SVGLengthUnit.PERCENTAGE)
                root.height = SVGLength(100f, SVGLengthUnit.PERCENTAGE)
                drawing.setContainerSize(SIZE.toFloat(), SIZE.toFloat())
                drawing.render(canvas)
            }
        } else {
            val image = Image.makeFromEncoded(bytes)
            canvas.drawImageRect(
                image, Rect.makeWH(image.width.toFloat(), image.height.toFloat()), Rect.makeWH(SIZE.toFloat(), SIZE.toFloat()),
                FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), null, true,
            )
        }
        return Image.makeFromBitmap(bitmap).toComposeImageBitmap()
    }
}

/** Where the themes keep the icons of programs. Each folder is listed once, when it is first needed. */
internal class IconIndex(private val places: List<File>, private val themes: List<String>) {
    private val files: Map<String, File> by lazy {
        val found = HashMap<String, File>()
        // The theme of the user first, in each the sizes that fit best.
        for (theme in themes) for (place in places) {
            val root = File(place, theme)
            val sizes = root.listFiles().orEmpty().filter { it.isDirectory }.flatMap { first ->
                // "48x48/apps" as in most themes, "apps/48" as in Breeze.
                if (first.name == "apps") first.listFiles().orEmpty().filter { it.isDirectory } else listOf(File(first, "apps"))
            }
            sizes.filter { it.isDirectory }.sortedBy { distance(it.path.removePrefix(root.path)) }.forEach { folder -> add(found, folder) }
        }
        places.map { File(it.parentFile, "pixmaps") }.distinct().forEach { add(found, it) }
        found
    }

    private fun add(found: HashMap<String, File>, folder: File) {
        folder.listFiles().orEmpty().filter { it.extension.lowercase() in TYPES }.forEach { found.putIfAbsent(it.nameWithoutExtension, it) }
    }

    private fun distance(folder: String): Int {
        if ("symbolic" in folder) return 100_000
        if ("scalable" in folder) return 1
        val size = Regex("\\d+").find(folder)?.value?.toInt() ?: return 50_000
        val scale = if ("@" in folder) 5 else 0
        return scale + if (size >= WANTED) size - WANTED else (WANTED - size) * 20
    }

    fun find(name: String): File? {
        files[name]?.let { return it }
        // Some entries write the ending as well.
        return if (name.substringAfterLast('.', "") in TYPES) files[name.substringBeforeLast('.')] else null
    }

    companion object {
        private const val WANTED = 64
        private val TYPES = setOf("svg", "png")

        fun usualPlaces(): List<File> = (ProgramFinder.usualFolders().map { File(it.parentFile, "icons") } + File(System.getProperty("user.home"), ".icons"))
            .distinct().filter { it.isDirectory }

        /** The theme of KDE, then the ones every desktop falls back to. */
        fun themes(): List<String> {
            val settings = File(System.getenv("XDG_CONFIG_HOME")?.takeIf { it.startsWith("/") } ?: "${System.getProperty("user.home")}/.config", "kdeglobals")
            val own = runCatching {
                settings.readLines().dropWhile { it.trim() != "[Icons]" }.drop(1).takeWhile { !it.startsWith("[") }
                    .firstOrNull { it.startsWith("Theme=") }?.substringAfter('=')?.trim()
            }.getOrNull()
            return listOfNotNull(own, "hicolor", "breeze", "Papirus", "Adwaita").distinct()
        }
    }
}
