package com.amyrax.desktop.system

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission

/** What every system does in its own way. The same words exist for Windows. */
internal object OwnSystem {
    val mac = OwnPackage.SUFFIX.startsWith("macos-")
    val NAME = if (mac) "macOS" else "Linux"

    private val bootClock = if (mac) 6 else 7 // Darwin CLOCK_MONOTONIC, Linux CLOCK_BOOTTIME
    private val time = ThreadLocal.withInitial { Memory(16) }

    /** Time since the start of the computer, with the time in which it slept. */
    fun sinceBootNanos(): Long {
        val now = time.get()
        if (LibC.clock_gettime(bootClock, now) != 0) return System.nanoTime()
        return now.getLong(0) * 1_000_000_000L + now.getLong(8)
    }

    fun sinceBootMs(): Long = sinceBootNanos() / 1_000_000L

    fun getenv(name: String): String? = LibC.getenv(name)?.getString(0, "UTF-8")

    /** For the engines inside this process. `null` takes the value away. */
    fun setenv(name: String, value: String?): Boolean =
        (if (value == null) LibC.unsetenv(name) else LibC.setenv(name, value, 1)) == 0

    /** A number that no other file on the disk has. */
    fun fileId(path: String): Long? = runCatching { Files.getAttribute(Path.of(path), "unix:ino") as Long }.getOrNull()

    fun chmod(path: String, mode: Int): Boolean = runCatching {
        val rights = PosixFilePermission.values().filterTo(HashSet()) { mode and (0x100 shr it.ordinal) != 0 }
        Files.setPosixFilePermissions(Path.of(path), rights)
    }.isSuccess

    /** The folder of the app can only be opened by its user, nothing more is needed. */
    fun seal(bytes: ByteArray): ByteArray = bytes

    fun unseal(bytes: ByteArray): ByteArray = bytes

    val maker: String? get() = if (mac) "Apple" else board("sys_vendor")
    val model: String? get() = if (mac) "Mac" else board("product_name")
    val release: String
        get() = if (mac) "macOS ${System.getProperty("os.version")}" else runCatching {
            File("/etc/os-release").readLines().first { it.startsWith("PRETTY_NAME=") }.substringAfter('=').trim('"')
        }.getOrNull() ?: "Linux ${System.getProperty("os.version")}"

    private fun board(name: String): String? =
        runCatching { File("/sys/class/dmi/id/$name").readText().trim().ifEmpty { null } }.getOrNull()
}

@Suppress("FunctionName", "SpellCheckingInspection")
internal object LibC {
    init {
        Native.register(LibC::class.java, "c")
    }

    @JvmStatic external fun clock_gettime(clock: Int, time: Pointer): Int
    @JvmStatic external fun getenv(name: String): Pointer?
    @JvmStatic external fun setenv(name: String, value: String, overwrite: Int): Int
    @JvmStatic external fun unsetenv(name: String): Int
    @JvmStatic external fun setsockopt(socket: Int, level: Int, option: Int, value: Pointer, size: Int): Int
    @JvmStatic external fun getuid(): Int
}
