package dev.pschmitt.alles.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.pschmitt.alles.net.AllesApi
import dev.pschmitt.alles.net.ApiException
import dev.pschmitt.alles.net.DashboardItem
import dev.pschmitt.alles.net.DashboardItemKind
import dev.pschmitt.alles.net.DashboardSection
import dev.pschmitt.alles.net.HomeSection
import dev.pschmitt.alles.net.OverviewCard
import dev.pschmitt.alles.net.Profile
import dev.pschmitt.alles.net.ProfileUpdate
import dev.pschmitt.alles.net.Snapshot
import dev.pschmitt.alles.net.TodaySection
import dev.pschmitt.alles.net.dashboardItemOrder
import dev.pschmitt.alles.net.dashboardSections
import dev.pschmitt.alles.net.defaultOverviewCards
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal data class DashboardLayout(
    val sections: List<DashboardSection<TodaySection>>,
    val cards: List<DashboardSection<OverviewCard>>,
    val placedItems: List<DashboardItem>,
    val open: () -> Unit,
)

@Composable
internal fun dashboardLayout(
    snapshot: Snapshot?,
    labelFor: (TodaySection) -> String,
    api: AllesApi,
    online: Boolean,
    allowed: Boolean = true,
    onChanged: () -> Unit,
): DashboardLayout {
    val username = snapshot?.user?.username
    val scope = rememberCoroutineScope()
    var opened by remember(username, allowed) { mutableStateOf<DashboardDraft?>(null) }
    var saved by remember(username) { mutableStateOf<Profile?>(null) }
    var saving by remember(username) { mutableStateOf(false) }
    var error by remember(username) { mutableStateOf<String?>(null) }
    var stale by remember(username) { mutableStateOf(false) }
    val current = saved?.takeIf { it.version > (snapshot?.profileVersion ?: 0) }
    val sections = current?.mergedDashboard ?: snapshot?.dashboardSections().orEmpty()
    val cards = current?.overviewCards ?: snapshot?.overviewCards ?: defaultOverviewCards()
    val placed = current?.dashboardItems ?: snapshot?.dashboardItems.orEmpty()
    val draft = opened
    if (snapshot != null && draft != null && allowed) {
        DashboardEditor(
            draft = draft,
            itemTitle = { item ->
                when (item.kind) {
                    DashboardItemKind.Bookmark ->
                        snapshot.bookmarks.find { it.id == item.id }?.title
                    DashboardItemKind.Shortcut ->
                        snapshot.shortcuts.find { it.id == item.id }?.title
                }
            },
            labelFor = labelFor,
            canSave = online && !stale,
            saving = saving,
            error = error,
            onDismiss = { opened = null },
            onSave = { next ->
                if (!saving) {
                    saving = true
                    error = null
                    scope.launch {
                        try {
                            saved = api.saveProfile(snapshot.user.username, next)
                            opened = null
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            stale = e is ApiException && e.code == 409
                            error =
                                if (stale)
                                    "The profile changed. Reopen Edit dashboard to try again."
                                else e.message ?: "Couldn't save the dashboard."
                        } finally {
                            saving = false
                            onChanged()
                        }
                    }
                }
            },
        )
    }
    return DashboardLayout(sections, cards, placed) {
        if (snapshot != null && online && allowed) {
            stale = false
            error = null
            opened =
                DashboardDraft(
                    current?.version ?: snapshot.profileVersion,
                    sections,
                    cards,
                    snapshot.dashboardItemOrder(placed),
                )
        }
    }
}

private data class DashboardDraft(
    val version: Long,
    val sections: List<DashboardSection<TodaySection>>,
    val cards: List<DashboardSection<OverviewCard>>,
    val items: List<DashboardItem>,
)

@Composable
private fun DashboardEditor(
    draft: DashboardDraft,
    itemTitle: (DashboardItem) -> String?,
    labelFor: (TodaySection) -> String,
    canSave: Boolean,
    saving: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (ProfileUpdate) -> Unit,
) {
    var sections by remember { mutableStateOf(draft.sections) }
    var cards by remember { mutableStateOf(draft.cards) }
    var items by remember { mutableStateOf(draft.items) }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Edit dashboard") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Choose what appears on Home and in what order.")
                DashboardRows("Sections", sections, labelFor, saving, rename = true) {
                    sections = it
                }
                DashboardRows("Overview cards", cards, OverviewCard::label, saving) {
                    cards = it
                }
                if (items.any { itemTitle(it) != null }) {
                    Text(
                        "Tile groups",
                        modifier = Modifier.padding(top = 16.dp),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    DashboardItemRows(
                        items,
                        sections,
                        labelFor,
                        itemTitle,
                        saving,
                    ) {
                        items = it
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        ProfileUpdate(
                            draft.version,
                            mergedDashboard = sections,
                            overviewCards = cards,
                            dashboardItems = items.takeIf { it != draft.items },
                        )
                    )
                },
                enabled = canSave && !saving,
            ) {
                Text(if (saving) "Saving…" else "Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text("Cancel") } },
    )
}

