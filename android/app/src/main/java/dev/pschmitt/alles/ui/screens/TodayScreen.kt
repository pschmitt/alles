package dev.pschmitt.alles.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.Thunderstorm
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pschmitt.alles.data.AppState
import dev.pschmitt.alles.net.AllesApi
import dev.pschmitt.alles.net.Announcement
import dev.pschmitt.alles.net.BookmarkKind
import dev.pschmitt.alles.net.DashboardItemKind
import dev.pschmitt.alles.net.EntityState
import dev.pschmitt.alles.net.HomeCardKind
import dev.pschmitt.alles.net.HomeLayoutCard
import dev.pschmitt.alles.net.HomeLayoutSection
import dev.pschmitt.alles.net.HomeSection
import dev.pschmitt.alles.net.HomeSectionKind
import dev.pschmitt.alles.net.OverviewCard
import dev.pschmitt.alles.net.Profile
import dev.pschmitt.alles.net.ProfileUpdate
import dev.pschmitt.alles.net.Shortcut
import dev.pschmitt.alles.net.Snapshot
import dev.pschmitt.alles.net.Tile
import dev.pschmitt.alles.net.TileSize
import dev.pschmitt.alles.net.TodaySection
import dev.pschmitt.alles.net.TvItem
import dev.pschmitt.alles.net.TvOverview
import dev.pschmitt.alles.net.WeatherDetail
import dev.pschmitt.alles.net.canWrite
import dev.pschmitt.alles.net.dashboardItemOrder
import dev.pschmitt.alles.net.tabInfo
import dev.pschmitt.alles.ui.components.AnnouncementTile
import dev.pschmitt.alles.ui.components.AnnouncementsSheet
import dev.pschmitt.alles.ui.components.AppIcon
import dev.pschmitt.alles.ui.components.AskFirst
import dev.pschmitt.alles.ui.components.Avatar
import dev.pschmitt.alles.ui.components.CloseButton
import dev.pschmitt.alles.ui.components.FoldChevron
import dev.pschmitt.alles.ui.components.ItemMenu
import dev.pschmitt.alles.ui.components.LocalAskFirst
import dev.pschmitt.alles.ui.components.LocalCardMenu
import dev.pschmitt.alles.ui.components.MenuEntry
import dev.pschmitt.alles.ui.components.ResumeTile
import dev.pschmitt.alles.ui.components.SectionFolds
import dev.pschmitt.alles.ui.components.SectionLabel
import dev.pschmitt.alles.ui.components.SyncPill
import dev.pschmitt.alles.ui.components.TileEditorSheet
import dev.pschmitt.alles.ui.components.actionLabel
import dev.pschmitt.alles.ui.components.confirmable
import dev.pschmitt.alles.ui.components.iconFor
import dev.pschmitt.alles.ui.components.pressable
import dev.pschmitt.alles.ui.player.PlayerActivity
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
    /** Home's layout edited offline, not on the server yet. */
    pendingHome: List<HomeLayoutSection>? = null,
    onQueueHomeLayout: (List<HomeLayoutSection>) -> Unit = {},
    onHomeLayoutSaved: () -> Unit = {},
    /** The TV overview (what Jellyfin would resume), and fetching it anew. */
    tv: TvOverview? = null,
    onRefreshTv: suspend () -> Boolean = { false },
    onShortcut: (String) -> Unit,
    /** Runs a tile without "Ask first": from its hold menu or sheet, already deliberate. */
    onShortcutNow: (String) -> Unit = onShortcut,
    onTileControl: (String, String, String, Int?) -> Unit,
    onEntityControl: (String, String, Int?) -> Unit,
    onCompleteTask: (String) -> Unit,
    onSignOut: () -> Unit,
    impersonating: Boolean = false,
    onOpenTasks: () -> Unit,
    onOpenTv: () -> Unit = {},
    onSettings: () -> Unit,
    onSearch: () -> Unit,
    onMessage: (String) -> Unit,
    personMenu: (dev.pschmitt.alles.net.Person) -> List<MenuEntry>,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var refreshing by remember { mutableStateOf(false) }
    val snapshot = state.snapshot
    val canManageHome = snapshot.canWrite("home")
    val username = snapshot?.user?.username
    var controlTarget by remember(username) { mutableStateOf<String?>(null) }
    var showingWeather by remember { mutableStateOf(false) }
    if (showingWeather) {
        WeatherSheet(api, snapshot?.briefing?.weather, state.online) { showingWeather = false }
    }
    // The Resume watching tile: fetch what Jellyfin would resume when it is on Home.
    val resumePlaced =
        snapshot?.homeLayout.orEmpty().any { section ->
            section.cardsDeep().any {
                it.visible && it.kind == HomeCardKind.Overview && it.id == OverviewCard.Resume.id
            }
        }
    LaunchedEffect(resumePlaced, state.online) {
        if (resumePlaced && state.online) onRefreshTv()
    }
    var showingAnnouncements by remember(username) { mutableStateOf(false) }
    // Dismissed here, before the server's next snapshot says so.
    var dismissed by remember(username) { mutableStateOf(setOf<String>()) }
    val announcements = snapshot?.announcements.orEmpty().filter { it.id !in dismissed }
    if (showingAnnouncements) {
        AnnouncementsSheet(
            announcements,
            online = state.online,
            onDismissAnnouncement = { item ->
                dismissed = dismissed + item.id
                if (announcements.size <= 1) showingAnnouncements = false
                scope.launch {
                    try {
                        api.dismissAnnouncement(item.id)
                        onRefresh()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        dismissed = dismissed - item.id
                        onMessage(e.message ?: "Couldn't dismiss it.")
                    }
                }
            },
            onClose = { showingAnnouncements = false },
        )
    }
    var searchingHome by remember(username) { mutableStateOf(false) }
    if (searchingHome) {
        HomeAssistantSearch(
            api,
            state.online,
            writable = canManageHome,
            onDismiss = { searchingHome = false },
            onControl = onEntityControl,
        )
    }
    var openTask by remember(username) { mutableStateOf<String?>(null) }
    openTask?.let { id ->
        TaskDetailSheet(
            id = id,
            cached = snapshot?.tasks?.firstOrNull { it.id == id },
            api = api,
            onComplete = onCompleteTask,
            onDismiss = { openTask = null },
            onMessage = onMessage,
            onChanged = { scope.launch { onRefresh() } },
            readOnly = !snapshot.canWrite("tasks"),
        )
    }
    var sensorTarget by remember(username) { mutableStateOf<String?>(null) }
    sensorTarget?.let { id ->
        SensorSheet(id, snapshot?.sensors?.find { it.entityId == id }, api, state.online) {
            sensorTarget = null
        }
    }
    var tileEditing by remember(username) { mutableStateOf<Pair<Profile, Tile>?>(null) }
    // A Home Assistant tile's editor, from its controls or its menu.
    fun editShortcut(id: String) {
        val user = username ?: return
        scope.launch {
            try {
                val profile = api.profile(user)
                profile.shortcuts.find { it.id == id }?.let { tileEditing = profile to it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onMessage(e.message ?: "Couldn't load the tile.")
            }
        }
    }
    val controlTile = snapshot?.shortcuts?.firstOrNull { it.id == controlTarget }
    val controlEntity = controlTile?.controlEntity
    // Holding a tile opens its sheet: details, controls and an explicit Run, never the action.
    if (controlTile != null) {
        TileControlsDialog(
            controlTile,
            writable = canManageHome && controlEntity != null,
            onDismiss = { controlTarget = null },
            onRun = {
                controlTarget = null
                onShortcutNow(controlTile.id)
            },
            onToggle =
                if (controlTile.action?.get("kind")?.toString()?.trim('"') == "toggle") {
                    { onShortcutNow(controlTile.id) }
                } else null,
            onEdit =
                if (canManageHome && state.online && username != null) {
                    {
                        controlTarget = null
                        editShortcut(controlTile.id)
                    }
                } else null,
        ) { control, value ->
            controlEntity?.let { onTileControl(controlTile.id, it, control, value) }
        }
    }
    tileEditing?.let { (profile, tile) ->
        // Its size on Home, from the layout (the tile itself doesn't carry it).
        val layout = profile.homeLayout?.let { snapshot?.normalizeHomeLayout(it) ?: it }
        val placed =
            layout?.findCard(HomeLayoutCard(HomeCardKind.Shortcut, tile.id).key)?.let {
                it.section to it.card
            }
        var resize by remember { mutableStateOf<TileSpan?>(null) }
        TileEditorSheet(
            user = profile.username,
            tile = tile,
            admin = snapshot?.user?.admin == true,
            api = api,
            onDismiss = { tileEditing = null },
            homeSize = placed?.let { (section, card) -> card.spanIn(section) },
            haIconOf = { id -> snapshot?.shortcuts?.find { it.id == id }?.state?.icon },
            onHomeSize = { resize = it },
            onSave = { next ->
                scope.launch {
                    try {
                        val stored =
                            api.saveProfile(
                                profile.username,
                                ProfileUpdate(
                                    profile.version,
                                    shortcuts =
                                        profile.shortcuts.map {
                                            if (it.id == next.id) next else it
                                        },
                                ),
                            )
                        resize?.let { span ->
                            val sections = layout.orEmpty()
                            api.saveProfile(
                                profile.username,
                                ProfileUpdate(
                                    stored.version,
                                    homeLayout =
                                        sections.map { section ->
                                            section.copy(
                                                cards =
                                                    section.cards.map { card ->
                                                        if (card.key != placed?.second?.key) card
                                                        else card.withSpan(span, section)
                                                    }
                                            )
                                        },
                                ),
                            )
                        }
                        tileEditing = null
                        onMessage("Tile saved")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        onMessage(e.message ?: "Couldn't save the tile.")
                    } finally {
                        onRefresh()
                    }
                }
            },
            onDelete = null,
        )
    }
    val openControls: (String) -> Unit = { id ->
        controlTarget = id
    }
    // A cover tile's Up, Stop and Down, sent like its sheet's buttons.
    val coverControl: ((Shortcut, String) -> Unit)? =
        if (canManageHome) {
            { shortcut, control ->
                shortcut.controlEntity?.let { onTileControl(shortcut.id, it, control, null) }
            }
        } else null
    var editing by rememberSaveable(username) { mutableStateOf(false) }
    // A tile menu's Edit: into edit mode, straight to that tile's Customize sheet.
    var styleOnEdit by remember(username) { mutableStateOf<String?>(null) }
    // The folder that is open, and the group whose editor opens with edit mode.
    var openGroup by remember(username) { mutableStateOf<String?>(null) }
    var groupOnEdit by remember(username) { mutableStateOf<String?>(null) }
    // The group's pencil in its panel: only its editor, Home stays as it is.
    var groupOnly by remember(username) { mutableStateOf(false) }
    fun customize(card: HomeLayoutCard) {
        if (!canManageHome) return
        styleOnEdit = card.key
        editing = true
    }
    var saved by remember(username) { mutableStateOf<Profile?>(null) }
    LaunchedEffect(editTileRequest) {
        if (editTileRequest > 0) {
            editing = true
            onEditTileRequestHandled()
        }
    }
    val layout = dashboardLayout(snapshot, saved)
    val hasTiles = snapshot?.tabInfo("home") != null && snapshot.user.connectors.homeAssistant
    val next = snapshot?.briefing?.nextTask?.takeUnless { it.id in state.pendingTaskIds }
    fun cardAvailable(card: HomeLayoutCard): Boolean {
        val snap = snapshot ?: return false
        return when (card.kind) {
            HomeCardKind.Bookmark -> snap.bookmarks.any { it.id == card.id }
            HomeCardKind.Shortcut -> hasTiles && snap.shortcuts.any { it.id == card.id }
            HomeCardKind.Overview ->
                when (OverviewCard.entries.firstOrNull { it.id == card.id }) {
                    OverviewCard.Briefing -> false
                    // A task, or "All caught up" when nothing is due.
                    OverviewCard.NextUp ->
                        snap.briefing.nextTask?.let { it.id !in state.pendingTaskIds }
                            ?: snap.user.connectors.todoist
                    OverviewCard.Weather -> snap.briefing.weather != null
                    OverviewCard.Tasks -> snap.user.connectors.todoist
                    OverviewCard.PeopleAtHome -> snap.briefing.people.isNotEmpty()
                    OverviewCard.Overdue -> snap.user.connectors.todoist
                    OverviewCard.Groceries -> snap.groceries != null
                    OverviewCard.HaSearch -> hasTiles
                    OverviewCard.Announcements -> snap.announcements.isNotEmpty()
                    OverviewCard.Resume -> snap.tabInfo("tv") != null
                    null -> false
                }
            HomeCardKind.Person -> snap.briefing.people.any { it.entityId == card.id }
            HomeCardKind.Highlight -> snap.briefing.highlights.any { it.entityId == card.id }
            // Until the server sends its state (just placed, or gone): "—".
            HomeCardKind.Sensor -> hasTiles
            HomeCardKind.Group -> true
        }
    }
    // "Ask first" on a card that acts: Next up's check, Resume's play, a bookmark's open.
    val ask = LocalAskFirst.current
    fun askCard(card: HomeLayoutCard, run: () -> Unit) {
        val snap = snapshot
        if (!card.confirm || !card.confirmable() || snap == null) return run()
        val question =
            when {
                card.kind == HomeCardKind.Bookmark ->
                    snap.bookmarks
                        .find { it.id == card.id }
                        .let { bookmark ->
                            AskFirst(
                                "Open ${card.title ?: bookmark?.title ?: "this bookmark"}?",
                                if (bookmark?.kind == BookmarkKind.Page) "Opens a page of Alles."
                                else bookmark?.target.orEmpty(),
                                "Open",
                                run,
                            )
                        }
                card.id == OverviewCard.NextUp.id ->
                    AskFirst(
                        "Mark it done?",
                        snap.briefing.nextTask?.content.orEmpty(),
                        "Mark done",
                        run,
                    )
                else ->
                    tv?.watching?.resume?.firstOrNull()?.let {
                        AskFirst(
                            "Play ${it.title}?",
                            it.subtitle ?: "Resumes where you left off.",
                            "Play",
                            run,
                        )
                    } ?: return run()
            }
        ask(question)
    }
    // The same menu for every Home tile (hold or right-click): what it does, then Edit.
    fun cardMenu(card: HomeLayoutCard): List<MenuEntry> {
        val snap = snapshot ?: return emptyList()
        val entries = mutableListOf<MenuEntry>()
        when (card.kind) {
            HomeCardKind.Shortcut ->
                snap.shortcuts
                    .find { it.id == card.id }
                    ?.let { shortcut ->
                        entries +=
                            MenuEntry(shortcut.actionLabel, iconFor(shortcut.displayIcon)) {
                                onShortcutNow(card.id)
                            }
                        entries +=
                            MenuEntry("Controls", Icons.Rounded.Tune) { openControls(card.id) }
                    }
            HomeCardKind.Bookmark ->
                snap.bookmarks
                    .find { it.id == card.id }
                    ?.let { bookmark ->
                        entries +=
                            MenuEntry("Open", bookmarkGlyph(bookmark)) {
                                askCard(card) {
                                    openGroup = null
                                    openBookmark(context, bookmark, onMessage)
                                }
                            }
                    }
            HomeCardKind.Sensor ->
                entries += MenuEntry("History", Icons.Rounded.History) { sensorTarget = card.id }
            HomeCardKind.Person ->
                snap.briefing.people
                    .find { it.entityId == card.id }
                    ?.let { entries += personMenu(it).filter { entry -> entry.enabled } }
            HomeCardKind.Highlight -> Unit
            HomeCardKind.Group ->
                entries += MenuEntry("Open", Icons.Rounded.Folder) { openGroup = card.key }
            HomeCardKind.Overview ->
                when (card.id) {
                    OverviewCard.Weather.id ->
                        entries +=
                            MenuEntry("Forecast", Icons.Rounded.WbSunny) { showingWeather = true }
                    OverviewCard.HaSearch.id ->
                        entries +=
                            MenuEntry("Search", Icons.Rounded.Search) { searchingHome = true }
                    OverviewCard.Tasks.id,
                    OverviewCard.Overdue.id,
                    OverviewCard.Groceries.id ->
                        entries +=
                            MenuEntry("Open Tasks", Icons.Rounded.CheckBox, onClick = onOpenTasks)
                    OverviewCard.NextUp.id -> {
                        val next = snap.briefing.nextTask
                        if (next != null) {
                            entries +=
                                MenuEntry("Open task", Icons.Rounded.CheckBox) {
                                    openTask = next.id
                                }
                            entries +=
                                MenuEntry("Mark done", Icons.Rounded.Check) {
                                    askCard(card) { onCompleteTask(next.id) }
                                }
                        } else
                            entries +=
                                MenuEntry(
                                    "Open Tasks",
                                    Icons.Rounded.CheckBox,
                                    onClick = onOpenTasks,
                                )
                    }
                    OverviewCard.Announcements.id ->
                        entries +=
                            MenuEntry("Show all", iconFor("mdi:bullhorn")) {
                                showingAnnouncements = true
                            }
                    OverviewCard.Resume.id -> {
                        tv?.watching?.resume?.firstOrNull()?.let { item ->
                            entries +=
                                MenuEntry("Play", Icons.Rounded.PlayArrow) {
                                    askCard(card) {
                                        context.startActivity(
                                            PlayerActivity.intent(
                                                context,
                                                item.id,
                                                item.title,
                                                item.subtitle,
                                                item.url,
                                            )
                                        )
                                    }
                                }
                        }
                        entries += MenuEntry("Open TV", Icons.Rounded.Tv, onClick = onOpenTv)
                    }
                }
        }
        if (canManageHome) {
            entries +=
                MenuEntry("Edit", Icons.Rounded.Edit) {
                    if (card.kind == HomeCardKind.Shortcut) editShortcut(card.id)
                    else if (card.isGroup) {
                        groupOnEdit = card.key
                        editing = true
                    } else customize(card)
                }
            // Just into edit mode, to drag tiles around.
            entries += MenuEntry("Reorder", Icons.Rounded.DragIndicator) { editing = true }
        }
        return entries
    }

    // A group: a folder preview of its members; a tap opens the folder.
    @Composable
    fun GroupCardContent(card: HomeLayoutCard, size: TileSize, live: Boolean) {
        val snap = snapshot ?: return
        val members = card.cards.filter { it.visible && cardAvailable(it) }
        val items =
            members.take(4).map { member ->
                val (glyph, slot) = snap.cardGlyph(member)
                val on =
                    member.kind == HomeCardKind.Shortcut &&
                        snap.shortcuts.find { it.id == member.id }?.isOn == true
                GroupPreviewItem(glyph, if (on) "lime" else slot)
            }
        GroupTile(
            title = card.groupName,
            count = members.size,
            items = items,
            emptyGlyph = card.icon?.let(::iconFor) ?: Icons.Rounded.Folder,
            slot = card.color,
            size = size,
            onClick = { if (live) openGroup = card.key },
            onLongClick = LocalCardMenu.current,
        )
    }

    @Composable
    fun HomeCardContent(card: HomeLayoutCard, size: TileSize, live: Boolean) {
        val snap = snapshot ?: return
        if (card.isGroup) {
            GroupCardContent(card, size, live)
            return
        }
        val compact = size != TileSize.Regular
        if (size == TileSize.Mini) {
            val (glyph, cardSlot) = snap.cardGlyph(card)
            // As in its larger size: shortcuts (lime while on) and bookmarks are filled with
            // their color, the rest are surface tiles with a colored icon.
            val shortcut =
                snap.shortcuts
                    .find { it.id == card.id }
                    .takeIf {
                        card.kind == HomeCardKind.Shortcut
                    }
            MiniTile(
                glyph = glyph,
                app =
                    snap.bookmarks
                        .find { it.id == card.id && it.kind == BookmarkKind.AndroidApp }
                        ?.takeIf { card.kind == HomeCardKind.Bookmark && card.icon == null }
                        ?.target,
                slot = if (shortcut?.isOn == true) "lime" else cardSlot,
                filled = card.kind == HomeCardKind.Shortcut || card.kind == HomeCardKind.Bookmark,
                label = snap.cardTitle(card) ?: "Tile",
                onClick =
                    if (!live) ({})
                    else
                        when (card.kind) {
                            HomeCardKind.Shortcut -> ({ onShortcut(card.id) })
                            HomeCardKind.Bookmark -> ({
                                    snap.bookmarks
                                        .find { it.id == card.id }
                                        ?.let {
                                            askCard(card) {
                                                openGroup = null
                                                openBookmark(context, it, onMessage)
                                            }
                                        } ?: Unit
                                })
                            HomeCardKind.Overview ->
                                when (card.id) {
                                    "weather" -> ({ showingWeather = true })
                                    "haSearch" -> ({ searchingHome = true })
                                    "nextUp" -> ({ openTask = next?.id })
                                    "tasks",
                                    "overdue",
                                    "groceries" -> onOpenTasks
                                    else -> ({})
                                }
                            HomeCardKind.Sensor -> ({ sensorTarget = card.id })
                            else -> ({})
                        },
                onLongClick = LocalCardMenu.current,
            )
            return
        }
        // The user's own label, icon and color reach the tile through LocalCardLook.
        CompositionLocalProvider(LocalCardLook provides card.look) {
            when (card.kind) {
                HomeCardKind.Overview ->
                    OverviewCard.entries
                        .firstOrNull { it.id == card.id }
                        ?.let {
                            Tiles(
                                snap,
                                state,
                                listOf(it),
                                if (live) onOpenTasks else ({}),
                                compact,
                                onOpenWeather = { if (live) showingWeather = true },
                                onOpenHomeSearch = { if (live) searchingHome = true },
                                announcements = announcements,
                                onOpenAnnouncements = { if (live) showingAnnouncements = true },
                                resume = tv?.watching?.resume?.firstOrNull(),
                                onResume = { item ->
                                    if (live) {
                                        if (!state.online) onMessage("Playing needs a connection.")
                                        else
                                            askCard(card) {
                                                context.startActivity(
                                                    PlayerActivity.intent(
                                                        context,
                                                        item.id,
                                                        item.title,
                                                        item.subtitle,
                                                        item.url,
                                                    )
                                                )
                                            }
                                    }
                                },
                                onOpenTv = if (live) onOpenTv else ({}),
                                onEditCard =
                                    if (live && canManageHome && state.online) ({ customize(card) })
                                    else null,
                                onOpenTask = { id -> if (live) openTask = id },
                                onCompleteTask = { id ->
                                    if (live) askCard(card) { onCompleteTask(id) }
                                },
                                wide = card.isWide,
                            )
                        }
                HomeCardKind.Shortcut ->
                    snap.shortcuts
                        .find { it.id == card.id }
                        ?.let {
                            if (live)
                                TodayShortcut(
                                    it,
                                    state,
                                    wide = false,
                                    onShortcut,
                                    openControls,
                                    compact,
                                    coverControl,
                                )
                            else
                                ShortcutTile(
                                    it,
                                    queued = false,
                                    wide = false,
                                    menu = emptyList(),
                                    onClick = {},
                                    compact = compact,
                                )
                        }
                HomeCardKind.Bookmark ->
                    snap.bookmarks
                        .find { it.id == card.id }
                        ?.let { bookmark ->
                            // The user's own label, icon and color, where set.
                            val look = card.look
                            val glyph = look?.icon?.let(::iconFor) ?: bookmarkGlyph(bookmark)
                            DashboardTile(
                                title = look?.title ?: bookmark.title,
                                subtitle = null,
                                glyph = glyph,
                                slot = look?.color ?: "sky",
                                wide = false,
                                menu = emptyList(),
                                onClick = {
                                    if (live)
                                        askCard(card) {
                                            openGroup = null
                                            openBookmark(context, bookmark, onMessage)
                                        }
                                },
                                compact = compact,
                                // An app bookmark shows the app's own icon, unless the user
                                // picked one.
                                leading =
                                    if (
                                        bookmark.kind != BookmarkKind.AndroidApp ||
                                            look?.icon != null
                                    )
                                        null
                                    else {
                                        {
                                            val size = if (compact) 28.dp else 36.dp
                                            AppIcon(bookmark.target, size) {
                                                Icon(
                                                    glyph,
                                                    null,
                                                    tint = Alles.onSlot("sky"),
                                                    modifier = Modifier.size(size),
                                                )
                                            }
                                        }
                                    },
                            )
                        }
                HomeCardKind.Person ->
                    snap.briefing.people
                        .find { it.entityId == card.id }
                        ?.let { PersonTile(it, compact, if (live) personMenu(it) else emptyList()) }
                HomeCardKind.Highlight ->
                    snap.briefing.highlights
                        .find { it.entityId == card.id }
                        ?.let { HighlightTile(it, compact) }
                HomeCardKind.Group -> Unit
                HomeCardKind.Sensor ->
                    (snap.sensors.find { it.entityId == card.id }
                            ?: EntityState(card.id, "unknown"))
                        .let { entity ->
                            Row {
                                StatTile(
                                    compact = compact,
                                    icon = {
                                        Icon(
                                            entityGlyph(
                                                entity.entityId,
                                                entity.deviceClass,
                                                entity.icon,
                                            ),
                                            null,
                                            tint = Alles.Sun,
                                        )
                                    },
                                    big =
                                        sensorValue(
                                            entity.state,
                                            entity.unit,
                                            entity.entityId,
                                            entity.deviceClass,
                                        ),
                                    small = entity.name,
                                    modifier =
                                        Modifier.weight(1f)
                                            .pressable(
                                                onClick = {
                                                    if (live) sensorTarget = entity.entityId
                                                },
                                                onLongClick = LocalCardMenu.current,
                                                label = "Open the history of ${entity.name}",
                                            ),
                                )
                            }
                        }
            }
        }
    }
    // A Home tile; [live] tiles act on taps (and hold for the shared menu), the editor's are
    // only pictures.
    @Composable
    fun HomeCard(card: HomeLayoutCard, size: TileSize, live: Boolean) {
        val entries = if (live) cardMenu(card) else emptyList()
        var menuOpen by remember(card.key) { mutableStateOf(false) }
        Box(propagateMinConstraints = true) {
            CompositionLocalProvider(
                LocalCardMenu provides (if (entries.isNotEmpty()) ({ menuOpen = true }) else null)
            ) {
                HomeCardContent(card, size, live)
            }
            ItemMenu(menuOpen, { menuOpen = false }, snapshot?.cardTitle(card) ?: "Tile", entries)
        }
    }

    // The open folder: its members are the same tiles as on Home.
    LaunchedEffect(editing) { if (editing) openGroup = null }
    if (!editing)
        openGroup?.let { groupKey ->
            val group =
                layout.custom?.let { snapshot?.normalizeHomeLayout(it) }?.findCard(groupKey)?.card
            if (group == null || !group.isGroup) {
                openGroup = null
                return@let
            }
            val members =
                group.cards
                    .filter { it.visible && cardAvailable(it) }
                    // The folder lays its members out itself: their own size is ignored.
                    .map { it.copy(size = null, wide = false, cols = null, rows = null) }
            GroupPanel(
                title = group.groupName,
                onEdit =
                    if (canManageHome) {
                        {
                            openGroup = null
                            groupOnEdit = groupKey
                            groupOnly = true
                            editing = true
                        }
                    } else null,
                onDismiss = { openGroup = null },
            ) {
                if (members.isEmpty()) {
                    Text("No tiles in this group yet.", color = Alles.Muted)
                } else {
                    TileGrid(members.map { TileSpan(2, 1) }, Modifier.fillMaxWidth()) {
                        for (member in members) {
                            key(member.key) {
                                Box(propagateMinConstraints = true) {
                                    HomeCard(member, TileSize.Compact, live = true)
                                }
                            }
                        }
                    }
                }
            }
        }
    if (editing && snapshot != null) {
        HomeEditMode(
            snapshot = snapshot,
            api = api,
            online = state.online,
            pendingLayout = pendingHome,
            onQueueLayout = onQueueHomeLayout,
            onLayoutSaved = onHomeLayoutSaved,
            startStyling = styleOnEdit,
            startGroup = groupOnEdit,
            groupOnly = groupOnly,
            onDone = { profile ->
                editing = false
                styleOnEdit = null
                groupOnEdit = null
                groupOnly = false
                if (profile != null) saved = profile
                scope.launch { onRefresh() }
            },
            onMessage = onMessage,
            cardAvailable = ::cardAvailable,
            card = { card, size -> HomeCard(card, size, live = false) },
            panel = { kind ->
                when (kind) {
                    HomeSectionKind.Briefing -> Briefing(snapshot, null)
                    HomeSectionKind.NextUp ->
                        if (next != null)
                            NextUp(
                                title = TodaySection.NextUp.label(),
                                time = next.time,
                                content = next.content,
                                onDone = {},
                            )
                        else Text("Nothing to show right now.", color = Alles.Muted)
                    else -> Unit
                }
            },
        )
        if (!groupOnly) return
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
            item { AppTopBar(state, onSearch, onSettings, onSignOut, impersonating) }
            if (snapshot == null) {
                item { Loading() }
                return@LazyColumn
            }
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    // As on the web and in the editor: the date, not an uppercase label.
                    Text(
                        snapshot.briefing.dateLabel,
                        color = Alles.Muted,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    // Offline too: layout changes wait on this phone until it is back online.
                    TextButton(onClick = { editing = true }) {
                        Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Edit")
                    }
                }
            }
            // Announcements show at the top unless the Announcements tile is on Home.
            val announcementsPlaced =
                snapshot.homeLayout.orEmpty().any { section ->
                    section.visible &&
                        section.cardsDeep().any {
                            it.visible &&
                                it.kind == HomeCardKind.Overview &&
                                it.id == OverviewCard.Announcements.id
                        }
                }
            if (announcements.isNotEmpty() && !announcementsPlaced) {
                item(key = "announcements") {
                    AnnouncementTile(announcements, compact = false) { showingAnnouncements = true }
                }
            }
            val manageContent = false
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
            val quick =
                snapshot.shortcuts.filter { it.pinned }.ifEmpty { snapshot.shortcuts.take(3) }
            fun overviewAvailable(card: OverviewCard): Boolean =
                when (card) {
                    // The old dashboard shows these as panels of their own.
                    OverviewCard.Briefing,
                    OverviewCard.NextUp -> false
                    OverviewCard.Weather -> snapshot.briefing.weather != null
                    OverviewCard.Tasks -> snapshot.user.connectors.todoist
                    OverviewCard.PeopleAtHome -> snapshot.briefing.people.isNotEmpty()
                    OverviewCard.Overdue -> snapshot.user.connectors.todoist
                    OverviewCard.Groceries -> snapshot.groceries != null
                    OverviewCard.HaSearch -> false
                    // Shown at the top instead.
                    OverviewCard.Announcements -> false
                    OverviewCard.Resume -> false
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
                    ?.let(snapshot::normalizeHomeLayout)
                    ?.filter { it.visible }
                    ?.mapNotNull { group ->
                        val panel = group.kind.panel?.takeIf(::panelAvailable)
                        val visibleCards = group.cards.filter { it.visible && cardAvailable(it) }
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
                                            coverControl = coverControl,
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
                                Tiles(
                                    snapshot,
                                    state,
                                    cards,
                                    onOpenTasks,
                                    onOpenWeather = { showingWeather = true },
                                )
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
                                    color = Alles.Text,
                                )
                            }
                        }
                        val pinned = snapshot.shortcuts.firstOrNull { it.pinned }
                        if (pinned != null) {
                            item(key = "shortcut:${pinned.id}") {
                                TodayShortcut(
                                    pinned,
                                    state,
                                    wide = true,
                                    onShortcut,
                                    openControls,
                                    coverControl = coverControl,
                                )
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
                                            coverControl = coverControl,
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
                                                    onLongClick = { openControls(shortcut.id) },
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
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            // The greeting and Next up came from sections without a heading.
                            val headless =
                                customTitle == null && group?.id in setOf("briefing", "nextUp")
                            val titled = section == null && !headless && group != null
                            // A section with a heading folds to it (Edit sets how it starts).
                            val expanded =
                                !titled || SectionFolds.isOpen("home", group!!.id, group.collapsed)
                            if (titled) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier =
                                        Modifier.fillMaxWidth().clickable(
                                            onClickLabel =
                                                if (expanded) "Collapse $title" else "Expand $title"
                                        ) {
                                            SectionFolds.toggle("home", group!!.id, group.collapsed)
                                        },
                                ) {
                                    Text(
                                        title,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = Alles.Text,
                                        modifier = Modifier.weight(1f),
                                    )
                                    FoldChevron(expanded)
                                }
                            } else if (section == null && !headless) {
                                Text(
                                    title,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Alles.Text,
                                )
                            }
                            if (expanded) {
                                HomeTileGrid(placedCards, group) { card, size ->
                                    HomeCard(card, size, live = true)
                                }
                            }
                        }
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
    compact: Boolean = false,
    coverControl: ((dev.pschmitt.alles.net.Shortcut, String) -> Unit)? = null,
) {
    val run = { onShortcut(shortcut.id) }
    // A cover with buttons on its tile: a tap on the rest of it opens its sheet.
    val coverButtons = coverControl != null && shortcut.coverState() != null
    ShortcutTile(
        shortcut,
        queued = shortcut.id in state.pendingShortcutIds,
        wide = wide,
        menu =
            listOf(MenuEntry(shortcut.actionLabel, iconFor(shortcut.displayIcon), onClick = run)),
        onClick = if (coverButtons) ({ openControls(shortcut.id) }) else run,
        onLongClick = LocalCardMenu.current ?: { openControls(shortcut.id) },
        compact = compact,
        coverControl = coverControl,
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

/**
 * The next task due today, ticked off from the tile, fitting each size as on the web: wide the big
 * card, one column the check in the corner and room for the task, small a row with the task on two
 * lines and just the time.
 */
@Composable
private fun NextUpTile(
    time: String?,
    content: String,
    compact: Boolean,
    wide: Boolean,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit = {},
    /** Nothing due: a calm "All caught up", the check is a mark and a tap opens Tasks. */
    caughtUp: Boolean = false,
) {
    // The user's own color, label and icon, where set.
    val look = LocalCardLook.current
    val color = look?.color?.takeIf { !caughtUp }
    val fill = color?.let(Alles::slot) ?: if (caughtUp) Alles.Surface else Alles.Lime
    val ink = color?.let(Alles::onSlot) ?: if (caughtUp) Alles.Text else Alles.Ink
    val word = look?.title ?: "Next up"
    val mark = look?.icon?.let(::iconFor)
    val shape = RoundedCornerShape(if (compact) 22.dp else 32.dp)
    // A tap opens the task's details, as in Tasks; the check completes it.
    val open =
        Modifier.pressable(
            onClick = onOpen,
            onLongClick = LocalCardMenu.current,
            label = "Open $content",
        )
    val label = if (time != null) "$word at $time" else word
    // The label, with the user's icon before it where set.
    val labelRow: @Composable (Modifier) -> Unit = { rowModifier ->
        Row(verticalAlignment = Alignment.CenterVertically, modifier = rowModifier) {
            mark?.let {
                Icon(it, null, tint = ink.copy(alpha = 0.8f), modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
            }
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = ink.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    val check: @Composable (androidx.compose.ui.unit.Dp) -> Unit = { size ->
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.size(size)
                    .clip(RoundedCornerShape(if (size < 44.dp) 12.dp else 16.dp))
                    .background(if (caughtUp) Alles.Lime.copy(alpha = 0.18f) else Alles.Ink)
                    .then(
                        if (caughtUp) Modifier
                        else Modifier.pressable(onClick = onDone, label = "Mark done")
                    ),
        ) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = if (caughtUp) null else "Mark done",
                tint = Alles.Lime,
            )
        }
    }
    when {
        compact ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    modifier
                        .fillMaxHeight()
                        .clip(shape)
                        .then(open)
                        .background(fill)
                        .padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        content,
                        style = MaterialTheme.typography.titleSmall,
                        color = ink,
                        maxLines = if (wide) 1 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (wide) label else time ?: word,
                        style = MaterialTheme.typography.labelSmall,
                        color = ink.copy(alpha = 0.7f),
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.width(6.dp))
                check(36.dp)
            }
        !wide ->
            Box(modifier.fillMaxHeight().clip(shape).then(open).background(fill).padding(14.dp)) {
                labelRow(Modifier.align(Alignment.TopStart).padding(end = 44.dp))
                Box(Modifier.align(Alignment.TopEnd)) { check(40.dp) }
                Text(
                    content,
                    style = MaterialTheme.typography.titleMedium,
                    color = ink,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.BottomStart),
                )
            }
        else ->
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier =
                    modifier
                        .fillMaxHeight()
                        .clip(shape)
                        .then(open)
                        .background(fill)
                        .padding(start = 18.dp, end = 12.dp, top = 12.dp, bottom = 14.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    labelRow(Modifier)
                    Text(
                        content,
                        style = MaterialTheme.typography.titleLarge,
                        color = ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                check(48.dp)
            }
    }
}

