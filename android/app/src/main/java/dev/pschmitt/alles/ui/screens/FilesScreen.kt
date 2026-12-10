package dev.pschmitt.alles.ui.screens

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import dev.pschmitt.alles.data.formatBytes
import dev.pschmitt.alles.net.AllesApi
import dev.pschmitt.alles.net.ApiException
import dev.pschmitt.alles.net.FileEntry
import dev.pschmitt.alles.net.FileListing
import dev.pschmitt.alles.net.FileSearchResults
import dev.pschmitt.alles.ui.components.allesFieldColors
import dev.pschmitt.alles.ui.components.pressable
import dev.pschmitt.alles.ui.theme.Alles
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okio.BufferedSink
import okio.source

/** Listings by folder, kept while the app runs so going back shows a folder at once. */
private val listings = mutableStateMapOf<String, FileListing>()

/** The Files tab: the user's own Nextcloud files. */
@Composable
fun FilesScreen(
    api: AllesApi,
    online: Boolean,
    write: Boolean,
    onMessage: (String) -> Unit,
    topBar: @Composable () -> Unit = {},
    /** The impersonated user's name: their files stay private, so none are loaded. */
    impersonating: String? = null,
) {
    if (impersonating != null) {
        Column(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            topBar()
            Text(
                "Files",
                Modifier.padding(top = 12.dp),
                style = MaterialTheme.typography.displayMedium,
                color = Alles.Text,
            )
            Text(
                "$impersonating’s files stay private",
                color = Alles.Text,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "Alles doesn't show someone's files while you impersonate them.",
                color = Alles.Muted,
            )
        }
        return
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var path by rememberSaveable { mutableStateOf("/") }
    var filter by rememberSaveable(path) { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var naming by remember { mutableStateOf<Naming?>(null) }
    var deleting by remember { mutableStateOf<FileEntry?>(null) }
    var replacing by remember { mutableStateOf<Pair<String, CompletableDeferred<Boolean>>?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    val listing = listings[path]
    // Matches from this folder and every folder under it, for the search's words.
    var found by remember(path) { mutableStateOf<Pair<String, FileSearchResults>?>(null) }
    var searching by remember { mutableStateOf(false) }
    var searchRevision by remember { mutableIntStateOf(0) }

    suspend fun load(target: String = path) {
        loading = true
        try {
            listings[target] = api.files(target)
            if (target == path) error = null
        } catch (failure: ApiException) {
            if (target != path) return
            if (failure.code == 404 && target != "/") {
                onMessage("That folder no longer exists.")
                path = parentOf(target)
            } else error = failure.readable
        } catch (failure: IOException) {
            if (target == path) error = failure.message ?: "Couldn't load your files."
        } finally {
            loading = false
        }
    }

    fun act(label: String, action: suspend () -> Unit) {
        scope.launch {
            busy = label
            try {
                action()
            } catch (failure: ApiException) {
                onMessage(failure.readable)
            } catch (failure: IOException) {
                onMessage(failure.message ?: "Something went wrong.")
            } finally {
                busy = null
            }
        }
    }

    LaunchedEffect(path, online) { if (online) load(path) }
    val query = filter.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val searchKey = query.joinToString(" ")
    val searchable = query.isNotEmpty() && query.all { it.length >= 2 } && online
    LaunchedEffect(path, searchKey, searchable, searchRevision) {
        if (!searchable) {
            searching = false
            return@LaunchedEffect
        }
        searching = true
        delay(300)
        try {
            found = searchKey to api.searchFiles(path, searchKey)
        } catch (failure: ApiException) {
            onMessage(failure.readable)
        } catch (failure: IOException) {
            onMessage(failure.message ?: "Couldn't search your files.")
        }
        // Not in a finally: a newer search that cancels this one keeps the flag.
        searching = false
    }
    BackHandler(enabled = path != "/") { path = parentOf(path) }

    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isEmpty()) return@rememberLauncherForActivityResult
            val folder = path
            act("Uploading…") {
                var done = 0
                for (uri in uris) {
                    val (name, size) = describe(context.contentResolver, uri)
                    val target = join(folder, name)
                    val body = { uploadBody(context.contentResolver, uri, size) }
                    try {
                        api.uploadFile(target, body(), overwrite = false)
                    } catch (failure: ApiException) {
                        if (failure.code != 409) throw failure
                        val answer = CompletableDeferred<Boolean>()
                        replacing = name to answer
                        if (!answer.await()) continue
                        api.uploadFile(target, body(), overwrite = true)
                    }
                    done += 1
                }
                if (done > 0) onMessage(if (done == 1) "Uploaded" else "Uploaded $done files")
                load(folder)
            }
        }

    val writable = write && online && listing?.writable != false
    val local =
        listing?.entries.orEmpty().filter { entry ->
            query.all { entry.name.lowercase().contains(it) }
        }
    val deep = found?.takeIf { query.isNotEmpty() && it.first == searchKey }?.second
    // This folder's matches first, then those further down.
    val shown =
        if (deep == null) local else local + deep.entries.filter { parentOf(it.path) != path }
    val parts = path.split('/').filter { it.isNotEmpty() }

    LazyColumn(
        modifier = Modifier.fillMaxWidth().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item { topBar() }
        item {
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
            ) {
                Text(
                    parts.lastOrNull() ?: "Files",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.displayMedium,
                    color = Alles.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (loading || busy != null) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                }
            }
        }
        item {
            // The folder's path: tap a part to go up to it.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                val crumbs =
                    listOf("Files" to "/") +
                        parts.mapIndexed { index, part ->
                            part to "/" + parts.take(index + 1).joinToString("/")
                        }
                crumbs.forEachIndexed { index, (label, target) ->
                    if (index > 0) Text("/", color = Alles.Faint)
                    val current = index == crumbs.lastIndex
                    TextButton(onClick = { path = target }, enabled = !current) {
                        Text(
                            label,
                            color = if (current) Alles.Text else Alles.TextSoft,
                            fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }
        }
        if (writable) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { naming = Naming(null, "") }) {
                        Icon(Icons.Rounded.CreateNewFolder, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("New folder")
                    }
                    OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }) {
                        Icon(Icons.Rounded.Upload, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Upload")
                    }
                }
            }
        }
        if (listing != null && listing.entries.isNotEmpty()) {
            item {
                // Searches this folder and every folder under it.
                OutlinedTextField(
                    filter,
                    { filter = it.take(100) },
                    placeholder = { Text("Search ${parts.lastOrNull() ?: "your files"}") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Alles.Muted) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {}),
                    shape = RoundedCornerShape(50),
                    colors = allesFieldColors(),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                )
            }
        }
        when {
            listing == null && !online ->
                item { Text("Your files need a connection.", color = Alles.Muted) }
            listing == null && error != null ->
                item { Text("Couldn't load your files. $error", color = Alles.Muted) }
            listing == null -> {}
            listing.entries.isEmpty() && query.isEmpty() ->
                item { Text("This folder is empty.", color = Alles.Muted) }
            query.isNotEmpty() && searching ->
                item { Text("Searching subfolders…", color = Alles.Muted) }
            shown.isEmpty() ->
                item {
                    Text(
                        if (deep != null)
                            "Nothing matches, not in this folder or any folder under it."
                        else "Nothing matches.",
                        color = Alles.Muted,
                    )
                }
            deep?.truncated == true ->
                item {
                    Text(
                        "Showing the ${deep.entries.size} most recently changed matches. Add words to narrow it down.",
                        color = Alles.Muted,
                    )
                }
        }
        items(shown, key = { it.path }) { entry ->
            val parent = parentOf(entry.path)
            FileRow(
                entry = entry,
                api = api,
                // A match from a subfolder says where it is.
                place =
                    if (parent == path) null
                    else parent.removePrefix(path).trimStart('/').ifEmpty { null },
                writable = write && online && entry.writable,
                onOpen = {
                    if (entry.dir) path = entry.path
                    else act("Opening…") { openFile(context, api, entry, share = false) }
                },
                onShare = { act("Opening…") { openFile(context, api, entry, share = true) } },
                onRename = { naming = Naming(entry, entry.name) },
                onDelete = { deleting = entry },
            )
        }
    }

    naming?.let { current ->
        NameDialog(
            title =
                when {
                    current.entry == null -> "New folder"
                    current.entry.dir -> "Rename folder"
                    else -> "Rename file"
                },
            initial = current.name,
            action = if (current.entry == null) "Create" else "Rename",
            onDismiss = { naming = null },
        ) { name ->
            naming = null
            val folder = path
            val entry = current.entry
            if (entry == null) {
                act("Creating…") {
                    api.createFolder(join(folder, name))
                    onMessage("Folder created")
                    load(folder)
                }
            } else if (name != entry.name) {
                act("Renaming…") {
                    api.moveFile(entry.path, join(parentOf(entry.path), name))
                    onMessage("Renamed")
                    load(folder)
                    searchRevision += 1
                }
            }
        }
    }
    deleting?.let { entry ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete ${entry.name}?") },
            text = { Text("It goes to your Nextcloud trash bin, where you can restore it.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleting = null
                        val folder = path
                        act("Deleting…") {
                            api.deleteFile(entry.path)
                            onMessage("Moved to the trash bin")
                            load(folder)
                            searchRevision += 1
                        }
                    }
                ) {
                    Text("Delete", color = Alles.Coral)
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
            containerColor = Alles.Surface,
        )
    }
    replacing?.let { (name, answer) ->
        val decide = { replace: Boolean ->
            replacing = null
            answer.complete(replace)
        }
        AlertDialog(
            onDismissRequest = { decide(false) },
            title = { Text("Replace $name?") },
            text = { Text("A file with this name is already in this folder.") },
            confirmButton = {
                TextButton(onClick = { decide(true) }) { Text("Replace", color = Alles.Coral) }
            },
            dismissButton = { TextButton(onClick = { decide(false) }) { Text("Skip") } },
            containerColor = Alles.Surface,
        )
    }
}

