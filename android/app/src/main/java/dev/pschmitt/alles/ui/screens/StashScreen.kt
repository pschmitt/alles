package dev.pschmitt.alles.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.pschmitt.alles.AllesApplication
import dev.pschmitt.alles.data.MediaDownloads
import dev.pschmitt.alles.data.Repository
import dev.pschmitt.alles.net.ApiException
import dev.pschmitt.alles.net.ProfileUpdate
import dev.pschmitt.alles.net.StashResults
import dev.pschmitt.alles.net.StashScene
import dev.pschmitt.alles.net.TaskSectionPreference
import dev.pschmitt.alles.net.TvDownload
import dev.pschmitt.alles.ui.components.Artwork
import dev.pschmitt.alles.ui.components.CloseButton
import dev.pschmitt.alles.ui.components.DownloadProgress
import dev.pschmitt.alles.ui.components.SectionFolds
import dev.pschmitt.alles.ui.components.downloadLabel
import dev.pschmitt.alles.ui.player.PlayerActivity
import dev.pschmitt.alles.ui.theme.Alles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private val stashSectionLabels =
    linkedMapOf(
        "recentlyAdded" to "Recently added",
        "downloads" to "Downloads",
        "library" to "Library",
    )

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StashScreen(
    repository: Repository,
    username: String,
    online: Boolean,
    write: Boolean,
    sections: List<TaskSectionPreference>?,
    onMessage: (String) -> Unit,
    topBar: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val downloads = AllesApplication.from(context).mediaDownloads
    val library =
        remember(repository, username) {
            MediaDownloads.Library(repository.session.serverUrl, username, "stash")
        }
    val changes by downloads.changes.collectAsStateWithLifecycle()
    val status by downloads.status.collectAsStateWithLifecycle()
    val saved = remember(library, changes) { downloads.entries(library) }
    var query by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf("") }
    var page by rememberSaveable { mutableStateOf(1) }
    var attempt by remember { mutableStateOf(0) }
    var results by remember { mutableStateOf<StashResults?>(null) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var downloadedOnly by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf<StashScene?>(null) }
    var deletionFailed by remember { mutableStateOf(false) }

    fun search() {
        submitted = query.trim()
        page = 1
        attempt++
        focus.clearFocus()
    }

    LaunchedEffect(repository, online, submitted, page, attempt) {
        if (!online) return@LaunchedEffect
        loading = true
        failed = false
        results = null
        try {
            results = repository.api.stashScenes(submitted, page)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        } finally {
            loading = false
        }
    }

    val localOnly = downloadedOnly || !online
    var editingSections by rememberSaveable { mutableStateOf(false) }
    val sectionOrder = sectionLayout(sections, stashSectionLabels)
    val showTransfers =
        !localOnly &&
            !editingSections &&
            sectionOrder.any { it.section == "downloads" && it.visible }
    var transferId by remember { mutableStateOf<Long?>(null) }
    var transferRevision by remember { mutableStateOf(0) }
    var confirming by remember { mutableStateOf<Pair<TvDownload, Boolean>?>(null) }
    var transfers by remember(repository, username) { mutableStateOf(emptyList<TvDownload>()) }
    var transfersFailed by remember(repository, username) { mutableStateOf(false) }
    var transfersLoaded by remember(repository, username) { mutableStateOf(false) }
    LaunchedEffect(repository, username, showTransfers, transferRevision) {
        if (!showTransfers) return@LaunchedEffect
        while (isActive) {
            try {
                transfers = repository.api.stashDownloads()
                transfersLoaded = true
                transfersFailed = false
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                transfers = emptyList()
                transfersFailed = true
            }
            delay(15_000)
        }
    }

    val scenes =
        if (localOnly)
            saved
                .filter { it.title.contains(query.trim(), ignoreCase = true) }
                .map { StashScene(it.id, it.title) }
        else results?.scenes.orEmpty()

    val savedIds = remember(saved) { saved.mapTo(mutableSetOf()) { it.id } }
    val recent =
        if (
            !localOnly &&
                submitted.isEmpty() &&
                page == 1 &&
                sectionOrder.any { it.section == "recentlyAdded" && it.visible }
        )
            scenes.take(8)
        else emptyList()
    val remaining = scenes.drop(recent.size)
    val grid = rememberLazyGridState()
    LaunchedEffect(page, attempt, downloadedOnly) { grid.scrollToItem(0) }

    fun details(scene: StashScene) {
        selected = scene
        deletionFailed = false
    }

    fun play(scene: StashScene) {
        selected = null
        context.startActivity(PlayerActivity.stashIntent(context, scene.id, scene.title))
    }

    fun control(item: TvDownload, command: String) {
        scope.launch {
            try {
                onMessage(repository.api.changeDownload(item.id, command, "stash"))
                if (command == "delete" || command == "remove") {
                    transfers = transfers.filterNot { it.id == item.id }
                    if (transferId == item.id) transferId = null
                }
                transferRevision++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onMessage((e as? ApiException)?.readable ?: "Couldn't change the download.")
            }
        }
    }

    if (editingSections) {
        SectionEditMode(
            title = "Stash",
            labels = stashSectionLabels,
            sections = sectionOrder,
            page = "stash",
            onDone = { editingSections = false },
            onSave = { draft, _ ->
                val current = repository.api.profile(username)
                repository.api.saveProfile(
                    username,
                    ProfileUpdate(
                        current.version,
                        settings = current.settings.copy(stashSections = draft),
                    ),
                )
                repository.refresh()
            },
        )
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(145.dp),
        state = grid,
        modifier = Modifier.fillMaxWidth().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) { topBar() }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
            ) {
                Text(
                    "Stash",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.displayMedium,
                    color = Alles.Text,
                )
                if (online) {
                    TextButton(onClick = { editingSections = true }) {
                        Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Edit")
                    }
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { if (it.length <= 100) query = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Search Stash") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search() }),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!localOnly) Button(onClick = ::search) { Text("Search") }
                    if (online) {
                        OutlinedButton(onClick = { downloadedOnly = !downloadedOnly }) {
                            Text(if (downloadedOnly) "Show library" else "On this device")
                        }
                    }
                }
            }
        }
        if (localOnly) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                MediaHeading(
                    if (online) "On this device" else "Offline · On this device",
                    scenes.size,
                )
            }
            if (scenes.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) { Text("No downloads found.") }
            }
            items(scenes, key = { it.id }) { scene ->
                StashCard(scene, repository, true, true, { play(scene) }, { details(scene) })
            }
        } else {
            val visible = sectionOrder.filter { it.visible }
            if (visible.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text("All sections are hidden. Choose Edit to show them again.")
                }
            }
            for (entry in visible) {
                val title = stashSectionLabels.getValue(entry.section)
                val expanded = SectionFolds.isOpen("stash", entry.section, entry.collapsed)
                when (entry.section) {
                    "recentlyAdded" ->
                        if (recent.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                MediaHeading(title, recent.size, entry, "stash")
                            }
                            if (expanded)
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        items(recent, key = { it.id }) { scene ->
                                            StashCard(
                                                scene,
                                                repository,
                                                scene.id in savedIds,
                                                true,
                                                { play(scene) },
                                                { details(scene) },
                                                Modifier.width(220.dp),
                                            )
                                        }
                                    }
                                }
                        }
                    "downloads" -> {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            MediaHeading(title, downloadCount(transfers), entry, "stash")
                        }
                        if (expanded && transfers.isEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Text(
                                    when {
                                        transfersFailed -> "Couldn't load Transmission downloads."
                                        !transfersLoaded -> "Loading…"
                                        else -> "No downloads."
                                    },
                                    color = Alles.Muted,
                                )
                            }
                        }
                        if (expanded)
                            items(
                                transfers.take(15),
                                key = { "torrent-${it.id}" },
                                span = { GridItemSpan(maxLineSpan) },
                            ) { item ->
                                DownloadRow(
                                    item,
                                    write,
                                    onDetails = { transferId = item.id },
                                    onToggle = {
                                        control(
                                            item,
                                            if (item.status == "stopped") "start" else "stop",
                                        )
                                    },
                                    onRemove = { confirming = item to false },
                                    onDelete = { confirming = item to true },
                                )
                            }
                    }
                    "library" -> {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            MediaHeading(
                                if (submitted.isNotEmpty()) "Search results" else title,
                                remaining.size,
                                entry,
                                "stash",
                            )
                        }
                        if (!expanded) continue
                        if (loading) item(span = { GridItemSpan(maxLineSpan) }) { Text("Loading…") }
                        if (failed)
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                TextButton(onClick = { attempt++ }) {
                                    Text("Couldn't load Stash. Retry")
                                }
                            }
                        if (scenes.isEmpty() && results != null) {
                            item(span = { GridItemSpan(maxLineSpan) }) { Text("No scenes found.") }
                        }
                        items(remaining, key = { it.id }) { scene ->
                            StashCard(
                                scene,
                                repository,
                                scene.id in savedIds,
                                true,
                                { play(scene) },
                                { details(scene) },
                            )
                        }
                        if (!loading && !failed && (page > 1 || results?.hasMore == true)) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (page > 1)
                                        OutlinedButton(onClick = { page-- }) { Text("Previous") }
                                    if (results?.hasMore == true)
                                        OutlinedButton(onClick = { page++ }) { Text("Next") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    transferId?.let { id ->
        ModalBottomSheet(
            onDismissRequest = { transferId = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Alles.Surface,
        ) {
            Column(Modifier.navigationBarsPadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    CloseButton({ transferId = null })
                }
                TvDetailsScreen(
                    path = "downloads/$id",
                    revision = transferRevision,
                    repository = repository,
                    libraryKey = null,
                    online = online,
                    write = write,
                    onOpenItem = {},
                    onToggle = { control(it, if (it.status == "stopped") "start" else "stop") },
                    onRemove = { item, files -> confirming = item to files },
                    onRemoveRequest = {},
                    removingRequest = false,
                    onMessage = onMessage,
                    page = "stash",
                )
            }
        }
    }

    confirming?.let { (item, deleteFiles) ->
        DownloadRemovalDialog(item, deleteFiles, { confirming = null }) {
            confirming = null
            control(item, if (deleteFiles) "delete" else "remove")
        }
    }

    selected?.let { scene ->
        val key = MediaDownloads.Key(library, scene.id)
        val downloaded = saved.any { it.id == scene.id }
        val state = status[key]
        // A bottom sheet, as the TV info sheets.
        ModalBottomSheet(
            onDismissRequest = { selected = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Alles.Surface,
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier =
                    Modifier.verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 20.dp)
                        .navigationBarsPadding(),
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        scene.title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = Alles.Text,
                        modifier = Modifier.weight(1f),
                    )
                    CloseButton({ selected = null })
                }
                scene.thumbnail?.let { thumbnail ->
                    Artwork(
                        repository.api.absoluteUrl(thumbnail),
                        Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                        privateArtwork = true,
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(enabled = downloaded || online, onClick = { play(scene) }) {
                        Text("Play")
                    }
                    if (downloaded) {
                        OutlinedButton(onClick = { deletionFailed = !downloads.delete(key) }) {
                            Text("Delete download")
                        }
                    } else {
                        OutlinedButton(
                            onClick = {
                                downloads.start(key, scene.title) {
                                    repository.api.stashDownload(scene.id)
                                }
                            },
                            enabled = online && state !is MediaDownloads.Status.Downloading,
                        ) {
                            Text(downloadLabel(state))
                        }
                    }
                }
                if (deletionFailed) Text("Couldn't delete the download.", color = Alles.Coral)
                DownloadProgress(state, onCancel = { downloads.cancel(key) })
            }
        }
    }
}

@Composable
private fun StashCard(
    scene: StashScene,
    repository: Repository,
    downloaded: Boolean,
    canPlay: Boolean,
    onPlay: () -> Unit,
    onDetails: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    val duration = scene.durationSeconds?.let { "${(it / 60).toInt()} min" }
    val subtitle = listOfNotNull(duration, "Downloaded".takeIf { downloaded }).joinToString(" · ")
    MediaCardLayout(
        title = scene.title,
        subtitle = subtitle.ifEmpty { null },
        image = scene.thumbnail?.let(repository.api::absoluteUrl),
        wide = true,
        artworkLabel = if (canPlay) "Play ${scene.title}" else "Details for ${scene.title}",
        onArtwork = if (canPlay) onPlay else onDetails,
        onDetails = onDetails,
        modifier = modifier,
        privateArtwork = true,
    )
}
