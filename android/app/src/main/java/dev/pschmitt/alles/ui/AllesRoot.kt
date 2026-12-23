package dev.pschmitt.alles.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.pschmitt.alles.AllesApplication
import dev.pschmitt.alles.SharedChatDraft
import dev.pschmitt.alles.data.AppState
import dev.pschmitt.alles.data.MediaDownloads
import dev.pschmitt.alles.data.Repository
import dev.pschmitt.alles.net.TvItem
import dev.pschmitt.alles.net.canWrite
import dev.pschmitt.alles.net.readOnly
import dev.pschmitt.alles.net.readOnlyText
import dev.pschmitt.alles.net.tabInfo
import dev.pschmitt.alles.sync.Coalesced
import dev.pschmitt.alles.sync.LiveUpdates
import dev.pschmitt.alles.ui.components.AskFirst
import dev.pschmitt.alles.ui.components.AskFirstDialog
import dev.pschmitt.alles.ui.components.CommandPalette
import dev.pschmitt.alles.ui.components.FailedActionsDialog
import dev.pschmitt.alles.ui.components.LocalAskFirst
import dev.pschmitt.alles.ui.components.LocalShowFailed
import dev.pschmitt.alles.ui.components.MenuEntry
import dev.pschmitt.alles.ui.components.PillNav
import dev.pschmitt.alles.ui.components.RichNotification
import dev.pschmitt.alles.ui.components.Tab
import dev.pschmitt.alles.ui.components.askFirst
import dev.pschmitt.alles.ui.player.PlayerActivity
import dev.pschmitt.alles.ui.screens.AdminScreen
import dev.pschmitt.alles.ui.screens.AppTopBar
import dev.pschmitt.alles.ui.screens.ChatScreen
import dev.pschmitt.alles.ui.screens.FilesScreen
import dev.pschmitt.alles.ui.screens.SettingsScreen
import dev.pschmitt.alles.ui.screens.SignInScreen
import dev.pschmitt.alles.ui.screens.StashScreen
import dev.pschmitt.alles.ui.screens.TasksScreen
import dev.pschmitt.alles.ui.screens.TodayScreen
import dev.pschmitt.alles.ui.screens.TvScreen
import dev.pschmitt.alles.ui.theme.Alles
import dev.pschmitt.alles.ui.theme.ApplyAccent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** A task change that can be undone: a completion, or a grocery move with its old place. */
private data class TaskStep(
    val actionId: String,
    val close: Boolean,
    val taskId: String,
    val label: String,
    val sectionId: String? = null,
    val beforeTaskId: String? = null,
)

@Composable
fun AllesRoot(
    repository: Repository,
    deepLink: MutableStateFlow<Uri?>,
    signInError: MutableStateFlow<String?>,
    sharedChatDraft: MutableStateFlow<SharedChatDraft?>,
    onSignIn: () -> Unit,
    onAllowNotifications: () -> Unit,
) {
    val token by repository.session.token.collectAsStateWithLifecycle()
    val error by signInError.collectAsStateWithLifecycle()
    val app = AllesApplication.from(LocalContext.current)
    val active by app.impersonation.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize().background(Alles.Ink)) {
        val child = active
        if (child != null && token != null) {
            val childToken by child.session.token.collectAsStateWithLifecycle()
            var stopping by remember(child) { mutableStateOf(false) }
            val noDeepLink = remember(child) { MutableStateFlow<Uri?>(null) }
            LaunchedEffect(childToken) {
                if (childToken == null) app.impersonation.value = null
            }
            DisposableEffect(child) {
                onDispose {
                    if (app.impersonation.value !== child) child.closeImpersonation()
                }
            }
            val stop: () -> Unit = {
                if (!stopping) {
                    stopping = true
                    scope.launch {
                        try {
                            withTimeoutOrNull(2_500) { child.api.logout() }
                        } catch (_: java.io.IOException) {
                            // The server session also expires on its own.
                        } finally {
                            app.impersonation.value = null
                        }
                    }
                }
            }
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .background(Alles.SurfaceHigh)
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Impersonating ${child.session.displayName.orEmpty()}",
                        Modifier.weight(1f),
                        color = Alles.Coral,
                    )
                    TextButton(onClick = stop, enabled = !stopping) { Text("Stop impersonating") }
                }
                key(child) {
                    Main(child, noDeepLink, {}, onEndSession = stop, onImpersonate = {})
                }
            }
        } else if (token == null) {
            SignInScreen(error = error, onSignIn = onSignIn)
        } else {
            Main(
                repository,
                deepLink,
                onAllowNotifications,
                onEndSession = { scope.launch { repository.signOut() } },
                sharedChatDraft = sharedChatDraft,
                onImpersonate = { username ->
                    val result = repository.api.impersonate(username)
                    app.impersonation.value = repository.impersonated(result)
                },
            )
        }
    }
}

