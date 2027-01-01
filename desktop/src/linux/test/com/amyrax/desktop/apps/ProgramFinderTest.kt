package com.amyrax.desktop.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ProgramFinderTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun entry(place: File, id: String, vararg lines: String) =
        File(place, "$id.desktop").apply { parentFile.mkdirs(); writeText("[Desktop Entry]\nType=Application\n" + lines.joinToString("\n") + "\n\n[Desktop Action new]\nName=New window\nExec=/bin/false\n") }

    private fun program(name: String, first: String = "\u007FELF") = File(folder.root, name).apply { parentFile.mkdirs(); writeText(first); setExecutable(true) }

    @Test
    fun `programs of the menu are listed once, the user's own first`() {
        val mine = folder.newFolder("mine")
        val system = folder.newFolder("system")
        val browser = program("opt/browser/browser")
        entry(mine, "browser", "Name=Browser", "Name[fa]=مرورگر", "Exec=\"${browser.path}\" --flag %U", "Icon=web")
        entry(system, "browser", "Name=Old browser", "Exec=old")
        entry(system, "kde/mail", "Name=Mail", "Exec=env A=b ${program("mail").path}")
        entry(system, "hidden", "Name=Hidden", "NoDisplay=true")
        entry(system, "script", "Name=Script", "Exec=${program("script", "#!/bin/sh").path}")
        val finder = ProgramFinder(listOf(mine, system), running = { listOf(browser.path, "/usr/bin/daemon", "/opt/tool/tool") }, own = emptyList(), languages = listOf("fa_IR", "fa"))
        assertEquals(
            setOf("مرورگر" to "app:browser", "Mail" to "app:kde-mail", "Script" to "app:script", "tool" to "/opt/tool/tool"),
            finder.list().map { it.name to it.path }.toSet(),
        )
        assertEquals(browser.path, finder.entry("browser")!!.program)
        assertEquals("web", finder.entry("browser")!!.icon)
        assertEquals(File(folder.root, "mail").path, finder.entry("kde-mail")!!.program)
        assertNull("a script is run by a program that others use too", finder.entry("script")!!.program)
        assertEquals("مرورگر", finder.of("app:browser").name)
        assertEquals("gone", finder.of("app:gone").name)
    }

    @Test
    fun `our own files are not offered`() {
        val own = File("/opt/amyrax")
        val finder = ProgramFinder(emptyList(), running = { listOf("/opt/amyrax/bin/x", "/opt/amyrax-other/y") }, own = listOf(own))
        assertEquals(listOf("/opt/amyrax-other/y"), finder.list().map { it.path })
    }

    @Test
    fun `the icon of the best size of the first theme is taken`() {
        val icons = File(folder.root, "share/icons")
        fun icon(path: String) = File(icons, path).apply { parentFile.mkdirs(); writeText("") }
        icon("hicolor/16x16/apps/web.png")
        val best = icon("hicolor/128x128/apps/web.png")
        icon("hicolor/48x48/apps/web.png")
        val breeze = icon("breeze/apps/48/mail.svg")
        icon("hicolor/64x64/apps/mail.png")
        val index = IconIndex(listOf(icons), listOf("breeze", "hicolor"))
        assertEquals(best, index.find("web"))
        assertEquals(best, index.find("web.png"))
        assertEquals(breeze, index.find("mail"))
        assertNull(index.find("org.nothing"))
    }
}
