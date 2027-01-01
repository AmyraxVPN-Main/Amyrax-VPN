package com.amyrax.app.update

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the app shows of each release text kept in .github/releases, and which file it takes. */
class ReleaseTextTest {
    private val texts = generateSequence(File("").absoluteFile) { it.parentFile }
        .flatMap { sequenceOf(File(it, ".github/releases"), File(it, "source/.github/releases")) }.first { it.isDirectory }
        .listFiles { file -> file.extension == "md" }!!.sortedBy { it.name }

    @Test
    fun everyReleaseTextSpeaksBothLanguages() {
        assertTrue(texts.isNotEmpty())
        for (text in texts) {
            val persian = ReleaseNotes.lines(text.readText(), persian = true)
            val english = ReleaseNotes.lines(text.readText(), persian = false)
            assertTrue("${text.name}: $persian", persian.size >= 2 && persian.all { line -> line.any { it in '\u0600'..'\u06FF' } })
            assertTrue("${text.name}: $english", english.size >= 2 && english.none { line -> line.any { it in '\u0600'..'\u06FF' } })
            assertTrue((persian + english).none { '<' in it || '*' in it || it == "---" })
        }
    }

    @Test
    fun eachPhoneGetsItsOwnFile() {
        val kinds = listOf("arm64-v8a", "armeabi-v7a", "universal", "x86_64", "x86")
        val files = kinds.map { ReleaseApkAsset("AmyraxVPN-1.0.0-$it.apk", "https://example.com/$it") }
        for (kind in kinds) assertEquals("AmyraxVPN-1.0.0-$kind.apk", selectReleaseApk(files, kind)?.name)
    }
}
