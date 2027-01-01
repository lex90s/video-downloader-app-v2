package com.lex90s.videodownloader

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.util.AtomicFile
import android.util.Log
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

// The video library, ONLY in the "uptodown" version. The other versions use
// src/nolibrary/.../Library.kt instead, which does nothing.
//
// It's an extra: downloading works exactly the same whether you ever open it
// or not. The only way in is the "Your videos" button on the home screen.

/** A saved video as the library shows it. [seconds] is its length, or 0 if unknown. */
data class LibraryVideo(val id: Long, val uri: Uri, val title: String, val seconds: Long)

/**
 * What the library remembers besides the videos themselves: your [folders],
 * the web [pages] videos came from, which folder each video is in ([folderOf]),
 * and the [names] you gave videos yourself. Videos are looked up by the number Android's gallery gives them.
 */
data class LibraryNotes(
    val folders: List<String> = emptyList(),
    val pages: Map<Long, String> = emptyMap(),
    val folderOf: Map<Long, String> = emptyMap(),
    val names: Map<Long, String> = emptyMap(),
) {
    /** The name to show for [video]: yours, or else the one it was saved with. */
    fun nameOf(video: LibraryVideo): String = names[video.id] ?: video.title
}

/**
 * Keeps track of the videos saved with the app.
 *
 * The videos stay in the phone's gallery and are never copied or moved. The
 * list is read from the gallery each time, so videos saved before the library
 * existed show up too, and ones you delete in the gallery disappear here.
 * Library folders, and names you give videos, only exist inside the app.
 */
object Library {

    private val _notes = MutableStateFlow(LibraryNotes())

    /** The folders and page links, kept up to date for the screen. */
    val notes: StateFlow<LibraryNotes> = _notes.asStateFlow()

    private var isLoaded = false

    /**
     * Notes that [videos] were downloaded from the web page [page]. Called after
     * every download. If it fails, the video is still saved, just without its link.
     */
    fun remember(context: Context, page: String, videos: List<SavedVideo>) {
        try {
            change(context) { notes ->
                notes.copy(pages = notes.pages + videos.map { ContentUris.parseId(it.uri) to page })
            }
        } catch (e: Exception) {
            Log.w("Library", "Couldn't note where a video came from", e)
        }
    }

    /** Reads the notes from the phone's storage, the first time they're needed. */
    @Synchronized
    fun load(context: Context) {
        if (isLoaded) return
        val file = file(context)
        if (file.baseFile.exists()) {
            try {
                _notes.value = fromJson(String(file.readFully()))
            } catch (e: Exception) {
                // Damaged file: start again. The videos themselves aren't affected.
                Log.w("Library", "Couldn't read the library's notes", e)
            }
        }
        isLoaded = true
    }

    /** Applies [edit] to the notes and saves them. Only one change happens at a time. */
    @Synchronized
    private fun change(context: Context, edit: (LibraryNotes) -> LibraryNotes) {
        load(context)
        val changed = edit(_notes.value)
        val file = file(context)
        // AtomicFile keeps the old notes if the phone switches off halfway.
        val output = file.startWrite()
        try {
            output.write(toJson(changed).toByteArray())
            file.finishWrite(output)
        } catch (e: Exception) {
            file.failWrite(output)
            throw e
        }
        _notes.value = changed
    }

    /** Adds a folder called [name], unless there already is one. */
    fun addFolder(context: Context, name: String) = change(context) { notes ->
        if (name in notes.folders) notes
        else notes.copy(folders = (notes.folders + name).sortedBy { it.lowercase() })
    }

    /** Removes the folder [name]. The videos in it are kept, without a folder. */
    fun removeFolder(context: Context, name: String) = change(context) { notes ->
        notes.copy(
            folders = notes.folders - name,
            folderOf = notes.folderOf.filterValues { it != name },
        )
    }

