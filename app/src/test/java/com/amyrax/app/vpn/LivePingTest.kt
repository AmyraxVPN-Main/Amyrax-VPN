package com.amyrax.app.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LivePingTest {
    @Test
    fun `the country of the exit is read from the trace`() {
        assertEquals("NL", LivePing.traceCountry("HTTP/1.1 200 OK\r\n\r\nfl=1\nip=185.1.2.3\nloc=NL\nwarp=off\n"))
        assertNull(LivePing.traceCountry("loc=XX\n"))
        assertNull(LivePing.traceCountry("<html>nothing</html>"))
    }

    @Test
    fun `the country Google sees is read from the start of its page data`() {
        assertEquals("IR", LivePing.googleCountry(")]}'\n\n[[\"yt.sw.adr\",null,[[[\"en\",\"IR\",null,\"192.0.2.1\",null"))
        assertEquals("DE", LivePing.googleCountry("[[\"yt.sw.adr\",null,[[[\"zh-Hant\",\"DE\",null"))
        assertNull(LivePing.googleCountry("<html>nothing</html>"))
    }
}
