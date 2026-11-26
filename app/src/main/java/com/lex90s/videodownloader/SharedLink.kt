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

    /**
     * The app doesn't download from YouTube: Google Play doesn't allow apps that
     * download YouTube videos. These are all the addresses YouTube links use,
     * including "m." (phones), "music." (YouTube Music), Shorts, and the short
     * "youtu.be" links the YouTube app shares.
     */
    private val YOUTUBE_DOMAINS = listOf("youtube.com", "youtu.be", "youtube-nocookie.com")

    /** True if [url] is a YouTube link. */
    fun isYouTube(url: String): Boolean {
        val host = hostOf(url) ?: return false
        return YOUTUBE_DOMAINS.any { isSite(host, it) }
    }

    /** Returns a friendly site name for [url], e.g. "TikTok", or null if unknown. */
    fun siteName(url: String): String? {
        val host = hostOf(url) ?: return null

        return when {
            isSite(host, "tiktok.com") -> "TikTok"
            isSite(host, "instagram.com") -> "Instagram"
            isSite(host, "x.com") || isSite(host, "twitter.com") -> "X"
            isSite(host, "tumblr.com") -> "Tumblr"
            else -> null
        }
    }

    /**
     * Puts "a" or "an" in front of a site name, going by how it sounds:
     * "an X", "an Instagram", but "a TikTok".
     */
    fun withArticle(site: String): String {
        val soundsLikeVowel = site.first().lowercaseChar() in "aeiou" || site == "X"
        return if (soundsLikeVowel) "an $site" else "a $site"
    }
}