    /** Puts the videos with numbers [ids] in [folder], or takes them out of their folders if null. */
    fun putInFolder(context: Context, ids: Set<Long>, folder: String?) = change(context) { notes ->
        notes.copy(
            folderOf = if (folder == null) notes.folderOf - ids
            else notes.folderOf + ids.associateWith { folder }
        )
    }

    /** Shows [video] as [name] from now on. An empty name brings back the one it was saved with. */
    fun rename(context: Context, video: LibraryVideo, name: String) = change(context) { notes ->
        val tidy = name.trim()
        notes.copy(
            names = if (tidy.isEmpty() || tidy == video.title) notes.names - video.id
            else notes.names + (video.id to tidy)
        )
    }

    /** Deletes [video] from the phone, and what was noted about it. */
    fun delete(context: Context, video: LibraryVideo) {
        context.contentResolver.delete(video.uri, null, null)
        change(context) {
            it.copy(
                pages = it.pages - video.id,
                folderOf = it.folderOf - video.id,
                names = it.names - video.id,
            )
        }
    }

    /**
     * Lists the videos in the app's gallery folder, newest first. Android lets
     * an app see the videos it saved itself without asking for permission.
     */
    fun savedVideos(context: Context): List<LibraryVideo> {
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val found = mutableListOf<LibraryVideo>()
        context.contentResolver.query(
            collection,
            arrayOf(
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.DURATION,
            ),
            "${MediaStore.Video.Media.RELATIVE_PATH} = ?",
            arrayOf(Downloader.galleryFolder(context) + "/"),
            "${MediaStore.Video.Media.DATE_ADDED} DESC, ${MediaStore.Video.Media._ID} DESC",
        )?.use { rows ->
            while (rows.moveToNext()) {
                val id = rows.getLong(0)
                found += LibraryVideo(
                    id = id,
                    uri = ContentUris.withAppendedId(collection, id),
                    title = titleFrom(rows.getString(1).orEmpty()),
                    seconds = rows.getLong(2) / 1000,
                )
            }
        }
        return found
    }

    /**
     * Turns a file name into a title: "Cat in a box [abc123].mp4" becomes
     * "Cat in a box". The part in brackets is the website's own number for the
     * video, which the downloader adds to keep file names different.
     */
    internal fun titleFrom(fileName: String): String {
        val name = fileName.substringBeforeLast('.')
        return name.replace(Regex("""\s*\[[^\[\]]*](\s*\(\d+\))?$"""), "").ifBlank { name }
    }

    /**
     * Kept out of Android's cloud backup on purpose: on another phone the
     * gallery gives videos different numbers, so the notes would be wrong there.
     */
    private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "library.json"))

    private fun toJson(notes: LibraryNotes): String = JSONObject()
        .put("folders", JSONArray(notes.folders))
        .put("pages", JSONObject(notes.pages.mapKeys { it.key.toString() }))
        .put("folderOf", JSONObject(notes.folderOf.mapKeys { it.key.toString() }))
        .put("names", JSONObject(notes.names.mapKeys { it.key.toString() }))
        .toString()

    private fun fromJson(text: String): LibraryNotes {
        val json = JSONObject(text)
        val folders = json.getJSONArray("folders")
        fun textByNumber(key: String): Map<Long, String> {
            // Notes saved by an older version of the app don't have every part.
            val part = json.optJSONObject(key) ?: return emptyMap()
            return part.keys().asSequence().associate { it.toLong() to part.getString(it) }
        }
        return LibraryNotes(
            folders = List(folders.length()) { folders.getString(it) },
            pages = textByNumber("pages"),
            folderOf = textByNumber("folderOf"),
            names = textByNumber("names"),
        )
    }
}

/** The button on the home screen that opens the library. */
@Composable
fun LibraryButton() {
    val context = LocalContext.current
    OutlinedButton(onClick = { context.startActivity(Intent(context, LibraryActivity::class.java)) }) {
        Text("Your videos")
    }
}