/** A name being asked for: a new folder's ([entry] null) or a new one for [entry]. */
private data class Naming(val entry: FileEntry?, val name: String)

@Composable
private fun FileRow(
    entry: FileEntry,
    api: AllesApi,
    place: String?,
    writable: Boolean,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 60.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Alles.Surface)
                .pressable(onClick = onOpen, label = entry.name, onLongClick = { menu = true })
                .padding(start = 10.dp, top = 8.dp, bottom = 8.dp),
    ) {
        FileGlyph(entry, api)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    entry.name,
                    color = Alles.Text,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (entry.favorite) {
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Rounded.Star, "Favorite", Modifier.size(14.dp), tint = Alles.Sun)
                }
            }
            val meta =
                listOfNotNull(
                        place,
                        if (entry.dir) null else formatBytes(entry.size),
                        entry.modified?.let(::shortDate),
                    )
                    .joinToString(" · ")
                    .ifEmpty { if (entry.dir) "Folder" else "" }
            if (meta.isNotEmpty()) {
                Text(meta, color = Alles.Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Rounded.MoreVert, "More for ${entry.name}", tint = Alles.Muted)
            }
            DropdownMenu(
                expanded = menu,
                onDismissRequest = { menu = false },
                containerColor = Alles.SurfaceHigh,
            ) {
                val close = { run: () -> Unit ->
                    menu = false
                    run()
                }
                MenuItem(
                    "Open",
                    if (entry.dir) Icons.Rounded.Folder else Icons.AutoMirrored.Rounded.OpenInNew,
                ) {
                    close(onOpen)
                }
                if (!entry.dir) MenuItem("Share", Icons.Rounded.Share) { close(onShare) }
                MenuItem("Rename", Icons.Rounded.DriveFileRenameOutline, writable) {
                    close(onRename)
                }
                MenuItem("Delete", Icons.Rounded.Delete, writable) { close(onDelete) }
            }
        }
    }
}

