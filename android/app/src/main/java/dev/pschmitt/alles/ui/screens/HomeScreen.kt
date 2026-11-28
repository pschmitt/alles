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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pschmitt.alles.data.AppState
import dev.pschmitt.alles.net.AllesApi
import dev.pschmitt.alles.net.Profile
import dev.pschmitt.alles.net.Shortcut
import dev.pschmitt.alles.ui.components.HomeEditor
import dev.pschmitt.alles.ui.components.SectionLabel
import dev.pschmitt.alles.ui.components.iconFor
import dev.pschmitt.alles.ui.components.pressable
import dev.pschmitt.alles.ui.theme.Alles

/** Shortcut tiles: Home Assistant scripts, scenes, toggles, quick adds. */
@Composable
fun HomeScreen(
    state: AppState,
    api: AllesApi,
    onShortcut: (String) -> Unit,
    onMessage: (String) -> Unit,
    onProfileChanged: () -> Unit,
) {
    val snapshot = state.snapshot
    val shortcuts = snapshot?.shortcuts.orEmpty()
    var editing by rememberSaveable { mutableStateOf(false) }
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
                    SectionLabel("Home Assistant")
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Home",
                        style = MaterialTheme.typography.displayMedium,
                        color = Alles.Text,
                    )
                }
                if (snapshot?.user?.connectors?.homeAssistant == true) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier =
                            Modifier.clip(RoundedCornerShape(24.dp))
                                .background(if (editing) Alles.Lime else Alles.SurfaceHigh)
                                .pressable(
                                    onClick = {
                                        if (editing) onProfileChanged()
                                        editing = !editing
                                    },
                                    label = if (editing) "Done" else "Edit",
                                )
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Icon(
                            if (editing) Icons.Rounded.Check else Icons.Rounded.Edit,
                            null,
                            tint = if (editing) Alles.Ink else Alles.Text,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (editing) "Done" else "Edit",
                            color = if (editing) Alles.Ink else Alles.Text,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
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
        if (shortcuts.isEmpty()) {
            item(span = { GridItemSpan(2) }) {
                Text(
                    "No tiles yet. Choose Edit to add lights, scripts and scenes from Home Assistant.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Alles.Muted,
                )
            }
        }
        shortcuts
            .firstOrNull { it.pinned }
            ?.let { hero ->
                item(span = { GridItemSpan(2) }, key = hero.id) {
                    Tile(hero, hero.id in state.pendingShortcutIds, wide = true) {
                        onShortcut(hero.id)
                    }
                }
            }
        items(
            shortcuts.filterNot { it == shortcuts.firstOrNull { s -> s.pinned } },
            key = { it.id },
        ) { shortcut ->
            Tile(shortcut, shortcut.id in state.pendingShortcutIds, wide = false) {
                onShortcut(shortcut.id)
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
private fun Tile(shortcut: Shortcut, queued: Boolean, wide: Boolean, onClick: () -> Unit) {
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
                .pressable(onClick = onClick, label = shortcut.title)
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
