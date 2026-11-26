package com.lex90s.videodownloader

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI

/**
 * Finds the videos in a Tumblr post ourselves, instead of leaving it to yt-dlp.
 *
 * Why: yt-dlp's Tumblr support opens the old "blogname.tumblr.com" address
 * while pretending to be WhatsApp. Tumblr now hangs up on those requests, which
 * is the "Remote end closed connection" error. The normal www.tumblr.com post
 * page still works, and it contains the post's details, including the direct
 * address of each video file. We read those addresses and hand them to yt-dlp,
 * which then just downloads a plain video file.
 */
object Tumblr {

    /** A Tumblr post, identified by the blog's name and the post's number. */
    data class Post(val blog: String, val id: String)

    /** Pretend to be Chrome on an Android phone, so Tumblr sends the normal page. */
    private const val BROWSER_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    /** "www.tumblr.com/blogname/123456…" or "tumblr.com/blogname/123456…" */
    private val newStyle = Regex(
        """^https?://(?:www\.)?tumblr\.com/([a-z0-9-]+)/(\d+)(?:[/?#]|$)""",
        RegexOption.IGNORE_CASE,
    )

    /** "blogname.tumblr.com/post/123456…" (the older style of link). */
    private val oldStyle = Regex(
        """^https?://([a-z0-9-]+)\.tumblr\.com/(?:post|video)/(\d+)(?:[/?#]|$)""",
        RegexOption.IGNORE_CASE,
    )

    /** The page's built-in data, which holds the post and its videos. */
    private val pageData = Regex(
        """<script[^>]*id="___INITIAL_STATE___"[^>]*>([\s\S]*?)</script>""",
    )

    /** Returns the post that [url] points to, or null if it isn't a Tumblr post link. */
    fun postOf(url: String): Post? {
        val match = newStyle.find(url) ?: oldStyle.find(url) ?: return null
        val (blog, id) = match.destructured
        if (blog.equals("www", ignoreCase = true)) return null
        return Post(blog.lowercase(), id)
    }

    /**
     * Returns the address of every video in [post]: a direct video file for
     * videos uploaded to Tumblr, or the original page for videos embedded from
     * other sites. Returns an empty list if the post has no videos.
     * Throws an exception if the page can't be read.
     */
    fun findVideos(post: Post): List<String> =
        videosInPage(downloadPage("https://www.tumblr.com/${post.blog}/${post.id}"))

    /** Reads the video addresses out of a Tumblr post's web page. */
    internal fun videosInPage(page: String): List<String> {
        val json = pageData.find(page)?.groupValues?.get(1)
            ?: throw Exception("Couldn't read the Tumblr page.")
        val postData = JSONObject(json)
            .optJSONObject("PeeprRoute")
            ?.optJSONObject("initialTimeline")
            ?.optJSONArray("objects")
            ?.optJSONObject(0)
            ?: throw Exception("Couldn't find the post on the Tumblr page.")

        // A post's own content, plus the content of the posts it reblogs.
        val blockLists = mutableListOf<JSONArray>()
        postData.optJSONArray("content")?.let { blockLists.add(it) }
        postData.optJSONArray("trail")?.let { trail ->
            for (i in 0 until trail.length()) {
                trail.optJSONObject(i)?.optJSONArray("content")?.let { blockLists.add(it) }
            }
        }

        val videos = mutableListOf<String>()
        for (blocks in blockLists) {
            for (i in 0 until blocks.length()) {
                val block = blocks.optJSONObject(i) ?: continue
                if (block.optString("type") != "video") continue
                // "url" is the best-quality file (or the other site's page);
                // "media.url" is a smaller copy, used if "url" is missing.
                val address = block.optString("url").ifBlank {
                    block.optJSONObject("media")?.optString("url").orEmpty()
                }
                if (address.startsWith("http") && address !in videos) videos.add(address)
            }
        }
        return videos
    }

    /** Downloads the web page at [address] and returns its text. */
    private fun downloadPage(address: String): String {
        val connection = URI(address).toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("User-Agent", BROWSER_USER_AGENT)
            connection.setRequestProperty("Accept-Language", "en-US,en;q=0.9")
            val status = connection.responseCode
            if (status == 404) throw Exception("Tumblr says this post doesn't exist (HTTP 404).")
            if (status !in 200..299) throw Exception("Tumblr answered with HTTP error $status.")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
