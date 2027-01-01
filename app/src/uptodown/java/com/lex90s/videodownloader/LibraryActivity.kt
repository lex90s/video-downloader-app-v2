package com.lex90s.videodownloader

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Size
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The library screen: every video saved with the app, with a search box and
 * folders. Tap a video to play it. Its ⋮ menu opens the page it came from,
 * renames it, moves it to a folder, or deletes it. To move several at once, tap
 * Select (or hold your finger on a video) and tick them. The phone's Back
 * button stops selecting, or returns home.
 */
class LibraryActivity : ComponentActivity() {

    private val library: LibraryViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val colors = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
            MaterialTheme(colorScheme = colors) {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .imePadding()
                            .padding(start = 24.dp, top = 24.dp, end = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        LibraryScreen(library, onPlay = ::play, onOpenPage = ::openPage)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Videos may have been deleted or added in the gallery in the meantime.
        library.refresh()
    }

    private fun play(video: LibraryVideo, name: String) {
        startActivity(
            Intent(this, PlayerActivity::class.java)
                .setData(video.uri)
                .putExtra(PlayerActivity.EXTRA_TITLE, name)
        )
    }

    /** Opens the web page a video came from, in the browser or that site's app. */
    private fun openPage(page: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(page)))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "No app found to open web pages.", Toast.LENGTH_SHORT).show()
        }
    }
}

/** Reads the library in the background and carries out what you choose on the screen. */
class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    /** Every saved video, newest first. Null until they've been read. */
    var videos: List<LibraryVideo>? by mutableStateOf(null)
        private set

    init {
        // A download that finishes while the library is open appears by itself.
        viewModelScope.launch {
            DownloadTracker.downloads
                .distinctUntilChangedBy { all -> all.values.count { it is DownloadState.Finished } }
                .collect { refresh() }
        }
    }

    fun refresh() = inBackground("Couldn't read your videos.") {}

    fun addFolder(name: String) =
        inBackground("Couldn't add the folder.") { Library.addFolder(it, name) }

    fun removeFolder(name: String) =
        inBackground("Couldn't delete the folder.") { Library.removeFolder(it, name) }

    fun putInFolder(ids: Set<Long>, folder: String?) =
        inBackground("Couldn't move to the folder.") {
            if (folder != null) Library.addFolder(it, folder)
            Library.putInFolder(it, ids, folder)
        }

    fun rename(video: LibraryVideo, name: String) =
        inBackground("Couldn't rename the video.") { Library.rename(it, video, name) }

    fun delete(video: LibraryVideo) =
        inBackground("Couldn't delete the video.") { Library.delete(it, video) }

    /** Does [work] off the screen's thread, then reads the videos again. */
    private fun inBackground(problem: String, work: (Context) -> Unit) {
        val context = getApplication<Application>()
        viewModelScope.launch {
            try {
                videos = withContext(Dispatchers.IO) {
                    Library.load(context)
                    work(context)
                    Library.savedVideos(context)
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Toast.makeText(context, problem, Toast.LENGTH_SHORT).show()
            }
        }
    }
}

