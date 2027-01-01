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
        Regex("""^https?://([^/?#\\]+)""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.get(1)
            ?.substringAfterLast('@') // drop a "name:password@" part
            ?.substringBefore(':') // drop a port number
            ?.trimEnd('.')?.lowercase()

    /** True if [host] is [domain] itself or one of its sub-sites, e.g. "vm.tiktok.com". */
    private fun isSite(host: String, domain: String) = host == domain || host.endsWith(".$domain")

    /** True if [url] is an address on [domain] or one of its sub-sites. */
    fun isFrom(url: String, domain: String): Boolean {
        val host = hostOf(url) ?: return false
        return isSite(host, domain)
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

    /**
     * True if [url] points at exactly one YouTube video. Links to channels and
     * playlists, or to a video inside a playlist, aren't: those show a list.
     */
    fun isSingleVideo(url: String): Boolean {
        val host = hostOf(url) ?: return false
        val path = url.substringAfter("://").substringAfter('/', "").substringBefore('#')
        val page = path.substringBefore('?').trimEnd('/')
        val settings = path.substringAfter('?', "").split('&')
        if (settings.any { it.startsWith("list=") }) return false
        return when {
            isSite(host, "youtu.be") -> page.isNotEmpty() && '/' !in page
            isSite(host, "youtube.com") ->
                (page == "watch" && settings.any { it.startsWith("v=") && it.length > 2 }) ||
                    Regex("(shorts|live)/[^/]+").matches(page)
            else -> false
        }
    }

    private val SINGLE_POST_DOMAINS =
        listOf("tiktok.com", "instagram.com", "x.com", "twitter.com", "tumblr.com")
}

