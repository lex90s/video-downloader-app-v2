package com.lex90s.videodownloader

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI

/**
 * The websites the Uptodown version of the app refuses to download from:
 * YouTube and Patreon. Uptodown doesn't accept apps that download from
 * services that sell paid content.
 *
 * In the other versions [isOn] is false, and nothing in this file has any
 * effect. The switch is BLOCK_PAID_SITES in app/build.gradle.kts.
 *
 * A link is checked in three places, because a video from a blocked site can
 * hide behind a link that looks like something else:
 *  1. The link itself, and every address it forwards to ([leadsToBlockedSite]).
 *  2. The videos found on a page, which leaves out embedded ones ([isBlocked]).
 *  3. yt-dlp, right before it downloads a video ([engineFilter]).
 */
object BlockedSites {

    /** True only in the version for Uptodown. */
    val isOn: Boolean = BuildConfig.BLOCK_PAID_SITES

    /** The web addresses the blocked sites use. Sub-sites such as "m.youtube.com" count too. */
    private val DOMAINS = listOf(
        "youtube.com", "youtu.be", "youtube-nocookie.com", "youtubekids.com",
        "googlevideo.com", // where YouTube keeps its video files
        "patreon.com",
        "patreonusercontent.com", // where Patreon keeps its video files
    )

    /** What yt-dlp calls the blocked sites. */
    private val ENGINE_NAMES = listOf("Youtube", "Patreon")

    /** Most times we follow a link that forwards to another link. */
    private const val MAX_FORWARDS = 8

    /**
     * Tells yt-dlp to skip every video from a blocked site ("!*=" means
     * "doesn't contain", and "&" means every condition must hold).
     */
    val engineFilter: String = ENGINE_NAMES.joinToString(" & ") { "extractor_key!*=$it" }

    /** True if [url] is an address on a blocked site. */
    fun isBlocked(url: String): Boolean =
        isOn && DOMAINS.any { SharedLink.isFrom(url, it) }

    /** True if [entry], a video yt-dlp found on a page, comes from a blocked site. */
    fun isBlocked(entry: JSONObject): Boolean {
        if (!isOn) return false
        val engine = entry.optString("ie_key") + " " + entry.optString("extractor_key")
        return ENGINE_NAMES.any { engine.contains(it, ignoreCase = true) } ||
            isBlocked(entry.optString("url")) || isBlocked(entry.optString("webpage_url"))
    }

    /**
     * True if [url] is on a blocked site or forwards to one, like a shortened
     * link does. This asks the website where the link goes, so don't call it
     * from the screen's own thread. If the website doesn't answer, this returns
     * false and [engineFilter] still does its check later.
     */
    fun leadsToBlockedSite(url: String): Boolean {
        if (!isOn) return false
        var address = url
        repeat(MAX_FORWARDS) {
            if (isBlocked(address)) return true
            address = try {
                forwardOf(address)
            } catch (e: Exception) {
                null
            } ?: return false
        }
        return isBlocked(address)
    }

    /** The address that [address] forwards to, or null if it's an ordinary page. */
    private fun forwardOf(address: String): String? {
        // Android doesn't let the app open "http://" pages, so ask over "https://".
        val secure = URI(address.replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "https://"))
        val connection = secure.toURL().openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            if (connection.responseCode !in 300..399) return null
            return connection.getHeaderField("Location")?.let { secure.resolve(it).toString() }
        } finally {
            connection.disconnect()
        }
    }
}
