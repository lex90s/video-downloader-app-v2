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

    /** Returns a friendly site name for [url], e.g. "TikTok", or null if unknown. */
    fun siteName(url: String): String? {
        val host = Regex("""^https?://([^/:?#]+)""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.get(1)?.lowercase() ?: return null

        fun isSite(domain: String) = host == domain || host.endsWith(".$domain")

        return when {
            isSite("tiktok.com") -> "TikTok"
            isSite("instagram.com") -> "Instagram"
            isSite("x.com") || isSite("twitter.com") -> "X"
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
