package com.amyrax.app.ui

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedTrailTest {
    private val frame = 1f / 60f

    @Test
    fun `a sudden download rises softly and never jumps`() {
        val trail = SpeedTrail()
        repeat(120) { trail.advance(frame, 0L) }
        var before = trail.end
        repeat(300) {
            trail.advance(frame, 5_000_000L)
            assertTrue("${trail.end - before}", trail.end - before in 0f..0.02f)
            before = trail.end
        }
        assertEquals(SpeedTrail.heightOf(5_000_000L), trail.end, 0.02f)
    }

    @Test
    fun `nothing on the line leaps from one picture to the next`() {
        val trail = SpeedTrail()
        val speeds = longArrayOf(0, 40_000, 9_000_000, 0, 700_000, 12_000_000, 200)
        var before: FloatArray? = null
        for (n in 0 until 60 * 28) {
            trail.advance(frame, speeds[(n / 240) % speeds.size])
            val now = FloatArray(41) { trail.at(it / 40f) }
            before?.let { old -> for (i in now.indices) assertTrue("picture $n, point $i: ${now[i] - old[i]}", abs(now[i] - old[i]) < 0.03f) }
            before = now
        }
    }

    @Test
    fun `what was drawn wanders to the left unchanged`() {
        val trail = SpeedTrail()
        repeat(60 * 4) { trail.advance(frame, 0L) }
        repeat(60 * 3) { trail.advance(frame, 8_000_000L) }
        repeat(60 * 6) { trail.advance(frame, 0L) }
        val top = (0..200).maxOf { trail.at(it / 200f) }
        repeat(60 * 4) { trail.advance(frame, 0L) }
        assertEquals(top, (0..200).maxOf { trail.at(it / 200f) }, 0.02f)
    }

    @Test
    fun `a late picture lands where a punctual one would have`() {
        val punctual = SpeedTrail()
        val late = SpeedTrail()
        repeat(60) { punctual.advance(frame, 900_000L) }
        repeat(4) { late.advance(15 * frame, 900_000L) }
        assertEquals(punctual.end, late.end, 0.001f)
    }
}
