package dev.pschmitt.alles.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import dev.pschmitt.alles.ui.player.PlayerActivity
import kotlinx.coroutines.CancellationException

@Composable
fun StashScreen(repository: Repository, username: String, online: Boolean) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val downloads = AllesApplication.from(context).mediaDownloads
    val library = remember(repository, username) {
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
    val scenes =
        if (localOnly) saved.filter { it.title.contains(query.trim(), ignoreCase = true) }
            .map { StashScene(it.id, it.title) }
        else results?.scenes.orEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxWidth().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Stash", Modifier.padding(top = 40.dp), style = MaterialTheme.typography.displayMedium)
        }
        item {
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
        if (!online) item { Text("Offline · Downloads") }
        if (!localOnly && loading) item { Text("Loading…") }
        if (!localOnly && failed) item {
            TextButton(onClick = { attempt++ }) { Text("Couldn't load Stash. Retry") }
        }
        if (scenes.isEmpty() && (localOnly || results != null)) item {
            Text(if (localOnly) "No downloads found." else "No scenes found.")
        }
        items(scenes, key = { it.id }) { scene ->
            Card(
                onClick = { selected = scene; deletionFailed = false },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(scene.title, style = MaterialTheme.typography.titleMedium)
                    val duration = scene.durationSeconds?.let { "${(it / 60).toInt()} min" }
                    val savedLabel = "Downloaded".takeIf { saved.any { entry -> entry.id == scene.id } }
                    val description = listOfNotNull(duration, savedLabel).joinToString(" · ")
                    if (description.isNotEmpty()) Text(description, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (!localOnly && !loading && !failed && (page > 1 || results?.hasMore == true)) item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (page > 1) OutlinedButton(onClick = { page-- }) { Text("Previous") }
                if (results?.hasMore == true) OutlinedButton(onClick = { page++ }) { Text("Next") }
            }
        }
    }

    selected?.let { scene ->
        val key = MediaDownloads.Key(library, scene.id)
        val downloaded = saved.any { it.id == scene.id }
        val state = status[key]
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(scene.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (downloaded) {
                        Text("Downloaded")
                        OutlinedButton(onClick = { deletionFailed = !downloads.delete(key) }) {
                            Text("Delete download")
                        }
                    } else {
                        OutlinedButton(
                            onClick = {
                                downloads.start(key, scene.title) { repository.api.stashDownload(scene.id) }
                            },
                            enabled = online && state != MediaDownloads.Status.Downloading,
                        ) {
                            Text(if (state == MediaDownloads.Status.Downloading) "Downloading…" else "Download")
                        }
                    }
                    if (deletionFailed) Text("Couldn't delete the download.")
                    if (state is MediaDownloads.Status.Failed) Text(state.message)
                }
            },
            confirmButton = {
                Button(
                    enabled = downloaded || online,
                    onClick = {
                        context.startActivity(PlayerActivity.stashIntent(context, scene.id, scene.title))
                    },
                ) { Text("Play") }
            },
            dismissButton = { TextButton(onClick = { selected = null }) { Text("Close") } },
        )
    }
}
