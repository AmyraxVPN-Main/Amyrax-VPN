package com.amyrax.desktop.system.bus

import com.amyrax.desktop.system.LibC
import java.io.IOException
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.SocketChannel
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger

internal class BusException(val name: String, text: String) : IOException("$name: $text")

/** What an object of ours answers: the signature and the values. */
internal class Answer(val signature: String = "", vararg val values: Any?)

/** A connection to the message bus of the user's session. One thread reads; answers of objects are given on it. */
internal class Bus private constructor(private val channel: SocketChannel, private val onClosed: () -> Unit) : AutoCloseable {
    private val serials = AtomicInteger()
    private val waiting = ConcurrentHashMap<Int, CompletableFuture<Message>>()
    private val objects = ConcurrentHashMap<String, (Message) -> Answer?>()
    private val listeners = CopyOnWriteArrayList<(Message) -> Unit>()
    private val writing = Any()

    @Volatile
    private var closed = false

    /** The number the bus has given this connection. */
    var name: String = ""
        private set

    fun call(
        destination: String, path: String, interfaceName: String, member: String,
        signature: String = "", vararg values: Any?, limitMs: Long = 5_000,
    ): List<Any?> {
        val serial = serials.incrementAndGet()
        val answer = CompletableFuture<Message>()
        waiting[serial] = answer
        try {
            send(Message(Message.CALL, serial, path, interfaceName, member, destination = destination, signature = signature, body = values.toList()))
            val message = answer.get(limitMs, TimeUnit.MILLISECONDS)
            if (message.type == Message.ERROR) throw BusException(message.error.orEmpty(), message.body.firstOrNull()?.toString().orEmpty())
            return message.body
        } catch (_: TimeoutException) {
            throw BusException("no answer", "$interfaceName.$member")
        } catch (error: ExecutionException) {
            throw IOException(error.cause)
        } finally {
            waiting.remove(serial)
        }
    }

    fun emit(path: String, interfaceName: String, member: String, signature: String = "", vararg values: Any?) = send(
        Message(Message.SIGNAL, serials.incrementAndGet(), path, interfaceName, member, signature = signature, body = values.toList(), wantsAnswer = false),
    )

    /** `null` from the handler means that there is no such call. */
    fun serve(path: String, handler: (Message) -> Answer?) {
        objects[path] = handler
    }

    fun listen(rule: String, handler: (Message) -> Unit): AutoCloseable {
        listeners += handler
        call(BUS, "/org/freedesktop/DBus", BUS, "AddMatch", "s", "type='signal',$rule")
        return AutoCloseable { listeners -= handler }
    }

    private fun send(message: Message) {
        val bytes = ByteBuffer.wrap(message.bytes())
        synchronized(writing) {
            if (closed) throw IOException("The bus is closed")
            while (bytes.hasRemaining()) channel.write(bytes)
        }
    }

    private fun fill(size: Int, start: ByteArray = ByteArray(0)): ByteArray {
        val buffer = ByteBuffer.allocate(size).put(start)
        while (buffer.hasRemaining()) if (channel.read(buffer) < 0) throw IOException("The bus has ended")
        return buffer.array()
    }

    private fun read() {
        try {
            while (!closed) {
                val start = fill(16)
                val message = Message.read(fill(Message.lengthOf(start), start))
                when (message.type) {
                    Message.ANSWER, Message.ERROR -> waiting[message.replyTo]?.complete(message)
                    Message.SIGNAL -> listeners.forEach { runCatching { it(message) } }
                    Message.CALL -> answer(message)
                }
            }
        } catch (_: IOException) {
            // Closed by us or by the end of the session.
        } finally {
            val byItself = !closed
            close()
            waiting.values.forEach { it.completeExceptionally(IOException("The bus is closed")) }
            if (byItself) onClosed()
        }
    }

    private fun answer(call: Message) {
        val answer = runCatching {
            if (call.interfaceName == "org.freedesktop.DBus.Peer") Answer() else objects[call.path]?.invoke(call)
        }.getOrNull()
        if (!call.wantsAnswer) return
        val serial = serials.incrementAndGet()
        val message = if (answer == null) {
            Message(
                Message.ERROR, serial, error = "org.freedesktop.DBus.Error.UnknownMethod", replyTo = call.serial, destination = call.sender,
                signature = "s", body = listOf("no ${call.member}"), wantsAnswer = false,
            )
        } else {
            Message(
                Message.ANSWER, serial, replyTo = call.serial, destination = call.sender,
                signature = answer.signature, body = answer.values.toList(), wantsAnswer = false,
            )
        }
        runCatching { send(message) }
    }

    override fun close() {
        closed = true
        runCatching { channel.close() }
    }

    companion object {
        const val BUS = "org.freedesktop.DBus"

        fun session(onClosed: () -> Unit = {}): Bus {
            val channel = SocketChannel.open(StandardProtocolFamily.UNIX)
            try {
                channel.connect(UnixDomainSocketAddress.of(address()))
                greet(channel)
                val bus = Bus(channel, onClosed)
                Thread(bus::read, "bus").apply { isDaemon = true }.start()
                bus.name = bus.call(BUS, "/org/freedesktop/DBus", BUS, "Hello").first() as String
                return bus
            } catch (error: Exception) {
                channel.close()
                throw if (error is IOException) error else IOException("The bus of the session cannot be used", error)
            }
        }

        private fun address(): String {
            val given = System.getenv("DBUS_SESSION_BUS_ADDRESS").orEmpty().split(';').firstNotNullOfOrNull { entry ->
                entry.takeIf { it.startsWith("unix:") }?.removePrefix("unix:")?.split(',')?.firstOrNull { it.startsWith("path=") }?.removePrefix("path=")
            }
            return given ?: System.getenv("XDG_RUNTIME_DIR")?.let { "$it/bus" } ?: throw IOException("This session has no bus")
        }

        private fun greet(channel: SocketChannel) {
            val user = LibC.getuid().toString().toByteArray().joinToString("") { "%02x".format(it) }
            channel.write(ByteBuffer.wrap("\u0000AUTH EXTERNAL $user\r\n".toByteArray()))
            val answer = StringBuilder()
            val one = ByteBuffer.allocate(1)
            while (!answer.endsWith("\r\n")) {
                one.clear()
                if (channel.read(one) < 0 || answer.length > 500) throw IOException("The bus does not take this user")
                answer.append(one.get(0).toInt().toChar())
            }
            if (!answer.startsWith("OK")) throw IOException("The bus does not take this user: ${answer.trim()}")
            channel.write(ByteBuffer.wrap("BEGIN\r\n".toByteArray()))
        }
    }
}
