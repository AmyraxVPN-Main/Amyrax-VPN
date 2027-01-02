package com.amyrax.desktop.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnSystemTest {
    private fun child() = ProcessBuilder("env").start().inputStream.bufferedReader().readLines().firstOrNull { it.startsWith("AMYRAX_TEST=") }

    @Test
    fun `engines see what is set while the app runs`() {
        OwnSystem.setenv("AMYRAX_TEST", "5")
        assertEquals("5", OwnSystem.getenv("AMYRAX_TEST"))
        assertEquals("AMYRAX_TEST=5", child())
        OwnSystem.setenv("AMYRAX_TEST", null)
        assertNull(child())
    }

    @Test
    fun `the clocks go on`() {
        val before = OwnSystem.sinceBootNanos()
        Thread.sleep(5)
        assertTrue(OwnSystem.sinceBootNanos() - before >= 5_000_000)
        assertTrue(OwnSystem.sinceBootMs() > 0)
    }

    @Test
    fun `a secret comes back`() {
        val secret = "سلام".toByteArray()
        assertEquals("سلام", String(OwnSystem.unseal(OwnSystem.seal(secret))))
    }

    @Test
    fun `the plug-in of Tor gets a link in the folder of Tor, also after a move`() {
        val base = java.nio.file.Files.createTempDirectory("amyrax link").toFile()
        try {
            val tor = java.io.File(base, "tor").apply { mkdirs() }
            for (place in listOf("first place", "second place")) {
                val programs = java.io.File(base, place).apply { mkdirs() }
                java.io.File(programs, OwnPrograms.PLUGIN).writeText(place)
                repeat(2) { OwnPrograms.linkPlugin(programs, tor) }
                assertEquals(place, java.io.File(tor, OwnPrograms.pluginToken(java.io.File(programs, OwnPrograms.PLUGIN))).readText())
            }
        } finally {
            base.deleteRecursively()
        }
    }
}
