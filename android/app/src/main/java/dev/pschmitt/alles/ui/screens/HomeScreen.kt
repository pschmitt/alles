package dev.pschmitt.alles.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pschmitt.alles.data.AppState
import dev.pschmitt.alles.net.AllesApi
import dev.pschmitt.alles.net.ApiException
import dev.pschmitt.alles.net.DashboardSection
import dev.pschmitt.alles.net.HomeSection
import dev.pschmitt.alles.net.Profile
import dev.pschmitt.alles.net.ProfileUpdate
import dev.pschmitt.alles.net.Shortcut
import dev.pschmitt.alles.net.readOnlyText
import dev.pschmitt.alles.ui.components.Divider
import dev.pschmitt.alles.ui.components.HomeEditor
import dev.pschmitt.alles.ui.components.ItemMenu
import dev.pschmitt.alles.ui.components.MenuEntry
import dev.pschmitt.alles.ui.components.iconFor
import dev.pschmitt.alles.ui.components.pressable
import dev.pschmitt.alles.ui.theme.Alles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Shortcut tiles: Home Assistant scripts, scenes, toggles, quick adds. */
@Composable
fun HomeScreen(
    state: AppState,
    api: AllesApi,
    editRequest: Int,
    onShortcut: (String) -> Unit,
    onMessage: (String) -> Unit,
    onProfileChanged: () -> Unit,
    readOnly: Boolean = false,
) {
    val snapshot = state.snapshot
    val shortcuts = snapshot?.shortcuts.orEmpty()
    var editing by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(editRequest) { if (editRequest > 0 && !readOnly) editing = true }
    val scope = rememberCoroutineScope()
    var removing by remember { mutableStateOf<Shortcut?>(null) }
    val username = snapshot?.user?.username
    var dashboardDraft by
        remember(username) { mutableStateOf<Pair<Long, List<DashboardSection>>?>(null) }
    var savedDashboard by remember(username) { mutableStateOf<Profile?>(null) }
    var dashboardSaving by remember(username) { mutableStateOf(false) }
    var dashboardError by remember(username) { mutableStateOf<String?>(null) }
    var dashboardStale by remember(username) { mutableStateOf(false) }
    val latestDashboard = savedDashboard?.takeIf { it.version > (snapshot?.profileVersion ?: 0) }
    val dashboard = latestDashboard?.dashboard ?: snapshot?.dashboard.orEmpty()
    val visibleSections = dashboard.filter {
        it.visible &&
            when (it.section) {
                HomeSection.Bookmarks -> !readOnly || snapshot?.bookmarks.orEmpty().isNotEmpty()
                HomeSection.Shortcuts -> snapshot?.user?.connectors?.homeAssistant == true
            }
    }
    LaunchedEffect(readOnly) {
        if (readOnly) {
            editing = false
            dashboardDraft = null
        }
    }
    val draft = dashboardDraft
    if (username != null && draft != null && !readOnly) {
        DashboardEditor(
            sections = draft.second,
            canSave = state.online && !dashboardStale,
            saving = dashboardSaving,
            error = dashboardError,
            onDismiss = { dashboardDraft = null },
            onSave = { sections ->
                dashboardSaving = true
                dashboardError = null
                scope.launch {
                    try {
                        savedDashboard =
                            api.saveProfile(
                                username,
                                ProfileUpdate(draft.first, dashboard = sections),
                            )
                        dashboardDraft = null
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        dashboardStale = e is ApiException && e.code == 409
                        dashboardError =
                            if (dashboardStale)
                                "The profile changed. Reopen Edit dashboard to try again."
                            else e.message ?: "Couldn't save the dashboard."
                    } finally {
                        dashboardSaving = false
                        onProfileChanged()
                    }
                }
            },
        )
    }
    // Change the tiles from a long-press menu; the editor's rules apply on the server.
    fun saveTiles(
        change: (List<dev.pschmitt.alles.net.Tile>) -> List<dev.pschmitt.alles.net.Tile>,
        done: String? = null,
    ) {
        val current = snapshot ?: return
        scope.launch {
            try {
                api.saveProfile(
                    current.user.username,
                    dev.pschmitt.alles.net.ProfileUpdate(
                        current.profileVersion,
                        shortcuts = change(shortcuts.mapNotNull { it.toTile() }),
                    ),
                )
                done?.let(onMessage)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                onMessage(e.message ?: "Couldn't change the tiles")
            } finally {
                onProfileChanged()
            }
        }
    }
    fun menuFor(shortcut: Shortcut): List<MenuEntry> {
        val index = shortcuts.indexOfFirst { it.id == shortcut.id }
        val online = state.online
        if (readOnly)
            return listOf(MenuEntry("Run", iconFor(shortcut.icon)) { onShortcut(shortcut.id) })
        fun move(delta: Int) =
            saveTiles({ list ->
                list.toMutableList().also { it.add(index + delta, it.removeAt(index)) }
            })
        return listOf(
            MenuEntry("Run", iconFor(shortcut.icon)) { onShortcut(shortcut.id) },
            Divider,
            MenuEntry("Edit tiles", Icons.Rounded.Edit, enabled = online) { editing = true },
            MenuEntry(
                if (shortcut.pinned) "Unpin from Quick actions" else "Pin to Quick actions",
                Icons.Rounded.PushPin,
                enabled = online,
            ) {
                saveTiles({ list ->
                    list.map { if (it.id == shortcut.id) it.copy(pinned = !it.pinned) else it }
                })
            },
            MenuEntry(
                "Move earlier",
                Icons.AutoMirrored.Rounded.ArrowBack,
                enabled = online && index > 0,
            ) {
                move(-1)
            },
            MenuEntry(
                "Move later",
                Icons.AutoMirrored.Rounded.ArrowForward,
                enabled = online && index < shortcuts.lastIndex,
            ) {
                move(1)
            },
            Divider,
            MenuEntry("Remove from Home", Icons.Rounded.Delete, danger = true, enabled = online) {
                removing = shortcut
            },
        )
    }
    removing?.let { shortcut ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove ${shortcut.title}?") },
            text = {
                Text(
                    "The tile disappears from Home on all your devices. Add it again with Edit tiles."
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        removing = null
                        saveTiles(
                            { list -> list.filterNot { it.id == shortcut.id } },
                            "Tile removed",
                        )
                    }
                ) {
                    Text("Remove", color = Alles.Coral)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { removing = null }) {
                    Text("Cancel")
                }
            },
            containerColor = Alles.SurfaceHigh,
        )
    }
    // The profile being edited; saved versions replace it so edits chain without conflicts.
    var profile by remember { mutableStateOf<Profile?>(null) }
    LaunchedEffect(editing) {
        profile =
            if (editing && snapshot != null) {
                Profile(
                    username = snapshot.user.username,
                    version = snapshot.profileVersion,
                    shortcuts = shortcuts.mapNotNull { it.toTile() },
                    settings = snapshot.settings,
                )
            } else null
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 120.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
    ) {
        item(span = { GridItemSpan(2) }) {
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.padding(top = 40.dp, bottom = 8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Home",
                        style = MaterialTheme.typography.displayMedium,
                        color = Alles.Text,
                    )
                }
                if (editing && !readOnly) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier =
                            Modifier.clip(RoundedCornerShape(24.dp))
                                .background(Alles.Lime)
                                .pressable(
                                    onClick = {
                                        onProfileChanged()
                                        editing = false
                                    },
                                    label = "Done",
                                )
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Check,
                            null,
                            tint = Alles.Ink,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Done",
                            color = Alles.Ink,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                } else if (snapshot != null && !readOnly && state.online) {
                    TextButton(
                        onClick = {
                            dashboardError = null
                            dashboardStale = false
                            dashboardDraft =
                                (latestDashboard?.version ?: snapshot.profileVersion) to dashboard
                        }
                    ) {
                        Text("Edit dashboard")
                    }
                }
            }
        }
        if (readOnly) {
            item(span = { GridItemSpan(2) }) {
                Text(
                    readOnlyText("home"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Alles.Muted,
                )
            }
        }
        val current = profile
        if (editing && current != null) {
            item(span = { GridItemSpan(2) }) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Tap a tile to change it. Your changes reach your other devices right away.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Alles.Muted,
                    )
                    HomeEditor(
                        profile = current,
                        admin = snapshot?.user?.admin == true,
                        api = api,
                        onProfile = {
                            profile = it
                            onProfileChanged()
                        },
                        onMessage = onMessage,
                    )
                }
            }
            return@LazyVerticalGrid
        }
        if (snapshot != null && visibleSections.isEmpty()) {
            item(span = { GridItemSpan(2) }) {
                Text(
                    if (readOnly || !state.online) "No sections to show."
                    else "No sections to show. Choose Edit dashboard to show sections on Home.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Alles.Muted,
                )
            }
        }
        for (entry in visibleSections) {
            when (entry.section) {
                HomeSection.Bookmarks -> {
                    if (snapshot != null) {
                        item(span = { GridItemSpan(2) }, key = "section:bookmarks") {
                            Bookmarks(
                                snapshot = snapshot,
                                api = api,
                                editable = !readOnly && state.online,
                                readOnly = readOnly,
                                onMessage = onMessage,
                                onProfileChanged = onProfileChanged,
                            )
                        }
                    }
                }
                HomeSection.Shortcuts -> {
                    item(span = { GridItemSpan(2) }, key = "section:shortcuts") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                HomeSection.Shortcuts.label(),
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.titleLarge,
                            )
                            if (!readOnly && state.online) {
                                TextButton(onClick = { editing = true }) { Text("Edit tiles") }
                            }
                        }
                    }
                    if (shortcuts.isEmpty()) {
                        item(span = { GridItemSpan(2) }) {
                            Text(
                                if (readOnly) "No tiles yet."
                                else
                                    "No tiles yet. Choose Edit tiles to add lights, scripts and scenes from Home Assistant.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = Alles.Muted,
                            )
                        }
                    }
                    shortcuts
                        .firstOrNull { it.pinned }
                        ?.let { hero ->
                            item(span = { GridItemSpan(2) }, key = hero.id) {
                                Tile(
                                    hero,
                                    hero.id in state.pendingShortcutIds,
                                    wide = true,
                                    menuFor(hero),
                                ) {
                                    onShortcut(hero.id)
                                }
                            }
                        }
                    items(
                        shortcuts.filterNot { it == shortcuts.firstOrNull { s -> s.pinned } },
                        key = { it.id },
                    ) { shortcut ->
                        Tile(
                            shortcut,
                            shortcut.id in state.pendingShortcutIds,
                            wide = false,
                            menuFor(shortcut),
                        ) {
                            onShortcut(shortcut.id)
                        }
                    }
                }
            }
        }
        if (state.pending.isNotEmpty()) {
            item(span = { GridItemSpan(2) }) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(Alles.Surface)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(Alles.Coral))
                    Spacer(Modifier.width(12.dp))
                    Text(
                        if (state.online) "Sending…"
                        else "Queued offline · runs when you're back online",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Alles.TextSoft,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        state.pending.size.toString(),
                        style = MaterialTheme.typography.labelLarge,
                        color = Alles.Text,
                    )
                }
            }
        }
    }
}

