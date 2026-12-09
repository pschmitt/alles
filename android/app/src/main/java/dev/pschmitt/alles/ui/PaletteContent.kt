package dev.pschmitt.alles.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tv
import dev.pschmitt.alles.data.AppState
import dev.pschmitt.alles.data.db.ConversationEntity
import dev.pschmitt.alles.net.Recipient
import dev.pschmitt.alles.net.TvItem
import dev.pschmitt.alles.net.TvOverview
import dev.pschmitt.alles.net.canWrite
import dev.pschmitt.alles.net.playable
import dev.pschmitt.alles.net.tabInfo
import dev.pschmitt.alles.ui.components.PaletteItem
import dev.pschmitt.alles.ui.components.PaletteKind
import dev.pschmitt.alles.ui.components.Tab
import dev.pschmitt.alles.ui.components.iconFor
import dev.pschmitt.alles.ui.theme.Alles
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date

/** What palette rows do; the root screen wires them to navigation and the repository. */
class PaletteActions(
    val go: (Tab) -> Unit,
    val settings: () -> Unit,
    val addTask: (String) -> Unit,
    val askHermes: (String) -> Unit,
    val sync: () -> Unit,
    val editHome: () -> Unit,
    val newChat: () -> Unit,
    val checkUpdates: () -> Unit,
    val signOut: () -> Unit,
    val runTile: (String) -> Unit,
    val openTask: (String) -> Unit,
    val openChat: (String) -> Unit,
    val manage: (String) -> Unit,
    val findOnTv: (String) -> Unit,
    val playTv: (TvItem) -> Unit,
    val openUrl: (String) -> Unit,
)

