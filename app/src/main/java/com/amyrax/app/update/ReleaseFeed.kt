package com.amyrax.app.update

import com.amyrax.app.core.Brand
import java.net.HttpURLConnection
import org.json.JSONObject

/**
 * What the newest release holds. Every release carries [FILE], which any number of people may fetch. GitHub's API,
 * which is asked when a release came without it, answers one address only sixty times an hour, and a VPN shares its
 * address with many.
 */
internal object ReleaseFeed {
    const val FILE = "update.json"
    const val PAGE_URL = "${Brand.REPOSITORY_URL}/releases"
    private const val FILE_URL = "$PAGE_URL/latest/download/$FILE"
    private const val API_URL = "https://api.github.com/repos/${Brand.REPOSITORY}/releases/latest"
    private const val MOST_CHARS = 512 * 1024

    /** Both answers have the same shape. Null while nothing has been released. */
    fun latest(routes: List<UpdateOpener>): JSONObject? = firstWorkingRoute(routes) { open ->
        val own = runCatching { read(open, FILE_URL, "application/json") }.getOrNull()
        own?.let { text -> runCatching { JSONObject(text).takeIf { it.has("tag_name") } }.getOrNull() }
            ?: read(open, API_URL, "application/vnd.github+json")?.let(::JSONObject)
    }

    private fun read(open: UpdateOpener, address: String, type: String): String? {
        val connection = open(address).apply { setRequestProperty("Accept", type) }
        try {
            return when (val status = connection.responseCode) {
                HttpURLConnection.HTTP_OK -> connection.inputStream.bufferedReader().use { reader ->
                    val text = StringBuilder()
                    val part = CharArray(8 * 1024)
                    while (true) {
                        val count = reader.read(part)
                        if (count < 0) break
                        text.append(part, 0, count)
                        check(text.length <= MOST_CHARS) { "The release list is too long" }
                    }
                    text.toString()
                }
                HttpURLConnection.HTTP_NOT_FOUND -> null
                else -> error("GitHub Releases returned HTTP $status")
            }
        } finally {
            connection.disconnect()
        }
    }
}

/** The part of a release text one reader needs: short plain lines in their language. */
internal object ReleaseNotes {
    private const val MOST_LINES = 12
    private val persianLetter = Regex("[\\u0600-\\u06FF]")
    private val latinWord = Regex("[A-Za-z]{2,}")
    private val picture = Regex("!\\[[^]]*]\\([^)]*\\)")
    private val link = Regex("\\[([^]]+)]\\([^)]*\\)")
    private val tag = Regex("<[^>]+>")
    private val mark = Regex("^\\s*(?:[-*+•]|\\d+[.)])\\s+")
    private val noise = Regex("(?i)full changelog|sha-?256|https?://|^[|:\\-\\s]+$|\\.apk\\b|\\.msi\\b|\\.exe\\b|\\.zip\\b")

    fun lines(text: String, persian: Boolean): List<String> {
        val all = text.lineSequence()
            .filterNot { it.trimStart().startsWith("#") || it.trimStart().startsWith("|") || it.trimStart().startsWith("```") }
            .map { plain(it) }
            .filter { it.isNotEmpty() && !noise.containsMatchIn(it) }
            .toList()
        val (own, other) = all.partition { persianLetter.containsMatchIn(it) == persian }
        val readable = own.ifEmpty { other }.filter { persianLetter.containsMatchIn(it) || latinWord.containsMatchIn(it) }
        return readable.take(MOST_LINES)
    }

    private fun plain(line: String): String = line
        .replace(picture, "").replace(link, "$1").replace(tag, "").replace(mark, "")
        .replace("**", "").replace("__", "").replace("`", "").trim()
}
