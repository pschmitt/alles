package dev.pschmitt.alles.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.pschmitt.alles.net.AllesApi
import dev.pschmitt.alles.net.ApiException
import dev.pschmitt.alles.net.DashboardItem
import dev.pschmitt.alles.net.DashboardItemKind
import dev.pschmitt.alles.net.DashboardSection
import dev.pschmitt.alles.net.HomeCardKind
import dev.pschmitt.alles.net.HomeLayoutCard
import dev.pschmitt.alles.net.HomeLayoutSection
import dev.pschmitt.alles.net.HomeSection
import dev.pschmitt.alles.net.HomeSectionKind
import dev.pschmitt.alles.net.OverviewCard
import dev.pschmitt.alles.net.Profile
import dev.pschmitt.alles.net.ProfileUpdate
import dev.pschmitt.alles.net.Snapshot
import dev.pschmitt.alles.net.TodaySection
import dev.pschmitt.alles.net.dashboardItemOrder
import dev.pschmitt.alles.net.dashboardSections
import dev.pschmitt.alles.net.defaultOverviewCards
import dev.pschmitt.alles.ui.theme.Alles
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal data class DashboardLayout(
    val sections: List<DashboardSection<TodaySection>>,
    val cards: List<DashboardSection<OverviewCard>>,
    val placedItems: List<DashboardItem>,
    val custom: List<HomeLayoutSection>?,
    val open: () -> Unit,
    val editor: (@Composable () -> Unit)?,
)