/** The same rows as the web palette (web/app.js `paletteItems`). */
fun paletteItems(
    query: String,
    state: AppState,
    tv: TvOverview?,
    library: List<TvItem>,
    conversations: List<ConversationEntity>,
    recipients: List<Recipient>,
    actions: PaletteActions,
): List<PaletteItem> {
    val snapshot = state.snapshot
    val user = snapshot?.user
    val items = mutableListOf<PaletteItem>()
    val typed = query.trim()
    if (typed.isNotEmpty() && user?.connectors?.todoist == true) {
        items +=
            PaletteItem(
                PaletteKind.Action,
                "Add “$typed” to Todoist",
                "Dates and #projects work as in Todoist",
                Icons.Rounded.Add,
                always = true,
            ) {
                actions.addTask(typed)
            }
    }
    if (typed.isNotEmpty() && user?.connectors?.hermes == true) {
        items +=
            PaletteItem(
                PaletteKind.Action,
                "Ask Hermes “$typed”",
                "Starts a new chat",
                Icons.Rounded.AutoAwesome,
                always = true,
            ) {
                actions.askHermes(typed)
            }
    }
    if (typed.isNotEmpty() && snapshot.tabInfo("tv") != null && tv?.canRequest == true) {
        items +=
            PaletteItem(
                PaletteKind.Action,
                "Find “$typed” on TV",
                if (snapshot.canWrite("tv")) "Watch it, or request it"
                else "Search movies and shows",
                Icons.Rounded.Tv,
                always = true,
            ) {
                actions.findOnTv(typed)
            }
    }
    // Jellyfin already matched these: they show whatever the local word matching says.
    library.forEach { item ->
        val kind =
            when (item.kind) {
                "movie" -> "Movie"
                "series" -> "Show"
                "episode" -> "Episode"
                else -> "Video"
            }
        items +=
            PaletteItem(
                PaletteKind.Media,
                item.title,
                listOfNotNull(
                        item.subtitle?.takeIf { it.isNotEmpty() },
                        kind,
                        item.progress
                            ?.takeIf { it > 0 }
                            ?.let { "${Math.round(it * 100)}% watched" },
                    )
                    .joinToString(" · "),
                if (item.kind == "series") Icons.Rounded.Tv else Icons.Rounded.Movie,
                art = item.poster ?: item.thumb,
                link = "alles://tv/items/${item.seriesId ?: item.id}",
                always = true,
            ) {
                if (item.playable) actions.playTv(item) else actions.openUrl(item.url)
            }
    }
    items +=
        PaletteItem(
            PaletteKind.Action,
            "Sync now",
            "Fetch the latest dashboard",
            Icons.Rounded.Sync,
            keywords = "refresh reload update",
        ) {
            actions.sync()
        }
    if (user?.connectors?.homeAssistant == true && snapshot.canWrite("home")) {
        items +=
            PaletteItem(
                PaletteKind.Action,
                "Edit Home Assistant tiles",
                "Add, reorder or change tiles",
                Icons.Rounded.Edit,
                keywords = "customize shortcuts",
            ) {
                actions.editHome()
            }
    }
    if (user?.connectors?.hermes == true) {
        items +=
            PaletteItem(
                PaletteKind.Action,
                "New chat",
                "Start a conversation with Hermes",
                Icons.Rounded.ChatBubble,
                keywords = "hermes message",
            ) {
                actions.newChat()
            }
    }
    items +=
        PaletteItem(
            PaletteKind.Action,
            "Check for updates",
            "Install the latest Alles",
            Icons.Rounded.SystemUpdate,
            keywords = "upgrade shizuku",
        ) {
            actions.checkUpdates()
        }
    items +=
        PaletteItem(
            PaletteKind.Action,
            "Sign out",
            user?.let { "@${it.username}" }.orEmpty(),
            Icons.AutoMirrored.Rounded.Logout,
            keywords = "log out logout",
        ) {
            actions.signOut()
        }

    // Only the tabs the user has: a tab they hid still opens from here.
    fun has(tab: Tab) = snapshot == null || snapshot.tabInfo(tab.route) != null
    val pages = buildList {
        add(Triple(Tab.Today, Tab.Today.icon, Tab.Today.label))
        if (has(Tab.Tasks)) add(Triple(Tab.Tasks, Icons.Rounded.CheckBox, "Tasks"))
        if (has(Tab.Chat)) add(Triple(Tab.Chat, Icons.Rounded.ChatBubble, "Chat"))
        if (has(Tab.Tv)) add(Triple(Tab.Tv, Icons.Rounded.Tv, "TV"))
        if (has(Tab.Files)) add(Triple(Tab.Files, Tab.Files.icon, "Files"))
        if (user?.admin == true) add(Triple(Tab.Admin, Icons.Rounded.Shield, "Admin"))
    }
    pages.forEach { (tab, icon, title) ->
        items +=
            PaletteItem(
                PaletteKind.Page,
                title,
                "Go to $title",
                icon,
                link = "alles://${if (tab == Tab.Today) "home" else tab.route}",
            ) {
                actions.go(tab)
            }
    }
    items +=
        PaletteItem(
            PaletteKind.Page,
            "Settings",
            "Account, notifications, updates",
            Icons.Rounded.Settings,
            link = "alles://settings",
        ) {
            actions.settings()
        }

    snapshot?.shortcuts?.forEach { tile ->
        val tileState = tile.state?.let { listOfNotNull(it.state, it.unit).joinToString(" ") }
        items +=
            PaletteItem(
                PaletteKind.Tile,
                tile.title,
                listOfNotNull(tile.subtitle, tileState).joinToString(" · ").ifEmpty {
                    "Run this tile"
                },
                iconFor(tile.icon),
                color = Alles.slot(tile.color).takeIf { tile.color != "surface" } ?: Alles.TextSoft,
                keywords = "run" + if (tile.pinned) " pinned quick" else "",
                badge = if (tile.id in state.pendingShortcutIds) "queued" else null,
            ) {
                actions.runTile(tile.id)
            }
    }

    val today = LocalDate.now().toString()
    snapshot
        ?.let { it.tasks + it.groceries.orEmpty() }
        ?.filter { it.id !in state.pendingTaskIds }
        ?.forEach { task ->
            val overdue = (task.due?.date?.take(10) ?: today) < today
            items +=
                PaletteItem(
                    PaletteKind.Task,
                    task.content,
                    listOfNotNull(
                            task.due?.string,
                            *task.labels.map { "@$it" }.toTypedArray(),
                            task.commentCount.takeIf { it > 0 }?.let { "$it comments" },
                        )
                        .joinToString(" · "),
                    Icons.Rounded.CheckBox,
                    color =
                        when (task.priority) {
                            4 -> Alles.Coral
                            3 -> Alles.Sun
                            2 -> Alles.Sky
                            else -> Alles.TextSoft
                        },
                    keywords = task.description,
                    link = "alles://tasks/${task.id}",
                    badge = if (overdue) "overdue" else null,
                ) {
                    actions.openTask(task.id)
                }
        }

    val format = DateFormat.getDateInstance(DateFormat.SHORT)
    conversations.take(30).forEach { chat ->
        items +=
            PaletteItem(
                PaletteKind.Chat,
                chat.title.ifBlank { "Untitled" },
                "Hermes · ${format.format(Date(chat.updatedAt))}",
                Icons.Rounded.ChatBubble,
                link = "alles://chat/${chat.id}",
            ) {
                actions.openChat(chat.id)
            }
    }

    val people = snapshot?.briefing?.people.orEmpty()
    if (user?.admin == true && recipients.isNotEmpty()) {
        recipients.forEach { recipient ->
            val known = people.firstOrNull { recipient.displayName.startsWith(it.name) }
            items +=
                PaletteItem(
                    PaletteKind.Person,
                    recipient.displayName,
                    when (known?.home) {
                        true -> "Home · Manage their app"
                        false -> "Away · Manage their app"
                        null -> "Manage their app"
                    },
                    avatar = recipient.avatar,
                    keywords = "${recipient.username} admin manage location notify",
                ) {
                    actions.manage(recipient.username)
                }
        }
    } else {
        people.forEach { person ->
            items +=
                PaletteItem(
                    PaletteKind.Person,
                    person.name,
                    if (person.home) "At home" else "Away",
                    avatar = person.avatar,
                ) {
                    actions.go(Tab.Today)
                }
        }
    }
    return items
}
