package dev.pschmitt.alles.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.pschmitt.alles.net.AllesApi
import dev.pschmitt.alles.net.Bookmark
import dev.pschmitt.alles.net.BookmarkKind
import dev.pschmitt.alles.net.HomeCardKind
import dev.pschmitt.alles.net.HomeLayoutCard
import dev.pschmitt.alles.net.Profile
import dev.pschmitt.alles.net.ProfileUpdate
import dev.pschmitt.alles.net.Snapshot
import dev.pschmitt.alles.ui.components.AppIcon
import dev.pschmitt.alles.ui.components.ItemMenu
import dev.pschmitt.alles.ui.components.MenuEntry
import dev.pschmitt.alles.ui.components.pressable
import dev.pschmitt.alles.ui.theme.Alles
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun Bookmarks(
    title: String,
    snapshot: Snapshot,
    api: AllesApi,
    editable: Boolean,
    readOnly: Boolean,
    onMessage: (String) -> Unit,
    onProfileChanged: () -> Unit,
    mixedItems: List<HomeLayoutCard>? = null,
    showAddBookmark: Boolean = true,
    showHeading: Boolean = true,
    onEditTiles: (() -> Unit)? = null,
    renderCard: @Composable (HomeLayoutCard) -> Unit = {},
) {
    val context = LocalContext.current
    val username = snapshot.user.username
    val scope = rememberCoroutineScope()
    var saved by remember(username) { mutableStateOf<Profile?>(null) }
    val current = saved?.takeIf { it.version > snapshot.profileVersion }
    val bookmarks = current?.bookmarks ?: snapshot.bookmarks
    var saving by remember(username) { mutableStateOf(false) }
    var draft by remember(username) { mutableStateOf<Bookmark?>(null) }
    var removing by remember(username) { mutableStateOf<Bookmark?>(null) }
    val canEdit = editable && !saving

    fun save(next: List<Bookmark>, onSaved: () -> Unit = {}) {
        if (!canEdit) return
        saving = true
        scope.launch {
            try {
                saved =
                    api.saveProfile(
                        username,
                        ProfileUpdate(
                            current?.version ?: snapshot.profileVersion,
                            bookmarks = next,
                        ),
                    )
                onSaved()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onMessage(e.message ?: "Couldn't save bookmarks")
            } finally {
                saving = false
                onProfileChanged()
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showHeading)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                    color = Alles.Text,
                )
                if (!readOnly && showAddBookmark) {
                    TextButton(
                        onClick = {
                            draft =
                                Bookmark(UUID.randomUUID().toString(), "", BookmarkKind.Website, "")
                        },
                        enabled = canEdit && bookmarks.size < 100,
                    ) {
                        Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                        Text("Add bookmark", Modifier.padding(start = 4.dp))
                    }
                }
                if (!readOnly && onEditTiles != null) {
                    TextButton(onClick = onEditTiles, enabled = editable) { Text("Edit tiles") }
                }
            }
        val entries =
            mixedItems
                ?: bookmarks.map {
                    HomeLayoutCard(HomeCardKind.Bookmark, it.id)
                }
        val visible = entries.filter { entry ->
            entry.kind != HomeCardKind.Bookmark || bookmarks.any { it.id == entry.id }
        }
        visible.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { item ->
                    if (item.kind != HomeCardKind.Bookmark) {
                        Box(Modifier.weight(1f)) { renderCard(item) }
                    } else {
                        val index = bookmarks.indexOfFirst { it.id == item.id }
                        val bookmark = bookmarks[index]
                        BookmarkTile(
                            bookmark = bookmark,
                            modifier = Modifier.weight(1f),
                            mixed = mixedItems != null,
                            onOpen = { openBookmark(context, bookmark, onMessage) },
                            entries =
                                if (!canEdit) emptyList()
                                else
                                    listOf(
                                        MenuEntry("Edit bookmark", Icons.Rounded.Edit) {
                                            draft = bookmark
                                        },
                                        MenuEntry(
                                            "Remove bookmark",
                                            Icons.Rounded.Delete,
                                            danger = true,
                                        ) {
                                            removing = bookmark
                                        },
                                    ) +
                                        if (mixedItems != null) emptyList()
                                        else
                                            listOf(
                                                MenuEntry(
                                                    "Move earlier",
                                                    Icons.AutoMirrored.Rounded.ArrowBack,
                                                    enabled = index > 0,
                                                ) {
                                                    save(
                                                        bookmarks.toMutableList().apply {
                                                            add(index - 1, removeAt(index))
                                                        }
                                                    )
                                                },
                                                MenuEntry(
                                                    "Move later",
                                                    Icons.AutoMirrored.Rounded.ArrowForward,
                                                    enabled = index < bookmarks.lastIndex,
                                                ) {
                                                    save(
                                                        bookmarks.toMutableList().apply {
                                                            add(index + 1, removeAt(index))
                                                        }
                                                    )
                                                },
                                            ),
                        )
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
    draft
        ?.takeUnless { readOnly }
        ?.let { bookmark ->
            BookmarkEditor(
                bookmark = bookmark,
                existing = bookmark.title.isNotEmpty(),
                canEdit = canEdit,
                saving = saving,
                onDismiss = { draft = null },
                onSave = { next ->
                    val index = bookmarks.indexOfFirst { it.id == next.id }
                    if (index == -1 && bookmark.title.isNotEmpty()) {
                        draft = null
                        onMessage("This bookmark was removed on another device")
                    } else {
                        save(
                            bookmarks.toMutableList().apply {
                                if (index == -1) add(next) else set(index, next)
                            }
                        ) {
                            draft = null
                        }
                    }
                },
            )
        }
    removing
        ?.takeUnless { readOnly }
        ?.let { bookmark ->
            AlertDialog(
                onDismissRequest = { if (!saving) removing = null },
                title = { Text("Remove bookmark?") },
                text = { Text(bookmark.title) },
                confirmButton = {
                    TextButton(
                        enabled = canEdit,
                        onClick = {
                            save(bookmarks.filterNot { it.id == bookmark.id }) { removing = null }
                        },
                    ) {
                        Text("Remove", color = Alles.Coral)
                    }
                },
                dismissButton = {
                    TextButton(enabled = !saving, onClick = { removing = null }) { Text("Cancel") }
                },
            )
        }
}

/** A bookmark's own icon: a link, an app, or where in Alles it leads. */
internal fun bookmarkGlyph(bookmark: Bookmark?): androidx.compose.ui.graphics.vector.ImageVector =
    when (bookmark?.kind) {
        BookmarkKind.AndroidApp -> Icons.Rounded.Apps
        BookmarkKind.Page -> pageGlyph(bookmark.target)
        else -> Icons.Rounded.OpenInNew
    }

/** The app's pages a bookmark can open, as on the web's palette. */
internal val allesPages =
    listOf(
        "Home" to "alles://home",
        "Tasks" to "alles://tasks",
        "Chat" to "alles://chat",
        "TV" to "alles://tv",
        "Admin" to "alles://admin",
        "Settings" to "alles://settings",
    )

/** An Alles page's icon, from where it leads. */
internal fun pageGlyph(target: String): androidx.compose.ui.graphics.vector.ImageVector =
    when (Uri.parse(target).host) {
        "home",
        "today" -> Icons.Rounded.Home
        "tasks" -> Icons.Rounded.CheckBox
        "chat" -> Icons.AutoMirrored.Rounded.Chat
        "tv" -> Icons.Rounded.Tv
        "admin" -> Icons.Rounded.Shield
        "settings" -> Icons.Rounded.Settings
        else -> Icons.Rounded.Explore
    }

/** Opens a website in the browser, launches an app bookmark or opens a page of Alles. */
internal fun openBookmark(
    context: android.content.Context,
    bookmark: Bookmark,
    onMessage: (String) -> Unit,
) {
    val intent =
        when (bookmark.kind) {
            BookmarkKind.Website ->
                Intent(Intent.ACTION_VIEW, Uri.parse(bookmark.target))
                    .addCategory(Intent.CATEGORY_BROWSABLE)
            BookmarkKind.AndroidApp ->
                context.packageManager.getLaunchIntentForPackage(bookmark.target)
            // A page of the app: back into it, as its deep links do.
            BookmarkKind.Page ->
                Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse(bookmark.target),
                        context,
                        dev.pschmitt.alles.MainActivity::class.java,
                    )
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
    try {
        if (intent == null) onMessage("This app isn't installed on this device")
        else context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        onMessage("Couldn't open this bookmark")
    } catch (_: SecurityException) {
        onMessage("Couldn't open this bookmark")
    }
}

@Composable
private fun BookmarkTile(
    bookmark: Bookmark,
    modifier: Modifier,
    onOpen: () -> Unit,
    entries: List<MenuEntry>,
    mixed: Boolean = false,
) {
    if (mixed) {
        Box(modifier) {
            DashboardTile(
                title = bookmark.title,
                subtitle = null,
                glyph = bookmarkGlyph(bookmark),
                slot = "sky",
                wide = false,
                menu = entries,
                onClick = onOpen,
                leading =
                    if (bookmark.kind != BookmarkKind.AndroidApp) null
                    else {
                        {
                            AppIcon(bookmark.target, 36.dp) {
                                Icon(
                                    Icons.Rounded.Apps,
                                    null,
                                    tint = Alles.onSlot("sky"),
                                    modifier = Modifier.size(30.dp),
                                )
                            }
                        }
                    },
            )
        }
        return
    }
    var menu by remember(bookmark.id) { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier.clip(shape).background(Alles.Surface),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f)
                .clip(shape)
                .pressable(onClick = onOpen, label = bookmark.title)
                .heightIn(min = 56.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val glyph: @Composable () -> Unit = {
                Box(
                    Modifier.size(30.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(Alles.Sky.copy(alpha = .15f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        bookmarkGlyph(bookmark),
                        null,
                        Modifier.size(17.dp),
                        tint = Alles.Sky,
                    )
                }
            }
            if (bookmark.kind == BookmarkKind.AndroidApp)
                AppIcon(bookmark.target, 30.dp) { glyph() }
            else glyph()
            Text(bookmark.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (entries.isNotEmpty()) {
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Rounded.MoreVert, "Manage ${bookmark.title}")
                }
                ItemMenu(menu, { menu = false }, bookmark.title, entries)
            }
        }
    }
}

@Composable
internal fun BookmarkEditor(
    bookmark: Bookmark,
    existing: Boolean,
    canEdit: Boolean,
    saving: Boolean,
    onDismiss: () -> Unit,
    onSave: (Bookmark) -> Unit,
    onDelete: (() -> Unit)? = null,
    /** Start with the app picker (a new app bookmark). */
    pickApp: Boolean = false,
    /** Opens the tile's icon and color (Customize). */
    onCustomize: (() -> Unit)? = null,
    /** Start as a page of Alles (a new page tile). */
    startPage: Boolean = false,
) {
    var name by rememberSaveable(bookmark.id) { mutableStateOf(bookmark.title) }
    var url by
        rememberSaveable(bookmark.id) {
            mutableStateOf(
                bookmark.target.takeIf { bookmark.kind == BookmarkKind.Website }.orEmpty()
            )
        }
    var app by
        rememberSaveable(bookmark.id) {
            mutableStateOf(bookmark.target.takeIf { bookmark.kind == BookmarkKind.AndroidApp })
        }
    var appLabel by rememberSaveable(bookmark.id) { mutableStateOf(bookmark.target) }
    // A page of the app itself (alles://tasks); null for a website or an app.
    var page by
        rememberSaveable(bookmark.id) {
            mutableStateOf(
                bookmark.target.takeIf { bookmark.kind == BookmarkKind.Page }
                    ?: "alles://home".takeIf { startPage }
            )
        }
    var pickingApp by rememberSaveable(bookmark.id) { mutableStateOf(pickApp) }
    if (pickingApp) {
        AppPicker(
            // Backing out of the picker of a new app bookmark backs out of it altogether.
            onDismiss = { if (pickApp && app == null) onDismiss() else pickingApp = false },
            onPick = { packageName, label ->
                if (name.isBlank()) name = label.take(80)
                app = packageName
                appLabel = label
                page = null
                pickingApp = false
            },
        )
        return
    }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(if (existing) "Edit bookmark" else "Add bookmark") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    name,
                    { if (it.length <= 80) name = it },
                    label = { Text("Name") },
                    keyboardOptions =
                        KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Next,
                        ),
                    singleLine = true,
                    enabled = !saving,
                )
                if (page != null) {
                    OutlinedTextField(
                        page.orEmpty(),
                        { if (it.length <= 2000) page = it },
                        label = { Text("Alles page") },
                        placeholder = { Text("alles://tasks") },
                        singleLine = true,
                        enabled = !saving,
                    )
                    // The app's pages; a task, chat or TV item is alles://tasks/<id> and so on.
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        for ((label, link) in allesPages) {
                            TextButton(
                                enabled = !saving,
                                onClick = {
                                    page = link
                                    if (name.isBlank()) name = label
                                },
                            ) {
                                Icon(pageGlyph(link), null, Modifier.size(16.dp))
                                Spacer(Modifier.size(4.dp))
                                Text(label)
                            }
                        }
                    }
                } else if (app == null) {
                    OutlinedTextField(
                        url,
                        { if (it.length <= 4096) url = it },
                        label = { Text("URL") },
                        keyboardOptions =
                            KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                autoCorrectEnabled = false,
                                imeAction = ImeAction.Done,
                            ),
                        placeholder = { Text("https://") },
                        singleLine = true,
                        enabled = !saving,
                    )
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        app?.let { AppIcon(it, 32.dp) }
                        Spacer(Modifier.size(10.dp))
                        Text(appLabel, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    TextButton(enabled = !saving, onClick = { pickingApp = true }) {
                        Text(if (app == null) "Choose app" else "Change app")
                    }
                    if (page == null) {
                        TextButton(
                            enabled = !saving,
                            onClick = {
                                app = null
                                page = "alles://home"
                            },
                        ) {
                            Text("Alles page")
                        }
                    }
                    if (app != null || page != null) {
                        TextButton(
                            enabled = !saving,
                            onClick = {
                                app = null
                                page = null
                            },
                        ) {
                            Text("Use URL")
                        }
                    }
                }
                onCustomize?.let {
                    TextButton(enabled = !saving, onClick = it) { Text("Icon and color") }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled =
                    canEdit &&
                        name.isNotBlank() &&
                        (app != null ||
                            page?.startsWith("alles://") == true ||
                            (page == null && url.isNotBlank())),
                onClick = {
                    onSave(
                        bookmark.copy(
                            title = name.trim(),
                            kind =
                                when {
                                    page != null -> BookmarkKind.Page
                                    app != null -> BookmarkKind.AndroidApp
                                    else -> BookmarkKind.Website
                                },
                            target = page?.trim() ?: app ?: url.trim(),
                        )
                    )
                },
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            Row {
                if (existing && onDelete != null) {
                    TextButton(enabled = canEdit && !saving, onClick = onDelete) {
                        Text("Delete", color = Alles.Coral)
                    }
                }
                TextButton(enabled = !saving, onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

/** An installed app the picker offers. */
private data class InstalledApp(val packageName: String, val label: String)

/** The apps with a launcher entry, with a search field and their own icons. */
@Composable
@Suppress("DEPRECATION") // The int overload also works on Android 10–12.
private fun AppPicker(onDismiss: () -> Unit, onPick: (String, String) -> Unit) {
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<InstalledApp>?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(context) {
        apps =
            withContext(Dispatchers.IO) {
                val manager = context.packageManager
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                manager
                    .queryIntentActivities(intent, 0)
                    .filter { it.activityInfo.packageName != context.packageName }
                    .distinctBy { it.activityInfo.packageName }
                    .map {
                        InstalledApp(it.activityInfo.packageName, it.loadLabel(manager).toString())
                    }
                    .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { app -> app.label })
            }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose app") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    query,
                    { query = it.take(80) },
                    placeholder = { Text("Search apps") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    singleLine = true,
                    keyboardOptions =
                        KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                    modifier = Modifier.fillMaxWidth(),
                )
                val terms = query.trim()
                when (val available = apps) {
                    null -> Text("Loading apps…")
                    else -> {
                        // By name or package (com.spotify…).
                        val found =
                            if (terms.isEmpty()) available
                            else
                                available.filter {
                                    it.label.contains(terms, ignoreCase = true) ||
                                        it.packageName.contains(terms, ignoreCase = true)
                                }
                        if (found.isEmpty())
                            Text(
                                if (available.isEmpty()) "No apps available"
                                else "No app matches \"$terms\"",
                                color = Alles.Muted,
                            )
                        LazyColumn(Modifier.heightIn(max = 360.dp)) {
                            items(found, key = { it.packageName }) { app ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier =
                                        Modifier.fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .pressable(
                                                onClick = { onPick(app.packageName, app.label) },
                                                label = app.label,
                                            )
                                            .padding(horizontal = 8.dp, vertical = 8.dp),
                                ) {
                                    AppIcon(app.packageName, 36.dp) {
                                        Icon(
                                            Icons.Rounded.Apps,
                                            null,
                                            tint = Alles.Sky,
                                            modifier = Modifier.size(36.dp),
                                        )
                                    }
                                    Spacer(Modifier.size(12.dp))
                                    Text(
                                        app.label,
                                        color = Alles.Text,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