@Composable
private fun MenuItem(
    label: String,
    icon: ImageVector,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = { Icon(icon, null) },
        enabled = enabled,
        onClick = onClick,
    )
}

/** The file's thumbnail when Nextcloud has one, else an icon for its kind. */
@Composable
private fun FileGlyph(entry: FileEntry, api: AllesApi) {
    val id = entry.fileId
    val thumbnail by
        produceState<ImageBitmap?>(previews[id], id, entry.modified) {
            if (!entry.preview || id == null || value != null) return@produceState
            value =
                runCatching {
                        val bytes = api.filePreview(id, 128)
                        withContext(Dispatchers.Default) {
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                        }
                    }
                    .getOrNull()
                    ?.also { previews[id] = it }
        }
    val accent = if (entry.dir) Alles.Sky else Alles.TextSoft
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.size(44.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (entry.dir) Alles.Sky.copy(alpha = .18f) else Alles.SurfaceHigh),
    ) {
        val image = thumbnail
        if (image != null) {
            Image(image, null, Modifier.size(44.dp), contentScale = ContentScale.Crop)
        } else {
            Icon(kindIcon(entry), null, Modifier.size(22.dp), tint = accent)
        }
    }
}

/** Thumbnails by file id, kept while the app runs. */
private val previews = mutableMapOf<Long?, ImageBitmap>()

