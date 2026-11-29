package dev.pschmitt.alles.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.pschmitt.alles.ui.theme.Alles

// The command palette and the long-press menus, as in the web app (web/app.js:
// "Command palette" and "Context menus"). Keep kinds, wording and order in step.

/** An entry of a long-press menu; `null` entries are skipped, [Divider] separates. */
data class MenuEntry(
    val label: String,
    val icon: ImageVector,
    val danger: Boolean = false,
    val checked: Boolean? = null,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

val Divider = MenuEntry("-", Icons.Rounded.Check) {}

/** A long-press menu: a title, then entries. */
@Composable
fun ItemMenu(expanded: Boolean, onDismiss: () -> Unit, title: String?, entries: List<MenuEntry?>) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(18.dp),
        containerColor = Alles.SurfaceHigh,
    ) {
        title?.let {
            Text(
                it,
                color = Alles.Muted,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).width(220.dp),
            )
        }
        entries.filterNotNull().forEach { entry ->
            if (entry === Divider) {
                HorizontalDivider(
                    color = Alles.Outline,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            } else {
                val tint =
                    when {
                        entry.danger -> Alles.Coral
                        entry.checked == true -> Alles.Lime
                        else -> Alles.Muted
                    }
                DropdownMenuItem(
                    enabled = entry.enabled,
                    leadingIcon = {
                        Icon(
                            if (entry.checked == true) Icons.Rounded.Check else entry.icon,
                            null,
                            tint = tint,
                        )
                    },
                    text = {
                        Text(entry.label, color = if (entry.danger) Alles.Coral else Alles.Text)
                    },
                    onClick = {
                        onDismiss()
                        entry.onClick()
                    },
                )
            }
        }
    }
}

/** What a palette row is; decides its group, colour and badge. */
enum class PaletteKind(val label: String, val plural: String, val color: Color, val cap: Int) {
    Action("Action", "Actions", Alles.Lime, 6),
    Page("Page", "Go to", Alles.Sky, 7),
    Tile("Tile", "Home", Alles.Sun, 6),
    Task("Task", "Tasks", Alles.Coral, 6),
    Chat("Chat", "Chats", Alles.Sky, 4),
    Person("Person", "People", Alles.TextSoft, 5),
    Media("TV", "TV", Alles.Coral, 6),
}

data class PaletteItem(
    val kind: PaletteKind,
    val title: String,
    val subtitle: String = "",
    val icon: ImageVector? = null,
    val color: Color? = null,
    val avatar: String? = null,
    /** A poster or still, shown as the row's picture (library results). */
    val art: String? = null,
    val keywords: String = "",
    val badge: String? = null,
    /** Shown whatever the query (the typed "Add …" and "Ask …" actions). */
    val always: Boolean = false,
    val link: String? = null,
    val onRun: () -> Unit,
)

private data class Group(val kind: PaletteKind, val rows: List<PaletteItem>, val more: Int)

/**
 * The palette: one search over pages, actions, tiles, tasks, chats and people. [items] builds the
 * list for a query (so typed actions can include it).
 */
