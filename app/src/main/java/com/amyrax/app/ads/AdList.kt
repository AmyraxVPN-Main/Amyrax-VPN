package com.amyrax.app.ads

import com.amyrax.app.update.isVersionNewer
import java.net.URI
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import org.json.JSONArray
import org.json.JSONObject

/** Where an ad may stand. Each place is at the end of what a page is for, never in between and never over it. */
internal enum class AdPlace(val key: String) {
    /** Below the choices of the home page; in a roomy window at the foot of the side bar. */
    HOME("home"),
    TOOLS("tools"),
    CONFIGS("configs"),
}

/** Words in the languages of the app. One of them may be missing. */
internal data class AdWords(val persian: String?, val english: String?) {
    fun of(persian: Boolean): String? = if (persian) this.persian ?: english else english ?: this.persian
}

internal data class Ad(
    val id: String,
    val places: Set<AdPlace>,
    val title: AdWords,
    val text: AdWords?,
    val button: AdWords?,
    val link: String,
    /** A square picture, and a wide one for where there is room. Names of files beside the list. */
    val icon: String?,
    val banner: String?,
    val from: Long?,
    val until: Long?,
    val systems: Set<String>?,
    val languages: Set<String>?,
    val oldest: String?,
    val newest: String?,
    val weight: Int,
    /** How long it stays away from someone who closed it. */
    val restDays: Int,
) {
    val pictures: List<String> get() = listOfNotNull(icon, banner)

    fun isFor(who: AdReader, now: Long): Boolean =
        (from == null || now >= from) && (until == null || now < until) &&
            (systems == null || who.system in systems) &&
            (languages == null || (if (who.persian) "fa" else "en") in languages) &&
            (oldest == null || !isVersionNewer(oldest, who.version)) &&
            (newest == null || !isVersionNewer(who.version, newest))
}

internal data class AdReader(val system: String, val version: String, val persian: Boolean)

/**
 * The ads that the owner has switched on, as they stand in one small file on the app's GitHub page. Versions of the app
 * that are years old read the same file, so [parse] skips what it does not know, and drops an ad that is not quite right
 * instead of showing half of it. No file, an empty one and `"enabled": false` all mean that there is nothing to show.
 */
internal class AdList(val ads: List<Ad>) {
    /** The one ad for a place. [draw], from 0 to 1, stays the same while the app runs, so that nothing changes under the eyes. */
    fun pick(place: AdPlace, who: AdReader, now: Long, draw: Double, isResting: (Ad) -> Boolean = { false }): Ad? {
        val able = ads.filter { place in it.places && it.isFor(who, now) && !isResting(it) }
        var left = draw.coerceIn(0.0, 0.999999) * able.sumOf { it.weight }
        for (ad in able) {
            left -= ad.weight
            if (left < 0) return ad
        }
        return able.lastOrNull()
    }

    companion object {
        val NONE = AdList(emptyList())

        /** Raised only when old versions could no longer make sense of the file. They then show nothing. */
        const val FORMAT = 1
        const val MOST_ADS = 40
        private const val TITLE = 60
        private const val TEXT = 140
        private const val BUTTON = 24
        private const val DAY_MS = 86_400_000L
        private val idShape = Regex("[A-Za-z0-9_-]{1,64}")
        private val pictureShape = Regex("(?:[A-Za-z0-9_-][A-Za-z0-9._-]{0,99}/){0,3}[A-Za-z0-9_-][A-Za-z0-9._-]{0,99}\\.(?:png|jpg|jpeg|webp)")
        private val unseen = Regex("[\\p{Cntrl}\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]+")
        private val spaces = Regex("\\s+")

        /** Null when this is not the list at all, such as the page of a filter. */
        fun parse(text: String): AdList? {
            val root = runCatching { JSONObject(text) }.getOrNull() ?: return null
            if (!root.has("format")) return null
            if (root.optInt("format") != FORMAT || !root.optBoolean("enabled", false)) return NONE
            val entries = root.optJSONArray("ads") ?: return NONE
            val ads = (0 until minOf(entries.length(), MOST_ADS)).mapNotNull { index ->
                entries.optJSONObject(index)?.let { runCatching { ad(it) }.getOrNull() }
            }
            return AdList(ads.distinctBy(Ad::id))
        }

        private fun ad(from: JSONObject): Ad? {
            if (!from.optBoolean("enabled", true)) return null
            val places = strings(from.optJSONArray("places")).orEmpty().mapNotNullTo(linkedSetOf()) { key -> AdPlace.entries.firstOrNull { it.key == key } }
            if (places.isEmpty()) return null
            return Ad(
                id = from.getString("id").also { require(idShape.matches(it)) },
                places = places,
                title = words(from, "title", TITLE) ?: return null,
                text = words(from, "text", TEXT),
                button = words(from, "button", BUTTON),
                link = link(from.getString("link")) ?: return null,
                icon = picture(from, "icon"),
                banner = picture(from, "banner"),
                from = moment(from, "from", endOfDay = false),
                until = moment(from, "until", endOfDay = true),
                systems = strings(from.optJSONArray("systems")),
                languages = strings(from.optJSONArray("languages")),
                oldest = version(from, "minVersion"),
                newest = version(from, "maxVersion"),
                weight = from.optInt("weight", 1).coerceIn(1, 100),
                restDays = from.optInt("restDays", 7).coerceIn(1, 90),
            )
        }

        private fun words(from: JSONObject, key: String, most: Int): AdWords? {
            val both = from.optJSONObject(key) ?: return null
            fun one(language: String) = (both.opt(language) as? String)?.replace(unseen, " ")?.replace(spaces, " ")?.trim()
                ?.takeIf { it.isNotEmpty() }?.let { if (it.length <= most) it else it.take(most - 1).trimEnd() + "…" }
            return AdWords(one("fa"), one("en")).takeIf { it.persian != null || it.english != null }
        }

        /** Only pages of the web, and none that hides another address in front of its name. */
        private fun link(address: String): String? {
            val uri = URI(address.trim())
            return uri.toString().takeIf {
                uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrEmpty() && uri.userInfo == null && it.length <= 500
            }
        }

        private fun picture(from: JSONObject, key: String): String? = (from.opt(key) as? String)?.takeIf(pictureShape::matches)

        private fun strings(from: JSONArray?): Set<String>? =
            from?.let { list -> (0 until list.length()).mapNotNullTo(linkedSetOf()) { (list.opt(it) as? String)?.lowercase(Locale.ROOT) } }?.takeIf { it.isNotEmpty() }

        private fun version(from: JSONObject, key: String): String? = given(from, key)?.also { require(Regex("\\d+(\\.\\d+)+").matches(it)) }

        /** A day, which is meant with all of its hours, or a moment. Both in universal time. What cannot be read is an error. */
        private fun moment(from: JSONObject, key: String, endOfDay: Boolean): Long? {
            val text = given(from, key) ?: return null
            read(text, "yyyy-MM-dd")?.let { return if (endOfDay) it + DAY_MS else it }
            return requireNotNull(read(text, "yyyy-MM-dd'T'HH:mm:ss'Z'"))
        }

        private fun given(from: JSONObject, key: String): String? = if (from.isNull(key)) null else from.getString(key).trim().takeIf { it.isNotEmpty() }

        private fun read(text: String, shape: String): Long? {
            val at = ParsePosition(0)
            val format = SimpleDateFormat(shape, Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC"); isLenient = false }
            return format.parse(text, at)?.time?.takeIf { at.index == text.length }
        }
    }
}
