package com.amyrax.app.ads

import com.amyrax.app.update.UpdateOpener
import java.io.File
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** From the file on the page of the app to the card in the app, with everything that can go wrong on the way. */
class AdStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val answers = HashMap<String, String>()
    private val asked = mutableListOf<String>()
    private var status = 404
    private var now = 1_800_000_000_000L
    private val times = HashMap<String, Long>()
    private val memory = object : AdStore.Memory {
        override fun time(key: String) = times[key] ?: 0L
        override fun remember(key: String, time: Long) { times[key] = time }
    }
    private val someone = AdReader("linux", "1.0.0", persian = false)
    private val server = ServerSocket(0, 8, InetAddress.getLoopbackAddress()).also { server ->
        thread(isDaemon = true) { runCatching { while (true) server.accept().use(::answer) } }
    }
    private val home: File get() = File(folder.root, "ads")
    private val oneAd = """{"format":1,"enabled":true,"ads":[{"id":"one","places":["home","tools"],"title":{"en":"Hello"},"link":"https://example.com/","icon":"p/a.png","restDays":3}]}"""

    private fun answer(call: Socket) {
        val lines = call.getInputStream().bufferedReader()
        val wanted = lines.readLine().split(' ')[1].substringAfter("/live/")
        while (!lines.readLine().isNullOrEmpty()) Unit
        synchronized(asked) { asked += wanted }
        val body = answers[wanted]?.toByteArray()
        val head = "HTTP/1.1 ${if (body == null) "$status No" else "200 OK"}\r\nContent-Length: ${body?.size ?: 0}\r\nConnection: close\r\n\r\n"
        call.getOutputStream().apply { write(head.toByteArray() + (body ?: ByteArray(0))); flush() }
    }

    private fun store(): AdStore {
        val open: UpdateOpener = { address -> URL("http://127.0.0.1:${server.localPort}/${address.substringAfter("githubusercontent.com/")}").openConnection() as HttpURLConnection }
        return AdStore(home, { listOf(open) }, memory) { now }
    }

    private fun AdStore.shown(place: AdPlace = AdPlace.HOME) = pick(place, someone)?.id
    private fun AdStore.ask() = runBlocking { open(); refresh("linux") }

    @After fun close() = server.close()

    @Test
    fun withoutAFileNothingIsShownAndNothingIsKept() {
        val store = store().apply { ask() }
        assertNull(store.shown())
        assertEquals(listOf("ads.json"), asked)
        assertTrue(home.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun anAdComesWithItsPictureAndIsKnownAtTheNextStart() {
        answers += mapOf("ads.json" to oneAd, "p/a.png" to "picture")
        val store = store().apply { ask() }
        assertEquals("one", store.shown())
        assertEquals("picture", store.picture("p/a.png").readText())
        val next = store()
        runBlocking { next.open() }
        assertEquals("one", next.shown())
    }

    @Test
    fun theFileIsNotAskedForAllTheTime() {
        answers["ads.json"] = oneAd
        val store = store().apply { ask(); ask() }
        assertEquals(1, asked.count { it == "ads.json" })
        now += AdStore.FRESH_MS
        store.ask()
        assertEquals(2, asked.count { it == "ads.json" })
    }

    @Test
    fun switchedOffItIsGoneWithItsFiles() {
        answers += mapOf("ads.json" to oneAd, "p/a.png" to "picture")
        val store = store().apply { ask() }
        answers["ads.json"] = """{"format":1,"enabled":false}"""
        now += AdStore.FRESH_MS
        store.ask()
        assertNull(store.shown())
        assertEquals(listOf("ads.json"), home.list()?.toList())
        answers.clear()
        now += AdStore.FRESH_MS
        store.ask()
        assertTrue(home.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun aLineThatFailsOrAFilterChangesNothingForAWeek() {
        answers["ads.json"] = oneAd
        val store = store().apply { ask() }
        answers["ads.json"] = "<html>blocked</html>"
        now += AdStore.FRESH_MS
        store.ask()
        assertEquals("one", store.shown())
        answers.clear()
        status = 503
        now += AdStore.RETRY_MS
        store.ask()
        assertEquals("one", store.shown())
        now += AdStore.KEEP_MS
        store.ask()
        assertNull(store.shown())
        assertNull(store().apply { runBlocking { open() } }.shown())
    }

    @Test
    fun closedItStaysAwayAndNoOtherTakesItsPlaceToday() {
        answers["ads.json"] = oneAd.dropLast(2) + """,{"id":"two","places":["home"],"title":{"en":"B"},"link":"https://b.example/"}]}"""
        val store = store().apply { ask() }
        val first = checkNotNull(store.pick(AdPlace.TOOLS, someone))
        store.close(first)
        assertEquals(1, store.state.value.closed)
        assertNull(store.shown())
        assertNull(store.shown(AdPlace.TOOLS))
        now += AdStore.QUIET_MS + 1
        assertEquals("two", store.shown())
        assertNull(store.shown(AdPlace.TOOLS))
        now += 3 * 86_400_000L
        assertEquals("one", store.shown(AdPlace.TOOLS))
    }

    @Test
    fun aHugeFileIsNotTaken() {
        answers["ads.json"] = oneAd + " ".repeat(70_000)
        assertNull(store().apply { ask() }.shown())
    }
}
