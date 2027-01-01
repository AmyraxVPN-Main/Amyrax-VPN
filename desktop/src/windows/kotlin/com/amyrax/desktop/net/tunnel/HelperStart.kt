package com.amyrax.desktop.net.tunnel

import com.sun.jna.Native
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.Ole32
import com.sun.jna.platform.win32.Shell32
import com.sun.jna.platform.win32.ShellAPI.SHELLEXECUTEINFO
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinNT.HANDLE
import com.sun.jna.ptr.IntByReference
import java.io.File
import java.io.IOException
import java.security.SecureRandom

internal object HelperLauncher {
    fun needed(program: File): List<File> = listOf(program, File(program.absoluteFile.parentFile, "wintun.dll"))

    fun start(program: File, deadline: Long, log: (String) -> Unit): StartOutcome {
        val name = "amyrax-tunnel-" + ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val pipe = try {
            PipeServer(name)
        } catch (error: IOException) {
            log(error.message.orEmpty())
            return StartOutcome.Refused(TunnelProblem.FAILED)
        }
        val process = when (val answer = ShellStart()(program, "run ${ProcessHandle.current().pid()} $name")) {
            is ShellAnswer.Started -> answer.process
            is ShellAnswer.Refused -> {
                pipe.close()
                log("Windows did not start the helper: ${answer.code}")
                return StartOutcome.Refused(answer.problem)
            }
        }
        val problem = connect(pipe, process, deadline, log) ?: return StartOutcome.Started(pipe, process)
        pipe.close()
        process.close()
        return StartOutcome.Refused(problem)
    }

    private fun connect(pipe: PipeServer, process: HelperProcess, deadline: Long, log: (String) -> Unit): TunnelProblem? {
        while (System.nanoTime() < deadline) {
            if (pipe.accept(STEP_MS)) {
                if (pipe.clientProcessId() == process.pid) return null
                log("a stranger came to the pipe")
                pipe.reject()
            }
            process.exitCode()?.let { code ->
                log("helper ended at once with code $code")
                return when (code) {
                    NOT_ADMINISTRATOR -> TunnelProblem.NO_ADMIN
                    NO_WAY_TO_APP, NO_WAY_TO_PIPE -> TunnelProblem.FAILED
                    else -> TunnelProblem.BLOCKED
                }
            }
        }
        log("helper did not connect")
        return TunnelProblem.FAILED
    }

    private const val STEP_MS = 50
    private const val NO_WAY_TO_APP = 3
    private const val NO_WAY_TO_PIPE = 4
    private const val NOT_ADMINISTRATOR = 5
}

private sealed interface ShellAnswer {
    class Started(val process: HelperProcess) : ShellAnswer
    class Refused(val problem: TunnelProblem, val code: Int) : ShellAnswer
}

private class ShellStart(private val verb: String = "runas") {
    operator fun invoke(program: File, arguments: String): ShellAnswer {
        val com = Ole32.INSTANCE.CoInitializeEx(null, COINIT_APARTMENTTHREADED or COINIT_DISABLE_OLE1DDE)
        try {
            val info = SHELLEXECUTEINFO().apply {
                cbSize = size()
                fMask = SEE_MASK_NOCLOSEPROCESS or SEE_MASK_NOASYNC or SEE_MASK_FLAG_NO_UI
                lpVerb = verb
                lpFile = program.absolutePath
                lpParameters = arguments
                lpDirectory = program.absoluteFile.parent
                nShow = SW_HIDE
                hwnd = User32.INSTANCE.GetForegroundWindow()?.takeIf { window ->
                    val owner = IntByReference()
                    User32.INSTANCE.GetWindowThreadProcessId(window, owner)
                    owner.value.toLong() == ProcessHandle.current().pid()
                }
            }
            if (!Shell32.INSTANCE.ShellExecuteEx(info)) {
                val code = Native.getLastError()
                return ShellAnswer.Refused(problemOf(code), code)
            }
            val handle = info.hProcess ?: return ShellAnswer.Refused(TunnelProblem.FAILED, 0)
            return ShellAnswer.Started(ShellProcess(handle))
        } finally {
            if (com.toInt() >= 0) Ole32.INSTANCE.CoUninitialize()
        }
    }

    private class ShellProcess(private val handle: HANDLE) : HelperProcess {
        override val pid = Integer.toUnsignedLong(Kernel32.INSTANCE.GetProcessId(handle))
        private var closed = false

        @Synchronized
        override fun exitCode(): Int? {
            if (closed) return -1
            if (Kernel32.INSTANCE.WaitForSingleObject(handle, 0) == WAIT_TIMEOUT) return null
            val code = IntByReference()
            return if (Kernel32.INSTANCE.GetExitCodeProcess(handle, code)) code.value else -1
        }

        @Synchronized
        override fun close() {
            if (closed) return
            closed = true
            Kernel32.INSTANCE.CloseHandle(handle)
        }
    }

    internal companion object {
        fun problemOf(code: Int): TunnelProblem = when (code) {
            1223 -> TunnelProblem.DENIED
            // The file or its folder is not there.
            2, 3 -> TunnelProblem.MISSING
            5, 740 -> TunnelProblem.NO_ADMIN
            225, 226, 1260, 4551, 577 -> TunnelProblem.BLOCKED
            else -> TunnelProblem.FAILED
        }

        private const val SEE_MASK_NOCLOSEPROCESS = 0x40
        private const val SEE_MASK_NOASYNC = 0x100
        private const val SEE_MASK_FLAG_NO_UI = 0x400
        private const val COINIT_APARTMENTTHREADED = 2
        private const val COINIT_DISABLE_OLE1DDE = 4
        private const val SW_HIDE = 0
        private const val WAIT_TIMEOUT = 0x102
    }
}
