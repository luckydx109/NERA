package com.adshield.app.browser

import java.net.URLEncoder

/**
 * The decisions behind the Ad-free Web browser, kept free of Android classes so they can be
 * unit tested.
 */
object BrowserRules {

    const val YOUTUBE = "https://m.youtube.com/"
    const val GOOGLE = "https://www.google.com/"

    private val VIDEO_AD_PATHS = listOf(
        "/pagead/",
        "/ptracking",
        "/api/stats/ads",
        "/get_midroll_info",
        "/youtubei/v1/player/ad_break"
    )

    /**
     * YouTube serves some advert requests from the same host as the video, so a list of website
     * names can't catch them. Inside this browser the full address is visible, so they are
     * matched by path as well.
     */
    fun isVideoAdRequest(host: String, path: String): Boolean {
        val h = host.lowercase()
        val videoHost = isOn(h, "youtube.com") || isOn(h, "youtube-nocookie.com") || isOn(h, "google.com")
        return videoHost && VIDEO_AD_PATHS.any { path.startsWith(it) }
    }

    /** Turns whatever was typed in the address bar into a secure address, or a search. */
    fun toAddress(input: String): String? {
        val text = input.trim()
        if (text.isEmpty()) return null
        if (text.startsWith("https://", ignoreCase = true)) return text
        if (text.startsWith("http://", ignoreCase = true)) return "https://" + text.substring(7)
        if (looksLikeAddress(text)) return "https://$text"
        return "https://www.google.com/search?q=" + URLEncoder.encode(text, "UTF-8")
    }

    private fun looksLikeAddress(text: String): Boolean {
        if (text.any { it.isWhitespace() }) return false
        val host = text.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':')
        if ('@' in host) return false
        val ending = host.substringAfterLast('.', "")
        return host.indexOf('.') > 0 && ending.length >= 2 && ending.all { it.isLetter() }
    }

    private fun isOn(host: String, domain: String): Boolean = host == domain || host.endsWith(".$domain")
}
