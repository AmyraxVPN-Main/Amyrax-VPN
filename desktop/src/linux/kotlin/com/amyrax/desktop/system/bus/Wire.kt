package com.amyrax.desktop.system.bus

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** A value that carries its own type, as D-Bus wants for `v`. */
internal data class Variant(val signature: String, val value: Any) {
    companion object {
        fun of(text: String) = Variant("s", text)
        fun of(value: Boolean) = Variant("b", value)
        fun of(value: Int) = Variant("i", value)
    }
}

/** The next complete type in a signature, as a range of its letters. */
private fun typeEnd(signature: String, start: Int): Int = when (signature[start]) {
    'a' -> typeEnd(signature, start + 1)
    '(', '{' -> {
        var at = start + 1
        while (signature[at] != ')' && signature[at] != '}') at = typeEnd(signature, at)
        at + 1
    }
    else -> start + 1
}

internal fun splitTypes(signature: String): List<String> {
    val types = mutableListOf<String>()
    var at = 0
    while (at < signature.length) {
        val end = typeEnd(signature, at)
        types += signature.substring(at, end)
        at = end
    }
    return types
}

private fun alignment(type: Char): Int = when (type) {
    'y', 'g', 'v' -> 1
    'n', 'q' -> 2
    'x', 't', 'd', '(', '{' -> 8
    else -> 4
}

/** Numbers are Int or Long, lists are List, `ay` may be a ByteArray, `a{..}` is a Map and a struct is a List. */
internal class WireWriter {
    private val out = ByteArrayOutputStream()
    val size: Int get() = out.size()

    fun bytes(): ByteArray = out.toByteArray()

    fun align(to: Int) {
        while (out.size() % to != 0) out.write(0)
    }

    private fun number(value: Long, bytes: Int) {
        align(bytes)
        for (index in 0 until bytes) out.write((value shr (8 * index)).toInt() and 0xff)
    }

    fun write(type: String, value: Any?) {
        when (type[0]) {
            'y' -> out.write((value as Number).toInt())
            'b' -> number(if (value as Boolean) 1 else 0, 4)
            'n', 'q' -> number((value as Number).toLong(), 2)
            'i', 'u' -> number((value as Number).toLong(), 4)
            'x', 't' -> number((value as Number).toLong(), 8)
            'd' -> number(java.lang.Double.doubleToLongBits((value as Number).toDouble()), 8)
            's', 'o' -> (value as String).toByteArray().let { text ->
                number(text.size.toLong(), 4)
                out.write(text)
                out.write(0)
            }
            'g' -> (value as String).toByteArray().let { text ->
                out.write(text.size)
                out.write(text)
                out.write(0)
            }
            'v' -> (value as Variant).let {
                write("g", it.signature)
                write(it.signature, it.value)
            }
            '(' -> {
                align(8)
                splitTypes(type.substring(1, type.length - 1)).zip(value as List<*>).forEach { (part, item) -> write(part, item) }
            }
            'a' -> array(type.substring(1), value)
            else -> throw IOException("Unknown type $type")
        }
    }

    private fun array(element: String, value: Any?) {
        // The length counts the elements but not the room before the first one, so they are written on their own.
        align(4)
        val content = WireWriter()
        val before = (out.size() + 4).let { it + (alignment(element[0]) - it % alignment(element[0])) % alignment(element[0]) }
        repeat(before % 8) { content.out.write(0) }
        when {
            value is ByteArray -> content.out.write(value)
            element[0] == '{' -> {
                val (key, item) = splitTypes(element.substring(1, element.length - 1))
                (value as Map<*, *>).forEach { (name, entry) ->
                    content.align(8)
                    content.write(key, name)
                    content.write(item, entry)
                }
            }
            else -> (value as List<*>).forEach {
                if (element[0] == '(') content.align(8)
                content.write(element, it)
            }
        }
        val bytes = content.bytes().let { it.copyOfRange(before % 8, it.size) }
        number(bytes.size.toLong(), 4)
        align(alignment(element[0]))
        out.write(bytes)
    }
}

internal class WireReader(private val data: ByteBuffer) {
    fun align(to: Int) {
        data.position((data.position() + to - 1) / to * to)
    }

    fun readAll(signature: String): List<Any?> = splitTypes(signature).map(::read)

