package com.amyrax.app.mci

import com.amyrax.app.core.SiteGroups
import java.io.DataInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/** What the relay in front of Tor says to Tor. */
class DomesticSocksSplitTest {
    private val local = InetAddress.getByName("127.0.0.1")
    private val names = LinkedBlockingQueue<String>()
    private val upstream = ServerSocket(0, 16, local)

    init {
        thread(isDaemon = true) {
            while (!upstream.isClosed) {
                val socket = runCatching { upstream.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { runCatching { socket.use(::answer) } }
            }
        }
    }

    /** As Tor does: takes a name when one is offered, connects, then echoes a byte. */
    private fun answer(socket: Socket) {
        val input = DataInputStream(socket.getInputStream())
        val output = socket.getOutputStream()
        input.readByte()
        val methods = ByteArray(input.readUnsignedByte()).also(input::readFully)
        output.write(byteArrayOf(5, methods.first()))
        if (methods.first() == 2.toByte()) {
            input.readByte()
            names += String(ByteArray(input.readUnsignedByte()).also(input::readFully))
            ByteArray(input.readUnsignedByte()).also(input::readFully)
            output.write(byteArrayOf(1, 0))
        } else {
            names += "(none)"
        }
        input.skipBytes(3)
        input.skipBytes(if (input.readByte() == 1.toByte()) 6 else input.readUnsignedByte() + 2)
        output.write(byteArrayOf(5, 0, 0, 1, 0, 0, 0, 0, 0, 0))
        output.write(input.read())
    }

    private fun ask(port: Int, address: ByteArray): Int = Socket(local, port).use { socket ->
        socket.soTimeout = 5_000
        val input = DataInputStream(socket.getInputStream())
        socket.getOutputStream().write(byteArrayOf(5, 1, 0))
        input.skipBytes(2)
        socket.getOutputStream().write(byteArrayOf(5, 1, 0) + address + byteArrayOf(1, 0xbb.toByte()))
        ByteArray(10).also(input::readFully)
        socket.getOutputStream().write(42)
        input.read()
    }

    private fun host(name: String) = byteArrayOf(3, name.length.toByte()) + name.toByteArray()

    private fun freePort() = ServerSocket(0, 1, local).use { it.localPort }

    @After
    fun end() {
        DomesticSocksSplit.stop()
        upstream.close()
    }

    @Test
    fun `every stream carries the name of its service`() {
        val port = freePort()
        assertEquals(true, DomesticSocksSplit.start(port, upstream.localPort, SiteGroups::of))
        val said = listOf(host("www.youtube.com"), host("rr1---sn-a.googlevideo.com"), byteArrayOf(1, 8, 8, 4, 4), host("a.example.org"))
            .map { assertEquals(42, ask(port, it)); names.poll(5, TimeUnit.SECONDS) }
        assertEquals(listOf("google", "google", SiteGroups.BARE_ADDRESS, "example.org"), said)
    }

    @Test
    fun `an upstream that knows no names is asked without one`() {
        val port = freePort()
        assertEquals(true, DomesticSocksSplit.start(port, upstream.localPort))
        assertEquals(42, ask(port, host("www.youtube.com")))
        assertEquals("(none)", names.poll(5, TimeUnit.SECONDS))
    }
}