@Composable
private fun Tile(
    shortcut: Shortcut,
    queued: Boolean,
    wide: Boolean,
    menu: List<MenuEntry>,
    onClick: () -> Unit,
) {
    var showMenu by remember { mutableStateOf(false) }
    ItemMenu(showMenu, { showMenu = false }, shortcut.title, menu)
    // A toggle that is on lights up in lime, whatever its configured colour.
    val slot = if (shortcut.isOn) "lime" else shortcut.color
    val background = Alles.slot(slot)
    val content = Alles.onSlot(slot)
    val subtitle =
        when {
            queued -> "Queued"
            shortcut.state != null -> describe(shortcut)
            else -> shortcut.subtitle
        }
    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        modifier =
            Modifier.fillMaxWidth()
                .height(if (wide) 132.dp else 150.dp)
                .clip(RoundedCornerShape(32.dp))
                .background(background)
                .pressable(
                    onClick = onClick,
                    label = shortcut.title,
                    onLongClick = { showMenu = true },
                )
                .padding(if (wide) 20.dp else 18.dp),
    ) {
        Icon(
            iconFor(shortcut.icon),
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(30.dp),
        )
        if (wide) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    shortcut.title,
                    style = MaterialTheme.typography.headlineMedium.copy(fontSize = 30.sp),
                    color = content,
                    modifier = Modifier.weight(1f),
                )
                subtitle?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelMedium,
                        color = content.copy(alpha = 0.7f),
                    )
                }
            }
        } else {
            Column {
                Text(
                    shortcut.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = content,
                    maxLines = 2,
                )
                subtitle?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                        color = content.copy(alpha = 0.7f),
                    )
                }
            }
        }
    }
}

private fun describe(shortcut: Shortcut): String {
    val state = shortcut.state ?: return ""
    return when (state.state) {
        "on" -> "On"
        "off" -> "Off"
        "unavailable" -> "Unavailable"
        else -> state.state + (state.unit ?: "")
    }
}
