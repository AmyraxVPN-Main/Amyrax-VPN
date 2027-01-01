package android.system

import com.amyrax.desktop.system.OwnSystem
import java.io.File
import java.io.FileDescriptor
import java.net.Socket
import java.util.Collections
import java.util.WeakHashMap
import jdk.net.ExtendedSocketOptions

object OsConstants {
    @JvmField val AF_UNIX = 1
    @JvmField val AF_INET = 2
    @JvmField val AF_INET6 = 10
    @JvmField val SOCK_SEQPACKET = 5
    @JvmField val IPPROTO_IP = 0
    @JvmField val IPPROTO_TCP = 6
    @JvmField val IP_TTL = 2
    @JvmField val ENOENT = 2
    @JvmField val EIO = 5
    @JvmField val EBADF = 9
    @JvmField val EINVAL = 22
    @JvmField val ENOSYS = 38
    @JvmField val ENOPROTOOPT = 92
}

class ErrnoException(functionName: String, @JvmField val errno: Int) : Exception("$functionName failed: errno $errno")

class StructStat(@JvmField val st_ino: Long, @JvmField val st_size: Long)

object Os {
    // Linux numbers, as the shared code writes them.
    private const val TCP_KEEPIDLE = 4
    private const val TCP_KEEPINTVL = 5
    private const val TCP_KEEPCNT = 6

    private val sockets = Collections.synchronizedMap(WeakHashMap<FileDescriptor, Socket>())

    internal fun remember(descriptor: FileDescriptor, socket: Socket) {
        sockets[descriptor] = socket
    }

    @JvmStatic
    fun getenv(name: String): String? = OwnSystem.getenv(name)

    @JvmStatic
    fun setenv(name: String, value: String, overwrite: Boolean) {
        if (name.isEmpty() || '=' in name) throw ErrnoException("setenv", OsConstants.EINVAL)
        if (!overwrite && getenv(name) != null) return
        if (!OwnSystem.setenv(name, value)) throw ErrnoException("setenv", OsConstants.EIO)
    }

    @JvmStatic
    fun unsetenv(name: String) {
        if (!OwnSystem.setenv(name, null)) throw ErrnoException("unsetenv", OsConstants.EIO)
    }

    @JvmStatic
    fun setsockoptInt(descriptor: FileDescriptor, level: Int, option: Int, value: Int) {
        val socket = sockets[descriptor] ?: throw ErrnoException("setsockopt", OsConstants.EBADF)
        val known = when (option.takeIf { level == OsConstants.IPPROTO_TCP }) {
            TCP_KEEPIDLE -> ExtendedSocketOptions.TCP_KEEPIDLE
            TCP_KEEPINTVL -> ExtendedSocketOptions.TCP_KEEPINTERVAL
            TCP_KEEPCNT -> ExtendedSocketOptions.TCP_KEEPCOUNT
            else -> null
        }
        if (known == null || known !in socket.supportedOptions()) {
            throw ErrnoException("setsockopt", OsConstants.ENOPROTOOPT)
        }
        socket.setOption(known, value)
    }

    @JvmStatic
    fun stat(path: String): StructStat {
        val file = File(path)
        if (!file.exists()) throw ErrnoException("stat", OsConstants.ENOENT)
        return StructStat(OwnSystem.fileId(path) ?: throw ErrnoException("stat", OsConstants.EIO), file.length())
    }

    @JvmStatic
    fun chmod(path: String, mode: Int) {
        if (!OwnSystem.chmod(path, mode)) throw ErrnoException("chmod", OsConstants.ENOSYS)
    }

    @JvmStatic
    fun socketpair(domain: Int, type: Int, protocol: Int, a: FileDescriptor, b: FileDescriptor): Unit =
        throw ErrnoException("socketpair", OsConstants.ENOSYS)

    @JvmStatic
    fun close(descriptor: FileDescriptor): Unit = throw ErrnoException("close", OsConstants.EBADF)
}