@Composable
fun CommandPalette(
    items: (String) -> List<PaletteItem>,
    onDismiss: () -> Unit,
    onQuery: (String) -> Unit = {},
    searchDescription: String = "Search everything",
) {
    var query by remember { mutableStateOf("") }
    LaunchedEffect(query) { onQuery(query) }
    var scope by remember { mutableStateOf<PaletteKind?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val words = query.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val matches =
        items(query).mapNotNull { item ->
            if (item.always) return@mapNotNull item to 1000
            val title = item.title.lowercase()
            val hay =
                "$title ${item.subtitle.lowercase()} ${item.keywords.lowercase()} ${item.kind.label.lowercase()}"
            if (!words.all { it in hay }) return@mapNotNull null
            item to
                words.sumOf { word ->
                    when {
                        title.startsWith(word) -> 30
                        title.contains(" $word") -> 20
                        title.contains(word) -> 10
                        else -> 0
                    }.toInt()
                }
        }
    val counts = matches.groupingBy { it.first.kind }.eachCount()
    val order =
        if (words.isEmpty())
            listOf(
                PaletteKind.Tile,
                PaletteKind.Task,
                PaletteKind.Page,
                PaletteKind.Chat,
                PaletteKind.Person,
                PaletteKind.Action,
            )
        else
            listOf(
                PaletteKind.Media,
                PaletteKind.Action,
                PaletteKind.Tile,
                PaletteKind.Task,
                PaletteKind.Chat,
                PaletteKind.Person,
                PaletteKind.Page,
            )
    val groups = order.mapNotNull { kind ->
        if (scope != null && scope != kind) return@mapNotNull null
        val rows =
            matches
                .filter { it.first.kind == kind }
                .let { list ->
                    if (words.isEmpty()) list else list.sortedByDescending { it.second }
                }
        val cap = if (scope != null) 200 else if (words.isEmpty()) minOf(kind.cap, 5) else kind.cap
        if (rows.isEmpty()) null
        else Group(kind, rows.take(cap).map { it.first }, rows.size - minOf(rows.size, cap))
    }
    val first = groups.firstOrNull()?.rows?.firstOrNull()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier.fillMaxSize()
                .statusBarsPadding()
                .imePadding()
                .pointerInput(Unit) { detectTapGestures { onDismiss() } }
                .padding(10.dp)
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .heightIn(max = 640.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Alles.Surface)
                    .border(BorderStroke(1.dp, Alles.Outline), RoundedCornerShape(26.dp))
                    // Taps on the card must not close the palette.
                    .pointerInput(Unit) { detectTapGestures {} }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Icon(Icons.Rounded.Search, null, tint = Alles.Lime)
                    Spacer(Modifier.width(12.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text("Search", color = Alles.Muted)
                        }
                        BasicTextField(
                            query,
                            { query = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Alles.Text),
                            cursorBrush = SolidColor(Alles.Lime),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions =
                                KeyboardActions(
                                    onGo = {
                                        first?.let {
                                            onDismiss()
                                            it.onRun()
                                        }
                                    }
                                ),
                            modifier =
                                Modifier.fillMaxWidth().focusRequester(focus).semantics {
                                    contentDescription = searchDescription
                                },
                        )
                    }
                }
                HorizontalDivider(color = Alles.Outline)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier =
                        Modifier.horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    ScopeChip("All", counts.values.sum(), Alles.Text, scope == null) {
                        scope = null
                    }
                    PaletteKind.entries.forEach { kind ->
                        ScopeChip(kind.plural, counts[kind] ?: 0, kind.color, scope == kind) {
                            scope = if (scope == kind) null else kind
                        }
                    }
                }
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 10.dp),
                    modifier = Modifier.weight(1f, fill = false),
                ) {
                    if (groups.isEmpty()) {
                        item {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.fillMaxWidth().padding(28.dp),
                            ) {
                                Text(
                                    "Nothing matches “${query.trim()}”",
                                    color = Alles.Text,
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text("Try fewer or shorter words.", color = Alles.Muted)
                            }
                        }
                    }
                    groups.forEach { group ->
                        item(key = "g-${group.kind}") {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .padding(
                                            start = 18.dp,
                                            end = 18.dp,
                                            top = 12.dp,
                                            bottom = 4.dp,
                                        ),
                            ) {
                                Box(
                                    Modifier.size(7.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(group.kind.color)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    group.kind.plural,
                                    color = Alles.Muted,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                if (group.more > 0) {
                                    Text(
                                        "+${group.more} more",
                                        color = Alles.Lime,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier =
                                            Modifier.clip(RoundedCornerShape(8.dp))
                                                .pressable(
                                                    onClick = { scope = group.kind },
                                                    label = "Show all",
                                                ),
                                    )
                                }
                            }
                        }
                        items(group.rows, key = { "${group.kind}-${it.title}-${it.subtitle}" }) {
                            item ->
                            PaletteRow(item, words, item === first) {
                                onDismiss()
                                item.onRun()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScopeChip(
    label: String,
    count: Int,
    color: Color,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val background by
        animateColorAsState(
            if (selected) color.copy(alpha = 0.16f) else Color.Transparent,
            label = "scope",
        )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier.clip(RoundedCornerShape(16.dp))
                .border(
                    BorderStroke(1.dp, if (selected) color.copy(alpha = 0.6f) else Alles.Outline),
                    RoundedCornerShape(16.dp),
                )
                .background(background)
                .pressable(onClick = onClick, label = label)
                .padding(horizontal = 11.dp, vertical = 6.dp),
    ) {
        Text(
            label,
            color = if (count == 0) Alles.Faint else if (selected) Alles.Text else Alles.TextSoft,
            style = MaterialTheme.typography.labelMedium,
        )
        Spacer(Modifier.width(5.dp))
        Text("$count", color = Alles.Muted, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun PaletteRow(
    item: PaletteItem,
    words: List<String>,
    highlighted: Boolean,
    onClick: () -> Unit,
) {
    val accent = item.color ?: item.kind.color
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier.fillMaxWidth()
                .padding(horizontal = 8.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (highlighted) Alles.SurfaceHigh else Color.Transparent)
                .pressable(onClick = onClick, label = item.title)
                .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        if (item.kind == PaletteKind.Person) {
            Avatar(item.title, item.avatar, 36.dp)
        } else if (item.art != null) {
            Artwork(
                item.art,
                Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)),
                item.title,
            )
        } else {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.size(36.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(accent.copy(alpha = 0.16f)),
            ) {
                item.icon?.let { Icon(it, null, tint = accent, modifier = Modifier.size(19.dp)) }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                marked(item.title, words),
                color = Alles.Text,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.subtitle.isNotEmpty()) {
                Text(
                    marked(item.subtitle, words),
                    color = Alles.Muted,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        val badgeColor = if (item.badge == "overdue") Alles.Coral else accent
        Text(
            item.badge ?: item.kind.label,
            color = badgeColor,
            style = MaterialTheme.typography.labelMedium,
            modifier =
                Modifier.clip(RoundedCornerShape(7.dp))
                    .background(badgeColor.copy(alpha = 0.14f))
                    .padding(horizontal = 7.dp, vertical = 3.dp),
        )
    }
}

private fun marked(text: String, words: List<String>): AnnotatedString = buildAnnotatedString {
    append(text)
    val lower = text.lowercase()
    words.forEach { word ->
        var at = lower.indexOf(word)
        while (at >= 0) {
            addStyle(
                SpanStyle(background = Alles.Sun.copy(alpha = 0.32f), fontWeight = FontWeight.Bold),
                at,
                at + word.length,
            )
            at = lower.indexOf(word, at + word.length)
        }
    }
}
