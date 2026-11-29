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
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pschmitt.alles.data.AppState
import dev.pschmitt.alles.net.AllesApi
import dev.pschmitt.alles.net.DashboardItemKind
import dev.pschmitt.alles.net.HomeCardKind
import dev.pschmitt.alles.net.HomeLayoutCard
import dev.pschmitt.alles.net.HomeLayoutSection
import dev.pschmitt.alles.net.HomeSection
import dev.pschmitt.alles.net.HomeSectionKind
import dev.pschmitt.alles.net.OverviewCard
import dev.pschmitt.alles.net.Profile
import dev.pschmitt.alles.net.Snapshot
import dev.pschmitt.alles.net.TodaySection
import dev.pschmitt.alles.net.canWrite
import dev.pschmitt.alles.net.dashboardItemOrder
import dev.pschmitt.alles.net.tabInfo
import dev.pschmitt.alles.ui.components.Avatar
import dev.pschmitt.alles.ui.components.HomeEditor
import dev.pschmitt.alles.ui.components.ItemMenu
import dev.pschmitt.alles.ui.components.MenuEntry
import dev.pschmitt.alles.ui.components.SectionLabel
import dev.pschmitt.alles.ui.components.SyncPill
import dev.pschmitt.alles.ui.components.iconFor
import dev.pschmitt.alles.ui.components.pressable
import dev.pschmitt.alles.ui.theme.Alles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** The welcome briefing: greeting, a short summary, what is next, the house. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(
    state: AppState,
    api: AllesApi,
    editTileRequest: Int,
    onEditTileRequestHandled: () -> Unit,
    onRefresh: suspend () -> Boolean,
    onShortcut: (String) -> Unit,
    onTileControl: (String, String, String, Int?) -> Unit,
    onCompleteTask: (String) -> Unit,
    onSignOut: () -> Unit,
    impersonating: Boolean = false,
    onOpenTasks: () -> Unit,
    onSettings: () -> Unit,
    onAdmin: (() -> Unit)?,
    onSearch: () -> Unit,
    onMessage: (String) -> Unit,
    personMenu: (dev.pschmitt.alles.net.Person) -> List<MenuEntry>,
) {
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    val snapshot = state.snapshot
    val canManageHome = snapshot.canWrite("home")
    val username = snapshot?.user?.username
    var controlTarget by remember(username) { mutableStateOf<Pair<String, String>?>(null) }
    val controlTile =
        snapshot?.shortcuts?.firstOrNull { (it.id to it.controlEntity) == controlTarget }
    val controlEntity = controlTile?.controlEntity
    if (
        canManageHome &&
            controlTile != null &&
            controlEntity != null &&
            controlTile.controls.isNotEmpty()
    ) {
        TileControlsDialog(controlTile, { controlTarget = null }) { control, value ->
            onTileControl(controlTile.id, controlEntity, control, value)
        }
    }
    val openControls: (String) -> Unit = { id ->
        controlTarget =
            snapshot?.shortcuts?.firstOrNull { it.id == id }?.controlEntity?.let { id to it }
    }
    var editing by rememberSaveable(username) { mutableStateOf(false) }
    var editingTiles by rememberSaveable(username) { mutableStateOf(false) }
    var editingBookmarks by rememberSaveable(username) { mutableStateOf(false) }
    var tileProfile by remember(username) { mutableStateOf<Profile?>(null) }
    LaunchedEffect(editTileRequest) {
        if (editTileRequest > 0) {
            if (canManageHome) {
                editing = true
                editingTiles = true
            }
            onEditTileRequestHandled()
        }
    }
    LaunchedEffect(editingTiles, username, canManageHome) {
        tileProfile = null
        if (editingTiles && canManageHome && username != null) {
            try {
                tileProfile = api.profile(username)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                editingTiles = false
                onMessage(e.message ?: "Couldn't load the tiles.")
            }
        } else if (!canManageHome) {
            editingTiles = false
        }
    }
    val layout =
        dashboardLayout(
            snapshot,
            api = api,
            online = state.online,
            allowed = editing,
            onClosed = { editing = false },
            onChanged = { scope.launch { onRefresh() } },
        )
    layout.editor?.let { editor ->
        editor()
        return
    }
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
                        impersonating = impersonating,
                        onAdmin = onAdmin,
                    )
                }
            }
            if (snapshot == null) {
                item { Loading() }
                return@LazyColumn
            }
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    SectionLabel(snapshot.briefing.dateLabel, modifier = Modifier.weight(1f))
                    if (state.online || editing) {
                        TextButton(
                            onClick = {
                                when {
                                    editingTiles -> editingTiles = false
                                    editingBookmarks -> editingBookmarks = false
                                    else -> editing = !editing
                                }
                            }
                        ) {
                            Text(if (editing) "Done" else "Edit")
                        }
                    }
                }
            }
            if (editingTiles && canManageHome) {
                item {
                    val current = tileProfile
                    if (current == null) Loading()
                    else
                        HomeEditor(
                            profile = current,
                            admin = snapshot.user.admin,
                            api = api,
                            onProfile = {
                                tileProfile = it
                                scope.launch { onRefresh() }
                            },
                            onMessage = onMessage,
                        )
                }
                return@LazyColumn
            }
            if (editingBookmarks && canManageHome) {
                item {
                    Bookmarks(
                        title = "Bookmarks",
                        snapshot = snapshot,
                        api = api,
                        editable = state.online,
                        readOnly = false,
                        onMessage = onMessage,
                        onProfileChanged = { scope.launch { onRefresh() } },
                    )
                }
                return@LazyColumn
            }
            if (editing) {
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = layout.open, enabled = state.online) {
                            Text("Edit dashboard")
                        }
                    }
                }
            }
            if (editing && canManageHome && layout.custom != null) {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { editingBookmarks = true }, enabled = state.online) {
                            Text("Add bookmark")
                        }
                        if (snapshot.user.connectors.homeAssistant) {
                            TextButton(onClick = { editingTiles = true }, enabled = state.online) {
                                Text("Edit tiles")
                            }
                        }
                    }
                }
            }
            val manageContent = editing && canManageHome
            val hasTiles =
                snapshot.tabInfo("home") != null && snapshot.user.connectors.homeAssistant
            val mixed = layout.placedItems.isNotEmpty()
            val mixedGroups =
                if (mixed)
                    snapshot
                        .dashboardItemOrder(layout.placedItems)
                        .filter { item ->
                            when (item.kind) {
                                DashboardItemKind.Bookmark ->
                                    snapshot.bookmarks.any { it.id == item.id }
                                DashboardItemKind.Shortcut ->
                                    hasTiles && snapshot.shortcuts.any { it.id == item.id }
                            }
                        }
                        .groupBy { it.group }
                else emptyMap()
            val next = snapshot.briefing.nextTask?.takeUnless { it.id in state.pendingTaskIds }
            val quick =
                snapshot.shortcuts.filter { it.pinned }.ifEmpty { snapshot.shortcuts.take(3) }
            fun overviewAvailable(card: OverviewCard): Boolean =
                when (card) {
                    OverviewCard.Weather -> snapshot.briefing.weather != null
                    OverviewCard.Tasks -> snapshot.user.connectors.todoist
                    OverviewCard.PeopleAtHome -> snapshot.briefing.people.isNotEmpty()
                }
            val cards =
                layout.cards
                    .filter { it.visible && overviewAvailable(it.section) }
                    .map { it.section }
            fun panelAvailable(section: TodaySection?): Boolean =
                when (section) {
                    TodaySection.Briefing -> true
                    TodaySection.NextUp -> next != null
                    TodaySection.Overview -> cards.isNotEmpty()
                    TodaySection.QuickActions -> quick.isNotEmpty()
                    TodaySection.AroundTheHouse ->
                        snapshot.briefing.people.isNotEmpty() ||
                            snapshot.briefing.highlights.isNotEmpty()
                    TodaySection.Bookmarks ->
                        manageContent ||
                            if (mixed) !mixedGroups[HomeSection.Bookmarks].isNullOrEmpty()
                            else snapshot.bookmarks.isNotEmpty()
                    TodaySection.Shortcuts ->
                        if (mixed)
                            !mixedGroups[HomeSection.Shortcuts].isNullOrEmpty() ||
                                (manageContent && hasTiles)
                        else hasTiles
                    null -> false
                }
            val filtered =
                layout.custom
                    ?.filter { it.visible }
                    ?.mapNotNull { group ->
                        val panel = group.kind.panel?.takeIf(::panelAvailable)
                        val visibleCards =
                            group.cards.filter { card ->
                                card.visible &&
                                    when (card.kind) {
                                        HomeCardKind.Bookmark ->
                                            snapshot.bookmarks.any { it.id == card.id }
                                        HomeCardKind.Shortcut ->
                                            hasTiles && snapshot.shortcuts.any { it.id == card.id }
                                        HomeCardKind.Overview ->
                                            OverviewCard.entries.any {
                                                it.id == card.id && overviewAvailable(it)
                                            }
                                    }
                            }
                        if (panel == null && visibleCards.isEmpty()) null
                        else
                            DisplaySection(
                                group.id,
                                panel,
                                group.title.takeIf(String::isNotBlank),
                                group,
                                visibleCards,
                            )
                    }
                    ?: layout.sections
                        .filter { it.visible && panelAvailable(it.section) }
                        .map {
                            DisplaySection(it.section.id, it.section, it.title)
                        }
            if (filtered.isEmpty()) {
                item {
                    Text(
                        if (state.online)
                            "No sections to show. Choose Edit to show sections on Home."
                        else "No sections to show.",
                        color = Alles.Muted,
                    )
                }
            }
            for ((key, section, customTitle, group, placedCards) in filtered) {
                val title = customTitle ?: section?.label() ?: group?.defaultTitle ?: "Section"
                if (
                    group == null &&
                        mixed &&
                        (section == TodaySection.Bookmarks || section == TodaySection.Shortcuts)
                ) {
                    val group =
                        if (section == TodaySection.Bookmarks) HomeSection.Bookmarks
                        else HomeSection.Shortcuts
                    item(key = key) {
                        Bookmarks(
                            title = title,
                            snapshot = snapshot,
                            api = api,
                            editable = manageContent && state.online,
                            readOnly = !manageContent,
                            onMessage = onMessage,
                            onProfileChanged = { scope.launch { onRefresh() } },
                            mixedItems = mixedGroups[group].orEmpty().map { it.toLayoutCard() },
                            showAddBookmark = group == HomeSection.Bookmarks,
                            onEditTiles =
                                if (group == HomeSection.Shortcuts && hasTiles) {
                                    { editingTiles = true }
                                } else null,
                            renderCard = { card ->
                                snapshot.shortcuts
                                    .find { it.id == card.id }
                                    ?.let {
                                        TodayShortcut(
                                            it,
                                            state,
                                            wide = false,
                                            onShortcut,
                                            openControls,
                                        )
                                    }
                            },
                        )
                    }
                    continue
                }
                when (section) {
                    null -> Unit
                    TodaySection.Briefing -> item(key = key) { Briefing(snapshot, customTitle) }
                    TodaySection.NextUp ->
                        next?.let {
                            item(key = key) {
                                NextUp(
                                    title = title,
                                    time = next.time,
                                    content = next.content,
                                    onDone = { onCompleteTask(next.id) },
                                )
                            }
                        }
                    TodaySection.Overview ->
                        item(key = key) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                customTitle?.let { SectionLabel(it) }
                                Tiles(snapshot, state, cards, onOpenTasks)
                            }
                        }
                    TodaySection.AroundTheHouse ->
                        item(key = key) {
                            People(
                                title,
                                snapshot.briefing.people,
                                personMenu,
                                snapshot.briefing.highlights,
                            )
                        }
                    TodaySection.Bookmarks ->
                        item(key = key) {
                            Bookmarks(
                                title = title,
                                snapshot = snapshot,
                                api = api,
                                editable = manageContent && state.online,
                                readOnly = !manageContent,
                                onMessage = onMessage,
                                onProfileChanged = { scope.launch { onRefresh() } },
                            )
                        }
                    TodaySection.Shortcuts -> {
                        item(key = key) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    title,
                                    Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleLarge,
                                )
                                if (manageContent) {
                                    TextButton(
                                        onClick = { editingTiles = true },
                                        enabled = state.online,
                                    ) {
                                        Text("Edit tiles")
                                    }
                                }
                            }
                        }
                        val pinned = snapshot.shortcuts.firstOrNull { it.pinned }
                        if (pinned != null) {
                            item(key = "shortcut:${pinned.id}") {
                                TodayShortcut(pinned, state, wide = true, onShortcut, openControls)
                            }
                        }
                        items(
                            snapshot.shortcuts.filterNot { it.id == pinned?.id }.chunked(2),
                            key = { "shortcuts:${it.first().id}" },
                        ) { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                row.forEach { shortcut ->
                                    Box(Modifier.weight(1f)) {
                                        TodayShortcut(
                                            shortcut,
                                            state,
                                            wide = false,
                                            onShortcut,
                                            openControls,
                                        )
                                    }
                                }
                                if (row.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                    TodaySection.QuickActions ->
                        item(key = key) {
                            SectionLabel(title, modifier = Modifier.padding(top = 8.dp))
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
                                                    onLongClick =
                                                        if (
                                                            canManageHome &&
                                                                shortcut.controls.isNotEmpty()
                                                        ) {
                                                            { openControls(shortcut.id) }
                                                        } else null,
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
                if (placedCards.isNotEmpty()) {
                    item(key = "cards:$key") {
                        Bookmarks(
                            title = title,
                            snapshot = snapshot,
                            api = api,
                            editable = manageContent && state.online,
                            readOnly = !manageContent,
                            onMessage = onMessage,
                            onProfileChanged = { scope.launch { onRefresh() } },
                            mixedItems = placedCards,
                            showAddBookmark = false,
                            showHeading = section == null,
                            renderCard = { card ->
                                when (card.kind) {
                                    HomeCardKind.Overview -> {
                                        val overview =
                                            OverviewCard.entries.first { it.id == card.id }
                                        Tiles(snapshot, state, listOf(overview), onOpenTasks)
                                    }
                                    HomeCardKind.Shortcut ->
                                        snapshot.shortcuts
                                            .find { it.id == card.id }
                                            ?.let {
                                                TodayShortcut(
                                                    it,
                                                    state,
                                                    wide = false,
                                                    onShortcut,
                                                    openControls,
                                                )
                                            }
                                    HomeCardKind.Bookmark -> Unit
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

private data class DisplaySection(
    val id: String,
    val panel: TodaySection?,
    val title: String?,
    val group: HomeLayoutSection? = null,
    val cards: List<HomeLayoutCard> = emptyList(),
)

private val HomeSectionKind.panel: TodaySection?
    get() =
        when (this) {
            HomeSectionKind.Briefing -> TodaySection.Briefing
            HomeSectionKind.NextUp -> TodaySection.NextUp
            HomeSectionKind.QuickActions -> TodaySection.QuickActions
            HomeSectionKind.AroundTheHouse -> TodaySection.AroundTheHouse
            HomeSectionKind.Cards -> null
        }

internal fun TodaySection.label(): String =
    when (this) {
        TodaySection.Briefing -> "Briefing"
        TodaySection.NextUp -> "Next up"
        TodaySection.Overview -> "Overview"
        TodaySection.QuickActions -> "Quick actions"
        TodaySection.AroundTheHouse -> "Around the house"
        TodaySection.Bookmarks -> "Bookmarks"
        TodaySection.Shortcuts -> "Home Assistant tiles"
    }

@Composable
private fun TodayShortcut(
    shortcut: dev.pschmitt.alles.net.Shortcut,
    state: AppState,
    wide: Boolean,
    onShortcut: (String) -> Unit,
    openControls: (String) -> Unit,
) {
    val run = { onShortcut(shortcut.id) }
    ShortcutTile(
        shortcut,
        queued = shortcut.id in state.pendingShortcutIds,
        wide = wide,
        menu = listOf(MenuEntry("Run", iconFor(shortcut.icon), onClick = run)),
        onClick = run,
        onLongClick =
            if (state.snapshot.canWrite("home") && shortcut.controls.isNotEmpty()) {
                { openControls(shortcut.id) }
            } else null,
    )
}

@Composable
private fun Briefing(snapshot: Snapshot, title: String?) {
    val briefing = snapshot.briefing
    Column(Modifier.padding(bottom = 8.dp)) {
        title?.let { SectionLabel(it, modifier = Modifier.padding(bottom = 8.dp)) }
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
private fun NextUp(title: String, time: String?, content: String, onDone: () -> Unit) {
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
                if (time != null) "$title at $time" else title,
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
private fun Tiles(
    snapshot: Snapshot,
    state: AppState,
    cards: List<OverviewCard>,
    onOpenTasks: () -> Unit,
) {
    val briefing = snapshot.briefing
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (card in cards) {
            when (card) {
                OverviewCard.Weather ->
                    briefing.weather?.let { weather ->
                        StatTile(
                            icon = { Icon(Icons.Rounded.Cloud, null, tint = Alles.Sun) },
                            big =
                                weather.temperature?.let {
                                    "%.0f%s".format(it, weather.unit ?: "°")
                                } ?: "—",
                            small = weather.condition,
                            modifier = Modifier.weight(1f),
                        )
                    }
                OverviewCard.Tasks -> {
                    val open = snapshot.tasks.count { it.id !in state.pendingTaskIds }
                    StatTile(
                        icon = { Icon(Icons.Rounded.CheckBox, null, tint = Alles.Sky) },
                        big = open.toString(),
                        small =
                            if (briefing.tasksOverdue > 0) "${briefing.tasksOverdue} overdue"
                            else "Tasks today",
                        modifier =
                            Modifier.weight(1f)
                                .pressable(onClick = onOpenTasks, label = "Open tasks"),
                    )
                }
                OverviewCard.PeopleAtHome -> {
                    val home = briefing.people.count { it.home }
                    StatTile(
                        icon = { Icon(Icons.Rounded.Home, null, tint = Alles.Coral) },
                        big = "$home/${briefing.people.size}",
                        small = "people at home",
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** Who is home, with their Gravatar where they have an Alles account (as on the web). */
@Composable
private fun People(
    title: String,
    people: List<dev.pschmitt.alles.net.Person>,
    personMenu: (dev.pschmitt.alles.net.Person) -> List<MenuEntry>,
    highlights: List<dev.pschmitt.alles.net.Highlight>,
) {
    Column(Modifier.padding(top = 8.dp)) {
        SectionLabel(title)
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
        highlights.forEach { highlight ->
            Spacer(Modifier.height(8.dp))
            Text(highlight.label, style = MaterialTheme.typography.labelMedium, color = Alles.Muted)
            Text(highlight.value, style = MaterialTheme.typography.bodyLarge, color = Alles.Text)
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
                .padding(12.dp),
    ) {
        icon()
        Column {
            Text(
                big,
                style = MaterialTheme.typography.headlineSmall,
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
    impersonating: Boolean,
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
                text = { Text(if (impersonating) "Stop impersonating" else "Sign out") },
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