    fun read(type: String): Any? {
        align(alignment(type[0]))
        return when (type[0]) {
            'y' -> data.get().toInt() and 0xff
            'b' -> data.int != 0
            'n' -> data.short.toInt()
            'q' -> data.short.toInt() and 0xffff
            'i' -> data.int
            'u' -> data.int.toLong() and 0xffffffffL
            'x', 't' -> data.long
            'd' -> data.double
            's', 'o' -> text(data.int)
            'g' -> text(data.get().toInt() and 0xff)
            'v' -> (read("g") as String).let { Variant(it, read(it) ?: throw IOException("empty value")) }
            '(' -> splitTypes(type.substring(1, type.length - 1)).map(::read)
            'a' -> array(type.substring(1))
            else -> throw IOException("Unknown type $type")
        }
    }

    private fun text(length: Int): String {
        val bytes = ByteArray(length).also(data::get)
        data.get()
        return String(bytes)
    }

    private fun array(element: String): Any {
        val length = data.int
        align(alignment(element[0]))
        val end = data.position() + length
        if (element == "y") return ByteArray(length).also(data::get)
        if (element[0] == '{') {
            val (key, item) = splitTypes(element.substring(1, element.length - 1))
            val map = LinkedHashMap<Any?, Any?>()
            while (data.position() < end) {
                align(8)
                map[read(key)] = read(item)
            }
            return map
        }
        val list = mutableListOf<Any?>()
        while (data.position() < end) list += read(element)
        return list
    }
}

internal class Message(
    val type: Int,
    val serial: Int,
    val path: String? = null,
    val interfaceName: String? = null,
    val member: String? = null,
    val error: String? = null,
    val replyTo: Int = 0,
    val destination: String? = null,
    val sender: String? = null,
    val signature: String = "",
    val body: List<Any?> = emptyList(),
    val wantsAnswer: Boolean = true,
) {
    fun bytes(): ByteArray {
        val content = WireWriter()
        splitTypes(signature).zip(body).forEach { (part, value) -> content.write(part, value) }
        val fields = listOfNotNull(
            path?.let { listOf(1, Variant("o", it)) },
            interfaceName?.let { listOf(2, Variant("s", it)) },
            member?.let { listOf(3, Variant("s", it)) },
            error?.let { listOf(4, Variant("s", it)) },
            replyTo.takeIf { it != 0 }?.let { listOf(5, Variant("u", it)) },
            destination?.let { listOf(6, Variant("s", it)) },
            signature.takeIf { it.isNotEmpty() }?.let { listOf(8, Variant("g", it)) },
        )
        val head = WireWriter()
        head.write("y", 'l'.code)
        head.write("y", type)
        head.write("y", if (wantsAnswer) 0 else 1)
        head.write("y", 1)
        head.write("u", content.size)
        head.write("u", serial)
        head.write("a(yv)", fields)
        head.align(8)
        return head.bytes() + content.bytes()
    }

    companion object {
        const val CALL = 1
        const val ANSWER = 2
        const val ERROR = 3
        const val SIGNAL = 4

        /** The length of a whole message, from its first 16 bytes. */
        fun lengthOf(start: ByteArray): Int {
            val data = order(start)
            val body = data.getInt(4)
            val fields = data.getInt(12)
            if (body < 0 || fields < 0 || body > LIMIT || fields > LIMIT) throw IOException("message too long")
            return (16 + fields + 7) / 8 * 8 + body
        }

        fun read(bytes: ByteArray): Message {
            val data = order(bytes)
            val reader = WireReader(data)
            data.position(1)
            val type = data.get().toInt()
            val flags = data.get().toInt()
            val body = data.getInt(4)
            val serial = data.getInt(8)
            data.position(12)
            val fields = (reader.read("a(yv)") as List<*>).associate { entry -> (entry as List<*>).let { it[0] as Int to (it[1] as Variant).value } }
            data.position(bytes.size - body)
            val signature = fields[8] as? String ?: ""
            // The room between values counts from the start of the body, and that is always at a multiple of 8.
            return Message(
                type, serial, fields[1] as? String, fields[2] as? String, fields[3] as? String, fields[4] as? String,
                (fields[5] as? Long)?.toInt() ?: 0, fields[6] as? String, fields[7] as? String, signature, reader.readAll(signature), flags and 1 == 0,
            )
        }

        private fun order(bytes: ByteArray) = ByteBuffer.wrap(bytes).order(if (bytes[0] == 'B'.code.toByte()) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN)

        private const val LIMIT = 16 * 1024 * 1024
    }
}
