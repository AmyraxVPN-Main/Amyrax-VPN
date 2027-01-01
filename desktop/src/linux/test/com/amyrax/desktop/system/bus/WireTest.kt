package com.amyrax.desktop.system.bus

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class WireTest {
    private fun again(signature: String, vararg values: Any?): List<Any?> {
        val message = Message(Message.CALL, 7, "/a/b", "org.example.Thing", "Do", destination = "org.example", signature = signature, body = values.toList())
        val bytes = message.bytes()
        assertEquals(bytes.size, Message.lengthOf(bytes.copyOf(16)))
        val read = Message.read(bytes)
        assertEquals("/a/b", read.path)
        assertEquals("Do", read.member)
        assertEquals(7, read.serial)
        assertEquals(signature, read.signature)
        return read.body
    }

    @Test
    fun `numbers and texts come back`() {
        assertEquals(listOf("سلام", 5, 6L, true, 7L, 1.5), again("siubxd", "سلام", 5, 6L, true, 7L, 1.5))
    }

    @Test
    fun `lists of every kind come back, also empty ones before wide values`() {
        val menu = listOf(0, mapOf("a" to Variant.of("b")), listOf(Variant("(ia{sv}av)", listOf(1, emptyMap<String, Variant>(), emptyList<Any>()))))
        assertEquals(listOf(3L, menu), again("u(ia{sv}av)", 3L, menu))
        assertEquals(listOf("x", emptyList<Any>(), emptyMap<String, Variant>(), 9L), again("sa(us)a{sv}t", "x", emptyList<Any>(), emptyMap<String, Variant>(), 9L))
        assertEquals(listOf(listOf("a", "bc", "def"), listOf(listOf(1L, "q"), listOf(2L, "w"))), again("asa(us)", listOf("a", "bc", "def"), listOf(listOf(1L, "q"), listOf(2L, "w"))))
    }

    @Test
    fun `pictures come back`() {
        val (picture) = again("a(iiay)", listOf(listOf(1, 1, byteArrayOf(1, 2, 3, 4)), listOf(2, 1, ByteArray(8) { it.toByte() })))
        val second = (picture as List<*>)[1] as List<*>
        assertEquals(2, second[0])
        assertArrayEquals(ByteArray(8) { it.toByte() }, second[2] as ByteArray)
    }

    @Test
    fun `the bytes are those of the standard`() {
        // Compared with the example of the D-Bus specification: a list of 8-byte numbers has 4 bytes of room before the first.
        val writer = WireWriter()
        writer.write("ax", listOf(5L))
        assertArrayEquals(byteArrayOf(8, 0, 0, 0, 0, 0, 0, 0, 5, 0, 0, 0, 0, 0, 0, 0), writer.bytes())
    }

    @Test
    fun `a signature is cut into its types`() {
        assertEquals(listOf("u", "(ia{sv}av)", "as", "a{s(ii)}", "y"), splitTypes("u(ia{sv}av)asa{s(ii)}y"))
    }
}
