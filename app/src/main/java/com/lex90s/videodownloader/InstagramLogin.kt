package com.lex90s.videodownloader

import android.content.Context
import android.webkit.CookieManager
import java.io.File

/**
 * Remembers your Instagram login so yt-dlp can download videos that are only
 * visible to logged-in people.
 *
 * When you log in on Instagram's own page inside the app, Instagram gives the
 * app "cookies": small pieces of text that prove you're logged in. We save them
 * in a file that only this app can read, in the format yt-dlp understands, and
 * hand that file to yt-dlp for Instagram links. Your password is never stored.
 */
object InstagramLogin {

    private const val INSTAGRAM = "https://www.instagram.com"

    fun cookiesFile(context: Context) = File(context.filesDir, "instagram_cookies.txt")

    fun isLoggedIn(context: Context) = cookiesFile(context).exists()

    /**
     * Copies Instagram's cookies from the login page into the cookies file.
     * Returns true if you're logged in (Instagram's "sessionid" cookie is there).
     */
    fun saveFromWebView(context: Context): Boolean {
        val cookies = CookieManager.getInstance().getCookie(INSTAGRAM) ?: return false
        if (!cookies.contains("sessionid=")) return false

        // Cookies arrive as "name1=value1; name2=value2". yt-dlp wants one line
        // per cookie, in the "Netscape cookie file" layout with tabs between parts.
        val oneYearFromNow = System.currentTimeMillis() / 1000 + 365L * 24 * 60 * 60
        val lines = cookies.split(";").mapNotNull { pair ->
            val name = pair.substringBefore("=").trim()
            val value = pair.substringAfter("=", "").trim()
            if (name.isEmpty()) null
            else listOf(".instagram.com", "TRUE", "/", "TRUE", oneYearFromNow, name, value)
                .joinToString("\t")
        }
        cookiesFile(context).writeText(
            "# Netscape HTTP Cookie File\n" + lines.joinToString("\n") + "\n"
        )
        return true
    }

    /** Forgets the login, both in the app and in the login page. */
    fun logOut(context: Context) {
        cookiesFile(context).delete()
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
    }
}
