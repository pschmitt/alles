package dev.pschmitt.alles.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.pschmitt.alles.AllesApplication
import dev.pschmitt.alles.data.AppState
import dev.pschmitt.alles.data.MediaDownloads
import dev.pschmitt.alles.data.Repository
import dev.pschmitt.alles.data.formatBytes
import dev.pschmitt.alles.net.ApiException
import dev.pschmitt.alles.net.ProfileUpdate
import dev.pschmitt.alles.net.TaskSectionPreference
import dev.pschmitt.alles.net.TvDownload
import dev.pschmitt.alles.net.TvDownloadDetails
import dev.pschmitt.alles.net.TvItem
import dev.pschmitt.alles.net.TvItemDetails
import dev.pschmitt.alles.net.TvRequest
import dev.pschmitt.alles.net.TvRequestDetails
import dev.pschmitt.alles.net.TvSearchResult
import dev.pschmitt.alles.net.TvUpcoming
import dev.pschmitt.alles.net.playable
import dev.pschmitt.alles.net.readOnlyText
import dev.pschmitt.alles.ui.components.Artwork
import dev.pschmitt.alles.ui.components.CloseButton
import dev.pschmitt.alles.ui.components.Divider
import dev.pschmitt.alles.ui.components.DownloadProgress
import dev.pschmitt.alles.ui.components.FoldChevron
import dev.pschmitt.alles.ui.components.ItemMenu
import dev.pschmitt.alles.ui.components.MenuEntry
import dev.pschmitt.alles.ui.components.SectionFolds
import dev.pschmitt.alles.ui.components.downloadLabel
import dev.pschmitt.alles.ui.components.pressable
import dev.pschmitt.alles.ui.player.PlayerActivity
import dev.pschmitt.alles.ui.theme.Alles
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// The same TV tab as the web app (web/app.js, "TV: Jellyfin, Seerr requests, ...").

private val tvServices =
    mapOf(
        "jellyfin" to "Jellyfin",
        "seerr" to "Seerr",
        "transmission" to "Transmission",
        "upcoming" to "Sonarr/Radarr",
    )
private val availabilityLabels =
    mapOf(
        "available" to "Available",
        "partial" to "Partly available",
        "processing" to "Requested",
        "pending" to "Requested",
        "unknown" to "Requested",
    )
private val requestLabels =
    mapOf(
        "pending" to "Waiting for approval",
        "approved" to "Approved",
        "declined" to "Declined",
        "failed" to "Failed",
        "completed" to "Done",
    )
private val downloadLabels =
    mapOf(
        "stopped" to "Paused",
        "queued" to "Queued",
        "checking" to "Checking",
        "downloading" to "Downloading",
        "seeding" to "Seeding",
    )

private fun bytes(value: Long): String = formatBytes(value)

private fun duration(seconds: Long): String {
    if (seconds < 60) return "under a minute"
    val minutes = Math.round(seconds / 60.0)
    if (minutes < 60) return "$minutes min"
    val hours = minutes / 60
    if (hours < 24) return "$hours h ${minutes % 60} min"
    return "${Math.round(hours / 24.0)} d"
}

private val clock = DateTimeFormatter.ofPattern("HH:mm")

private fun dayLabel(at: Long): String {
    val date = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    return when (date) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        today.minusDays(1) -> "Yesterday"
        else -> date.format(DateTimeFormatter.ofPattern("EEEE, d MMM"))
    }
}

private fun shortDate(at: Long): String {
    val date = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
    return if (date.toLocalDate() == LocalDate.now()) date.format(clock)
    else date.format(DateTimeFormatter.ofPattern("d MMM"))
}

private fun openUrl(context: Context, url: String) {
    if (url.isBlank()) return
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}

private fun kindLabel(mediaType: String) = if (mediaType == "tv") "Show" else "Movie"

