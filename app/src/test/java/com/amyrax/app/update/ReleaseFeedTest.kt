package com.amyrax.app.update

import com.amyrax.app.core.Brand
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The app learns about a new version from its own GitHub page, with nothing asked of the user. */
class ReleaseFeedTest {
    private val asked = mutableListOf<String>()
    private val page = "https://github.com/AmyraxVPN-Main/Amyrax-VPN/releases/latest/download/update.json"
    private val api = "https://api.github.com/repos/AmyraxVPN-Main/Amyrax-VPN/releases/latest"

    private fun latest(answers: Map<String, String>): String? {
        val server = ServerSocket(0, 8, InetAddress.getLoopbackAddress())
        thread(isDaemon = true) {
            runCatching { while (true) server.accept().use { answer(it, answers) } }
        }
        try {
            val open: UpdateOpener = { address ->
                asked += address
                URL("http://127.0.0.1:${server.localPort}/?$address").openConnection() as HttpURLConnection
            }
            return ReleaseFeed.latest(listOf(open))?.getString("tag_name")
        } finally {
            server.close()
        }
    }

    private fun answer(call: Socket, answers: Map<String, String>) {
        val lines = call.getInputStream().bufferedReader()
        val wanted = lines.readLine().split(' ')[1].substringAfter("/?")
        while (!lines.readLine().isNullOrEmpty()) Unit
        val body = answers[wanted]?.toByteArray()
        val head = "HTTP/1.1 ${if (body == null) "404 Not Found" else "200 OK"}\r\nContent-Length: ${body?.size ?: 0}\r\nConnection: close\r\n\r\n"
        call.getOutputStream().apply {
            write(head.toByteArray() + (body ?: ByteArray(0)))
            flush()
        }
    }

    @Test
    fun theFileOfTheReleaseIsEnough() {
        assertEquals("1.0.1", latest(mapOf(page to """{"tag_name":"1.0.1"}""", api to """{"tag_name":"9"}""")))
        assertEquals(listOf(page), asked)
    }

    @Test
    fun withoutThatFileGitHubItselfIsAsked() {
        assertEquals("1.0.2", latest(mapOf(api to """{"tag_name":"1.0.2"}""")))
        assertEquals(listOf(page, api), asked)
    }

    @Test
    fun beforeTheFirstReleaseThereIsNothingNew() = assertNull(latest(emptyMap()))

    @Test
    fun onlyTheOfficialPageIsAsked() {
        latest(emptyMap())
        assertTrue(asked.all { "/${Brand.REPOSITORY}/" in it })
    }
}
