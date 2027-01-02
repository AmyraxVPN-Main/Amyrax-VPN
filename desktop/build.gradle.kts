import java.util.TreeMap
import java.util.TreeSet

plugins {
    kotlin("jvm") version "2.0.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
    id("org.jetbrains.compose") version "1.7.3"
}

val madeFor = providers.gradleProperty("amyraxTarget").orNull ?: when {
    System.getProperty("os.name").startsWith("Windows") -> "windows"
    System.getProperty("os.name").startsWith("Mac") -> "macos"
    else -> "linux"
}
check(madeFor in listOf("windows", "linux", "macos")) { "amyraxTarget is windows, linux or macos" }
val architecture = if (madeFor == "macos" && System.getProperty("os.arch") == "aarch64") "arm64" else "x64"
val runtimeFolder = file("runtime/$madeFor-$architecture")

val app = file("../app")
val androidBuild = app.resolve("build.gradle.kts").readText()
val appVersionCode = Regex("""versionCode = (\d+)""").find(androidBuild)!!.groupValues[1]
val appVersionName = Regex("""versionName = "([^"]+)"""").find(androidBuild)!!.groupValues[1]
version = appVersionName

providers.gradleProperty("amyraxBuildDir").orNull?.let { layout.buildDirectory.set(file(it)) }

val sharedSources = app.resolve("src/main/java")

val androidOnly = listOf(
    "com/amyrax/app/platform/**",
    "com/amyrax/app/widget/**",
    "com/amyrax/app/AmyraxApplication.kt",
    "com/amyrax/app/location/GpsSpoofRuntime.kt",
    "com/amyrax/app/settings/TunBackend.kt",
    "com/amyrax/app/update/AppUpdateManager.kt",
    "com/amyrax/app/ui/MainActivity.kt",
    "com/amyrax/app/ui/GlassPlatform.kt",
    "com/amyrax/app/ui/AppBypassScreen.kt",
    "com/amyrax/app/vpn/BootConnectReceiver.kt",
    "com/amyrax/app/vpn/TunPacketFilter.kt",
    "com/amyrax/app/vpn/VpnNotificationContent.kt",
    "com/amyrax/app/vpn/AmyraxQuickSettingsTileService.kt",
    "com/amyrax/app/engine/direct/GateProcess.kt",
    "com/amyrax/app/engine/tor/HevSocks5Tunnel.java",
    "org/torproject/**",
)

val androidOnlyTests = listOf(
    "com/amyrax/app/platform/TorPlatformTest.kt",
    "com/amyrax/app/platform/LocalPortChoiceTest.kt",
)

val generated = layout.buildDirectory.dir("generated/amyrax")

val generateAppIds = tasks.register("generateAppIds") {
    val res = app.resolve("src/main/res")
    val out = generated.map { it.dir("java") }
    val index = generated.map { it.dir("res") }
    inputs.dir(res)
    inputs.property("version", "$appVersionName/$appVersionCode")
    outputs.dir(out)
    outputs.dir(index)
    doLast {
        // Type, name, and the files below res/ that hold it.
        val names = TreeMap<String, TreeMap<String, TreeSet<String>>>()
        fun add(type: String, name: String, file: File) =
            names.getOrPut(type) { TreeMap() }.getOrPut(name.replace('.', '_')) { TreeSet() }
                .add("${file.parentFile.name}/${file.name}")
        res.listFiles().orEmpty().filter { it.isDirectory }.forEach { dir ->
            val type = dir.name.substringBefore('-')
            dir.listFiles().orEmpty().forEach { file ->
                if (type == "values") {
                    Regex("""<(string|color|dimen|bool|integer|style)\s+name="([^"]+)"""")
                        .findAll(file.readText()).forEach { add(it.groupValues[1], it.groupValues[2], file) }
                } else {
                    add(type, file.name.substringBefore('.'), file)
                    Regex("""@\+id/(\w+)""").findAll(if (file.extension == "xml") file.readText() else "")
                        .forEach { add("id", it.groupValues[1], file) }
                }
            }
        }
        val root = out.get().asFile.resolve("com/amyrax/app").apply { mkdirs() }
        index.get().asFile.apply { mkdirs() }.resolve("index.txt").writeText(
            names.entries.flatMapIndexed { typeIndex, (type, entries) ->
                entries.entries.mapIndexed { index, (name, files) ->
                    "${0x7f000000 + ((typeIndex + 1) shl 16) + index} $type $name ${files.joinToString("|")}"
                }
            }.joinToString("\n", postfix = "\n"),
        )
        root.resolve("R.java").writeText(
            buildString {
                appendLine("package com.amyrax.app;")
                appendLine("/** Same resource names as the Android app, generated from app/src/main/res. */")
                appendLine("public final class R {")
                names.entries.forEachIndexed { typeIndex, (type, entries) ->
                    appendLine("    public static final class $type {")
                    entries.keys.forEachIndexed { index, name ->
                        appendLine("        public static final int $name = 0x7f%02x%04x;".format(typeIndex + 1, index))
                    }
                    appendLine("    }")
                }
                appendLine("}")
            },
        )
        root.resolve("BuildConfig.java").writeText(
            """
            package com.amyrax.app;
            public final class BuildConfig {
                public static final boolean DEBUG = false;
                public static final String APPLICATION_ID = "com.amyrax.vpn";
                public static final String BUILD_TYPE = "release";
                public static final int VERSION_CODE = $appVersionCode;
                public static final String VERSION_NAME = "$appVersionName";
                public static final boolean OPENRUNG_TEST = false;
                public static final boolean TV_MODE = false;
                public static final boolean GPS_MOCK_TEST = false;
            }
            """.trimIndent() + "\n",
        )
    }
}

kotlin {
    jvmToolchain(17)
    sourceSets.named("main") {
        kotlin.srcDir(sharedSources)
        kotlin.srcDir("src/compat/kotlin")
        kotlin.srcDir("src/$madeFor/kotlin")
        if (madeFor != "windows") kotlin.srcDir("src/unix/kotlin")
        val phoneFiles = org.gradle.api.tasks.util.PatternSet().include(androidOnly).asSpec
        kotlin.exclude { !it.isDirectory && it.file.startsWith(sharedSources) && phoneFiles.isSatisfiedBy(it) }
    }
    sourceSets.named("test") {
        val sharedTests = app.resolve("src/test/java")
        kotlin.srcDir(sharedTests)
        kotlin.srcDir("src/$madeFor/test")
        if (madeFor != "windows") kotlin.srcDir("src/unix/test")
        val phoneTests = org.gradle.api.tasks.util.PatternSet().include(androidOnlyTests).asSpec
        kotlin.exclude { !it.isDirectory && it.file.startsWith(sharedTests) && phoneTests.isSatisfiedBy(it) }
    }
}

tasks.named<ProcessResources>("processResources") {
    dependsOn(generateAppIds)
    from(app.resolve("src/main/res")) { into("android-res") }
    from(generated.map { it.file("res/index.txt") }) { into("android-res") }
    from(app.resolve("src/main/assets")) { into("android-assets") }
    from(zipTree(app.resolve("libs/libv2ray-native-tun.aar")).matching { include("assets/*.dat") }) {
        eachFile { path = "android-assets/$name" }
        includeEmptyDirs = false
    }
}

val prepareTestFolder = tasks.register<Copy>("prepareTestFolder") {
    from(app.resolve("src/main/assets")) { into("src/main/assets") }
    into(layout.buildDirectory.dir("test-folder"))
}

tasks.named<Test>("test") {
    dependsOn(prepareTestFolder)
    maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 10)
    exclude("**/LanShareServerTest*", "**/PowStartupDownloadProbeTest*")
    if (System.getProperty("amyrax.quickTests") == "true") exclude("ui/**")
    workingDir(prepareTestFolder.map { it.destinationDir })
    systemProperty("http.keepAlive", "false")
    // XrayTestBed looks for these from the project folder.
    val runtime = System.getProperty("amyrax.runtime") ?: runtimeFolder.path
    systemProperty("amyrax.runtime", runtime)
    if (madeFor == "macos") systemProperty("java.library.path", runtime)
    systemProperty("amyrax.aar", System.getProperty("amyrax.aar") ?: app.resolve("libs/libv2ray-native-tun.aar").path)
    // ui.ScreensTest writes its pictures here.
    for (name in listOf("screens.out", "screens.only")) System.getProperty(name)?.let { systemProperty(name, it) }
}

sourceSets.named("main") {
    java.srcDir(generateAppIds.map { generated.get().dir("java") })
    java.srcDir("src/compat/java")
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose:2.8.4")
    implementation("org.jetbrains.androidx.lifecycle:lifecycle-viewmodel:2.8.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
    implementation("org.bouncycastle:bcpkix-jdk18on:1.78.1")
    implementation("com.google.zxing:core:3.5.3")
    implementation("net.java.dev.jna:jna-platform:5.15.0")

    testImplementation("junit:junit:4.13.2")
}

compose.desktop.application {
    mainClass = "com.amyrax.desktop.MainKt"
    if (madeFor == "windows") jvmArgs("-Dsun.java2d.d3d=false")
    jvmArgs(
        "-Dhttp.keepAlive=false", "-Dfile.encoding=UTF-8", "-Dsun.stdout.encoding=UTF-8", "-Dsun.stderr.encoding=UTF-8",
        "-Xms32m", "-Xmx512m", "-XX:+UseSerialGC", "-Xshare:auto",
        "-XX:MinHeapFreeRatio=10", "-XX:MaxHeapFreeRatio=20",
    )
    // Gives memory the drawing has freed back to the system: about 70 MB less while the window is open.
    if (madeFor == "linux") jvmArgs("-XX:TrimNativeHeapInterval=4000")
    if (madeFor == "macos") jvmArgs("-Dapple.awt.application.name=Amyrax VPN")
    nativeDistributions {
        packageName = "AmyraxVPN"
        packageVersion = appVersionName.split('.').let { "${it[0]}.${it[1]}.$appVersionCode" }
        vendor = "Amyrax VPN"
        description = "Amyrax VPN Client"
        copyright = "AGPL-3.0, see the licenses folder"
        appResourcesRootDir.set(file("runtime"))
        modules(
            "java.logging", "java.management", "java.prefs", "java.xml", "jdk.accessibility", "jdk.crypto.ec",
            "jdk.localedata", "jdk.management", "jdk.net", "jdk.unsupported",
        )
        windows { iconFile.set(file("packaging/icons/app.ico")) }
        linux { iconFile.set(file("packaging/icons/app.png")) }
        macOS {
            bundleID = "com.amyrax.vpn"
            iconFile.set(layout.buildDirectory.file("macos/AmyraxVPN.icns"))
        }
    }
}

tasks.withType<org.jetbrains.compose.desktop.application.tasks.AbstractJLinkTask>().configureEach {
    freeArgs.addAll("--include-locales", "fa,en")
}

tasks.withType<JavaExec>().configureEach {
    jvmArgs("-Damyrax.systemProxy=off")
    systemProperty("java.library.path", runtimeFolder.path)
}
tasks.withType<org.jetbrains.compose.desktop.application.tasks.AbstractRunDistributableTask>().configureEach {
    doFirst { throw GradleException("It would change the network of this computer. Use the task \"run\".") }
}

tasks.register<JavaExec>("live") {
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.amyrax.desktop.live.LiveEnginesKt")
    jvmArgs("-Dhttp.keepAlive=false", "-Dfile.encoding=UTF-8", "-Dsun.stdout.encoding=UTF-8")
    systemProperty("amyrax.runtime", runtimeFolder.path)
    systemProperty("amyrax.dataDir", System.getProperty("amyrax.dataDir") ?: layout.buildDirectory.dir("live").get().asFile.path)
}

extra["amyraxVersionName"] = appVersionName
extra["amyraxVersionCode"] = appVersionCode
extra["amyraxRuntime"] = runtimeFolder.path
extra["amyraxPackaging"] = file("packaging").path
apply(from = "packaging/common.gradle.kts")
apply(from = "packaging/$madeFor.gradle.kts")