@Composable
fun ColumnScope.LibraryScreen(
    library: LibraryViewModel,
    onPlay: (LibraryVideo, String) -> Unit,
    onOpenPage: (String) -> Unit,
) {
    val notes by Library.notes.collectAsState()
    var search by rememberSaveable { mutableStateOf("") }
    var chosenFolder by rememberSaveable { mutableStateOf<String?>(null) }
    // Which question is open on top of the screen, if any.
    var moving by remember { mutableStateOf<Set<Long>?>(null) }
    var renaming by remember { mutableStateOf<LibraryVideo?>(null) }
    var deleting by remember { mutableStateOf<LibraryVideo?>(null) }
    var addingFolder by remember { mutableStateOf(false) }
    var deletingFolder by remember { mutableStateOf<String?>(null) }
    // The ticked videos while you're selecting, or null when you're not.
    var ticked by remember { mutableStateOf<Set<Long>?>(null) }
    BackHandler(enabled = ticked != null) { ticked = null }

    val videos = library.videos.orEmpty()
    // A folder that has just been deleted can't stay chosen.
    val folder = chosenFolder?.takeIf { it in notes.folders }

    val shown = videos.filter { video ->
        (folder == null || notes.folderOf[video.id] == folder) && matches(video, notes, search)
    }
    // Only count ticked videos you can see, so nothing hidden by a search or folder is moved.
    val chosen = ticked?.let { all -> shown.map { it.id }.filter { it in all }.toSet() }

    // "Select all" sits up here, so the list doesn't jump when you start selecting.
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "Your videos",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.weight(1f),
        )
        if (chosen != null) {
            val all = shown.map { it.id }.toSet()
            TextButton(
                onClick = { ticked = if (chosen == all) emptySet() else all },
                enabled = all.isNotEmpty(),
            ) { Text(if (chosen == all && all.isNotEmpty()) "Select none" else "Select all") }
        }
        if (videos.isNotEmpty()) {
            TextButton(onClick = { ticked = if (ticked == null) emptySet() else null }) {
                Text(if (ticked == null) "Select" else "Cancel")
            }
        }
    }

    if (library.videos == null) return // Still being read.
    if (videos.isEmpty()) {
        Text("Nothing here yet", fontWeight = FontWeight.Medium)
        Text(
            "Videos you save with ${stringResource(R.string.app_name)} show up here by themselves.",
            style = MaterialTheme.typography.bodySmall,
        )
        return
    }

    OutlinedTextField(
        value = search,
        onValueChange = { search = it },
        label = { Text("Search") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.horizontalScroll(rememberScrollState()),
    ) {
        FilterChip(selected = folder == null, onClick = { chosenFolder = null }, label = { Text("All") })
        notes.folders.forEach { name ->
            FilterChip(
                selected = folder == name,
                onClick = { chosenFolder = name },
                label = { Text(name) },
            )
        }
        TextButton(onClick = { addingFolder = true }) { Text("New folder") }
    }

    if (shown.isEmpty()) {
        Text(
            if (search.isBlank()) {
                "This folder is empty. To add a video, tap All, then the video's ⋮ button."
            } else {
                "No videos match your search."
            }
        )
    }
    LazyColumn(
        modifier = Modifier.weight(1f).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(shown, key = { it.id }) { video ->
            VideoRow(
                video = video,
                name = notes.nameOf(video),
                page = notes.pages[video.id],
                isTicked = chosen?.contains(video.id),
                onToggle = {
                    val now = chosen.orEmpty()
                    ticked = if (video.id in now) now - video.id else now + video.id
                },
                onPlay = { onPlay(video, notes.nameOf(video)) },
                onRename = { renaming = video },
                onOpenPage = onOpenPage,
                onMove = { moving = setOf(video.id) },
                onDelete = { deleting = video },
            )
        }
        if (folder != null && chosen == null) {
            item(key = "delete folder") {
                TextButton(onClick = { deletingFolder = folder }) { Text("Delete this folder") }
            }
        }
    }

    if (chosen != null) {
        Button(
            onClick = { moving = chosen },
            enabled = chosen.isNotEmpty(),
            modifier = Modifier.padding(bottom = 12.dp),
        ) {
            Text(
                when (chosen.size) {
                    0 -> "Move to folder"
                    1 -> "Move 1 video to folder"
                    else -> "Move ${chosen.size} videos to folder"
                }
            )
        }
    }

    moving?.let { ids ->
        MoveDialog(
            folders = notes.folders,
            // Only marked if all of them are in the same place now.
            current = ids.map { notes.folderOf[it] }.distinct().singleOrNull(),
            isMixed = ids.map { notes.folderOf[it] }.distinct().size > 1,
            onChoose = { library.putInFolder(ids, it); moving = null; ticked = null },
            onDismiss = { moving = null },
        )
    }
    renaming?.let { video ->
        RenameDialog(
            current = notes.nameOf(video),
            original = video.title,
            onRename = { library.rename(video, it); renaming = null },
            onDismiss = { renaming = null },
        )
    }
    if (addingFolder) {
        NewFolderDialog(
            folders = notes.folders,
            onAdd = { library.addFolder(it); chosenFolder = it; addingFolder = false },
            onDismiss = { addingFolder = false },
        )
    }
    deleting?.let { video ->
        ConfirmDialog(
            title = "Delete this video?",
            text = "\"${notes.nameOf(video)}\" will be deleted from your phone, including from your gallery.",
            onConfirm = { library.delete(video); deleting = null },
            onDismiss = { deleting = null },
        )
    }
    deletingFolder?.let { name ->
        ConfirmDialog(
            title = "Delete the folder \"$name\"?",
            text = "The videos in it are kept. You'll still find them under All.",
            onConfirm = { library.removeFolder(name); deletingFolder = null },
            onDismiss = { deletingFolder = null },
        )
    }
}

/** True if every word in [search] is in the video's name (yours or the original) or its website. */
private fun matches(video: LibraryVideo, notes: LibraryNotes, search: String): Boolean {
    val text = notes.nameOf(video) + " " + video.title + " " + siteOf(notes.pages[video.id]).orEmpty()
    return search.split(' ').all { text.contains(it, ignoreCase = true) }
}

/** The website part of a page link, e.g. "example.com". */
private fun siteOf(page: String?): String? =
    page?.let { Uri.parse(it).host }?.removePrefix("www.")

