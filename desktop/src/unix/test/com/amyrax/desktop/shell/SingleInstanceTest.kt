package com.amyrax.desktop.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.atomic.AtomicInteger

class SingleInstanceTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `another data folder has another door`() {
        val first = SingleInstance.addressFor(folder.newFolder("a"))
        assertEquals(first, SingleInstance.addressFor(folder.root.resolve("a")))
        assert(first != SingleInstance.addressFor(folder.newFolder("b")))
        assert(first.toString().length < 100) { "paths of sockets are short" }
    }

    @Test
    fun `a second copy shows the first one and the place is free afterwards`() {
        val data = folder.newFolder("data")
        val shown = AtomicInteger()
        val first = SingleInstance.acquire(data) { shown.incrementAndGet() > 0 }
        assertNotNull(first)
        val classPath = System.getProperty("java.class.path")
        fun second() = ProcessBuilder(ProcessHandle.current().info().command().get(), "-cp", classPath, "com.amyrax.desktop.shell.SecondCopy", data.path)
            .redirectErrorStream(true).start().let { it.inputStream.bufferedReader().readText().trim() to it.waitFor() }
        assertEquals("none" to 0, second())
        assertEquals(1, shown.get())
        first!!.close()
        assertEquals("got it" to 0, second())
        SingleInstance.acquire(data, 1_000) { true }.also(::assertNotNull)!!.close()
    }
}

internal object SecondCopy {
    @JvmStatic
    fun main(arguments: Array<String>) {
        val own = SingleInstance.acquire(java.io.File(arguments[0]), 3_000) { true }
        println(if (own == null) "none" else "got it")
        own?.close()
    }
}
