package com.amyrax.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SiteGroupsTest {
    @Test
    fun `youtube and everything it loads belong together`() {
        val hosts = listOf(
            "www.youtube.com", "youtu.be", "i.ytimg.com", "rr3---sn-4g5edn6r.googlevideo.com",
            "accounts.google.com", "www.google.de", "www.google.co.uk", "WWW.YouTube.com.",
        )
        assertEquals(setOf("google"), hosts.map(SiteGroups::of).toSet())
    }

    @Test
    fun `bare addresses share one group whatever they are`() {
        val addresses = listOf("142.250.185.78", "2a00:1450:4001:82a::2004", "[2a00:1450:4001:82a::2004]", "8.8.8.8", "")
        assertEquals(setOf(SiteGroups.BARE_ADDRESS), addresses.map(SiteGroups::of).toSet())
    }

    @Test
    fun `an unknown site is known by its own domain`() {
        assertEquals("example.com", SiteGroups.of("cdn.static.example.com"))
        assertEquals("example.co.uk", SiteGroups.of("www.example.co.uk"))
        assertNotEquals(SiteGroups.of("example.com"), SiteGroups.of("example.org"))
    }
}
