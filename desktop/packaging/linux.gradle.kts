import java.io.ByteArrayOutputStream
import java.security.MessageDigest

val programName = "AmyraxVPN"
val here = file("${extra["amyraxPackaging"]}")
val versionName = "${extra["amyraxVersionName"]}"
val out = layout.buildDirectory.dir("linux")
val appFolder = out.map { it.dir(programName) }

@Suppress("UNCHECKED_CAST")
val keepUsedIcons = extra["amyraxKeepUsedIcons"] as (File) -> Unit

fun runTool(what: String, vararg command: String): String {
    val output = ByteArrayOutputStream()
    val result = exec {
        commandLine(*command)
        standardOutput = output
        errorOutput = output
        isIgnoreExitValue = true
    }
    val text = output.toString(Charsets.UTF_8)
    if (result.exitValue != 0) throw GradleException("$what failed (${result.exitValue}):\n${text.takeLast(4000)}")
    return text
}

fun isProgram(file: File) = file.isFile && file.inputStream().use { it.readNBytes(4) }.contentEquals(byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte()))

/** Every library a program asks for is in the package or belongs to every desktop system. */
fun checkLibraries(folder: File) {
    val everywhere = Regex(
        "ld-linux-x86-64\\.so\\.2|lib(c|m|dl|rt|pthread|resolv|util|nsl|gcc_s|stdc\\+\\+|z)\\.so.*|libX[A-Za-z0-9]+\\.so.*|libxcb.*|" +
            "lib(GL|EGL|asound|freetype|fontconfig|dbus-1|cups)\\.so.*",
    )
    val programs = folder.walk().filter(::isProgram).toList()
    val shipped = programs.map { it.name }.toSet()
    val oldest = mutableMapOf<String, String>()
    val problems = mutableListOf<String>()
    for (program in programs) {
        val name = program.relativeTo(folder).path
        val about = runTool("Reading $name", "objdump", "-p", program.path)
        Regex("NEEDED\\s+(\\S+)").findAll(about).map { it.groupValues[1] }.filter { it !in shipped && !everywhere.matches(it) }.forEach { problems += "$name needs $it" }
        Regex("GLIBC_2\\.(\\d+)").findAll(about).maxOfOrNull { it.groupValues[1].toInt() }?.let { oldest[name] = "2.$it" }
    }
    check(programs.size > 20) { "Only ${programs.size} programs found in $folder" }
    if (problems.isNotEmpty()) throw GradleException("The package would not run on every computer:\n" + problems.joinToString("\n"))
    val newest = oldest.entries.sortedByDescending { it.value.substringAfter('.').toInt() }.take(5)
    logger.lifecycle("C library asked for: " + newest.joinToString { "${it.key} ${it.value}" })
}

val linuxAppFolder = tasks.register("linuxAppFolder") {
    description = "The program folder of the Linux package."
    dependsOn("createDistributable")
    val source = layout.buildDirectory.dir("compose/binaries/main/app/$programName")
    val native = here.resolve("../native").normalize()
    val changed = listOf("psiphon", "xray", "byedpi", "underlay")
    inputs.dir(source)
    inputs.dir(here.resolve("linux"))
    inputs.dir(here.resolve("licenses"))
    inputs.file(here.resolve("icons/app.png"))
    changed.forEach { inputs.files(fileTree(native.resolve(it))) }
    inputs.files(native.resolve("build-linux.sh"), native.resolve("build-common.sh"))
    outputs.dir(appFolder)
    doLast {
        val folder = appFolder.get().asFile
        delete(folder)
        copy {
            from(source) { exclude("lib/app/resources/*.sha256", "lib/app/.jpackage.xml", "lib/$programName.png") }
            // Only on Windows.
            from(here.resolve("licenses")) { into("licenses"); exclude("*.ps1", "Wintun.txt", "MinGW-w64.txt", "OpenVPN-*.txt") }
            from(here.resolve("../../third_party").normalize()) {
                include("estedad-OFL.txt", "plus-jakarta-sans-OFL.txt")
                rename("estedad", "Estedad"); rename("plus-jakarta-sans", "Plus-Jakarta-Sans")
                into("licenses")
            }
            from(listOf(native.resolve("build-linux.sh"), native.resolve("build-common.sh"))) { into("licenses/changed-engines") }
            changed.forEach { name ->
                from(native.resolve(name)) { include("*.patch", "*.go", "*.c", "*.h", "*.sh"); into("licenses/changed-engines/$name") }
            }
            from(here.resolve("linux"))
            from(here.resolve("icons/app.png")) { rename { "com.amyrax.vpn.png" } }
            into(folder)
        }
        val app = folder.resolve("lib/app")
        val jna = app.listFiles().orEmpty().single { it.name.matches(Regex("jna-\\d.*\\.jar")) }
        copy {
            from(zipTree(jna)) { include("com/sun/jna/linux-x86-64/libjnidispatch.so"); eachFile { path = name }; includeEmptyDirs = false }
            into(app)
        }
        app.resolve("$programName.cfg").apply { setWritable(true) }.appendText(
            "java-options=-Djava.library.path=\$APPDIR/resources\n" +
                "java-options=-Djna.boot.library.path=\$APPDIR\njava-options=-Djna.nounpack=true\n",
        )
        keepUsedIcons(app)
        val runtime = folder.resolve("lib/runtime")
        // The package has no java program, so one is lent for a moment to write the archive that makes the start quick.
        val java = File(System.getProperty("java.home"), "bin/java").copyTo(runtime.resolve("bin/java"), overwrite = true).apply { setExecutable(true) }
        runTool("The Java class archive", java.path, "-Xshare:dump")
        check(runtime.resolve("bin").deleteRecursively())
        folder.walk().filter { isProgram(it) || it.extension == "sh" }.forEach { it.setExecutable(true, false) }
        folder.walk().forEach { it.setReadable(true, false); it.setWritable(true, true) }
        folder.resolve("version").writeText("$versionName\n")
        checkLibraries(folder)
    }
}

val packageLinux = tasks.register<Tar>("packageLinux") {
    description = "The file for the release."
    dependsOn(linuxAppFolder)
    compression = Compression.GZIP
    archiveFileName.set("$programName-$versionName-linux-x64.tar.gz")
    destinationDirectory.set(out)
    isReproducibleFileOrder = true
    isPreserveFileTimestamps = false
    from(appFolder) { into(programName) }
    doLast {
        val file = archiveFile.get().asFile
        val hash = file.inputStream().use { input ->
            val digest = MessageDigest.getInstance("SHA-256")
            val part = ByteArray(1 shl 16)
            while (true) input.read(part).takeIf { it > 0 }?.let { digest.update(part, 0, it) } ?: break
            digest.digest().joinToString("") { "%02x".format(it) }
        }
        logger.lifecycle("${file.name}: ${file.length() / 1_000_000} MB, sha256 $hash")
    }
}