@Composable
private fun Tiles(
    snapshot: Snapshot,
    state: AppState,
    cards: List<OverviewCard>,
    onOpenTasks: () -> Unit,
    compact: Boolean = false,
    onOpenWeather: () -> Unit = {},
    onCompleteTask: (String) -> Unit = {},
    wide: Boolean = false,
    onOpenHomeSearch: () -> Unit = {},
    onOpenTask: (String) -> Unit = {},
    announcements: List<Announcement> = emptyList(),
    onOpenAnnouncements: () -> Unit = {},
    resume: TvItem? = null,
    onResume: (TvItem) -> Unit = {},
    onOpenTv: () -> Unit = {},
    /** The tile menu's Edit (into edit mode on this tile); null hides it. */
    onEditCard: (() -> Unit)? = null,
) {
    val briefing = snapshot.briefing
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (card in cards) {
            when (card) {
                // The greeting card is gone; old layouts may still name it.
                OverviewCard.Briefing -> Unit
                OverviewCard.NextUp -> {
                    val next = briefing.nextTask
                    if (next != null)
                        NextUpTile(
                            time = next.time,
                            content = next.content,
                            compact = compact,
                            wide = wide,
                            onDone = { onCompleteTask(next.id) },
                            modifier = Modifier.weight(1f),
                            onOpen = { onOpenTask(next.id) },
                        )
                    // Nothing due: say so instead of leaving a gap.
                    else if (snapshot.user.connectors.todoist)
                        NextUpTile(
                            time = null,
                            content = "All caught up",
                            compact = compact,
                            wide = wide,
                            onDone = {},
                            modifier = Modifier.weight(1f),
                            onOpen = onOpenTasks,
                            caughtUp = true,
                        )
                }
                OverviewCard.Weather ->
                    briefing.weather?.let { weather ->
                        StatTile(
                            compact = compact,
                            icon = {
                                Icon(weatherIcon(weather.condition), null, tint = Alles.Sun)
                            },
                            big =
                                weather.temperature?.let {
                                    "%.0f%s".format(it, weather.unit ?: "°")
                                } ?: "—",
                            small = weather.condition,
                            // A tap or a long-press opens the forecast.
                            modifier =
                                Modifier.weight(1f)
                                    .pressable(
                                        onClick = onOpenWeather,
                                        onLongClick = LocalCardMenu.current ?: onOpenWeather,
                                        label = "Open the forecast",
                                    ),
                        )
                    }
                OverviewCard.Tasks -> {
                    val open = snapshot.tasks.count { it.id !in state.pendingTaskIds }
                    StatTile(
                        compact = compact,
                        icon = { Icon(Icons.Rounded.CheckBox, null, tint = Alles.Sky) },
                        big = open.toString(),
                        small =
                            if (briefing.tasksOverdue > 0) "${briefing.tasksOverdue} overdue"
                            else "Tasks today",
                        modifier =
                            Modifier.weight(1f)
                                .pressable(
                                    onClick = onOpenTasks,
                                    onLongClick = LocalCardMenu.current,
                                    label = "Open tasks",
                                ),
                    )
                }
                OverviewCard.PeopleAtHome -> {
                    val home = briefing.people.count { it.home }
                    StatTile(
                        compact = compact,
                        icon = { Icon(Icons.Rounded.Home, null, tint = Alles.Coral) },
                        big = "$home/${briefing.people.size}",
                        small = "people at home",
                        modifier = Modifier.weight(1f),
                    )
                }
                OverviewCard.Overdue -> {
                    val overdue = briefing.tasksOverdue
                    StatTile(
                        compact = compact,
                        icon = {
                            Icon(
                                Icons.Rounded.Warning,
                                null,
                                tint = if (overdue > 0) Alles.Coral else Alles.Sky,
                            )
                        },
                        big = overdue.toString(),
                        small = if (overdue == 1) "overdue task" else "overdue tasks",
                        modifier =
                            Modifier.weight(1f)
                                .pressable(
                                    onClick = onOpenTasks,
                                    onLongClick = LocalCardMenu.current,
                                    label = "Open tasks",
                                ),
                    )
                }
                OverviewCard.Resume ->
                    ResumeTile(
                        resume,
                        compact = compact,
                        modifier = Modifier.weight(1f),
                        onPlay = onResume,
                        onOpenTv = onOpenTv,
                    )
                OverviewCard.Announcements ->
                    AnnouncementTile(
                        announcements,
                        compact = compact,
                        modifier = Modifier.weight(1f),
                        onOpen = onOpenAnnouncements,
                    )
                OverviewCard.HaSearch -> {
                    var menu by remember { mutableStateOf(false) }
                    StatTile(
                        compact = compact,
                        icon = { Icon(Icons.Rounded.Search, null, tint = Alles.Sky) },
                        big = "Search",
                        small = "Home Assistant",
                        modifier =
                            Modifier.weight(1f)
                                .pressable(
                                    onClick = onOpenHomeSearch,
                                    onLongClick = LocalCardMenu.current ?: { menu = true },
                                    label = "Search Home Assistant",
                                ),
                    )
                    ItemMenu(
                        menu,
                        { menu = false },
                        "Search Home Assistant",
                        listOfNotNull(
                            MenuEntry("Search", Icons.Rounded.Search, onClick = onOpenHomeSearch),
                            onEditCard?.let { MenuEntry("Edit", Icons.Rounded.Edit, onClick = it) },
                        ),
                    )
                }
                OverviewCard.Groceries -> {
                    val open = snapshot.groceries.orEmpty().count { it.id !in state.pendingTaskIds }
                    StatTile(
                        compact = compact,
                        icon = { Icon(Icons.Rounded.ShoppingCart, null, tint = Alles.Lime) },
                        big = open.toString(),
                        small = if (open == 1) "grocery item" else "grocery items",
                        modifier =
                            Modifier.weight(1f)
                                .pressable(
                                    onClick = onOpenTasks,
                                    onLongClick = LocalCardMenu.current,
                                    label = "Open groceries",
                                ),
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
    compact: Boolean = false,
) {
    // The user's own icon, color and label for the tile, where set.
    val look = LocalCardLook.current
    val tint = look?.color?.let { if (it == "surface") Alles.TextSoft else Alles.slot(it) }
    val custom = look?.icon
    val icon: @Composable () -> Unit =
        when {
            custom != null -> {
                { Icon(iconFor(custom), null, tint = tint ?: Alles.TextSoft) }
            }
            tint != null -> {
                {
                    Box(
                        Modifier.graphicsLayer {
                                compositingStrategy = CompositingStrategy.Offscreen
                            }
                            .drawWithContent {
                                drawContent()
                                drawRect(tint, blendMode = BlendMode.SrcIn)
                            }
                    ) {
                        icon()
                    }
                }
            }
            else -> icon
        }
    val small = look?.title ?: small
    if (compact) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                modifier
                    .height(72.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Alles.Surface)
                    .padding(horizontal = 12.dp),
        ) {
            icon()
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    big,
                    style = MaterialTheme.typography.titleMedium,
                    color = Alles.Text,
                    maxLines = 1,
                )
                Text(
                    small,
                    style = MaterialTheme.typography.bodySmall,
                    color = Alles.Muted,
                    maxLines = 1,
                )
            }
        }
        return
    }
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

/** The bar above every page but Chat, as on the web: sync status, search and the profile menu. */
@Composable
internal fun AppTopBar(
    state: AppState,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    onSignOut: () -> Unit,
    impersonating: Boolean,
) {
    val snapshot = state.snapshot
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
    ) {
        SyncPill(state.online, state.fetchedAt, state.pending.size, serverDown = state.serverDown)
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
        )
    }
}

