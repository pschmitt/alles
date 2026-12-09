package dev.pschmitt.alles.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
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
import dev.pschmitt.alles.net.StashResults
import dev.pschmitt.alles.net.StashScene
import dev.pschmitt.alles.net.TvDownload
import dev.pschmitt.alles.ui.components.Artwork
import dev.pschmitt.alles.ui.components.CloseButton
import dev.pschmitt.alles.ui.components.DownloadProgress
import dev.pschmitt.alles.ui.components.SectionLabel
import dev.pschmitt.alles.ui.components.downloadLabel
import dev.pschmitt.alles.ui.player.PlayerActivity
import dev.pschmitt.alles.ui.theme.Alles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StashScreen(
    repository: Repository,
    username: String,
    online: Boolean,
    topBar: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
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
    var transfers by remember(repository, username) { mutableStateOf(emptyList<TvDownload>()) }
    var transfersFailed by remember(repository, username) { mutableStateOf(false) }
    LaunchedEffect(repository, username, localOnly) {
        if (localOnly) return@LaunchedEffect
        while (isActive) {
            try {
                transfers = repository.api.stashDownloads()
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
    val recent = if (!localOnly && submitted.isEmpty() && page == 1) scenes.take(8) else emptyList()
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
            Text(
                "Stash",
                Modifier.padding(top = 12.dp),
                style = MaterialTheme.typography.displayMedium,
            )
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
                            Text(if (downloadedOnly) "Show library" else "Downloads")
                        }
                    }
                }
            }
        }
        if (!localOnly && transfers.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { SectionLabel("Transmission downloads") }
            items(
                transfers.take(15),
                key = { "torrent-${it.id}" },
                span = { GridItemSpan(maxLineSpan) },
            ) {
                DownloadRow(it)
            }
        }
        if (!localOnly && transfersFailed)
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text("Couldn't load Transmission downloads.")
            }
        if (!online) item(span = { GridItemSpan(maxLineSpan) }) { Text("Offline · Downloads") }
        if (!localOnly && loading) item(span = { GridItemSpan(maxLineSpan) }) { Text("Loading…") }
        if (!localOnly && failed)
            item(span = { GridItemSpan(maxLineSpan) }) {
                TextButton(onClick = { attempt++ }) { Text("Couldn't load Stash. Retry") }
            }
        if (scenes.isEmpty() && (localOnly || results != null))
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(if (localOnly) "No downloads found." else "No scenes found.")
            }
        if (recent.isNotEmpty())
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionLabel("Recently added")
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
        val remaining = scenes.drop(recent.size)
        if (remaining.isNotEmpty())
            item(span = { GridItemSpan(maxLineSpan) }) {
                SectionLabel(
                    when {
                        localOnly -> "Downloads"
                        submitted.isNotEmpty() -> "Search results"
                        else -> "Library"
                    }
                )
            }
        items(remaining, key = { it.id }) { scene ->
            StashCard(
                scene,
                repository,
                scene.id in savedIds,
                online || scene.id in savedIds,
                { play(scene) },
                { details(scene) },
                Modifier.fillMaxWidth(),
            )
        }
        if (!localOnly && !loading && !failed && (page > 1 || results?.hasMore == true))
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (page > 1) OutlinedButton(onClick = { page-- }) { Text("Previous") }
                    if (results?.hasMore == true)
                        OutlinedButton(onClick = { page++ }) { Text("Next") }
                }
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
    modifier: Modifier,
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
