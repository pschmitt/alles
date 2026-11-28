package dev.pschmitt.alles.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pschmitt.alles.data.AppState
import dev.pschmitt.alles.net.Snapshot
import dev.pschmitt.alles.ui.components.Avatar
import dev.pschmitt.alles.ui.components.ItemMenu
import dev.pschmitt.alles.ui.components.MenuEntry
import dev.pschmitt.alles.ui.components.SectionLabel
import dev.pschmitt.alles.ui.components.SyncPill
import dev.pschmitt.alles.ui.components.pressable
import dev.pschmitt.alles.ui.theme.Alles
import kotlinx.coroutines.launch

/** The welcome briefing: greeting, a short summary, what is next, the house. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(
    state: AppState,
    onRefresh: suspend () -> Boolean,
    onShortcut: (String) -> Unit,
    onCompleteTask: (String) -> Unit,
    onSignOut: () -> Unit,
    onOpenTasks: () -> Unit,
    onSettings: () -> Unit,
    onAdmin: (() -> Unit)?,
    onSearch: () -> Unit,
    personMenu: (dev.pschmitt.alles.net.Person) -> List<MenuEntry>,
) {
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    val snapshot = state.snapshot
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            scope.launch {
                refreshing = true
                onRefresh()
                refreshing = false
            }
        },
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                ) {
                    SyncPill(
                        state.online,
                        state.fetchedAt,
                        state.pending.size,
                        serverDown = state.serverDown,
                    )
                    Spacer(Modifier.weight(1f))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier.size(44.dp)
                                .clip(CircleShape)
                                .background(Alles.Surface)
                                .pressable(onClick = onSearch, label = "Search everything"),
                    ) {
                        Icon(Icons.Rounded.Search, "Search everything", tint = Alles.TextSoft)
                    }
                    Spacer(Modifier.width(10.dp))
                    ProfileButton(
                        name = snapshot?.user?.displayName ?: "",
                        avatar = snapshot?.user?.avatar,
                        onSettings = onSettings,
                        onSignOut = onSignOut,
                        onAdmin = onAdmin,
                    )
                }
            }
            if (snapshot == null) {
                item { Loading() }
                return@LazyColumn
            }
            item { Briefing(snapshot) }
            snapshot.briefing.nextTask
                ?.takeUnless { it.id in state.pendingTaskIds }
                ?.let { next ->
                    item {
                        NextUp(
                            time = next.time,
                            content = next.content,
                            onDone = { onCompleteTask(next.id) },
                        )
                    }
                }
            item { Tiles(snapshot, state, onOpenTasks) }
            if (snapshot.briefing.people.isNotEmpty()) {
                item { People(snapshot.briefing.people, personMenu) }
            }
            val quick =
                snapshot.shortcuts.filter { it.pinned }.ifEmpty { snapshot.shortcuts.take(3) }
            if (quick.isNotEmpty()) {
                item {
                    SectionLabel("Quick", modifier = Modifier.padding(top = 8.dp))
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(quick, key = { it.id }) { shortcut ->
                            val queued = shortcut.id in state.pendingShortcutIds
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier =
                                    Modifier.height(48.dp)
                                        .clip(CircleShape)
                                        .border(
                                            BorderStroke(
                                                1.5.dp,
                                                if (queued) Alles.Coral else Alles.Outline,
                                            ),
                                            CircleShape,
                                        )
                                        .pressable(
                                            onClick = { onShortcut(shortcut.id) },
                                            label = shortcut.title,
                                        )
                                        .padding(horizontal = 18.dp),
                            ) {
                                Text(
                                    shortcut.title,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Alles.Text,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Briefing(snapshot: Snapshot) {
    val briefing = snapshot.briefing
    Column(Modifier.padding(top = 16.dp, bottom = 8.dp)) {
        SectionLabel(briefing.dateLabel)
        Spacer(Modifier.height(8.dp))
        Text(
            briefing.greeting.replace(", ", ",\n"),
            style = MaterialTheme.typography.displayLarge,
            color = Alles.Text,
        )
        Spacer(Modifier.height(16.dp))
        Text(briefing.summary, style = MaterialTheme.typography.bodyLarge, color = Alles.TextSoft)
    }
}

@Composable
private fun NextUp(time: String?, content: String, onDone: () -> Unit) {
    Row(
        verticalAlignment = Alignment.Bottom,
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 120.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(Alles.Lime)
                .padding(20.dp),
    ) {
        Column(Modifier.weight(1f)) {
            SectionLabel(
                if (time != null) "Next up · $time" else "Next up",
                color = Alles.Ink.copy(alpha = 0.7f),
            )
            Spacer(Modifier.height(6.dp))
            Text(content, style = MaterialTheme.typography.headlineSmall, color = Alles.Ink)
        }
        Spacer(Modifier.width(12.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.size(52.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Alles.Ink)
                    .pressable(onClick = onDone, label = "Mark done"),
        ) {
            Icon(Icons.Rounded.Check, contentDescription = "Mark done", tint = Alles.Lime)
        }
    }
}

@Composable
private fun Tiles(snapshot: Snapshot, state: AppState, onOpenTasks: () -> Unit) {
    val briefing = snapshot.briefing
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val highlight = briefing.highlights.firstOrNull()
        val weather = briefing.weather
        StatTile(
            icon = {
                Icon(Icons.Rounded.Home, null, tint = Alles.Coral, modifier = Modifier.size(28.dp))
            },
            big =
                highlight?.value
                    ?: weather?.temperature?.let { "%.0f%s".format(it, weather.unit ?: "°") }
                    ?: "—",
            small =
                highlight?.label
                    ?: briefing.people.let { people ->
                        val home = people.count { it.home }
                        if (people.isEmpty()) "Home" else "$home of ${people.size} home"
                    },
            modifier = Modifier.weight(1f),
        )
        val open = snapshot.tasks.count { it.id !in state.pendingTaskIds }
        StatTile(
            icon = {
                Icon(
                    Icons.Rounded.CheckBox,
                    null,
                    tint = Alles.Sky,
                    modifier = Modifier.size(28.dp),
                )
            },
            big = open.toString(),
            small =
                if (briefing.tasksOverdue > 0) "Tasks · ${briefing.tasksOverdue} overdue"
                else "Tasks today",
            modifier = Modifier.weight(1f).pressable(onClick = onOpenTasks, label = "Open tasks"),
        )
    }
}

/** Who is home, with their Gravatar where they have an Alles account (as on the web). */
@Composable
private fun People(
    people: List<dev.pschmitt.alles.net.Person>,
    personMenu: (dev.pschmitt.alles.net.Person) -> List<MenuEntry>,
) {
    Column(Modifier.padding(top = 8.dp)) {
        SectionLabel("Around the house")
        Spacer(Modifier.height(10.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            people.forEach { person ->
                var menu by remember { mutableStateOf(false) }
                val entries = personMenu(person)
                Box {
                    ItemMenu(menu, { menu = false }, person.name, entries)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier =
                            Modifier.clip(CircleShape)
                                .background(Alles.Surface)
                                .pressable(
                                    onClick = { if (entries.isNotEmpty()) menu = true },
                                    label = person.name,
                                    onLongClick = { if (entries.isNotEmpty()) menu = true },
                                )
                                .padding(start = 5.dp, end = 14.dp, top = 5.dp, bottom = 5.dp),
                    ) {
                        Avatar(
                            person.name,
                            person.avatar,
                            34.dp,
                            modifier =
                                Modifier.border(
                                        BorderStroke(
                                            2.dp,
                                            if (person.home) Alles.Lime else Alles.Faint,
                                        ),
                                        CircleShape,
                                    )
                                    .graphicsLayer { alpha = if (person.home) 1f else 0.6f },
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            person.name,
                            color = Alles.Text,
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (person.home) "home" else "away",
                            color = Alles.Muted,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(
    icon: @Composable () -> Unit,
    big: String,
    small: String,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        modifier =
            modifier
                .height(140.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(Alles.Surface)
                .padding(18.dp),
    ) {
        icon()
        Column {
            Text(
                buildAnnotatedString { withStyle(SpanStyle(fontSize = 34.sp)) { append(big) } },
                style = MaterialTheme.typography.headlineMedium,
                color = Alles.Text,
                maxLines = 1,
            )
            Text(
                small,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                color = Alles.Muted,
            )
        }
    }
}

@Composable
private fun ProfileButton(
    name: String,
    avatar: String?,
    onSettings: () -> Unit,
    onSignOut: () -> Unit,
    onAdmin: (() -> Unit)?,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        Avatar(
            name,
            avatar,
            44.dp,
            modifier = Modifier.pressable(onClick = { open = true }, label = "Profile"),
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Settings") },
                onClick = {
                    open = false
                    onSettings()
                },
            )
            if (onAdmin != null) {
                DropdownMenuItem(
                    text = { Text("Admin") },
                    onClick = {
                        open = false
                        onAdmin()
                    },
                )
            }
            DropdownMenuItem(
                text = { Text("Sign out") },
                onClick = {
                    open = false
                    onSignOut()
                },
            )
        }
    }
}

@Composable
private fun Loading() {
    Column(Modifier.padding(top = 40.dp)) {
        Text(
            "Getting\nyour day…",
            style = MaterialTheme.typography.displayLarge,
            color = Alles.Faint,
        )
    }
}