private fun kindIcon(entry: FileEntry): ImageVector {
    val mime = entry.mime.orEmpty()
    return when {
        entry.dir -> Icons.Rounded.Folder
        mime.startsWith("image/") -> Icons.Rounded.Image
        mime.startsWith("video/") -> Icons.Rounded.Movie
        mime.startsWith("audio/") -> Icons.Rounded.Audiotrack
        mime == "application/pdf" -> Icons.Rounded.PictureAsPdf
        Regex("zip|tar|compressed|rar|7z").containsMatchIn(mime) -> Icons.Rounded.FolderZip
        else -> Icons.AutoMirrored.Rounded.InsertDriveFile
    }
}

@Composable
private fun NameDialog(
    title: String,
    initial: String,
    action: String,
    onDismiss: () -> Unit,
    onDone: (String) -> Unit,
) {
    val dot = initial.lastIndexOf('.')
    var field by remember {
        mutableStateOf(TextFieldValue(initial, TextRange(0, if (dot > 0) dot else initial.length)))
    }
    val name = field.text.trim()
    val valid = name.isNotEmpty() && name != "." && name != ".." && '/' !in name
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                field,
                { if (it.text.length <= 250) field = it },
                label = { Text("Name") },
                singleLine = true,
                isError = field.text.isNotEmpty() && !valid,
                supportingText =
                    if (field.text.isNotEmpty() && !valid) {
                        { Text("Use a name without /.") }
                    } else null,
                colors = allesFieldColors(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onDone(name) }, enabled = valid) { Text(action) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        containerColor = Alles.Surface,
    )
}

private fun parentOf(path: String) = path.substringBeforeLast('/', "").ifEmpty { "/" }

private fun join(folder: String, name: String) = folder.trimEnd('/') + "/" + name

private fun shortDate(at: Long): String {
    val date = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
    return if (date.toLocalDate() == LocalDate.now())
        date.format(DateTimeFormatter.ofPattern("HH:mm"))
    else if (date.year == LocalDate.now().year) date.format(DateTimeFormatter.ofPattern("d MMM"))
    else date.format(DateTimeFormatter.ofPattern("d MMM yyyy"))
}

/** A picked document's name and size. */
private fun describe(resolver: ContentResolver, uri: Uri): Pair<String, Long?> =
    resolver
        .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
        ?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val name =
                cursor.getString(0)?.substringAfterLast('/')?.trim()?.takeIf {
                    it.isNotEmpty() && it != "." && it != ".."
                } ?: "Upload"
            name to (if (cursor.isNull(1)) null else cursor.getLong(1).takeIf { it >= 0 })
        } ?: ("Upload" to null)

private fun uploadBody(resolver: ContentResolver, uri: Uri, size: Long?): RequestBody =
    object : RequestBody() {
        override fun contentType() =
            (resolver.getType(uri) ?: "application/octet-stream").toMediaType()

        override fun contentLength() = size ?: -1L

        override fun writeTo(sink: BufferedSink) {
            val stream =
                resolver.openInputStream(uri) ?: throw IOException("Couldn't read the file.")
            stream.source().use { sink.writeAll(it) }
        }
    }

/** Downloads the file into the app's cache and opens (or shares) it with another app. */
private suspend fun openFile(context: Context, api: AllesApi, entry: FileEntry, share: Boolean) {
    val target =
        withContext(Dispatchers.IO) {
            val root = File(context.cacheDir, "nextcloud-files").apply { mkdirs() }
            val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
            root
                .listFiles()
                ?.filter { it.lastModified() < cutoff }
                ?.forEach { it.deleteRecursively() }
            val directory = File(root, UUID.randomUUID().toString()).apply { mkdir() }
            File(directory, entry.name.take(200))
        }
    val type =
        try {
            api.downloadFile(entry.path, target)
        } catch (failure: Exception) {
            withContext(Dispatchers.IO) { target.parentFile?.deleteRecursively() }
            throw failure
        }
    val extension = entry.name.substringAfterLast('.', "").lowercase()
    val mime =
        (entry.mime ?: type).takeIf { it.isNotEmpty() && it != "application/octet-stream" }
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
            ?: "application/octet-stream"
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.chat-attachments", target)
    val intent =
        if (share)
            Intent.createChooser(
                Intent(Intent.ACTION_SEND)
                    .setType(mime)
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                entry.name,
            )
        else
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(intent)
    } catch (_: android.content.ActivityNotFoundException) {
        throw IOException("No app on this phone opens ${entry.name}.")
    }
}
