val output = layout.buildDirectory.dir("macos")
val icon = output.map { it.file("AmyraxVPN.icns") }
val sourceIcon = file("../icon.png")
val nativeFolder = file(extra["amyraxRuntime"] as String)
val app = layout.buildDirectory.dir("compose/binaries/main/app/AmyraxVPN.app")

@Suppress("UNCHECKED_CAST")
val keepUsedIcons = extra["amyraxKeepUsedIcons"] as (File) -> Unit

val macIcon = tasks.register("macIcon") {
    inputs.file(sourceIcon)
    outputs.file(icon)
    doLast {
        val icons = output.get().dir("AmyraxVPN.iconset").asFile.apply { mkdirs() }
        for (size in listOf(16, 32, 128, 256, 512)) {
            for (scale in 1..2) {
                val name = "icon_${size}x$size" + (if (scale == 2) "@2x" else "") + ".png"
                exec { commandLine("sips", "-Z", size * scale, sourceIcon, "--out", icons.resolve(name)) }
            }
        }
        exec { commandLine("iconutil", "-c", "icns", icons, "-o", icon.get().asFile) }
    }
}

tasks.matching { it.name == "createDistributable" }.configureEach {
    dependsOn(macIcon)
    inputs.dir(nativeFolder)
    inputs.dir("packaging/licenses")
    inputs.dir("packaging/macos")
    inputs.files("native/build-common.sh", "native/build-macos.sh", "native/psiphon", "native/underlay")
    doLast {
        val bundle = app.get().asFile
        val folder = bundle.resolve("Contents/app")
        val resources = folder.resolve("resources")
        check(resources.resolve("amyrax-proxy").isFile) { "Run desktop/native/build-macos.sh first" }
        resources.listFiles().orEmpty().filter { it.name.startsWith("amyrax-") }.forEach { check(it.setExecutable(true, false)) }
        keepUsedIcons(folder)
        exec { commandLine("/usr/libexec/PlistBuddy", "-c", "Set :LSMinimumSystemVersion 13.0", bundle.resolve("Contents/Info.plist")) }
        folder.resolve("AmyraxVPN.cfg").apply { setWritable(true) }.appendText("\njava-options=-Djava.library.path=\$APPDIR/resources\n")
        copy {
            from("packaging/licenses") { exclude("*.ps1", "Wintun.txt", "MinGW-w64.txt", "OpenVPN-*.txt") }
            from("packaging/macos/THIRD_PARTY_NOTICES.md")
            from(listOf("../third_party/estedad-OFL.txt", "../third_party/plus-jakarta-sans-OFL.txt")) {
                rename("estedad", "Estedad")
                rename("plus-jakarta-sans", "Plus-Jakarta-Sans")
            }
            from("native") {
                include("build-common.sh", "build-macos.sh", "psiphon/*.go", "underlay/*.go", "macos/proxy.swift")
                into("changed-engines")
            }
            into(bundle.resolve("Contents/Resources/licenses"))
        }
        exec { commandLine(resources.resolve("amyrax-tor"), "--version") }
        exec { commandLine(resources.resolve("amyrax-proxy"), "--self-test") }
        exec { commandLine("codesign", "--force", "--deep", "--sign", "-", bundle) }
        exec { commandLine("codesign", "--verify", "--deep", "--strict", bundle) }
    }
}

val versionName = extra["amyraxVersionName"]
tasks.register("packageMac") {
    dependsOn("createDistributable")
    val archive = output.map { it.file("AmyraxVPN-$versionName-${nativeFolder.name}.zip") }
    inputs.dir(app)
    outputs.file(archive)
    doLast {
        exec { commandLine("ditto", "-c", "-k", "--keepParent", app.get().asFile, archive.get().asFile) }
    }
}
