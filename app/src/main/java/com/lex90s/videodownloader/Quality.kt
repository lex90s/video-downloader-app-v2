package com.lex90s.videodownloader

import android.content.Context

/**
 * How sharp (and how big) a downloaded video should be.
 *
 * Lower qualities make smaller files, which saves phone storage and mobile data.
 * [height] is the most lines of picture we ask for, like the "720" in "720p".
 * Best has no limit: it takes the sharpest version the site has.
 */
enum class Quality(val label: String, val height: Int?) {
    BEST("Best", null),
    P1080("1080p", 1080),
    P720("720p", 720),
    P480("480p", 480),
    P360("360p", 360);

    companion object {
        private const val PREFS = "downloader"
        private const val KEY = "quality"

        /** The quality chosen last time, so you don't have to pick it again. */
        fun remembered(context: Context): Quality {
            val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            return entries.firstOrNull { it.name == saved } ?: BEST
        }

        /** Remembers [quality] for next time. */
        fun remember(context: Context, quality: Quality) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY, quality.name).apply()
        }

        /** Reads a quality back from its [name], or Best if it's missing or unknown. */
        fun fromName(name: String?): Quality = entries.firstOrNull { it.name == name } ?: BEST
    }
}
