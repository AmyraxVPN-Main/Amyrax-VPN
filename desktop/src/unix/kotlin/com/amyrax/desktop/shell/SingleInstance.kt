package com.amyrax.desktop.shell

import java.io.File
import java.io.IOException
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import kotlin.concurrent.thread

/** One copy for each data folder. A second one asks the first to show its window and ends. */
internal class SingleInstance private constructor(
    private val file: FileChannel,
    private val lock: FileLock,
    private val door: ServerSocketChannel?,
    private val address: Path,
) : AutoCloseable {
    @Synchronized
    override fun close() {
        if (!lock.isValid) return
        runCatching { door?.close() }
        runCatching { Files.deleteIfExists(address) }
        runCatching { lock.release() }
        runCatching { file.close() }
    }

    companion object {
        private const val WAIT_MS = 25_000
        private const val STEP_MS = 100L
        private const val SHOWN = '+'.code.toByte()

        fun acquire(dataDir: File, waitMs: Int = WAIT_MS, onShow: () -> Boolean): SingleInstance? {
            val created = dataDir.mkdirs()
            if (created) com.amyrax.desktop.system.OwnSystem.chmod(dataDir.path, 0x1C0)
            val file = try {
                FileChannel.open(File(dataDir, "app.lock").toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
            } catch (error: IOException) {
                // The folder cannot be written to; the start tells the user why.
                throw com.amyrax.desktop.runtime.DataFolderException(dataDir).apply { initCause(error) }
            }
            val address = addressFor(dataDir)
            val end = System.nanoTime() + waitMs * 1_000_000L
            while (true) {
                file.tryLock()?.let { return own(file, it, address, onShow) }
                // The other copy may be on its way out, then its place becomes free.
                if (asked(address) || System.nanoTime() > end) {
                    file.close()
                    return null
                }
                Thread.sleep(STEP_MS)
            }
        }

        private fun own(file: FileChannel, lock: FileLock, address: Path, onShow: () -> Boolean): SingleInstance {
            val door = runCatching {
                Files.createDirectories(address.parent)
                Files.deleteIfExists(address)
                ServerSocketChannel.open(StandardProtocolFamily.UNIX).also { it.bind(UnixDomainSocketAddress.of(address)) }
            }.getOrNull()
            door?.let { listener ->
                thread(name = "single-instance", isDaemon = true) {
                    while (listener.isOpen) {
                        runCatching { listener.accept().use { if (onShow()) it.write(ByteBuffer.wrap(byteArrayOf(SHOWN))) } }
                    }
                }
            }
            return SingleInstance(file, lock, door, address)
        }

        private fun asked(address: Path): Boolean = runCatching {
            SocketChannel.open(UnixDomainSocketAddress.of(address)).use { channel ->
                val answer = ByteBuffer.allocate(1)
                channel.read(answer) == 1 && answer.get(0) == SHOWN
            }
        }.getOrDefault(false)

        /** Paths of sockets must be short, so it does not lie in the data folder. */
        internal fun addressFor(dataDir: File): Path {
            val path = runCatching { dataDir.canonicalPath }.getOrElse { dataDir.absolutePath }
            val hash = MessageDigest.getInstance("SHA-256").digest(path.toByteArray()).take(8).joinToString("") { "%02x".format(it) }
            val folder = System.getenv("XDG_RUNTIME_DIR")?.takeIf { File(it).canWrite() } ?: System.getProperty("java.io.tmpdir")
            return Path.of(folder, "amyrax-vpn", "app-$hash")
        }
    }
}