@Composable
private fun <S> DashboardRows(
    heading: String,
    entries: List<DashboardSection<S>>,
    labelFor: (S) -> String,
    saving: Boolean,
    rename: Boolean = false,
    onChange: (List<DashboardSection<S>>) -> Unit,
) {
    Text(
        heading,
        modifier = Modifier.padding(top = 16.dp),
        style = MaterialTheme.typography.titleSmall,
    )
    entries.forEachIndexed { index, entry ->
        key(entry.section) {
            val label = labelFor(entry.section)
            fun replace(value: DashboardSection<S>) {
                onChange(entries.toMutableList().apply { this[index] = value })
            }
            fun move(delta: Int) {
                onChange(entries.toMutableList().apply { add(index + delta, removeAt(index)) })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier =
                        Modifier.weight(1f)
                            .toggleable(
                                value = entry.visible,
                                enabled = !saving,
                                role = Role.Checkbox,
                                onValueChange = { replace(entry.copy(visible = it)) },
                            ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = entry.visible, onCheckedChange = null)
                    Text(label)
                }
                IconButton(onClick = { move(-1) }, enabled = !saving && index > 0) {
                    Icon(Icons.Rounded.KeyboardArrowUp, "Move $label up")
                }
                IconButton(onClick = { move(1) }, enabled = !saving && index < entries.lastIndex) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "Move $label down")
                }
            }
            if (rename) {
                OutlinedTextField(
                    value = entry.title.orEmpty(),
                    onValueChange = { replace(entry.copy(title = it)) },
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    enabled = !saving,
                    singleLine = true,
                    label = { Text("Custom title for $label") },
                )
            }
        }
    }
}

@Composable
private fun DashboardItemRows(
    items: List<DashboardItem>,
    sections: List<DashboardSection<TodaySection>>,
    labelFor: (TodaySection) -> String,
    itemTitle: (DashboardItem) -> String?,
    saving: Boolean,
    onChange: (List<DashboardItem>) -> Unit,
) {
    fun groupTitle(group: HomeSection): String {
        val section =
            when (group) {
                HomeSection.Bookmarks -> TodaySection.Bookmarks
                HomeSection.Shortcuts -> TodaySection.Shortcuts
            }
        return sections.find { it.section == section }?.title?.trim()?.ifEmpty { null }
            ?: labelFor(section)
    }

    for (group in HomeSection.entries) {
        val other = HomeSection.entries.first { it != group }
        Text(groupTitle(group), modifier = Modifier.padding(top = 12.dp))
        val groupItems =
            items.withIndex().filter {
                it.value.group == group && itemTitle(it.value) != null
            }
        groupItems.forEachIndexed { index, (position, item) ->
            key(item.kind, item.id) {
                val name = itemTitle(item).orEmpty()
                fun move(delta: Int) {
                    val target = groupItems[index + delta].index
                    onChange(
                        items.toMutableList().apply {
                            this[position] = this[target]
                            this[target] = item
                        }
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, modifier = Modifier.weight(1f))
                    IconButton(onClick = { move(-1) }, enabled = !saving && index > 0) {
                        Icon(Icons.Rounded.KeyboardArrowUp, "Move $name up")
                    }
                    IconButton(
                        onClick = { move(1) },
                        enabled = !saving && index < groupItems.lastIndex,
                    ) {
                        Icon(Icons.Rounded.KeyboardArrowDown, "Move $name down")
                    }
                }
                TextButton(
                    onClick = {
                        onChange(
                            items.toMutableList().apply {
                                removeAt(position)
                                add(item.copy(group = other))
                            }
                        )
                    },
                    enabled = !saving,
                ) {
                    Text("Move to ${groupTitle(other)}")
                }
            }
        }
    }
}
