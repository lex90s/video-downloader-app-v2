package com.lex90s.videodownloader

/**
 * Works out which web link was shared and which site it comes from.
 *
 * Apps don't always share a bare link. TikTok, for example, shares text like
 * "Check out this video! https://vm.tiktok.com/abc123/", so we search the
 * text for the first thing that looks like a web address.
 */
object SharedLink {

    /** Matches anything starting with http:// or https:// up to the next space. */
    private val urlPattern = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)

    /** Returns the first web link in [text], or null if there isn't one. */
    fun findUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        // Trim punctuation that often sits right after a link in a sentence.
        return urlPattern.find(text)?.value?.trimEnd('.', ',', ')', '!', '?')
    }

    /**
     * Returns the link in what you typed or pasted into the home screen's box,
     * or null if it doesn't look like one. "example.com/page" (without
     * https://) counts as a link too.
     */
    fun fromTyped(text: String): String? {
        findUrl(text)?.let { return it }
        val trimmed = text.trim()
        val looksLikeAddress = trimmed.isNotEmpty() && ' ' !in trimmed &&
            Regex("""^[a-z0-9-]+(\.[a-z0-9-]+)+([/?#].*)?$""", RegexOption.IGNORE_CASE).matches(trimmed)
        return if (looksLikeAddress) "https://$trimmed" else null
    }

    /** Returns the website part of [url], e.g. "vm.tiktok.com", or null if there isn't one. */
    private fun hostOf(url: String): String? =
        Regex("""^https?://([^/:?#]+)""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.get(1)?.lowercase()

    /** True if [host] is [domain] itself or one of its sub-sites, e.g. "m.youtube.com". */
    private fun isSite(host: String, domain: String) = host == domain || host.endsWith(".$domain")

    /** Returns the site [url] is from if the app refuses it (see [BlockedSite]), or null. */
    fun blockedSite(url: String): BlockedSite? {
        val host = hostOf(url) ?: return null
        return BlockedSite.entries.firstOrNull { site -> site.domains.any { isSite(host, it) } }
    }

    /**
     * True if [url] is from a site whose links always point at one post (the
     * big social media apps). For those there's nothing to choose from, so the
     * screen shows the Download button straight away. This only changes how the
     * screen behaves: the site's name is never shown.
     */
    fun isSinglePostSite(url: String): Boolean {
        val host = hostOf(url) ?: return false
        return SINGLE_POST_DOMAINS.any { isSite(host, it) }
    }

    private val SINGLE_POST_DOMAINS =
        listOf("tiktok.com", "instagram.com", "x.com", "twitter.com", "tumblr.com")
}

/**
 * Sites the app refuses to download from. Sharing a link from one of them
 * shows a "<site> isn't supported" screen instead.
 *
 * [domains] are the web addresses the site's links use (sub-sites such as
 * "m." count too). [engineName] is how yt-dlp names the site internally, used
 * to also skip videos that only turn out to be from the site once yt-dlp
 * opens them (a shortened link, or a page with the video embedded in it).
 */
enum class BlockedSite(val siteName: String, val domains: List<String>, val engineName: String) {
    /**
     * Google Play doesn't allow apps that download YouTube videos. These are
     * all the addresses YouTube links use, including "m." (phones), "music."
     * (YouTube Music), Shorts, and the short "youtu.be" links the YouTube app shares.
     */
    YouTube("YouTube", listOf("youtube.com", "youtu.be", "youtube-nocookie.com"), "Youtube"),

    /** Patreon videos are paid creators' content. "patreonusercontent.com" holds its video files. */
    Patreon("Patreon", listOf("patreon.com", "patreonusercontent.com"), "Patreon"),
}