/** Jellyfin, Seerr requests, Transmission downloads and what Sonarr and Radarr expect. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TvScreen(
    topBar: @Composable () -> Unit = {},
    repository: Repository,
    state: AppState,
    write: Boolean,
    searchQuery: String?,
    searchRequest: Int,
    detailRequest: String? = null,
    onDetailHandled: () -> Unit = {},
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val tv by repository.tv.collectAsStateWithLifecycle()
    val downloads = AllesApplication.from(context).mediaDownloads
    val libraryKey =
        state.snapshot?.user?.username?.let {
            MediaDownloads.Library(repository.session.serverUrl, it, "tv")
        }
    val downloadChanges by downloads.changes.collectAsStateWithLifecycle()
    val saved =
        remember(libraryKey, downloadChanges) { libraryKey?.let(downloads::entries).orEmpty() }
    var attempted by remember { mutableStateOf(false) }
    // Downloads move: keep the page fresh every 15 s while it is on screen.
    LifecycleResumeEffect(Unit) {
        val job = scope.launch {
            while (true) {
                repository.refreshTv()
                attempted = true
                delay(15_000)
            }
        }
        onPauseOrDispose { job.cancel() }
    }

    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<TvSearchResult>?>(null) }
    var library by remember { mutableStateOf<List<TvItem>>(emptyList()) }
    var searchNote by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(searchRequest) {
        if (searchRequest > 0 && !searchQuery.isNullOrBlank()) query = searchQuery
    }
    LaunchedEffect(query) {
        val typed = query.trim()
        if (typed.isEmpty()) {
            results = null
            library = emptyList()
            searchNote = null
            return@LaunchedEffect
        }
        delay(450)
        if (!state.online) {
            searchNote = "Search needs a connection."
            return@LaunchedEffect
        }
        val current = tv
        try {
            // The library and Seerr answer together; a failing library search just yields none.
            coroutineScope {
                val mine = async {
                    if (current?.watching != null)
                        runCatching { repository.api.tvLibrary(typed) }
                            .onFailure { if (it is CancellationException) throw it }
                            .getOrDefault(emptyList())
                    else emptyList()
                }
                val seerr = async {
                    if (current?.canRequest == true) repository.api.tvSearch(typed) else emptyList()
                }
                library = mine.await()
                results = seerr.await()
            }
            searchNote = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            searchNote = (e as? ApiException)?.readable ?: e.message ?: "Couldn't search"
        }
    }

    fun failure(e: Exception, fallback: String) =
        onMessage((e as? ApiException)?.readable?.takeIf { it.isNotBlank() } ?: fallback)

    fun request(item: TvSearchResult) {
        scope.launch {
            try {
                repository.api.tvRequest(item.mediaType, item.tmdbId)
                results = results?.map {
                    if (it.tmdbId == item.tmdbId && it.mediaType == item.mediaType)
                        it.copy(availability = "pending")
                    else it
                }
                onMessage("Requested ${item.title}")
                repository.refreshTv()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure(e, "Couldn't request ${item.title}")
            }
        }
    }

    var selectedDetail by rememberSaveable { mutableStateOf<String?>(null) }
    var parentDetail by rememberSaveable { mutableStateOf<String?>(null) }
    var detailRevision by remember { mutableStateOf(0) }
    LaunchedEffect(detailRequest) {
        if (detailRequest != null) {
            parentDetail = null
            selectedDetail = detailRequest
            onDetailHandled()
        }
    }

    fun control(item: TvDownload, command: String) {
        scope.launch {
            try {
                when (command) {
                    "remove",
                    "delete" -> repository.api.tvRemoveDownload(item.id, command == "delete")
                    else -> repository.api.tvDownload(item.id, command)
                }
                onMessage(
                    mapOf(
                            "start" to "Resumed",
                            "stop" to "Paused",
                            "remove" to "Removed",
                            "delete" to "Deleted",
                        )
                        .getValue(command)
                )
                if (command == "remove" || command == "delete") selectedDetail = null
                else detailRevision++
                repository.refreshTv()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure(e, "Couldn't change the download")
            }
        }
    }

    // Removing a download asks first; the text is the web app's.
    var confirming by remember { mutableStateOf<Pair<TvDownload, Boolean>?>(null) }
    confirming?.let { (item, deleteFiles) ->
        AlertDialog(
            onDismissRequest = { confirming = null },
            title = { Text(if (deleteFiles) "Delete these files?" else "Remove this download?") },
            text = {
                Text(
                    if (deleteFiles) "${item.name} and its downloaded files are deleted for good."
                    else "${item.name} leaves Transmission. Downloaded files stay."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirming = null
                        control(item, if (deleteFiles) "delete" else "remove")
                    }
                ) {
                    Text(if (deleteFiles) "Delete" else "Remove", color = Alles.Coral)
                }
            },
            dismissButton = { TextButton(onClick = { confirming = null }) { Text("Cancel") } },
            containerColor = Alles.SurfaceHigh,
        )
    }

    var requestToRemove by remember { mutableStateOf<TvRequest?>(null) }
    var removingRequest by remember { mutableStateOf(false) }
    selectedDetail?.let { path ->
        fun closeDetails() {
            selectedDetail = null
            parentDetail = null
        }

        // A bottom sheet, as the other info sheets (tasks, tiles, weather).
        ModalBottomSheet(
            onDismissRequest = ::closeDetails,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Alles.Surface,
        ) {
            run {
                Column(Modifier.navigationBarsPadding()) {
                    Row(
                        modifier =
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        parentDetail?.let { parent ->
                            TextButton(
                                onClick = {
                                    selectedDetail = parent
                                    parentDetail = null
                                }
                            ) {
                                Text("Back to show")
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        CloseButton(::closeDetails)
                    }
                    TvDetailsScreen(
                        path = path,
                        revision = detailRevision,
                        repository = repository,
                        libraryKey = libraryKey,
                        online = state.online,
                        write = write,
                        onOpenItem = {
                            parentDetail = selectedDetail
                            selectedDetail = "items/$it"
                        },
                        onToggle = { control(it, if (it.status == "stopped") "start" else "stop") },
                        onRemove = { item, files -> confirming = item to files },
                        onRemoveRequest = { requestToRemove = it },
                        removingRequest = removingRequest,
                        onMessage = onMessage,
                    )
                }
            }
        }
    }

    requestToRemove?.let { request ->
        AlertDialog(
            onDismissRequest = { requestToRemove = null },
            title = { Text("Remove this request?") },
            text = { Text(request.title) },
            dismissButton = {
                TextButton(onClick = { requestToRemove = null }) { Text("Keep request") }
            },
            confirmButton = {
                TextButton(
                    enabled = state.online,
                    onClick = {
                        requestToRemove = null
                        removingRequest = true
                        scope.launch {
                            try {
                                repository.api.tvCancelRequest(request.id)
                                if (selectedDetail == "requests/${request.id}")
                                    selectedDetail = null
                                repository.refreshTv()
                                onMessage("Request removed")
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                failure(e, "Couldn't remove the request.")
                            } finally {
                                removingRequest = false
                            }
                        }
                    },
                ) {
                    Text("Remove request", color = Alles.Coral)
                }
            },
            containerColor = Alles.SurfaceHigh,
        )
    }

    var editingSections by rememberSaveable { mutableStateOf(false) }
    val sectionOrder = sectionLayout(state.snapshot?.settings?.tvSections, tvSectionLabels)
    if (editingSections) {
        val user = state.snapshot?.user?.username
        SectionEditMode(
            title = "TV",
            labels = tvSectionLabels,
            sections = sectionOrder,
            page = "tv",
            onDone = { editingSections = false },
            onSave = { draft, _ ->
                checkNotNull(user)
                val current = repository.api.profile(user)
                repository.api.saveProfile(
                    user,
                    ProfileUpdate(
                        current.version,
                        settings = current.settings.copy(tvSections = draft),
                    ),
                )
                repository.refresh()
            },
        )
        return
    }
    val data = tv
    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
    ) {
        item { topBar() }
        item {
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
            ) {
                Text(
                    "TV",
                    style = MaterialTheme.typography.displayMedium,
                    color = Alles.Text,
                    modifier = Modifier.weight(1f),
                )
                if (state.snapshot != null) {
                    TextButton(onClick = { editingSections = true }) {
                        Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Edit")
                    }
                }
            }
        }
        if (saved.isNotEmpty() && libraryKey != null) {
            item { Heading("On this device", saved.size) }
            item {
                // Posters as the other rows; older downloads borrow theirs from the overview.
                val known =
                    tv?.watching
                        ?.let { it.resume + it.nextUp + it.latest }
                        .orEmpty()
                        .associateBy {
                            it.id
                        }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(saved, key = { "saved-" + it.id }) { entry ->
                        val size =
                            remember(entry.id, downloadChanges) {
                                downloads.size(MediaDownloads.Key(libraryKey, entry.id))
                            }
                        var menu by remember { mutableStateOf(false) }
                        val key = MediaDownloads.Key(libraryKey, entry.id)
                        fun play() =
                            context.startActivity(
                                PlayerActivity.intent(context, entry.id, entry.title, null, "")
                            )
                        // Hold for Play, Details and Delete download.
                        ItemMenu(
                            menu,
                            { menu = false },
                            entry.title,
                            listOf(
                                MenuEntry("Play", Icons.Rounded.PlayArrow) { play() },
                                MenuEntry("Details", Icons.Rounded.Search) {
                                    selectedDetail = "items/${entry.id}"
                                },
                                MenuEntry("Delete download", Icons.Rounded.Delete, danger = true) {
                                    if (!downloads.delete(key))
                                        onMessage("Couldn't delete the download.")
                                },
                            ),
                        )
                        MediaCardLayout(
                            title = entry.title,
                            subtitle = size?.let { formatBytes(it) } ?: "Downloaded",
                            image = entry.poster ?: known[entry.id]?.let { it.poster ?: it.thumb },
                            wide = false,
                            artworkLabel = "Play ${entry.title}",
                            onArtwork = ::play,
                            onDetails = { selectedDetail = "items/${entry.id}" },
                            // Smaller than the other rows: these are a shelf, not a feed.
                            modifier = Modifier.width(88.dp),
                            onMenu = { menu = true },
                            downloaded = true,
                        )
                    }
                }
            }
        }
        if (data == null) {
            item {
                when {
                    !attempted -> Muted("Loading…")
                    !state.online ->
                        Notice(
                            "You're offline.",
                            "This page needs a connection. Your dashboard, tasks and chats " +
                                "still work from the saved copy.",
                        )
                    else -> Notice("Couldn't load TV.", "Try again in a moment.")
                }
            }
            return@LazyColumn
        }

        if (!write) item { Muted(readOnlyText("tv")) }
        if (data.unavailable.isNotEmpty()) {
            item {
                Muted(
                    "Couldn't reach ${data.unavailable.joinToString(", ") { tvServices[it] ?: it }}. " +
                        "Showing what the others report."
                )
            }
        }
        if (data.canRequest || data.watching != null) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it.take(100) },
                    placeholder = { Text("Search") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Alles.Muted) },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                    colors =
                        OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Alles.Surface,
                            unfocusedContainerColor = Alles.Surface,
                            focusedBorderColor = Alles.Lime,
                            unfocusedBorderColor = Alles.Outline,
                        ),
                    modifier =
                        Modifier.fillMaxWidth().semantics {
                            contentDescription = "Find a movie or show"
                        },
                )
            }
            searchNote?.let { note -> item { Muted(note) } }
            val found = results
            if (query.isNotBlank() && searchNote == null && found != null) {
                if (found.isEmpty() && library.isEmpty()) item { Muted("Nothing found.") }
                if (library.isNotEmpty()) {
                    item { Heading("In your library", library.size) }
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(library) {
                                MediaCard(it, false, state.online, onMessage) { id ->
                                    selectedDetail = "items/$id"
                                }
                            }
                        }
                    }
                }
                // What the library already showed doesn't need a second card.
                val requestable =
                    if (library.isNotEmpty()) found.filter { it.availability != "available" }
                    else found
                if (library.isNotEmpty() && requestable.isNotEmpty()) {
                    item { Heading(if (write) "Request" else "Not in your library yet") }
                }
                items(requestable.chunked(3)) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { result ->
                            SearchCard(
                                result,
                                write,
                                onRequest = { request(result) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }

        val watching = data.watching
        val downloads = data.downloads.orEmpty().filter { it.labels.isNotEmpty() }
        val requests = data.requests.orEmpty()
        val upcoming = data.upcoming.orEmpty()
        val anyService =
            data.watching != null ||
                data.requests != null ||
                data.downloads != null ||
                data.upcoming != null
        // A section with nothing in it still shows, with a word on why (as on the web).
        // The section a heading belongs to, so it can fold (by its label).
        fun foldFor(title: String) = sectionOrder.firstOrNull {
            tvSectionLabels[it.section] == title
        }
        val placeholder: (String, Boolean, String, String) -> Unit =
            { title, answered, quiet, service ->
                if (anyService) {
                    item { Heading(title, fold = foldFor(title)) }
                    item { Muted(if (answered) quiet else "$service isn't connected.") }
                }
            }
        val strip: (String, List<TvItem>, Boolean) -> Unit = { title, list, wide ->
            if (list.isEmpty()) {
                placeholder(
                    title,
                    watching != null,
                    when (title) {
                        tvSectionLabels["continueWatching"] -> "Nothing to continue."
                        tvSectionLabels["nextUp"] -> "No next episodes."
                        else -> "Nothing new."
                    },
                    "Jellyfin",
                )
            } else {
                item { Heading(title, list.size, foldFor(title)) }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(list) {
                            MediaCard(it, wide, state.online, onMessage) { id ->
                                selectedDetail = "items/$id"
                            }
                        }
                    }
                }
            }
        }
        // Each section in the order the user chose; hidden ones are left out.
        for (entry in sectionOrder.filter { it.visible }) {
            val title = tvSectionLabels.getValue(entry.section)
            // A collapsed section is just its heading; tapping it opens it.
            if (!SectionFolds.isOpen("tv", entry.section, entry.collapsed)) {
                if (anyService)
                    item(key = "tv-fold-${entry.section}") { Heading(title, fold = entry) }
                continue
            }
            when (entry.section) {
                "continueWatching" -> strip(title, watching?.resume.orEmpty(), true)
                "nextUp" -> strip(title, watching?.nextUp.orEmpty(), true)
                "recentlyAdded" -> strip(title, watching?.latest.orEmpty(), false)
                "downloads" ->
                    if (downloads.isEmpty()) {
                        placeholder(title, data.downloads != null, "No downloads.", "Transmission")
                    } else {
                        val active = downloads.count {
                            it.status in listOf("downloading", "checking", "queued")
                        }
                        item {
                            Heading(title, active.takeIf { it > 0 } ?: downloads.size, entry)
                        }
                        items(downloads.take(15), key = { "download-${it.id}" }) { item ->
                            DownloadRow(
                                item,
                                write,
                                onDetails = { selectedDetail = "downloads/${item.id}" },
                                onToggle = {
                                    control(item, if (item.status == "stopped") "start" else "stop")
                                },
                                onRemove = { confirming = item to false },
                                onDelete = { confirming = item to true },
                            )
                        }
                    }
                "requests" ->
                    if (requests.isEmpty()) {
                        placeholder(title, data.requests != null, "No open requests.", "Seerr")
                    } else {
                        item { Heading(title, requests.size, entry) }
                        items(requests, key = { "request-${it.id}" }) { item ->
                            RequestRow(item) { selectedDetail = "requests/${item.id}" }
                        }
                    }
                "upcoming" ->
                    if (upcoming.isEmpty()) {
                        if (anyService) {
                            item { Heading(title, fold = entry) }
                            item {
                                Muted(
                                    if (data.upcoming != null) "Nothing is coming up."
                                    else "Sonarr and Radarr aren't connected."
                                )
                            }
                        }
                    } else {
                        item { Heading(title, upcoming.size, entry) }
                        upcoming
                            .groupBy { dayLabel(it.at) }
                            .forEach { (day, entries) ->
                                item {
                                    Text(
                                        day,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = Alles.TextSoft,
                                        modifier = Modifier.padding(top = 6.dp),
                                    )
                                }
                                items(entries) { UpcomingRow(it) }
                            }
                    }
            }
        }

        when {
            !anyService -> item { Notice("No media services answered.", "Try again in a moment.") }
            sectionOrder.none { it.visible } ->
                item { Notice("All sections are hidden.", "Choose Edit to show them again.") }
        }
    }
}

private sealed interface TvDetailsContent {
    data class Jellyfin(val value: TvItemDetails) : TvDetailsContent

    data class Transmission(val value: TvDownloadDetails) : TvDetailsContent

    data class Seerr(val value: TvRequestDetails) : TvDetailsContent
}

@Composable
private fun TvDetailsScreen(
    path: String,
    revision: Int,
    repository: Repository,
    libraryKey: MediaDownloads.Library?,
    online: Boolean,
    write: Boolean,
    onOpenItem: (String) -> Unit,
    onToggle: (TvDownload) -> Unit,
    onRemove: (TvDownload, Boolean) -> Unit,
    onRemoveRequest: (TvRequest) -> Unit,
    removingRequest: Boolean,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var details by remember(path) { mutableStateOf<TvDetailsContent?>(null) }
    var error by remember(path) { mutableStateOf<String?>(null) }
    var retry by remember(path) { mutableStateOf(0) }
    val section = path.substringBefore('/')
    val id = path.substringAfter('/')
    val downloads = AllesApplication.from(context).mediaDownloads
    val downloadChanges by downloads.changes.collectAsStateWithLifecycle()
    val statuses by downloads.status.collectAsStateWithLifecycle()
    val key = libraryKey?.takeIf { section == "items" }?.let { MediaDownloads.Key(it, id) }
    val local =
        remember(key, downloadChanges) {
            key?.let { downloads.entries(it.library).firstOrNull { entry -> entry.id == id } }
        }
    val downloadStatus = statuses[key]

    fun deleteDownload() {
        if (key != null && !downloads.delete(key)) onMessage("Couldn't delete the download.")
    }
    LaunchedEffect(path, revision, retry, online) {
        if (!online) {
            error = "Details need a connection."
            return@LaunchedEffect
        }
        error = null
        do {
            try {
                details =
                    when (section) {
                        "items" -> TvDetailsContent.Jellyfin(repository.api.tvItemDetails(id))
                        "downloads" ->
                            TvDetailsContent.Transmission(
                                repository.api.tvDownloadDetails(id.toLong())
                            )
                        else -> TvDetailsContent.Seerr(repository.api.tvRequestDetails(id.toLong()))
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = (e as? ApiException)?.readable ?: e.message ?: "Couldn't load details."
                return@LaunchedEffect
            }
            if (section == "downloads") delay(15_000)
        } while (section == "downloads")
    }

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        error
            ?.takeUnless { local != null && details == null }
            ?.let { message ->
                item {
                    Muted(message)
                    if (online) TextButton(onClick = { retry++ }) { Text("Retry") }
                }
            }
        when (val detail = details) {
            null ->
                // Offline (or Jellyfin unreachable): what the saved copy knows.
                if (local != null && (!online || error != null)) {
                    item { TvDetailsHeading(local.title) }
                    item {
                        TvDetailActions {
                            Button(
                                onClick = {
                                    context.startActivity(
                                        PlayerActivity.intent(context, id, local.title, null, "")
                                    )
                                }
                            ) {
                                Text("Play")
                            }
                            OutlinedButton(onClick = ::deleteDownload) { Text("Delete download") }
                        }
                    }
                } else if (error == null) item { Muted("Loading details…") }
            is TvDetailsContent.Jellyfin -> {
                val data = detail.value
                val item = data.item
                item { TvDetailsHeading(item.title, item.poster ?: item.thumb) }
                item {
                    TvDetailActions {
                        if (item.playable) {
                            Button(
                                onClick = {
                                    playTvItem(context, item, online || local != null, onMessage)
                                },
                                enabled = online || local != null,
                            ) {
                                Text(if ((item.progress ?: 0.0) > 0) "Resume" else "Play")
                            }
                            if ((item.progress ?: 0.0) > 0) {
                                OutlinedButton(
                                    onClick = {
                                        playTvItem(
                                            context,
                                            item,
                                            online || local != null,
                                            onMessage,
                                            fromStart = true,
                                        )
                                    },
                                    enabled = online || local != null,
                                ) {
                                    Text("Play from the start")
                                }
                            }
                        }
                        if (local != null) {
                            OutlinedButton(onClick = ::deleteDownload) { Text("Delete download") }
                        } else if (data.downloadName != null && key != null) {
                            OutlinedButton(
                                onClick = {
                                    downloads.start(key, item.title, item.poster ?: item.thumb) {
                                        repository.api.tvOriginalDownload(item.id)
                                    }
                                },
                                enabled =
                                    online && downloadStatus !is MediaDownloads.Status.Downloading,
                            ) {
                                Text(downloadLabel(downloadStatus))
                            }
                        }
                        OutlinedButton(onClick = { openUrl(context, item.url) }) {
                            Text("Open in Jellyfin")
                        }
                    }
                }
                item {
                    if (key != null)
                        DownloadProgress(
                            downloadStatus,
                            onCancel = { downloads.cancel(key) },
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    TvFacts(
                        (if (item.kind == "episode") "Episode" else "Year") to item.subtitle,
                        "Runtime" to data.runtimeMinutes?.takeIf { it > 0 }?.let { "$it min" },
                        "Rating" to data.rating,
                        "Genres" to data.genres.joinToString(", "),
                    )
                    data.overview?.let { DetailsOverview(it) }
                }
                if (data.episodes.isNotEmpty()) {
                    item { Heading("Episodes", data.episodes.size) }
                    items(data.episodes, key = { it.id }) { episode ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = { onOpenItem(episode.id) },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(end = 8.dp),
                            ) {
                                Artwork(
                                    episode.thumb ?: episode.poster,
                                    Modifier.width(64.dp)
                                        .aspectRatio(16f / 9f)
                                        .clip(RoundedCornerShape(6.dp)),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(episode.subtitle ?: episode.title, Modifier.weight(1f))
                            }
                            OutlinedButton(
                                onClick = { playTvItem(context, episode, online, onMessage) },
                                enabled = online,
                            ) {
                                Text(if ((episode.progress ?: 0.0) > 0) "Resume" else "Play")
                            }
                        }
                    }
                }
            }
            is TvDetailsContent.Transmission -> {
                val data = detail.value
                val item = data.download
                item { TvDetailsHeading(item.name) }
                if (write) {
                    item {
                        TvDetailActions {
                            Button(onClick = { onToggle(item) }, enabled = online) {
                                Text(if (item.status == "stopped") "Resume" else "Pause")
                            }
                            OutlinedButton(onClick = { onRemove(item, false) }, enabled = online) {
                                Text("Remove")
                            }
                            OutlinedButton(onClick = { onRemove(item, true) }, enabled = online) {
                                Text("Remove and delete files", color = Alles.Coral)
                            }
                        }
                    }
                }
                item {
                    ProgressBar(item.progress.toFloat())
                    TvFacts(
                        "Labels" to item.labels.joinToString(", ").ifEmpty { null },
                        "Status" to (downloadLabels[item.status] ?: item.status),
                        "Progress" to "${(item.progress * 100).toInt()}% of ${bytes(item.size)}",
                        "Download speed" to "${bytes(item.rateDown)}/s",
                        "Upload speed" to "${bytes(item.rateUp)}/s",
                        "Time left" to item.eta?.let(::duration),
                        "Added" to item.addedAt?.let(::shortDate),
                        "Error" to item.error,
                    )
                }
                if (data.files.isNotEmpty()) {
                    item { Heading("Files", data.files.size) }
                    items(data.files) { file ->
                        Column {
                            Text(file.name, color = Alles.Text)
                            Muted("${bytes(file.completed)} / ${bytes(file.size)}")
                        }
                    }
                }
            }
            is TvDetailsContent.Seerr -> {
                val data = detail.value
                val item = data.request
                item { TvDetailsHeading(item.title, item.poster) }
                item {
                    TvDetailActions {
                        OutlinedButton(onClick = { openUrl(context, item.url) }) {
                            Text("Open in Seerr")
                        }
                        if (write && item.canRemove) {
                            OutlinedButton(
                                onClick = { onRemoveRequest(item) },
                                enabled = online && !removingRequest,
                            ) {
                                Text("Remove request", color = Alles.Coral)
                            }
                        }
                    }
                    TvFacts(
                        "Kind" to kindLabel(item.mediaType),
                        "Year" to item.year,
                        "Request status" to (requestLabels[item.status] ?: item.status),
                        "Availability" to
                            (availabilityLabels[item.availability] ?: item.availability),
                        "Requested" to item.requestedAt?.let(::shortDate),
                        "Seasons" to data.seasons.joinToString(", "),
                    )
                    data.overview?.let { DetailsOverview(it) }
                }
            }
        }
    }
}

@Composable
private fun TvDetailsHeading(title: String, poster: String? = null) {
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (poster != null) {
            Artwork(
                poster,
                Modifier.width(92.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(14.dp)),
                "",
            )
        }
        Text(title, style = MaterialTheme.typography.headlineLarge, color = Alles.Text)
    }
}

@Composable
private fun TvDetailActions(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
private fun TvFacts(vararg facts: Pair<String, String?>) {
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.padding(vertical = 6.dp),
    ) {
        facts
            .mapNotNull { (label, value) ->
                value?.takeIf(String::isNotBlank)?.let { label to it }
            }
            .forEach { (label, value) ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(label, color = Alles.Muted, modifier = Modifier.weight(0.4f))
                    Text(value, color = Alles.Text, modifier = Modifier.weight(0.6f))
                }
            }
    }
}

@Composable
private fun DetailsOverview(text: String) {
    Text(text, color = Alles.Text, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun Muted(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = Alles.Muted)
}

@Composable
private fun Notice(title: String, text: String) {
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = Alles.Muted)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Alles.Muted)
    }
}

@Composable
private fun Heading(title: String, count: Int? = null, fold: TaskSectionPreference? = null) {
    // As on Home and the web: a title, with its count when there is something to count.
    // A page section's heading folds it (see SectionFolds).
    val expanded = fold?.let { SectionFolds.isOpen("tv", it.section, it.collapsed) } ?: true
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier.fillMaxWidth()
                .then(
                    if (fold == null) Modifier
                    else
                        Modifier.clickable(
                            onClickLabel = if (expanded) "Collapse $title" else "Expand $title"
                        ) {
                            SectionFolds.toggle("tv", fold.section, fold.collapsed)
                        }
                )
                .padding(top = 16.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = Alles.Text)
        if (count != null && count > 0) {
            Spacer(Modifier.width(8.dp))
            Text(
                count.toString(),
                style = MaterialTheme.typography.labelLarge,
                color = Alles.Faint,
            )
        }
        if (fold != null) {
            Spacer(Modifier.weight(1f))
            FoldChevron(expanded)
        }
    }
}

@Composable
private fun StatusBadge(text: String, tone: Color) {
    Text(
        text,
        color = tone,
        style = MaterialTheme.typography.labelMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier =
            Modifier.clip(RoundedCornerShape(12.dp))
                .background(tone.copy(alpha = 0.16f))
                .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Composable
private fun ProgressBar(fraction: Float, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Alles.Faint)) {
        Box(
            Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(4.dp)
                .clip(CircleShape)
                .background(Alles.Lime)
        )
    }
}

@Composable
private fun SearchCard(
    item: TvSearchResult,
    write: Boolean,
    onRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = modifier) {
        Artwork(
            item.poster,
            Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(14.dp)),
            item.title,
        )
        Text(
            item.title,
            style = MaterialTheme.typography.titleMedium,
            color = Alles.Text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            listOfNotNull(item.year, kindLabel(item.mediaType)).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
            color = Alles.Muted,
        )
        val availability = item.availability
        if (availability != null) {
            StatusBadge(
                availabilityLabels[availability] ?: "Requested",
                if (availability == "available") Alles.Lime else Alles.Sun,
            )
        } else if (write) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier.clip(RoundedCornerShape(20.dp))
                        .background(Alles.Lime)
                        .pressable(onClick = onRequest, label = "Request ${item.title}")
                        .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Icon(Icons.Rounded.Add, null, tint = Alles.Ink, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Request", color = Alles.Ink, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

private fun playTvItem(
    context: Context,
    item: TvItem,
    online: Boolean,
    onMessage: (String) -> Unit,
    fromStart: Boolean = false,
) {
    if (!online) {
        onMessage("Playing needs a connection.")
        return
    }
    context.startActivity(
        PlayerActivity.intent(
            context,
            item.id,
            item.title,
            item.subtitle,
            item.url,
            fromStart = fromStart,
        )
    )
}

@Composable
private fun MediaCard(
    item: TvItem,
    wide: Boolean,
    online: Boolean,
    onMessage: (String) -> Unit,
    onDetails: (String) -> Unit,
) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val playable = item.playable
    val resumable = item.progress?.let { it > 0 } == true
    val openDetails = { onDetails(item.seriesId ?: item.id) }
    fun play(fromStart: Boolean = false) = playTvItem(context, item, online, onMessage, fromStart)
    ItemMenu(
        menu,
        { menu = false },
        item.title,
        listOfNotNull(
            if (playable)
                MenuEntry(if (resumable) "Resume" else "Play", Icons.Rounded.PlayArrow) {
                    play()
                }
            else null,
            if (playable && resumable)
                MenuEntry("Play from the start", Icons.Rounded.Replay) { play(fromStart = true) }
            else null,
            MenuEntry("Details", Icons.Rounded.Search, onClick = openDetails),
            MenuEntry("Open in Jellyfin", Icons.AutoMirrored.Rounded.OpenInNew) {
                openUrl(context, item.url)
            },
        ),
    )
    val art = if (wide) item.thumb ?: item.poster else item.poster ?: item.thumb
    MediaCardLayout(
        title = item.title,
        subtitle = item.subtitle,
        image = art,
        wide = wide,
        artworkLabel = if (playable) "Play ${item.title}" else "Open ${item.title} in Jellyfin",
        onArtwork = { if (playable) play() else openUrl(context, item.url) },
        onDetails = openDetails,
        modifier = Modifier.width(if (wide) 220.dp else 120.dp),
        onMenu = { menu = true },
        progress = item.progress,
    )
}

@Composable
internal fun MediaCardLayout(
    title: String,
    subtitle: String?,
    image: String?,
    wide: Boolean,
    artworkLabel: String,
    onArtwork: () -> Unit,
    onDetails: () -> Unit,
    modifier: Modifier = Modifier,
    onMenu: (() -> Unit)? = null,
    progress: Double? = null,
    privateArtwork: Boolean = false,
    /** A small check in the corner: the original is on this device. */
    downloaded: Boolean = false,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier,
    ) {
        Box(
            Modifier.clip(RoundedCornerShape(14.dp))
                .pressable(
                    onClick = onArtwork,
                    label = artworkLabel,
                    onLongClick = onMenu,
                )
        ) {
            Artwork(
                image,
                Modifier.fillMaxWidth()
                    .aspectRatio(if (wide) 16f / 9f else 2f / 3f)
                    .clip(RoundedCornerShape(14.dp)),
                title,
                privateArtwork = privateArtwork,
            )
            if (downloaded) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Alles.Lime),
                ) {
                    Icon(
                        Icons.Rounded.DownloadDone,
                        contentDescription = "Downloaded",
                        tint = Alles.Ink,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            progress
                ?.takeIf { it > 0 }
                ?.let {
                    ProgressBar(
                        it.toFloat(),
                        Modifier.align(Alignment.BottomCenter)
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                    )
                }
        }
        Column(
            Modifier.fillMaxWidth()
                .pressable(
                    onClick = onDetails,
                    label = "Details for $title",
                    onLongClick = onMenu,
                )
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = Alles.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            subtitle?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Alles.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun DownloadRow(
    item: TvDownload,
    write: Boolean = false,
    onDetails: (() -> Unit)? = null,
    onToggle: () -> Unit = {},
    onRemove: () -> Unit = {},
    onDelete: () -> Unit = {},
) {
    var menu by remember { mutableStateOf(false) }
    val paused = item.status == "stopped"
    if (write) {
        ItemMenu(
            menu,
            { menu = false },
            item.name,
            listOf(
                MenuEntry(
                    if (paused) "Resume" else "Pause",
                    if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    onClick = onToggle,
                ),
                Divider,
                MenuEntry("Remove", Icons.Rounded.Delete, onClick = onRemove),
                MenuEntry("Remove and delete files", Icons.Rounded.Delete, danger = true) {
                    onDelete()
                },
            ),
        )
    }
    val facts = buildList {
        if (item.status == "downloading") {
            add("${bytes(item.rateDown)}/s")
            item.eta?.let { add("${duration(it)} left") }
        } else add(downloadLabels[item.status] ?: item.status)
        add("${Math.floor(item.progress * 100).toInt()}% of ${bytes(item.size)}")
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Alles.Surface)
                .then(
                    if (onDetails == null) Modifier
                    else
                        Modifier.pressable(
                            onClick = onDetails,
                            label = item.name,
                            onLongClick = if (write) ({ menu = true }) else null,
                        )
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                item.name,
                style = MaterialTheme.typography.titleMedium,
                color = Alles.Text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.labels.isNotEmpty()) Muted(item.labels.joinToString(", "))
            Text(
                item.error ?: facts.joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = if (item.error != null) Alles.Coral else Alles.Muted,
            )
            ProgressBar(item.progress.toFloat())
        }
        if (write) {
            Spacer(Modifier.width(8.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.size(44.dp)
                        .clip(CircleShape)
                        .background(Alles.SurfaceHigh)
                        .pressable(onClick = onToggle, label = if (paused) "Resume" else "Pause"),
            ) {
                Icon(
                    if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    contentDescription = if (paused) "Resume" else "Pause",
                    tint = Alles.Text,
                )
            }
        }
    }
}

@Composable
private fun MediaRow(
    poster: String?,
    title: String,
    subtitle: String,
    badge: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Alles.Surface)
                .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Artwork(
            poster,
            Modifier.width(44.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)),
            title,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = Alles.Text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotEmpty()) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Alles.Muted)
            }
        }
        if (badge != null) {
            Spacer(Modifier.width(8.dp))
            badge()
        }
    }
}

