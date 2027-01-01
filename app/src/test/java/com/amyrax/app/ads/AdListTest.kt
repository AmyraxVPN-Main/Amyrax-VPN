package com.amyrax.app.ads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Versions of the app that are out there for years read this file. It may never break them, and nothing is shown by mistake. */
class AdListTest {
    private val someone = AdReader("linux", "1.0.0", persian = true)
    private val newYear = 1_798_761_600_000L // 2027-01-01T00:00:00Z

    private fun file(ads: String, head: String = """"format":1,"enabled":true""") = """{$head,"ads":[$ads]}"""

    private fun ad(more: String = "", id: String = "one", link: String = "https://example.com/a?b=1") =
        """{"id":"$id","places":["home"],"title":{"fa":"سلام","en":"Hello"},"link":"$link"${if (more.isEmpty()) "" else ",$more"}}"""

    private fun shown(text: String, who: AdReader = someone, now: Long = newYear, place: AdPlace = AdPlace.HOME): String? =
        AdList.parse(text)?.pick(place, who, now, 0.0)?.id

    @Test
    fun anAdThatIsOnIsShownWhereItBelongs() {
        assertEquals("one", shown(file(ad())))
        assertNull(shown(file(ad()), place = AdPlace.TOOLS))
    }

    @Test
    fun nothingIsShownUntilTheOwnerSwitchesItOn() {
        assertNull(shown(file(ad(), """"format":1""")))
        assertNull(shown(file(ad(), """"format":1,"enabled":false""")))
        assertNull(shown(file(ad(""""enabled":false"""))))
        assertNull(shown("""{"format":1,"enabled":true}"""))
        assertNull(shown(file("")))
    }

    @Test
    fun somethingElseThanTheListIsNotTakenForAnEmptyOne() {
        assertNull(AdList.parse("<html>blocked</html>"))
        assertNull(AdList.parse(""))
        assertNull(AdList.parse("""{"message":"Not Found"}"""))
        assertNotNull(AdList.parse(file("")))
    }

    @Test
    fun whatALaterVersionAddsDoesNotDisturb() {
        assertEquals("one", shown(file(ad(""""video":{"a":1},"places2":[1]"""), """"format":1,"enabled":true,"notices":[{}]""")))
        assertEquals("one", shown(file("""{"id":"new","places":["watch"],"title":{"en":"x"},"link":"https://a.b"},7,null,""" + ad())))
        assertNull(shown(file(ad(), """"format":2,"enabled":true""")))
    }

    @Test
    fun aWrongAdIsLeftOutAndTheOthersStay() {
        val good = ad(id = "good")
        for (bad in listOf(
            ad(link = "http://example.com"), ad(link = "javascript:alert(1)"), ad(link = "intent://x#Intent;end"), ad(link = "https://google.com@evil.example/"),
            ad(link = "https:///x"), ad(link = "file:///etc/passwd"), ad(id = "a/b"), ad(""""from":"tomorrow""""), ad(""""until":"2027-13-01""""), ad(""""minVersion":"new""""),
            """{"id":"x","places":["home"],"title":{},"link":"https://a.b"}""", """{"places":["home"]}""",
        )) assertEquals(bad, "good", shown(file("$bad,$good")))
    }

    @Test
    fun itRunsFromTheFirstToTheLastDay() {
        val text = file(ad(""""from":"2027-01-01","until":"2027-01-02""""))
        assertNull(shown(text, now = newYear - 1))
        assertEquals("one", shown(text, now = newYear))
        assertEquals("one", shown(text, now = newYear + 2 * 86_400_000L - 1))
        assertNull(shown(text, now = newYear + 2 * 86_400_000L))
        assertNull(shown(file(ad(""""until":"2027-01-01T00:00:00Z"""")), now = newYear))
    }

    @Test
    fun itIsForSomeSystemsLanguagesAndVersions() {
        assertNull(shown(file(ad(""""systems":["android","windows"]"""))))
        assertEquals("one", shown(file(ad(""""systems":["Linux"]"""))))
        assertNull(shown(file(ad(""""languages":["en"]"""))))
        assertEquals("one", shown(file(ad(""""languages":["fa"]"""))))
        assertNull(shown(file(ad(""""minVersion":"1.0.1""""))))
        assertEquals("one", shown(file(ad(""""minVersion":"1.0.0","maxVersion":"1.0.0""""))))
        assertNull(shown(file(ad(""""maxVersion":"1.0.0"""")), who = someone.copy(version = "1.2.0")))
    }

    @Test
    fun wordsAreShortPlainAndInTheLanguageOfTheReader() {
        val long = "x".repeat(500)
        val one = AdList.parse(file(ad(""""text":{"en":"a\n\n b\u202Ec","fa":""},"button":{"fa":"$long"}""")))!!.ads.single()
        assertEquals("سلام", one.title.of(persian = true))
        assertEquals("Hello", one.title.of(persian = false))
        assertEquals("a b c", one.text?.of(persian = true))
        assertEquals(24, one.button?.of(persian = false)?.length)
    }

    @Test
    fun picturesAreFilesBesideTheListAndNothingElse() {
        fun icon(name: String) = AdList.parse(file(ad(""""icon":"$name"""")))!!.ads.single().icon
        assertEquals("pictures/shop-1.webp", icon("pictures/shop-1.webp"))
        for (bad in listOf("https://evil.example/a.png", "../a.png", "a/../b.png", "/a.png", "a.svg", "a.png?x=1", ".hidden.png", "a//b.png")) assertNull(bad, icon(bad))
    }

    @Test
    fun severalAdsShareAPlaceByTheirWeight() {
        val list = AdList.parse(file(ad(""""weight":3""", id = "a") + "," + ad(id = "b")))!!
        fun at(draw: Double) = list.pick(AdPlace.HOME, someone, newYear, draw)?.id
        assertEquals(listOf("a", "a", "b", "b"), listOf(at(0.0), at(0.74), at(0.76), at(1.0)))
        assertEquals("b", list.pick(AdPlace.HOME, someone, newYear, 0.0) { it.id == "a" }?.id)
    }
}