@Composable
private fun Main(
    repository: Repository,
    deepLink: MutableStateFlow<Uri?>,
    onAllowNotifications: () -> Unit,
    onEndSession: () -> Unit,
    onImpersonate: suspend (String) -> Unit,
    sharedChatDraft: MutableStateFlow<SharedChatDraft?>? = null,
) {
    val state by
        repository.state.collectAsStateWithLifecycle(
            initialValue =
                AppState(snapshot = null, fetchedAt = null, pending = emptyList(), online = true)
        )
    var tab by rememberSaveable { mutableStateOf(Tab.Today) }
    LaunchedEffect(tab) { if (tab == Tab.Home) tab = Tab.Today }
    val isAdmin = state.snapshot?.user?.admin == true
    val privateTabs = AllesApplication.from(LocalContext.current).privateTabs
    val required by privateTabs.required.collectAsStateWithLifecycle()
    val unlocked by privateTabs.unlocked.collectAsStateWithLifecycle()
    val adminLocked =
        PrivateTabs.Section.Admin in required && PrivateTabs.Section.Admin !in unlocked
    val stashLocked =
        PrivateTabs.Section.Stash in required && PrivateTabs.Section.Stash !in unlocked
    ProtectPrivateContent(
        (tab == Tab.Admin && PrivateTabs.Section.Admin in required) ||
            (tab == Tab.Stash && PrivateTabs.Section.Stash in required)
    )
    DisposableEffect(repository) {
        onDispose { privateTabs.lockAll() }
    }
    // Admin rights can be revoked while the tab is open.
    LaunchedEffect(isAdmin, state.snapshot != null) {
        if (tab == Tab.Admin && state.snapshot != null && !isAdmin) tab = Tab.Today
    }
    var openConversation by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val snapshot = state.snapshot
    ApplyAccent(snapshot?.settings?.accent)
    // What the user may use: the tabs they have, their access, and the ones they hid.
    // Three taps on TV show a hidden Stash tab until three taps on Stash (or a restart).
    var stashPeek by rememberSaveable { mutableStateOf(false) }
    // The order just dragged into place, until the snapshot has it.
    var draggedOrder by remember { mutableStateOf<List<Tab>?>(null) }
    // In the user's order (the server lists `tabs` in it); Admin stays last.
    val serverOrder = snapshot?.tabs?.map { it.id }.orEmpty()
    val rank = { tab: Tab ->
        when (tab) {
            Tab.Admin -> Int.MAX_VALUE
            else ->
                serverOrder.indexOf(if (tab == Tab.Today) "home" else tab.route).let {
                    if (it < 0) 100 + tab.ordinal else it
                }
        }
    }
    val visibleTabs =
        Tab.entries
            .filter {
                when (it) {
                    Tab.Today -> true
                    Tab.Home -> false
                    Tab.Admin -> isAdmin
                    Tab.Stash ->
                        snapshot.tabInfo("stash")?.let { info -> !info.hidden || stashPeek } == true
                    else -> snapshot == null || snapshot.tabInfo(it.route)?.hidden == false
                }
            }
            .sortedBy(rank)
            .let { tabs ->
                draggedOrder?.let { dragged ->
                    tabs.sortedBy { dragged.indexOf(it).let { i -> if (i < 0) 99 else i } }
                } ?: tabs
            }
    LaunchedEffect(serverOrder) { draggedOrder = null }
    val emptyShare = remember { MutableStateFlow<SharedChatDraft?>(null) }
    val share by (sharedChatDraft ?: emptyShare).collectAsStateWithLifecycle()
    var sharedConversation by rememberSaveable { mutableStateOf<String?>(null) }
    var sharedFiles by rememberSaveable { mutableStateOf(arrayListOf<Uri>()) }
    // A read-only tab shows the reason instead of doing the thing (web/app.js `enqueue`).
    fun denied(tab: String): Boolean {
        if (!snapshot.readOnly(tab)) return false
        scope.launch { snackbar.showSnackbar(readOnlyText(tab)) }
        return true
    }
    // "Ask first": one question for every way a tile runs, and for Home cards that act.
    var askFirst by remember { mutableStateOf<AskFirst?>(null) }
    val runShortcut: (String) -> Unit = { id ->
        if (!denied("home")) {
            val run = {
                scope.launch { repository.runShortcut(id) }
                Unit
            }
            val shortcut = snapshot?.shortcuts?.find { it.id == id }
            if (shortcut?.confirm == true) askFirst = shortcut.askFirst(run) else run()
        }
    }
    val runShortcutNow: (String) -> Unit = { id ->
        if (!denied("home")) scope.launch { repository.runShortcut(id) }
    }
    // Undo for tasks: completions and grocery moves, newest last (web/app.js `taskHistory`).
    val taskHistory = remember { mutableStateListOf<TaskStep>() }
    fun recordTask(step: TaskStep) {
        taskHistory += step
        if (taskHistory.size > 50) taskHistory.removeAt(0)
    }
    fun undoTask(step: TaskStep? = taskHistory.lastOrNull()) {
        if (step == null || !taskHistory.remove(step)) return
        scope.launch {
            if (step.close) repository.undoClose(step.actionId, step.taskId)
            else repository.placeGrocery(step.taskId, step.sectionId, step.beforeTaskId)
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(
                if (step.close) "Reopened “${step.label}”" else "Moved “${step.label}” back"
            )
        }
    }
    suspend fun offerUndo(step: TaskStep, message: String) {
        snackbar.currentSnackbarData?.dismiss()
        val result =
            snackbar.showSnackbar(message, actionLabel = "Undo", duration = SnackbarDuration.Short)
        if (result == SnackbarResult.ActionPerformed) undoTask(step)
    }
    val closeTask: (String) -> Unit = { id ->
        if (!denied("tasks")) {
            val label =
                snapshot?.tasks?.find { it.id == id }?.content
                    ?: snapshot?.groceries?.find { it.id == id }?.content
                    ?: snapshot?.briefing?.nextTask?.takeIf { it.id == id }?.content
                    ?: "task"
            scope.launch {
                val step =
                    TaskStep(repository.closeTask(id), close = true, taskId = id, label = label)
                recordTask(step)
                offerUndo(step, "Completed “$label”")
            }
        }
    }
    var tvSearch by remember { mutableStateOf<String?>(null) }
    var tvSearchRequest by remember { mutableStateOf(0) }
    var tvDetailRequest by rememberSaveable { mutableStateOf<String?>(null) }
    val tv by repository.tv.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { repository.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(repository) {
        repository.refresh()
        repository.syncChat()
        // The app's own live updates follow the signed-in account; an impersonation listens to
        // the other user's events here, without their notifications or device requests.
        if (repository.impersonating) {
            val homeState = Coalesced(this, LiveUpdates.HOME_STATE_GAP_MS) { repository.refresh() }
            while (true) {
                try {
                    repository.api.events().collect { event ->
                        when (event.type) {
                            "snapshot_changed" -> repository.refresh()
                            "home_state" -> homeState.trigger()
                            "chat_message" -> repository.syncChat(event.conversationId)
                        }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {}
                delay(5_000)
                repository.refresh()
                repository.flush()
            }
        }
    }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showUpdate by rememberSaveable { mutableStateOf(false) }
    var openTaskId by rememberSaveable { mutableStateOf<String?>(null) }
    var showPalette by rememberSaveable { mutableStateOf(false) }
    var notificationLinkTarget by remember { mutableStateOf<((String) -> Unit)?>(null) }
    LaunchedEffect(share, snapshot) {
        val draft = share ?: return@LaunchedEffect
        val currentSnapshot = snapshot ?: return@LaunchedEffect
        if (currentSnapshot.canWrite("chat") && Tab.Chat in visibleTabs) {
            sharedConversation = draft.conversationId
            sharedFiles = ArrayList(draft.uris)
            showSettings = false
            showPalette = false
            openTaskId = null
            tvDetailRequest = null
            notificationLinkTarget = null
            openConversation = draft.conversationId
            tab = Tab.Chat
            sharedChatDraft?.compareAndSet(draft, null)
        } else {
            sharedChatDraft?.compareAndSet(draft, null)
            snackbar.showSnackbar("Hermes Chat is not available for file uploads.")
        }
    }
    val paletteOpen = showPalette || notificationLinkTarget != null
    var editHomeRequest by remember { mutableStateOf(0) }
    var manageRequest by remember { mutableStateOf<String?>(null) }
    val conversations by
        repository.conversations().collectAsStateWithLifecycle(initialValue = emptyList())
    var recipients by remember {
        mutableStateOf<List<dev.pschmitt.alles.net.Recipient>>(emptyList())
    }
    LaunchedEffect(showPalette, isAdmin, adminLocked) {
        if (adminLocked) recipients = emptyList()
        if (isAdmin && !adminLocked && recipients.isEmpty())
            recipients = runCatching { repository.api.recipients() }.getOrDefault(emptyList())
    }
    // Library hits for the palette query: the query they answer, and the items.
    var paletteQuery by remember { mutableStateOf("") }
    var library by remember { mutableStateOf<Pair<String, List<TvItem>>?>(null) }
    LaunchedEffect(paletteQuery, paletteOpen) {
        val q = paletteQuery.trim()
        if (!paletteOpen || q.length < 2 || snapshot.tabInfo("tv") == null || !state.online)
            return@LaunchedEffect
        if (library?.first == q) return@LaunchedEffect
        delay(250)
        library =
            try {
                q to repository.api.tvLibrary(q)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@LaunchedEffect
            }
    }
    val context = LocalContext.current
    val paletteActions =
        PaletteActions(
            go = {
                showSettings = false
                tab = it
            },
            settings = { showSettings = true },
            addTask = { if (!denied("tasks")) scope.launch { repository.addTask(it) } },
            askHermes = { text ->
                if (!denied("chat")) {
                    val id = java.util.UUID.randomUUID().toString()
                    showSettings = false
                    openConversation = id
                    tab = Tab.Chat
                    scope.launch { repository.send(id, text) }
                }
            },
            sync = {
                scope.launch {
                    snackbar.showSnackbar(
                        if (repository.refresh()) "Up to date" else "Couldn't reach Alles"
                    )
                }
            },
            editHome = {
                showSettings = false
                tab = Tab.Today
                editHomeRequest++
            },
            newChat = {
                showSettings = false
                openConversation = java.util.UUID.randomUUID().toString()
                tab = Tab.Chat
            },
            checkUpdates = { showUpdate = true },
            signOut = onEndSession,
            runTile = runShortcut,
            findOnTv = {
                showSettings = false
                tvSearch = it
                tvSearchRequest++
                tab = Tab.Tv
            },
            playTv = { item ->
                val local =
                    snapshot?.user?.username?.let { name ->
                        val library =
                            MediaDownloads.Library(repository.session.serverUrl, name, "tv")
                        AllesApplication.from(context)
                            .mediaDownloads
                            .localFile(MediaDownloads.Key(library, item.id))
                    }
                if (!state.online && local == null) {
                    scope.launch { snackbar.showSnackbar("Playing needs a connection.") }
                } else {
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
            },
            openUrl = { url ->
                if (url.isNotBlank())
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    }
            },
            openTask = {
                showSettings = false
                tab = Tab.Tasks
                openTaskId = it
            },
            openChat = {
                showSettings = false
                openConversation = it
                tab = Tab.Chat
            },
            manage = {
                showSettings = false
                manageRequest = it
                tab = Tab.Admin
            },
        )
    if (paletteOpen) {
        val chooseLink = notificationLinkTarget
        CommandPalette(
            items = { query ->
                val hits = library?.takeIf { it.first == query.trim() }?.second.orEmpty()
                val items =
                    paletteItems(
                        query,
                        state,
                        tv,
                        hits,
                        conversations,
                        if (adminLocked) emptyList() else recipients,
                        paletteActions,
                    )
                if (chooseLink == null) items
                else
                    items.mapNotNull { item ->
                        item.link?.let { url -> item.copy(onRun = { chooseLink(url) }) }
                    }
            },
            onDismiss = {
                showPalette = false
                paletteQuery = ""
                notificationLinkTarget = null
            },
            onQuery = { paletteQuery = it },
            searchDescription =
                if (chooseLink == null) "Search everything" else "Search Alles destinations",
        )
    }
    val link by deepLink.collectAsStateWithLifecycle()
    LaunchedEffect(link) {
        val uri = link ?: return@LaunchedEffect
        if (uri.host in setOf("chat", "tasks", "home", "today", "tv", "admin")) showSettings = false
        when (uri.host) {
            "chat" -> {
                tab = Tab.Chat
                openConversation = uri.pathSegments.firstOrNull()
            }
            "tasks" -> {
                tab = Tab.Tasks
                openTaskId = uri.pathSegments.firstOrNull()
            }
            "home",
            "today" -> tab = Tab.Today
            "tv" -> {
                tvDetailRequest =
                    uri.pathSegments.joinToString("/").takeIf {
                        it.matches(Regex("(items|downloads|requests)/[0-9a-fA-F]+"))
                    }
                tab = Tab.Tv
            }
            "admin" -> if (snapshot == null || isAdmin) tab = Tab.Admin
            "update" -> showUpdate = true
            "location",
            "settings" -> showSettings = true
        }
        deepLink.value = null
    }

    if (showUpdate) dev.pschmitt.alles.update.UpdateDialog { showUpdate = false }

    // The tab bar steps aside while content scrolls down and returns on the way back up, at the
    // top, or on another tab. Chat keeps it, next to the composer.
    val navHidden = remember { mutableStateOf(false) }
    LaunchedEffect(tab) { navHidden.value = false }
    val navScroll =
        remember(tab) {
            object : NestedScrollConnection {
                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (tab == Tab.Chat) return Offset.Zero
                    if (consumed.y < -6f) navHidden.value = true
                    else if (consumed.y > 6f || available.y > 0f) navHidden.value = false
                    return Offset.Zero
                }
            }
        }
    // The keyboard needs the room: the bar steps aside while it is open.
    val imeOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    // Focusing a field scrolls the page down, which hides the bar; it comes back with the keyboard
    // gone, not only on the next scroll up.
    LaunchedEffect(imeOpen) { if (!imeOpen) navHidden.value = false }
    val navAway by
        animateFloatAsState(
            if (navHidden.value || imeOpen) 1f else 0f,
            tween(260),
            label = "Tab bar",
        )

    val topBar: @Composable () -> Unit = {
        AppTopBar(
            state,
            onSearch = { showPalette = true },
            onSettings = { showSettings = true },
            onSignOut = onEndSession,
            impersonating = repository.impersonating,
        )
    }

    var showFailed by rememberSaveable { mutableStateOf(false) }
    if (showFailed && state.failed.isNotEmpty()) {
        FailedActionsDialog(
            actions = state.failed,
            describe = { repository.describe(it, snapshot) },
            onRetry = { scope.launch { repository.retryFailed(it) } },
            onDiscard = { scope.launch { repository.discardFailed(it) } },
            onDismiss = { showFailed = false },
        )
    }
    // The next failure opens the dialog on a tap again, not by itself.
    LaunchedEffect(state.failed.isEmpty()) { if (state.failed.isEmpty()) showFailed = false }

    CompositionLocalProvider(
        LocalAskFirst provides { askFirst = it },
        LocalShowFailed provides { showFailed = true },
    ) {
        Box(Modifier.fillMaxSize().nestedScroll(navScroll)) {
            // Screens end above the keyboard, so a focused field scrolls into view.
            AnimatedContent(
                tab,
                modifier = Modifier.fillMaxSize().imePadding(),
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "tab",
            ) { current ->
                // A tab the user doesn't have still opens from links and the palette.
                if (
                    snapshot != null && current.isUserTab && snapshot.tabInfo(current.route) == null
                ) {
                    NotAvailable(current.label)
                    return@AnimatedContent
                }
                val lockedSection =
                    when {
                        current == Tab.Admin && isAdmin && adminLocked -> PrivateTabs.Section.Admin
                        current == Tab.Stash && snapshot.tabInfo("stash") != null && stashLocked ->
                            PrivateTabs.Section.Stash
                        else -> null
                    }
                if (lockedSection != null) {
                    LockedTab(
                        privateTabs,
                        lockedSection,
                        // A Stash shown by three taps on TV hides again when the prompt fails.
                        onFailed =
                            if (lockedSection == PrivateTabs.Section.Stash && stashPeek) {
                                { error ->
                                    stashPeek = false
                                    tab = Tab.Tv
                                    scope.launch { snackbar.showSnackbar(error) }
                                }
                            } else null,
                    )
                    return@AnimatedContent
                }
                when (current) {
                    Tab.Today,
                    Tab.Home ->
                        TodayScreen(
                            state = state,
                            api = repository.api,
                            editTileRequest = editHomeRequest,
                            onEditTileRequestHandled = { editHomeRequest = 0 },
                            onMessage = { scope.launch { snackbar.showSnackbar(it) } },
                            onRefresh = { repository.refresh() },
                            pendingHome =
                                repository.pendingHome.collectAsStateWithLifecycle().value,
                            tv = tv,
                            onRefreshTv = repository::refreshTv,
                            onOpenTv = { tab = Tab.Tv },
                            onQueueHomeLayout = repository::queueHomeLayout,
                            onHomeLayoutSaved = repository::homeLayoutSaved,
                            onShortcut = runShortcut,
                            onShortcutNow = runShortcutNow,
                            onTileControl = { shortcutId, entityId, control, value ->
                                if (!denied("home")) {
                                    scope.launch {
                                        repository.controlTile(shortcutId, entityId, control, value)
                                    }
                                }
                            },
                            onEntityControl = { entityId, control, value ->
                                if (!denied("home")) {
                                    scope.launch {
                                        repository.controlEntity(entityId, control, value)
                                    }
                                }
                            },
                            onCompleteTask = closeTask,
                            onSignOut = onEndSession,
                            impersonating = repository.impersonating,
                            onOpenTasks = { tab = Tab.Tasks },
                            onSettings = { showSettings = true },
                            onSearch = { showPalette = true },
                            personMenu = { person ->
                                val recipient = recipients.firstOrNull {
                                    it.displayName.startsWith(person.name)
                                }
                                if (!isAdmin || recipient == null) emptyList()
                                else
                                    listOf(
                                        MenuEntry("Manage their app", Icons.Rounded.Group) {
                                            paletteActions.manage(recipient.username)
                                        },
                                        MenuEntry("Ask for their location", Icons.Rounded.Place) {
                                            scope.launch {
                                                runCatching {
                                                        repository.api.requestDevice(
                                                            recipient.username,
                                                            "location",
                                                        )
                                                    }
                                                    .onSuccess {
                                                        snackbar.showSnackbar(
                                                            "Location requested from ${recipient.displayName}"
                                                        )
                                                    }
                                                    .onFailure {
                                                        snackbar.showSnackbar(
                                                            it.message ?: "Couldn't request"
                                                        )
                                                    }
                                            }
                                        },
                                    )
                            },
                        )
                    Tab.Admin ->
                        AdminScreen(
                            topBar = topBar,
                            api = repository.api,
                            session = repository.session,
                            me = state.snapshot?.user?.username.orEmpty(),
                            sections = state.snapshot?.settings?.adminSections,
                            canEdit = state.online,
                            manageRequest = manageRequest,
                            onManageHandled = { manageRequest = null },
                            onChooseLink = { target ->
                                notificationLinkTarget = target
                            },
                            onMessage = { scope.launch { snackbar.showSnackbar(it) } },
                            onOwnProfileChanged = { scope.launch { repository.refresh() } },
                            onImpersonate = onImpersonate,
                        )
                    Tab.Chat ->
                        ChatScreen(
                            onMessage = { scope.launch { snackbar.showSnackbar(it) } },
                            repository = repository,
                            conversationId = openConversation,
                            onConversation = { openConversation = it },
                            readOnly = snapshot.readOnly("chat"),
                            sharedFiles =
                                if (openConversation == sharedConversation) sharedFiles
                                else emptyList(),
                            onSharedFilesHandled = { sharedFiles = arrayListOf() },
                        )
                    Tab.Stash ->
                        if (snapshot.tabInfo("stash") != null && snapshot != null)
                            StashScreen(
                                topBar = topBar,
                                repository = repository,
                                username = snapshot.user.username,
                                online = state.online,
                                write = snapshot.canWrite("stash"),
                                sections = snapshot.settings.stashSections,
                                onMessage = { scope.launch { snackbar.showSnackbar(it) } },
                            )
                    Tab.Files ->
                        if (snapshot.tabInfo("files") != null)
                            FilesScreen(
                                topBar = topBar,
                                api = repository.api,
                                online = state.online,
                                write = snapshot.canWrite("files"),
                                onMessage = { scope.launch { snackbar.showSnackbar(it) } },
                            )
                    Tab.Tv ->
                        TvScreen(
                            topBar = topBar,
                            repository = repository,
                            state = state,
                            write = snapshot.canWrite("tv"),
                            searchQuery = tvSearch,
                            searchRequest = tvSearchRequest,
                            detailRequest = tvDetailRequest,
                            onDetailHandled = { tvDetailRequest = null },
                            onMessage = { scope.launch { snackbar.showSnackbar(it) } },
                        )
                    Tab.Tasks ->
                        TasksScreen(
                            topBar = topBar,
                            state = state,
                            api = repository.api,
                            openTaskId = openTaskId,
                            onOpenTask = { openTaskId = it },
                            onComplete = closeTask,
                            onAdd = { text, groceries ->
                                if (!denied("tasks"))
                                    scope.launch { repository.addTask(text, groceries) }
                            },
                            onPlaceGrocery = { move ->
                                if (!denied("tasks")) {
                                    scope.launch {
                                        val step =
                                            TaskStep(
                                                repository.placeGrocery(
                                                    move.taskId,
                                                    move.sectionId,
                                                    move.beforeTaskId,
                                                ),
                                                close = false,
                                                taskId = move.taskId,
                                                label = move.label,
                                                sectionId = move.fromSectionId,
                                                beforeTaskId = move.fromBeforeTaskId,
                                            )
                                        recordTask(step)
                                        offerUndo(step, "Moved “${move.label}”")
                                    }
                                }
                            },
                            onMessage = { scope.launch { snackbar.showSnackbar(it) } },
                            onChanged = { scope.launch { repository.refresh() } },
                            readOnly = snapshot.readOnly("tasks"),
                            canUndo = taskHistory.isNotEmpty(),
                            onUndo = { undoTask() },
                        )
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 110.dp))
            RichNotification(
                repository.notifications,
                onError = { scope.launch { snackbar.showSnackbar("Couldn’t open this action") } },
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(16.dp),
            )
            PillNav(
                current = tab,
                onSelect = { tab = it },
                tabs = visibleTabs,
                onSwipeUp = { showPalette = true },
                onTripleTap = { tapped ->
                    when {
                        tapped == Tab.Tv && snapshot.tabInfo("stash") != null && !stashPeek -> {
                            stashPeek = true
                            tab = Tab.Stash
                        }
                        tapped == Tab.Stash && stashPeek -> {
                            stashPeek = false
                            tab = Tab.Tv
                        }
                    }
                },
                onReorder = { dragged: List<Tab> ->
                    draggedOrder = dragged
                    scope.launch {
                        repository.saveTabOrder(
                            dragged
                                .filter { it != Tab.Admin }
                                .map { if (it == Tab.Today) "home" else it.route }
                        )
                    }
                    Unit
                },
                modifier =
                    Modifier.align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(start = 20.dp, end = 20.dp, bottom = 16.dp)
                        .graphicsLayer {
                            translationY = navAway * (size.height + 80.dp.toPx())
                            alpha = 1f - navAway
                        },
            )
            AnimatedVisibility(
                showSettings,
                enter = slideInHorizontally { it } + fadeIn(),
                exit = slideOutHorizontally { it } + fadeOut(),
            ) {
                SettingsScreen(
                    user = state.snapshot?.user,
                    session = repository.session,
                    api = repository.api,
                    onAvatarChanged = { scope.launch { repository.refresh() } },
                    onMessage = { scope.launch { snackbar.showSnackbar(it) } },
                    onAdmin =
                        {
                                showSettings = false
                                tab = Tab.Admin
                            }
                            .takeIf { isAdmin },
                    onAllowNotifications = onAllowNotifications,
                    onAccentChanged = { scope.launch { repository.refresh() } },
                    impersonating = repository.impersonating,
                    onLocationSharingChanged = {
                        scope.launch { repository.pushSettings(Repository.LOCATION_SHARING) }
                    },
                    onDeviceSharingChanged = {
                        scope.launch { repository.pushSettings(Repository.DEVICE_SHARING) }
                    },
                    onTabsChanged = { scope.launch { repository.refresh() } },
                    onSignOut = {
                        showSettings = false
                        onEndSession()
                    },
                    onBack = { showSettings = false },
                )
            }
        }
        AskFirstDialog(askFirst) { askFirst = null }
    }
}

/** A tab the user has no access to (switched off by an admin) that was opened anyway. */
@Composable
private fun NotAvailable(label: String) {
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 20.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.displayMedium,
            color = Alles.Text,
            modifier = Modifier.padding(top = 40.dp, bottom = 8.dp),
        )
        Text(
            "$label isn't available to you.",
            style = MaterialTheme.typography.headlineSmall,
            color = Alles.Muted,
        )
        Text(
            "Ask an admin if you need it.",
            style = MaterialTheme.typography.bodyMedium,
            color = Alles.Muted,
        )
    }
}
