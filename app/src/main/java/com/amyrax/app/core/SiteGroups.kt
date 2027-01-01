// SPDX-License-Identifier: AGPL-3.0-only

package com.amyrax.app.core

/**
 * Which hosts belong to one service. A page, its videos and its login must leave through the same exit:
 * YouTube, for one, ties every video link to the address the page was opened from.
 */
internal object SiteGroups {
    /**
     * Everything reached by a bare address. Nothing tells which service it is, so all of them stay together:
     * split up, a page and its videos could end up on two exits.
     */
    const val BARE_ADDRESS = "ip"

    private val SERVICE_GROUPS: Map<String, String> = listOf(
        "meta" to listOf(
            "instagram.com", "cdninstagram.com", "fbcdn.net", "facebook.com", "facebook.net",
            "fb.com", "fb.me", "fbsbx.com", "messenger.com", "m.me", "whatsapp.com",
            "whatsapp.net", "wa.me", "threads.net", "threads.com", "meta.com",
        ),
        "google" to listOf(
            "google.com", "googleapis.com", "gstatic.com", "googleusercontent.com",
            "googlevideo.com", "youtube.com", "youtu.be", "ytimg.com", "ggpht.com",
            "youtube-nocookie.com", "gvt1.com", "gvt2.com", "gvt3.com", "android.com",
            "gmail.com", "googlesyndication.com", "doubleclick.net", "google-analytics.com",
            "googletagmanager.com", "app-measurement.com", "withgoogle.com",
        ),
        "telegram" to listOf(
            "telegram.org", "t.me", "telegram.me", "telesco.pe", "cdn-telegram.org", "tdesktop.com",
        ),
        "x" to listOf("x.com", "twitter.com", "twimg.com", "t.co"),
        "tiktok" to listOf(
            "tiktok.com", "tiktokcdn.com", "tiktokv.com", "tiktokcdn-us.com", "byteoversea.com",
            "ibytedtos.com", "ibyteimg.com", "muscdn.com", "musical.ly",
        ),
        "apple" to listOf("apple.com", "icloud.com", "mzstatic.com", "apple-cloudkit.com", "cdn-apple.com", "aaplimg.com"),
        "microsoft" to listOf(
            "microsoft.com", "live.com", "office.com", "office.net", "microsoftonline.com",
            "msftauth.net", "outlook.com", "skype.com", "msn.com", "bing.com",
        ),
        "netflix" to listOf("netflix.com", "nflxvideo.net", "nflximg.net", "nflxext.com", "nflxso.net"),
        "spotify" to listOf("spotify.com", "scdn.co", "spotifycdn.com"),
        "discord" to listOf("discord.com", "discord.gg", "discordapp.com", "discordapp.net", "discord.media"),
        "reddit" to listOf("reddit.com", "redd.it", "redditmedia.com", "redditstatic.com"),
        "snapchat" to listOf("snapchat.com", "sc-cdn.net"),
        "paypal" to listOf("paypal.com", "paypalobjects.com"),
    ).flatMap { (group, domains) -> domains.map { it to group } }.toMap()

    private val SECOND_LEVEL = setOf("co", "com", "net", "org", "gov", "edu", "ac", "or", "ne", "go")
    private val IPV4 = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")

    fun of(target: String): String {
        val host = target.trim().trimEnd('.').lowercase().removePrefix("[").removeSuffix("]")
        if (host.isEmpty()) return BARE_ADDRESS
        if (host.contains(':') || IPV4.matches(host)) return BARE_ADDRESS
        val labels = host.split('.').filter { it.isNotEmpty() }
        for (start in labels.indices) {
            val suffix = labels.subList(start, labels.size).joinToString(".")
            SERVICE_GROUPS[suffix]?.let { return it }
        }
        if (isGoogleCountryDomain(labels)) return "google"
        return registrable(labels)
    }

    private fun isGoogleCountryDomain(labels: List<String>): Boolean {
        val n = labels.size
        if (n >= 2 && labels[n - 2] == "google") return true
        return n >= 3 && labels[n - 3] == "google" && labels[n - 2] in setOf("co", "com")
    }

    private fun registrable(labels: List<String>): String {
        val n = labels.size
        if (n <= 2) return labels.joinToString(".")
        val take = if (labels[n - 1].length == 2 && labels[n - 2] in SECOND_LEVEL) 3 else 2
        return labels.subList(n - take, n).joinToString(".")
    }
}
