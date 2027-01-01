package com.amyrax.desktop.system

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.Crypt32Util
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.WinBase
import com.sun.jna.platform.win32.WinDef.DWORD
import com.sun.jna.platform.win32.WinError
import com.sun.jna.platform.win32.WinNT
import com.sun.jna.platform.win32.WinReg
import com.sun.jna.win32.StdCallLibrary

/** What every system does in its own way. The same words exist for Linux. */
internal object OwnSystem {
    const val NAME = "Windows"

    private interface Clock : StdCallLibrary {
        fun GetTickCount64(): Long
    }

    private val clock by lazy { Native.load("kernel32", Clock::class.java) }
    private val base by lazy { clock.GetTickCount64() * 1_000_000L - System.nanoTime() }

    /** Time since the start of the PC, with the time in which it slept. */
    fun sinceBootMs(): Long = clock.GetTickCount64()

    fun sinceBootNanos(): Long = base + System.nanoTime()

    fun getenv(name: String): String? {
        val size = Kernel32.INSTANCE.GetEnvironmentVariable(name, null, 0)
        if (size == 0) return if (Kernel32.INSTANCE.GetLastError() == WinError.ERROR_ENVVAR_NOT_FOUND) null else ""
        val buffer = CharArray(size)
        return String(buffer, 0, Kernel32.INSTANCE.GetEnvironmentVariable(name, buffer, size))
    }

    /** For the engines inside this process. `null` takes the value away. */
    fun setenv(name: String, value: String?): Boolean =
        Kernel32.INSTANCE.SetEnvironmentVariable(name, value) ||
            value == null && Kernel32.INSTANCE.GetLastError() == WinError.ERROR_ENVVAR_NOT_FOUND

    /** A number that no other file on the disk has. */
    fun fileId(path: String): Long? {
        val handle = Kernel32.INSTANCE.CreateFile(
            path, 0,
            WinNT.FILE_SHARE_READ or WinNT.FILE_SHARE_WRITE or WinNT.FILE_SHARE_DELETE,
            null, WinNT.OPEN_EXISTING, WinNT.FILE_FLAG_BACKUP_SEMANTICS, null,
        )
        if (handle == WinBase.INVALID_HANDLE_VALUE) return null
        try {
            val info = Memory(24)
            return if (Kernel32.INSTANCE.GetFileInformationByHandleEx(handle, FILE_ID_INFO, info, DWORD(24))) info.getLong(8) else null
        } finally {
            Kernel32.INSTANCE.CloseHandle(handle)
        }
    }

    fun chmod(path: String, mode: Int): Boolean = false

    /** Only this user of this PC can open it again. */
    fun seal(bytes: ByteArray): ByteArray = Crypt32Util.cryptProtectData(bytes)

    fun unseal(bytes: ByteArray): ByteArray = Crypt32Util.cryptUnprotectData(bytes)

    val maker: String? get() = registry(BIOS, "SystemManufacturer")
    val model: String? get() = registry(BIOS, "SystemProductName")
    val release: String
        get() = "${System.getProperty("os.name")} ${registry("SOFTWARE\\Microsoft\\Windows NT\\CurrentVersion", "CurrentBuildNumber").orEmpty()}".trim()

    private fun registry(path: String, name: String): String? = runCatching {
        Advapi32Util.registryGetStringValue(WinReg.HKEY_LOCAL_MACHINE, path, name).trim().ifEmpty { null }
    }.getOrNull()

    private const val BIOS = "HARDWARE\\DESCRIPTION\\System\\BIOS"
    private const val FILE_ID_INFO = 18
}