@Composable
private fun ProfileButton(
    name: String,
    avatar: String?,
    onSettings: () -> Unit,
    onSignOut: () -> Unit,
    impersonating: Boolean,
) {
    // Admin has its own tab; the menu keeps to the account.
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

private fun weatherIcon(condition: String?): ImageVector {
    val text = condition.orEmpty().lowercase()
    return when {
        "night" in text -> Icons.Rounded.Bedtime
        "sun" in text || "clear" in text -> Icons.Rounded.WbSunny
        "snow" in text || "hail" in text -> Icons.Rounded.AcUnit
        "lightning" in text || "thunder" in text -> Icons.Rounded.Thunderstorm
        "rain" in text || "pouring" in text -> Icons.Rounded.WaterDrop
        else -> Icons.Rounded.Cloud
    }
}

/** The weather tile's details: now, the next hours and the coming days, as on the web. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WeatherSheet(
    api: AllesApi,
    cached: dev.pschmitt.alles.net.Weather?,
    online: Boolean,
    onDismiss: () -> Unit,
) {
    val loaded by
        produceState<Result<WeatherDetail>?>(null, online) {
            value =
                if (!online) Result.failure(IllegalStateException("offline"))
                else
                    try {
                        Result.success(api.weather())
                    } catch (error: kotlinx.coroutines.CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        Result.failure(error)
                    }
        }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Alles.Surface,
    ) {
        Column(
            Modifier.padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Weather",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Alles.Text,
                    modifier = Modifier.weight(1f),
                )
                CloseButton(onDismiss)
            }
            val data = loaded?.getOrNull()
            val condition = data?.condition ?: cached?.condition.orEmpty()
            val temperature = data?.temperature ?: cached?.temperature
            val unit = data?.temperatureUnit ?: cached?.unit ?: "°"
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    weatherIcon(condition),
                    null,
                    tint = Alles.Sun,
                    modifier = Modifier.size(52.dp),
                )
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(
                        temperature?.let { "%.0f%s".format(it, unit) } ?: "—",
                        style = MaterialTheme.typography.displayMedium,
                        color = Alles.Text,
                    )
                    Text(
                        condition.replaceFirstChar { it.uppercase() },
                        color = Alles.TextSoft,
                    )
                }
            }
            when {
                loaded == null -> Text("Loading the forecast…", color = Alles.Muted)
                data == null ->
                    Text(
                        if (online) "Couldn't load the forecast."
                        else "The forecast needs a connection.",
                        color = Alles.Muted,
                    )
                else -> WeatherDetails(data, unit)
            }
        }
    }
}

@Composable
private fun WeatherDetails(data: WeatherDetail, unit: String) {
    val facts =
        listOfNotNull(
            data.apparentTemperature?.let { "Feels like" to "%.0f%s".format(it, unit) },
            data.humidity?.let { "Humidity" to "%.0f %%".format(it) },
            data.windSpeed?.let {
                "Wind" to "%.0f %s".format(it, data.windSpeedUnit.orEmpty()).trim()
            },
            data.pressure?.let {
                "Pressure" to "%.0f %s".format(it, data.pressureUnit.orEmpty()).trim()
            },
        )
    facts.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pair.forEach { (label, value) ->
                Column(
                    Modifier.weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Alles.SurfaceHigh)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(label, color = Alles.Muted, style = MaterialTheme.typography.labelMedium)
                    Text(value, color = Alles.Text, style = MaterialTheme.typography.titleMedium)
                }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
    val degrees = { value: Double? -> value?.let { "%.0f°".format(it) } ?: "—" }
    if (data.hourly.isNotEmpty()) {
        Text("Next hours", style = MaterialTheme.typography.titleMedium, color = Alles.Text)
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            data.hourly.forEach { hour ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier =
                        Modifier.widthIn(min = 58.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Alles.SurfaceHigh)
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                ) {
                    Text(
                        forecastTime(hour.datetime, "HH:mm"),
                        color = Alles.Muted,
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Icon(
                        weatherIcon(hour.condition),
                        null,
                        tint = Alles.Sun,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(degrees(hour.temperature), color = Alles.Text)
                    hour.precipitationProbability
                        ?.takeIf { it > 0 }
                        ?.let {
                            Text(
                                "%.0f %%".format(it),
                                color = Alles.Sky,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                }
            }
        }
    }
    if (data.daily.isNotEmpty()) {
        Text("Coming days", style = MaterialTheme.typography.titleMedium, color = Alles.Text)
        Column {
            data.daily.forEach { day ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                ) {
                    Text(
                        forecastTime(day.datetime, "EEEE"),
                        color = Alles.Text,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        weatherIcon(day.condition),
                        null,
                        tint = Alles.Sun,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        day.precipitationProbability
                            ?.takeIf { it > 0 }
                            ?.let { "%.0f %%".format(it) } ?: "",
                        color = Alles.Sky,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.width(52.dp).padding(start = 8.dp),
                    )
                    Text(
                        "${degrees(day.temperature)} / ${degrees(day.templow)}",
                        color = Alles.TextSoft,
                    )
                }
            }
        }
    }
}

private fun forecastTime(datetime: String, pattern: String): String =
    runCatching {
            java.time.OffsetDateTime.parse(datetime)
                .atZoneSameInstant(java.time.ZoneId.systemDefault())
                .format(java.time.format.DateTimeFormatter.ofPattern(pattern))
        }
        .getOrDefault("")

/** A mini tile: a square with the tile's icon; its name is for touch and screen readers. */
@Composable
private fun MiniTile(
    glyph: ImageVector,
    app: String? = null,
    slot: String,
    filled: Boolean,
    label: String,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
) {
    val background by
        animateColorAsState(
            if (filled) Alles.slot(slot) else Alles.Surface,
            tween(300),
            label = "Mini tile color",
        )
    val tint =
        when {
            filled -> Alles.onSlot(slot)
            slot == "surface" -> Alles.TextSoft
            else -> Alles.slot(slot)
        }
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.fillMaxSize()
                .clip(RoundedCornerShape(22.dp))
                .background(background)
                .pressable(onClick = onClick, onLongClick = onLongClick, label = label),
    ) {
        // Nothing but the icon on the tile, so it may be big; an app bookmark's is the app's.
        if (app != null)
            AppIcon(app, 40.dp) { Icon(glyph, null, tint = tint, modifier = Modifier.size(32.dp)) }
        else Icon(glyph, null, tint = tint, modifier = Modifier.size(32.dp))
    }
}