@Composable
internal fun dashboardLayout(
    snapshot: Snapshot?,
    api: AllesApi,
    online: Boolean,
    allowed: Boolean,
    onClosed: () -> Unit,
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
    val sections = snapshot?.dashboardSections().orEmpty()
    val cards = snapshot?.overviewCards ?: defaultOverviewCards()
    val placed = snapshot?.dashboardItems.orEmpty()
    val custom = current?.homeLayout ?: snapshot?.homeLayout
    val draft = opened
    val editor: (@Composable () -> Unit)? =
        if (snapshot == null || draft == null || !allowed) null
        else {
            {
                InlineDashboardEditor(
                    date = snapshot.briefing.dateLabel,
                    draft = draft.layout,
                    inventory = snapshot.homeInventory(),
                    itemTitle = snapshot::homeCardTitle,
                    enabled = online && !stale,
                    saving = saving,
                    error = error,
                    onClose = {
                        if (!saving) {
                            opened = null
                            onClosed()
                        }
                    },
                    onSave = { next ->
                        if (!saving && online && !stale) {
                            saving = true
                            error = null
                            scope.launch {
                                try {
                                    saved =
                                        api.saveProfile(
                                            snapshot.user.username,
                                            ProfileUpdate(draft.version, homeLayout = next),
                                        )
                                    opened = null
                                    onClosed()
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
        }
    return DashboardLayout(
        sections = sections,
        cards = cards,
        placedItems = placed,
        custom = custom,
        open = {
            if (snapshot != null && online && allowed) {
                stale = false
                error = null
                opened =
                    DashboardDraft(
                        current?.version ?: snapshot.profileVersion,
                        custom ?: snapshot.legacyHomeLayout(sections, cards, placed),
                    )
            }
        },
        editor = editor,
    )
}

private data class DashboardDraft(val version: Long, val layout: List<HomeLayoutSection>)

private fun Snapshot.legacyHomeLayout(
    sections: List<DashboardSection<TodaySection>>,
    overview: List<DashboardSection<OverviewCard>>,
    items: List<DashboardItem>,
): List<HomeLayoutSection> {
    val ordered = dashboardItemOrder(items)
    return sections.map { (section, visible, title) ->
        val kind =
            when (section) {
                TodaySection.Briefing -> HomeSectionKind.Briefing
                TodaySection.NextUp -> HomeSectionKind.NextUp
                TodaySection.QuickActions -> HomeSectionKind.QuickActions
                TodaySection.AroundTheHouse -> HomeSectionKind.AroundTheHouse
                else -> HomeSectionKind.Cards
            }
        val group =
            when (section) {
                TodaySection.Bookmarks -> HomeSection.Bookmarks
                TodaySection.Shortcuts -> HomeSection.Shortcuts
                else -> null
            }
        val cards =
            if (section == TodaySection.Overview)
                overview.map {
                    HomeLayoutCard(HomeCardKind.Overview, it.section.id, it.visible)
                }
            else ordered.filter { it.group == group }.map { it.toLayoutCard() }
        HomeLayoutSection(section.id, kind, title.orEmpty(), visible, cards)
    }
}

internal val TodaySection.id: String
    get() =
        when (this) {
            TodaySection.Briefing -> "briefing"
            TodaySection.NextUp -> "nextUp"
            TodaySection.Overview -> "overview"
            TodaySection.QuickActions -> "quickActions"
            TodaySection.AroundTheHouse -> "aroundTheHouse"
            TodaySection.Bookmarks -> "bookmarks"
            TodaySection.Shortcuts -> "shortcuts"
        }

internal val HomeLayoutSection.defaultTitle: String?
    get() = TodaySection.entries.find { it.id == id }?.label()

internal fun DashboardItem.toLayoutCard(): HomeLayoutCard =
    HomeLayoutCard(
        if (kind == DashboardItemKind.Bookmark) HomeCardKind.Bookmark else HomeCardKind.Shortcut,
        id,
    )

private fun Snapshot.homeInventory(): List<HomeLayoutCard> =
    OverviewCard.entries.map { HomeLayoutCard(HomeCardKind.Overview, it.id) } +
        bookmarks.map { HomeLayoutCard(HomeCardKind.Bookmark, it.id) } +
        shortcuts.map { HomeLayoutCard(HomeCardKind.Shortcut, it.id) }

private fun Snapshot.homeCardTitle(card: HomeLayoutCard): String? =
    when (card.kind) {
        HomeCardKind.Bookmark -> bookmarks.find { it.id == card.id }?.title
        HomeCardKind.Shortcut -> shortcuts.find { it.id == card.id }?.title
        HomeCardKind.Overview -> OverviewCard.entries.find { it.id == card.id }?.label
    }

private data class CardPosition(val section: Int, val index: Int, val end: Boolean = false)

@Composable
private fun InlineDashboardEditor(
    date: String,
    draft: List<HomeLayoutSection>,
    inventory: List<HomeLayoutCard>,
    itemTitle: (HomeLayoutCard) -> String?,
    enabled: Boolean,
    saving: Boolean,
    error: String?,
    onClose: () -> Unit,
    onSave: (List<HomeLayoutSection>) -> Unit,
) {
    var sections by remember { mutableStateOf(draft) }
    val scroll = rememberScrollState()
    var viewport by remember { mutableStateOf(0f..0f) }
    val positions = sections.flatMapIndexed { section, entry ->
        entry.cards.indices.map { CardPosition(section, it) } +
            CardPosition(section, entry.cards.size, end = true)
    }
    val sectionDrag = rememberDashboardDrag(sections.size, scroll, viewport)
    val cardDrag = rememberDashboardDrag(positions.size, scroll, viewport)
    val placed = sections.flatMap { it.cards }.mapTo(mutableSetOf()) { it.kind to it.id }
    val available = inventory.filterNot { (it.kind to it.id) in placed }
    fun replace(index: Int, updated: HomeLayoutSection) {
        sections = sections.toMutableList().apply { this[index] = updated }
    }
    fun moveCard(source: CardPosition, target: CardPosition) {
        if (source == target) return
        sections =
            sections.toMutableList().apply {
                val from = this[source.section]
                val cards = from.cards.toMutableList()
                val card = cards.removeAt(source.index)
                this[source.section] = from.copy(cards = cards)
                val to = this[target.section]
                val index =
                    target.index -
                        if (source.section == target.section && source.index < target.index) 1
                        else 0
                this[target.section] =
                    to.copy(cards = to.cards.toMutableList().apply { add(index, card) })
            }
    }
    val shape = RoundedCornerShape(24.dp)
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp)) {
        Text(date, color = Alles.Muted, modifier = Modifier.padding(top = 8.dp))
        Text("Edit dashboard", style = MaterialTheme.typography.headlineSmall)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(
                onClick = {
                    sections +=
                        HomeLayoutSection(
                            "section-${UUID.randomUUID()}",
                            HomeSectionKind.Cards,
                            "",
                            true,
                            emptyList(),
                        )
                },
                enabled = !saving,
            ) {
                Icon(Icons.Rounded.Add, null)
                Text("Add section")
            }
            TextButton(onClick = onClose, enabled = !saving) { Text("Cancel") }
            TextButton(onClick = { onSave(sections) }, enabled = enabled && !saving) {
                Text(if (saving) "Saving…" else "Save layout")
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Column(
            Modifier.weight(1f)
                .onGloballyPositioned {
                    val y = it.positionInRoot().y
                    viewport = y..(y + it.size.height)
                }
                .verticalScroll(scroll)
                .padding(bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            sections.forEachIndexed { index, section ->
                key(section.id) {
                    val name = section.title.ifBlank { section.defaultTitle ?: "New section" }
                    fun moveSection(to: Int) {
                        sections = sections.toMutableList().apply { add(to, removeAt(index)) }
                    }
                    val cardSource = cardDrag.index?.let { positions.getOrNull(it)?.section }
                    DashboardDragRow(index, sectionDrag, raised = cardSource == index) {
                        Column(
                            Modifier.fillMaxWidth()
                                .border(1.dp, Alles.Outline, shape)
                                .background(Alles.Surface, shape)
                                .padding(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                DashboardGrip(
                                    name,
                                    index,
                                    sectionDrag,
                                    !saving && sections.size > 1,
                                    onMove = ::moveSection,
                                )
                                Text(
                                    name,
                                    Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                MoveButtons(name, index, sections.size, saving, ::moveSection)
                                VisibilityCheck("Show section", section.visible, !saving) {
                                    replace(index, section.copy(visible = it))
                                }
                                if (
                                    section.defaultTitle == null &&
                                        section.kind == HomeSectionKind.Cards
                                ) {
                                    IconButton(
                                        onClick = {
                                            sections =
                                                sections.toMutableList().apply { removeAt(index) }
                                        },
                                        enabled = !saving,
                                    ) {
                                        Icon(Icons.Rounded.Delete, "Remove $name")
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = section.title,
                                onValueChange = { replace(index, section.copy(title = it)) },
                                label = { Text("Section title") },
                                placeholder = { section.defaultTitle?.let { Text(it) } },
                                enabled = !saving,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            section.cards.forEachIndexed { ordinal, card ->
                                key(card.kind, card.id) {
                                    val position = CardPosition(index, ordinal)
                                    val dragIndex = positions.indexOf(position)
                                    val label = itemTitle(card) ?: "Unavailable card"
                                    DashboardDragRow(dragIndex, cardDrag, betweenSections = true) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            DashboardGrip(
                                                label,
                                                dragIndex,
                                                cardDrag,
                                                !saving && positions.size > 2,
                                                betweenSections = true,
                                            ) {
                                                moveCard(position, positions[it])
                                            }
                                            Text(label, Modifier.weight(1f))
                                            MoveButtons(
                                                label,
                                                ordinal,
                                                section.cards.size,
                                                saving,
                                            ) { target ->
                                                moveCard(
                                                    position,
                                                    CardPosition(
                                                        index,
                                                        target + if (target > ordinal) 1 else 0,
                                                    ),
                                                )
                                            }
                                            VisibilityCheck("Show $label", card.visible, !saving) {
                                                visible ->
                                                replace(
                                                    index,
                                                    section.copy(
                                                        cards =
                                                            section.cards.toMutableList().apply {
                                                                this[ordinal] =
                                                                    card.copy(visible = visible)
                                                            }
                                                    ),
                                                )
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            if (sections.size > 1) {
                                                LayoutPicker(
                                                    label = "Move to section",
                                                    entries =
                                                        sections.withIndex().filterNot {
                                                            it.index == index
                                                        },
                                                    title = {
                                                        it.value.title.ifBlank {
                                                            it.value.defaultTitle ?: "New section"
                                                        }
                                                    },
                                                    enabled = !saving,
                                                ) { target ->
                                                    moveCard(
                                                        position,
                                                        CardPosition(
                                                            target.index,
                                                            target.value.cards.size,
                                                            true,
                                                        ),
                                                    )
                                                }
                                            }
                                            TextButton(
                                                onClick = {
                                                    replace(
                                                        index,
                                                        section.copy(
                                                            cards =
                                                                section.cards
                                                                    .toMutableList()
                                                                    .apply { removeAt(ordinal) }
                                                        ),
                                                    )
                                                },
                                                enabled = !saving,
                                            ) {
                                                Text("Unplace")
                                            }
                                        }
                                    }
                                }
                            }
                            val end =
                                positions.indexOf(CardPosition(index, section.cards.size, true))
                            DashboardDragRow(
                                end,
                                cardDrag,
                                isDropSlot = true,
                                betweenSections = true,
                            ) {
                                Column(Modifier.fillMaxWidth().heightIn(min = 24.dp)) {
                                    if (section.cards.isEmpty())
                                        Text("Drop cards here", color = Alles.Muted)
                                    if (available.isNotEmpty()) {
                                        LayoutPicker(
                                            "Add card",
                                            available,
                                            { itemTitle(it).orEmpty() },
                                            !saving,
                                        ) {
                                            replace(index, section.copy(cards = section.cards + it))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MoveButtons(
    name: String,
    index: Int,
    count: Int,
    saving: Boolean,
    move: (Int) -> Unit,
) {
    IconButton(onClick = { move(index - 1) }, enabled = !saving && index > 0) {
        Icon(Icons.Rounded.KeyboardArrowUp, "Move $name up")
    }
    IconButton(onClick = { move(index + 1) }, enabled = !saving && index < count - 1) {
        Icon(Icons.Rounded.KeyboardArrowDown, "Move $name down")
    }
}

@Composable
private fun VisibilityCheck(
    name: String,
    checked: Boolean,
    enabled: Boolean,
    toggle: (Boolean) -> Unit,
) {
    Checkbox(
        checked,
        toggle,
        modifier = Modifier.semantics { contentDescription = name },
        enabled = enabled,
    )
}

@Composable
private fun <T> LayoutPicker(
    label: String,
    entries: List<T>,
    title: (T) -> String,
    enabled: Boolean,
    onPick: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }, enabled = enabled) { Text(label) }
        DropdownMenu(expanded, { expanded = false }, modifier = Modifier.heightIn(max = 340.dp)) {
            entries.forEach { entry ->
                DropdownMenuItem(
                    text = { Text(title(entry)) },
                    onClick = {
                        expanded = false
                        onPick(entry)
                    },
                )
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

    fun before(size: Int): Int =
        (0 until size).firstOrNull { peer ->
            peer != index && bounds[peer]?.let { y < (it.start + it.endInclusive) / 2 } == true
        } ?: (size - 1)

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
    isDropSlot: Boolean = false,
    raised: Boolean = false,
    betweenSections: Boolean = false,
    content: @Composable () -> Unit,
) {
    val active = drag.index
    val lifted = active == index && !isDropSlot
    val scale by animateFloatAsState(if (lifted) 1.025f else 1f, label = "Dashboard row lift")
    val target = active?.let {
        if (betweenSections) drag.before(drag.bounds.size) else drag.target(drag.bounds.size)
    }
    val color = Alles.Lime
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier.fillMaxWidth()
            .zIndex(if (lifted || raised) 1f else 0f)
            .onGloballyPositioned {
                val y = it.positionInRoot().y
                val bounds = y..(y + it.size.height)
                if (drag.bounds[index] != bounds) drag.bounds[index] = bounds
            }
            .drawBehind {
                if (target != null && active != null && target != active && index == target) {
                    val y =
                        if (betweenSections || target < active) 1.dp.toPx()
                        else size.height - 1.dp.toPx()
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
    betweenSections: Boolean = false,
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
