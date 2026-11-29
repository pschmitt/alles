package dev.pschmitt.alles.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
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
import dev.pschmitt.alles.ui.theme.Alles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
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
    val scroll = rememberScrollState()
    var viewport by remember { mutableStateOf(0f..0f) }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Edit dashboard") },
        text = {
            Column(
                Modifier.onGloballyPositioned {
                        val top = it.positionInRoot().y
                        viewport = top..(top + it.size.height)
                    }
                    .verticalScroll(scroll)
            ) {
                Text("Choose what appears on Home and in what order.")
                DashboardRows(
                    "Sections",
                    sections,
                    labelFor,
                    saving,
                    scroll,
                    viewport,
                    rename = true,
                ) {
                    sections = it
                }
                DashboardRows(
                    "Overview cards",
                    cards,
                    OverviewCard::label,
                    saving,
                    scroll,
                    viewport,
                ) {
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
                        scroll,
                        viewport,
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
    scroll: ScrollState,
    viewport: ClosedFloatingPointRange<Float>,
    rename: Boolean = false,
    onChange: (List<DashboardSection<S>>) -> Unit,
) {
    Text(
        heading,
        modifier = Modifier.padding(top = 16.dp),
        style = MaterialTheme.typography.titleSmall,
    )
    val drag = rememberDashboardDrag(entries.size, scroll, viewport)
    entries.forEachIndexed { index, entry ->
        key(entry.section) {
            val label = labelFor(entry.section)
            fun replace(value: DashboardSection<S>) {
                onChange(entries.toMutableList().apply { this[index] = value })
            }
            fun move(to: Int) {
                onChange(entries.toMutableList().apply { add(to, removeAt(index)) })
            }
            DashboardDragRow(index, drag) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DashboardGrip(
                        label,
                        index,
                        drag,
                        enabled = !saving && entries.size > 1,
                        onMove = ::move,
                    )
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
                    IconButton(onClick = { move(index - 1) }, enabled = !saving && index > 0) {
                        Icon(Icons.Rounded.KeyboardArrowUp, "Move $label up")
                    }
                    IconButton(
                        onClick = { move(index + 1) },
                        enabled = !saving && index < entries.lastIndex,
                    ) {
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
}

@Composable
private fun DashboardItemRows(
    items: List<DashboardItem>,
    sections: List<DashboardSection<TodaySection>>,
    labelFor: (TodaySection) -> String,
    itemTitle: (DashboardItem) -> String?,
    saving: Boolean,
    scroll: ScrollState,
    viewport: ClosedFloatingPointRange<Float>,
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
        val drag = rememberDashboardDrag(groupItems.size, scroll, viewport)
        groupItems.forEachIndexed { index, (position, item) ->
            key(item.kind, item.id) {
                val name = itemTitle(item).orEmpty()
                fun move(to: Int) {
                    val reordered =
                        groupItems
                            .map { it.value }
                            .toMutableList()
                            .apply {
                                add(to, removeAt(index))
                            }
                    onChange(
                        items.toMutableList().apply {
                            groupItems.forEachIndexed { order, original ->
                                this[original.index] = reordered[order]
                            }
                        }
                    )
                }
                DashboardDragRow(index, drag) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        DashboardGrip(
                            name,
                            index,
                            drag,
                            enabled = !saving && groupItems.size > 1,
                            onMove = ::move,
                        )
                        Text(name, modifier = Modifier.weight(1f))
                        IconButton(onClick = { move(index - 1) }, enabled = !saving && index > 0) {
                            Icon(Icons.Rounded.KeyboardArrowUp, "Move $name up")
                        }
                        IconButton(
                            onClick = { move(index + 1) },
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
}

private class DashboardDrag {
    val bounds = mutableStateMapOf<Int, ClosedFloatingPointRange<Float>>()
    var index by mutableStateOf<Int?>(null)
    var y by mutableStateOf(0f)

    fun target(size: Int): Int =
        (0 until size).count { peer ->
            peer != index && bounds[peer]?.let { y > (it.start + it.endInclusive) / 2 } == true
        }

    fun start(index: Int) {
        val row = bounds[index] ?: return
        y = (row.start + row.endInclusive) / 2
        this.index = index
    }
}

@Composable
private fun rememberDashboardDrag(
    size: Int,
    scroll: ScrollState,
    viewport: ClosedFloatingPointRange<Float>,
): DashboardDrag {
    val drag = remember(size) { DashboardDrag() }
    val view by rememberUpdatedState(viewport)
    val edge = with(LocalDensity.current) { 40.dp.toPx() }
    LaunchedEffect(drag.index) {
        while (drag.index != null) {
            val top = view.start + edge
            val bottom = view.endInclusive - edge
            val delta =
                when {
                    drag.y < top -> ((drag.y - top) / 3).coerceAtLeast(-14f)
                    drag.y > bottom -> ((drag.y - bottom) / 3).coerceAtMost(14f)
                    else -> 0f
                }
            if (delta != 0f) scroll.scrollBy(delta)
            delay(16)
        }
    }
    return drag
}

@Composable
private fun DashboardDragRow(
    index: Int,
    drag: DashboardDrag,
    content: @Composable () -> Unit,
) {
    val active = drag.index
    val lifted = active == index
    val scale by animateFloatAsState(if (lifted) 1.025f else 1f, label = "Dashboard row lift")
    val target = active?.let { drag.target(drag.bounds.size) }
    val color = Alles.Lime
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier.fillMaxWidth()
            .zIndex(if (lifted) 1f else 0f)
            .onGloballyPositioned {
                val y = it.positionInRoot().y
                val bounds = y..(y + it.size.height)
                if (drag.bounds[index] != bounds) drag.bounds[index] = bounds
            }
            .drawBehind {
                if (target != null && active != null && target != active && index == target) {
                    val y = if (target < active) 1.dp.toPx() else size.height - 1.dp.toPx()
                    drawLine(color, Offset(0f, y), Offset(size.width, y), strokeWidth = 2.dp.toPx())
                }
            }
    ) {
        Column(
            Modifier.fillMaxWidth()
                .graphicsLayer {
                    val row = drag.bounds[index]
                    translationY =
                        if (lifted && row != null) {
                            drag.y - (row.start + row.endInclusive) / 2
                        } else 0f
                    scaleX = scale
                    scaleY = scale
                    this.shape = shape
                    shadowElevation = if (lifted) 16.dp.toPx() else 0f
                }
                .then(if (lifted) Modifier.background(Alles.Surface, shape) else Modifier)
        ) {
            content()
        }
    }
}

@Composable
private fun DashboardGrip(
    label: String,
    index: Int,
    drag: DashboardDrag,
    enabled: Boolean,
    onMove: (Int) -> Unit,
) {
    val move by rememberUpdatedState(onMove)
    val haptics = LocalHapticFeedback.current
    val gesture =
        if (enabled) {
            Modifier.pointerInput(index, drag) {
                detectDragGestures(
                    onDragStart = {
                        drag.start(index)
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    },
                    onDragCancel = { drag.index = null },
                    onDragEnd = {
                        val destination = drag.target(drag.bounds.size)
                        drag.index = null
                        if (destination != index) move(destination)
                    },
                    onDrag = { change, distance ->
                        change.consume()
                        drag.y += distance.y
                    },
                )
            }
        } else Modifier
    Box(
        Modifier.size(width = 28.dp, height = 48.dp).then(gesture),
        contentAlignment = Alignment.Center,
    ) {
        if (enabled) Icon(Icons.Rounded.DragHandle, "Drag $label to reorder", tint = Alles.Muted)
    }
}