@Composable
private fun RequestRow(item: TvRequest, onDetails: () -> Unit) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    ItemMenu(
        menu,
        { menu = false },
        item.title,
        listOf(
            MenuEntry("Open in Seerr", Icons.AutoMirrored.Rounded.OpenInNew) {
                openUrl(context, item.url)
            }
        ),
    )
    val done = item.status == "approved" || item.status == "completed"
    val label =
        if (done) availabilityLabels[item.availability] ?: "Requested"
        else requestLabels[item.status] ?: item.status
    val tone =
        when {
            item.availability == "available" -> Alles.Lime
            item.status == "declined" || item.status == "failed" -> Alles.Coral
            else -> Alles.Sun
        }
    MediaRow(
        item.poster,
        item.title,
        listOfNotNull(
                item.year,
                kindLabel(item.mediaType),
                item.requestedAt?.let { "requested ${shortDate(it)}" },
            )
            .joinToString(" · "),
        { StatusBadge(label, tone) },
        Modifier.pressable(
            onClick = onDetails,
            label = item.title,
            onLongClick = { menu = true },
        ),
    )
}

@Composable
private fun UpcomingRow(item: TvUpcoming) {
    val whenText =
        if (item.kind == "movie")
            when (item.release) {
                "cinema" -> "In cinemas"
                "digital" -> "Digital release"
                "physical" -> "Disc release"
                else -> "Release"
            }
        else Instant.ofEpochMilli(item.at).atZone(ZoneId.systemDefault()).format(clock)
    MediaRow(
        item.poster,
        item.title,
        listOfNotNull(item.subtitle, whenText).joinToString(" · "),
        if (item.hasFile) {
            { StatusBadge("Available", Alles.Lime) }
        } else null,
    )
}

/** The media page's sections, as on the web. */
private val tvSectionLabels =
    linkedMapOf(
        "continueWatching" to "Continue watching",
        "nextUp" to "Next up",
        "recentlyAdded" to "Recently added",
        "downloads" to "Downloads",
        "requests" to "Your requests",
        "upcoming" to "Coming up",
    )