/**
 * One video in the list: picture, name, length and website, and its ⋮ menu.
 * While you're selecting videos, [isTicked] isn't null: there's a tick box
 * instead of the menu, and tapping the video ticks it instead of playing it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VideoRow(
    video: LibraryVideo,
    name: String,
    page: String?,
    isTicked: Boolean?,
    onToggle: () -> Unit,
    onPlay: () -> Unit,
    onOpenPage: (String) -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().combinedClickable(
            onClickLabel = if (isTicked == null) "Play" else "Select",
            onLongClickLabel = "Select",
            onLongClick = onToggle,
            onClick = if (isTicked == null) onPlay else onToggle,
        ),
    ) {
        VideoPicture(video)
        Column(modifier = Modifier.weight(1f)) {
            Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val about = listOfNotNull(lengthOf(video.seconds), siteOf(page)).joinToString(" · ")
            if (about.isNotEmpty()) {
                Text(
                    about,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // The tick box takes the menu's place, at the same width, so nothing moves.
        Box(modifier = Modifier.width(58.dp), contentAlignment = Alignment.Center) {
            if (isTicked != null) {
                Checkbox(checked = isTicked, onCheckedChange = { onToggle() })
                return@Box
            }
            TextButton(
                onClick = { menuOpen = true },
                modifier = Modifier.semantics { contentDescription = "More for $name" },
            ) { Text("⋮", style = MaterialTheme.typography.titleLarge) }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                if (page != null) {
                    DropdownMenuItem(
                        text = { Text("Open original page") },
                        onClick = { menuOpen = false; onOpenPage(page) },
                    )
                }
                DropdownMenuItem(
                    text = { Text("Rename") },
                    onClick = { menuOpen = false; onRename() },
                )
                DropdownMenuItem(
                    text = { Text("Move to folder") },
                    onClick = { menuOpen = false; onMove() },
                )
                DropdownMenuItem(
                    text = { Text("Delete") },
                    onClick = { menuOpen = false; onDelete() },
                )
            }
        }
    }
}

/** A small picture from the video, or a plain box with ▶ until it's ready. */
@Composable
private fun VideoPicture(video: LibraryVideo) {
    val context = LocalContext.current
    val picture by produceState<ImageBitmap?>(null, video.uri) {
        value = withContext(Dispatchers.IO) {
            try {
                context.contentResolver.loadThumbnail(video.uri, Size(288, 162), null).asImageBitmap()
            } catch (e: Exception) {
                null // Android couldn't make one. The ▶ box stays.
            }
        }
    }
    val shape = Modifier
        .size(width = 96.dp, height = 54.dp)
        .clip(RoundedCornerShape(6.dp))
        .background(MaterialTheme.colorScheme.surfaceVariant)
    val ready = picture
    if (ready == null) {
        Box(shape, contentAlignment = Alignment.Center) {
            Text("▶", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } else {
        Image(ready, contentDescription = null, contentScale = ContentScale.Crop, modifier = shape)
    }
}

/** A length such as "1:05" or "1:02:03", or null if it isn't known. */
private fun lengthOf(seconds: Long): String? = when {
    seconds <= 0 -> null
    seconds < 3600 -> "%d:%02d".format(seconds / 60, seconds % 60)
    else -> "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)
}

/** Asks for a new name for a video. Leaving it empty brings back the [original] name. */
@Composable
private fun RenameDialog(
    current: String,
    original: String,
    onRename: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename video") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.replace('\n', ' ').take(100) },
                    label = { Text("Name") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "The name changes here, not in your gallery. Leave it empty to go back to " +
                        "\"$original\".",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onRename(name) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * Asks which folder videos should go in. A new folder can be typed in straight
 * away. [current] is the folder they're in now, unless they're in different ones ([isMixed]).
 */
@Composable
private fun MoveDialog(
    folders: List<String>,
    current: String?,
    isMixed: Boolean,
    onChoose: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var newName by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to folder") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState())) {
                    // null stands for "not in any folder".
                    (listOf<String?>(null) + folders).forEach { name ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable { onChoose(name) },
                        ) {
                            RadioButton(selected = !isMixed && name == current, onClick = { onChoose(name) })
                            Text(name ?: "No folder")
                        }
                    }
                }
                FolderNameField(newName, onChange = { newName = it })
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onChoose(tidyName(newName, folders)) },
                enabled = newName.isNotBlank(),
            ) { Text("Move to new folder") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun NewFolderDialog(folders: List<String>, onAdd: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New folder") },
        text = { FolderNameField(name, onChange = { name = it }) },
        confirmButton = {
            TextButton(onClick = { onAdd(tidyName(name, folders)) }, enabled = name.isNotBlank()) {
                Text("Add")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun FolderNameField(name: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = name,
        onValueChange = { onChange(it.take(40)) },
        label = { Text("New folder's name") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Drops spaces around a typed folder name. "cats" means the existing folder "Cats", if there is one. */
private fun tidyName(typed: String, folders: List<String>): String {
    val name = typed.trim()
    return folders.firstOrNull { it.equals(name, ignoreCase = true) } ?: name
}

/** Checks that you really want to delete something. */
@Composable
private fun ConfirmDialog(title: String, text: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Delete") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
