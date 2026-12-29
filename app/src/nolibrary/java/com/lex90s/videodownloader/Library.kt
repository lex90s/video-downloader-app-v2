package com.lex90s.videodownloader

import android.content.Context
import androidx.compose.runtime.Composable

// The versions without a video library ("foss" and "ads") use this file. The
// "uptodown" version has the real one in src/uptodown/. Both files must offer
// the same things (Library.remember and LibraryButton), so the rest of the app
// works the same with either one.

/** Would note which page a video came from. There's no library here, so it does nothing. */
object Library {
    fun remember(context: Context, page: String, videos: List<SavedVideo>) {}
}

/** Would show the "Your videos" button on the home screen. Shows nothing here. */
@Composable
fun LibraryButton() {}
