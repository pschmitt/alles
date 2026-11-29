package dev.pschmitt.alles.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pschmitt.alles.data.AppState
import dev.pschmitt.alles.data.Kinds
import dev.pschmitt.alles.net.AllesApi
import dev.pschmitt.alles.net.ProfileUpdate
import dev.pschmitt.alles.net.Task
import dev.pschmitt.alles.net.TaskSectionPreference
import dev.pschmitt.alles.net.readOnlyText
import dev.pschmitt.alles.ui.components.Divider
import dev.pschmitt.alles.ui.components.ItemMenu
import dev.pschmitt.alles.ui.components.MenuEntry
import dev.pschmitt.alles.ui.components.SectionLabel
import dev.pschmitt.alles.ui.components.pressable
import dev.pschmitt.alles.ui.theme.Alles
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/** A grocery item's move, with where it was before, so it can be undone. */
data class GroceryMove(
    val taskId: String,
    val sectionId: String?,
    val beforeTaskId: String?,
    val label: String,
    val fromSectionId: String?,
    val fromBeforeTaskId: String?,
)

@Composable
fun TasksScreen(
    state: AppState,
    api: AllesApi,
    openTaskId: String?,
    onOpenTask: (String?) -> Unit,
    onComplete: (String) -> Unit,
    onAdd: (String, Boolean) -> Unit,
    onPlaceGrocery: (GroceryMove) -> Unit,
    onMessage: (String) -> Unit,
    onChanged: () -> Unit,
    readOnly: Boolean = false,
    canUndo: Boolean = false,
    onUndo: () -> Unit = {},
) {
    val tasks = state.snapshot?.tasks.orEmpty()
    val groceries = state.snapshot?.groceries
    val grocerySections = state.snapshot?.grocerySections.orEmpty()
    // Sections hidden in Edit are left out with their items, as on the web.
    val hiddenSections = state.snapshot?.settings?.hiddenGrocerySections.orEmpty().toSet()
    val sectionNames =
        mapOf(null to "No section") +
            grocerySections.filterNot { it.id in hiddenSections }.associate { it.id to it.name }
    val groceryItems =
        remember(groceries, state.pending) {
            groceries.orEmpty().toMutableList().apply {
                for (action in state.pending.filter { it.kind == Kinds.GROCERY_PLACE }) {
                    val params =
                        runCatching { Json.parseToJsonElement(action.paramsJson).jsonObject }
                            .getOrNull() ?: continue
                    val source = indexOfFirst { it.id == action.targetId }
                    if (source < 0) continue
                    val section = (params["sectionId"] as? JsonPrimitive)?.contentOrNull
                    val before = (params["beforeTaskId"] as? JsonPrimitive)?.contentOrNull
                    val task = removeAt(source).copy(sectionId = section)
                    val target = indexOfFirst { it.id == before && it.sectionId == section }
                    add(if (target < 0) size else target, task)
                }
            }
        }
    // Moves remember where the item was, so they can be undone.
    fun place(id: String, section: String?, before: String?) {
        val at = groceryItems.indexOfFirst { it.id == id }
        val task = groceryItems.getOrNull(at) ?: return
        val next = groceryItems.getOrNull(at + 1)?.takeIf { it.sectionId == task.sectionId }
        onPlaceGrocery(GroceryMove(id, section, before, task.content, task.sectionId, next?.id))
    }
    val groceriesBySection =
        groceryItems
            .filterNot { it.sectionId in hiddenSections }
            .groupBy { task -> task.sectionId?.takeIf { it in sectionNames } }
    val rootItems = groceriesBySection.mapValues { (_, items) ->
        items.filter { it.parentId == null && it.id !in state.pendingTaskIds }
    }
    val itemSections =
        rootItems.flatMap { (section, items) -> items.map { it.id to section } }.toMap()
    val listState = rememberLazyListState()
    val rtl by rememberUpdatedState(LocalLayoutDirection.current == LayoutDirection.Rtl)
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragY by remember { mutableStateOf(0f) }
    var previewOffset by remember { mutableStateOf(IntOffset.Zero) }
    var rowMenu by remember { mutableStateOf<String?>(null) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val edge = with(density) { 64.dp.toPx() }
    fun nextTask(id: String, section: String?): String? =
        rootItems[section].orEmpty().let { items ->
            items.getOrNull(items.indexOfFirst { it.id == id } + 1)?.id
        }
    fun dropAt(y: Float): GroceryDrop? {
        val layout = listState.layoutInfo
        val items = layout.visibleItemsInfo
        if (y < layout.viewportStartOffset || y > layout.viewportEndOffset) return null
        val hovered = items.firstOrNull { y < it.offset + it.size } ?: return null
        val id = hovered.key as? String ?: return null
        if (id in itemSections) {
            val section = itemSections[id]
            val before =
                if (y < hovered.offset + hovered.size / 2f && id != draggingId) id
                else nextTask(id, section)
            return GroceryDrop(
                section,
                if (before != null && before == draggingId) nextTask(before, section) else before,
            )
        }
        val section =
            sectionNames.keys.firstOrNull {
                groceryHeaderKey(it) == id || groceryFooterKey(it) == id
            }
        if (id != groceryHeaderKey(section) && id != groceryFooterKey(section)) return null
        val before =
            if (id == groceryHeaderKey(section)) {
                rootItems[section].orEmpty().firstOrNull { it.id != draggingId }?.id
            } else null
        return GroceryDrop(section, before)
    }
    val draggableIds by rememberUpdatedState(if (readOnly) emptySet() else itemSections.keys)
    val finishPlacement by
        rememberUpdatedState<(String) -> Unit> { id ->
            val section = itemSections[id]
            dropAt(dragY)?.let { target ->
                if (target.section != section || target.before != nextTask(id, section)) {
                    place(id, target.section, target.before)
                }
            }
        }
    val drop = draggingId?.let { dropAt(dragY) }
    LaunchedEffect(draggingId) {
        while (draggingId != null) {
            val layout = listState.layoutInfo
            val top = layout.viewportStartOffset + edge
            val bottom = layout.viewportEndOffset - edge
            val delta =
                when {
                    dragY < top -> ((dragY - top) / 3).coerceAtLeast(-16f)
                    dragY > bottom -> ((dragY - bottom) / 3).coerceAtMost(16f)
                    else -> 0f
                }
            if (delta != 0f) listState.scrollBy(delta)
            delay(16)
        }
    }
    val groceriesOnly = state.snapshot?.groceriesOnly == true
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun update(task: Task, change: dev.pschmitt.alles.net.TaskUpdate) {
        scope.launch {
            try {
                api.updateTask(task.id, change)
                onMessage("Task saved")
                onChanged()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                onMessage(e.message ?: "Couldn't save the task")
            }
        }
    }
    // The same entries as the web app's task menu.
    fun menuFor(task: Task, grocery: Boolean = false): List<MenuEntry> {
        val online = state.online
        val openInTodoist =
            MenuEntry("Open in Todoist", Icons.AutoMirrored.Rounded.OpenInNew) {
                context.startActivity(
                    android.content.Intent(
                        android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse("https://app.todoist.com/app/task/${task.id}"),
                    )
                )
            }
        if (readOnly)
            return listOf(
                MenuEntry("Open", Icons.Rounded.CheckBox) { onOpenTask(task.id) },
                Divider,
                openInTodoist,
            )
        val section = itemSections[task.id]
        val peers = rootItems[section].orEmpty()
        val index = peers.indexOfFirst { it.id == task.id }
        val placement =
            if (grocery && index >= 0) {
                listOf(
                    MenuEntry("Move up", Icons.Rounded.DragHandle, enabled = index > 0) {
                        place(task.id, section, peers[index - 1].id)
                    },
                    MenuEntry(
                        "Move down",
                        Icons.Rounded.DragHandle,
                        enabled = index < peers.lastIndex,
                    ) {
                        place(task.id, section, peers.getOrNull(index + 2)?.id)
                    },
                ) +
                    sectionNames
                        .filterKeys { it != section }
                        .map { (id, name) ->
                            MenuEntry("Move to $name", Icons.Rounded.DragHandle) {
                                place(task.id, id, null)
                            }
                        } +
                    Divider
            } else emptyList()
        return listOf(
            MenuEntry("Open", Icons.Rounded.CheckBox) { onOpenTask(task.id) },
            MenuEntry("Complete", Icons.Rounded.Check) { onComplete(task.id) },
            Divider,
        ) +
            placement +
            listOf(4 to "P1", 3 to "P2", 2 to "P3", 1 to "P4").map { (value, label) ->
                MenuEntry(
                    "Priority $label",
                    Icons.Rounded.Flag,
                    checked = task.priority == value,
                    enabled = online,
                ) {
                    update(task, dev.pschmitt.alles.net.TaskUpdate(priority = value))
                }
            } +
            listOf(
                Divider,
                MenuEntry("Due today", Icons.Rounded.Today, enabled = online) {
                    update(task, dev.pschmitt.alles.net.TaskUpdate(dueString = "today"))
                },
                MenuEntry("Due tomorrow", Icons.Rounded.Event, enabled = online) {
                    update(task, dev.pschmitt.alles.net.TaskUpdate(dueString = "tomorrow"))
                },
                MenuEntry(
                    "Remove due date",
                    Icons.Rounded.EventBusy,
                    enabled = online && task.due != null,
                ) {
                    update(task, dev.pschmitt.alles.net.TaskUpdate(dueString = "no date"))
                },
                Divider,
                openInTodoist,
            )
    }
    openTaskId?.let { id ->
        TaskDetailSheet(
            id = id,
            cached = (tasks + groceries.orEmpty()).firstOrNull { it.id == id },
            api = api,
            onComplete = onComplete,
            onDismiss = { onOpenTask(null) },
            onMessage = onMessage,
            onChanged = onChanged,
            readOnly = readOnly,
        )
    }
    val today = LocalDate.now().toString()
    val (overdue, due) = tasks.partition { (it.due?.date?.take(10) ?: today) < today }
    val availableSections =
        taskSectionLabels.keys.filter {
            if (it == "groceries") groceries != null else !groceriesOnly
        }
    val taskLayout =
        taskSectionLayout(state.snapshot?.settings?.taskSections).filter {
            it.section in availableSections
        }
    val visibleSections = taskLayout.filter { it.visible }
    var editingSections by rememberSaveable { mutableStateOf(false) }
    if (editingSections) {
        val user = state.snapshot?.user?.username
        SectionEditor(
            title = "Edit task sections",
            labels = taskSectionLabels,
            sections = taskLayout,
            toggleTitle = "Grocery sections",
            toggles =
                if (groceries != null) grocerySections.map { it.id to it.name } else emptyList(),
            hidden = hiddenSections,
            onDismiss = { editingSections = false },
            onSave = { draft, hidden ->
                checkNotNull(user)
                val current = api.profile(user)
                val otherSections =
                    taskSectionLayout(current.settings.taskSections).filterNot {
                        it.section in availableSections
                    }
                api.saveProfile(
                    user,
                    ProfileUpdate(
                        current.version,
                        settings =
                            current.settings.copy(
                                taskSections = draft + otherSections,
                                hiddenGrocerySections = hidden.toList(),
                            ),
                    ),
                )
                onChanged()
                editingSections = false
            },
        )
    }
    var adding by rememberSaveable { mutableStateOf(false) }
    var addGrocery by rememberSaveable { mutableStateOf(true) }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 200.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier =
                Modifier.fillMaxSize().statusBarsPadding().pointerInput(Unit) {
                    val contentMargin = 20.dp.toPx()
                    val checkEnd = 68.dp.toPx()
                    awaitEachGesture {
                        val initial =
                            awaitFirstDown(
                                requireUnconsumed = false,
                                pass = PointerEventPass.Initial,
                            )
                        val x = initial.position.x
                        val start = if (rtl) size.width - x else x
                        if (start < checkEnd || start > size.width - contentMargin)
                            return@awaitEachGesture
                        val item =
                            listState.layoutInfo.visibleItemsInfo.firstOrNull {
                                initial.position.y >= it.offset &&
                                    initial.position.y < it.offset + it.size
                            } ?: return@awaitEachGesture
                        val id = item.key as? String ?: return@awaitEachGesture
                        if (id !in draggableIds) return@awaitEachGesture
                        val hold = if (initial.type == PointerType.Touch) 350L else 0L
                        val originalTop = item.offset
                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change =
                                    event.changes.firstOrNull { it.id == initial.id } ?: break
                                val armed = change.uptimeMillis - initial.uptimeMillis >= hold
                                if (!change.pressed) {
                                    if (draggingId == id) {
                                        change.consume()
                                        finishPlacement(id)
                                    } else if (hold > 0 && armed && !change.isConsumed) {
                                        change.consume()
                                        rowMenu = id
                                    }
                                    break
                                }
                                if (change.isConsumed) break
                                val delta = change.position - initial.position
                                if (
                                    draggingId == id ||
                                        delta.getDistance() > viewConfiguration.touchSlop
                                ) {
                                    if (!armed) break
                                    change.consume()
                                    draggingId = id
                                    dragY = change.position.y
                                    previewOffset =
                                        IntOffset(
                                            delta.x.roundToInt(),
                                            (originalTop + delta.y).roundToInt(),
                                        )
                                }
                            }
                        } finally {
                            draggingId = null
                        }
                    }
                },
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier.padding(top = 40.dp),
                ) {
                    // The page is "Tasks"; Today and Overdue are sections below, in the chosen
                    // order.
                    Text(
                        "Tasks",
                        style = MaterialTheme.typography.displayMedium,
                        color = Alles.Text,
                        modifier = Modifier.weight(1f),
                    )
                    if (
                        state.snapshot?.user?.connectors?.todoist == true && taskLayout.isNotEmpty()
                    ) {
                        TextButton(onClick = { editingSections = true }) { Text("Edit") }
                    }
                    if (canUndo) {
                        IconButton(onClick = onUndo) {
                            Icon(
                                Icons.AutoMirrored.Rounded.Undo,
                                "Undo",
                                tint = Alles.TextSoft,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            if (readOnly) {
                item {
                    Text(
                        readOnlyText("tasks"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Alles.Muted,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                }
            }
            if (state.snapshot?.user?.connectors?.todoist == false) {
                item {
                    Text(
                        "Todoist isn't connected for your account yet.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Alles.Muted,
                        modifier = Modifier.padding(top = 24.dp),
                    )
                }
            }
            for (entry in visibleSections) {
                if (entry.section == "groceries" && groceries != null) {
                    item {
                        SectionLabel(
                            "Groceries",
                            modifier = Modifier.padding(top = 16.dp, bottom = 2.dp),
                        )
                    }
                    for ((section, heading) in sectionNames) {
                        val sectionItems = groceriesBySection[section].orEmpty()
                        item(key = groceryHeaderKey(section)) {
                            if (section != null) {
                                SectionLabel(heading, modifier = Modifier.padding(top = 12.dp))
                                if (sectionItems.isEmpty()) {
                                    EmptyGrocerySection(
                                        canDrop = !readOnly,
                                        target = drop?.section == section && drop?.before == null,
                                    )
                                }
                            }
                        }
                        items(sectionItems, key = { it.id }) { task ->
                            val canMove = !readOnly && task.id in itemSections
                            if (drop?.before == task.id) GroceryDropLine()
                            TaskRow(
                                task,
                                task.id in state.pendingTaskIds,
                                false,
                                onComplete,
                                onOpenTask,
                                menuFor(task, grocery = true),
                                dragging = draggingId == task.id,
                                onMenu =
                                    if (canMove) {
                                        { rowMenu = task.id }
                                    } else null,
                                menuOpen = rowMenu == task.id,
                                onMenuDismiss = { rowMenu = null },
                            )
                        }
                        item(key = groceryFooterKey(section)) {
                            // An empty section lights up its slot instead.
                            if (
                                drop?.section == section &&
                                    drop?.before == null &&
                                    drop != null &&
                                    (section == null || sectionItems.isNotEmpty())
                            ) {
                                GroceryDropLine()
                            }
                            Spacer(Modifier.height(4.dp))
                        }
                    }
                    if (groceries.isEmpty()) {
                        item { Text("No grocery items.", color = Alles.Muted) }
                    }
                }
                if (entry.section == "overdue" && overdue.isNotEmpty()) {
                    item {
                        SectionHeading(
                            "Overdue",
                            overdue.count { it.id !in state.pendingTaskIds },
                            Alles.Coral,
                        )
                    }
                    items(overdue, key = { it.id }) {
                        TaskRow(
                            it,
                            it.id in state.pendingTaskIds,
                            overdue = true,
                            onComplete,
                            onOpenTask,
                            menuFor(it),
                        )
                    }
                }
                if (entry.section == "today" && due.isNotEmpty()) {
                    item {
                        SectionHeading("Today", due.count { it.id !in state.pendingTaskIds })
                    }
                    items(due, key = { it.id }) {
                        TaskRow(
                            it,
                            it.id in state.pendingTaskIds,
                            overdue = false,
                            onComplete,
                            onOpenTask,
                            menuFor(it),
                        )
                    }
                }
            }
            if (
                !groceriesOnly &&
                    tasks.isEmpty() &&
                    state.snapshot?.user?.connectors?.todoist == true
            ) {
                item {
                    Text(
                        "Nothing due. Enjoy it.",
                        style = MaterialTheme.typography.headlineSmall,
                        color = Alles.Muted,
                        modifier = Modifier.padding(top = 24.dp),
                    )
                }
            }
        }

        val preview = groceryItems.firstOrNull { it.id == draggingId }
        if (preview != null) {
            TaskRow(
                preview,
                false,
                false,
                {},
                {},
                emptyList(),
                modifier =
                    Modifier.statusBarsPadding()
                        .padding(horizontal = 20.dp)
                        .absoluteOffset { previewOffset }
                        .shadow(12.dp, RoundedCornerShape(22.dp))
                        .clearAndSetSemantics {},
                preview = true,
            )
        }

        val canAdd = !readOnly && (groceries != null || !groceriesOnly)
        if (canAdd && adding) {
            val focus = remember { FocusRequester() }
            AlertDialog(
                onDismissRequest = { adding = false },
                title = { Text(if (addGrocery) "Add grocery item" else "Add task") },
                text = {
                    QuickAdd(
                        onSubmit = {
                            onAdd(it, addGrocery)
                            adding = false
                        },
                        modifier = Modifier.focusRequester(focus),
                        placeholder =
                            if (addGrocery) "Add a grocery item"
                            else "Buy filters tomorrow 9am #Home",
                        maxLength = if (addGrocery) 500 else 2000,
                        history =
                            if (addGrocery) state.snapshot?.groceryHistory.orEmpty()
                            else emptyList(),
                    )
                    LaunchedEffect(Unit) { focus.requestFocus() }
                },
                confirmButton = {
                    if (groceries != null && !groceriesOnly) {
                        TextButton(onClick = { addGrocery = !addGrocery }) {
                            Text(
                                if (addGrocery) "Add a task instead"
                                else "Add a grocery item instead"
                            )
                        }
                    }
                },
                dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancel") } },
            )
        } else if (canAdd) {
            val label = if (groceries != null) "Add grocery item" else "Add task"
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 20.dp, bottom = 100.dp)
                        .size(68.dp)
                        .clip(CircleShape)
                        .background(Alles.Lime)
                        .pressable(
                            onClick = {
                                addGrocery = groceries != null
                                adding = true
                            },
                            label = label,
                        ),
            ) {
                Icon(
                    Icons.Rounded.Add,
                    contentDescription = label,
                    tint = Alles.Ink,
                    modifier = Modifier.size(30.dp),
                )
            }
        }
    }
}

private val taskSectionLabels =
    linkedMapOf(
        "groceries" to "Groceries",
        "overdue" to "Overdue",
        "today" to "Today",
    )

private fun taskSectionLayout(saved: List<TaskSectionPreference>?): List<TaskSectionPreference> =
    sectionLayout(saved, taskSectionLabels)

/** Saved sections first, then any not arranged yet, each once, as on the web. */
internal fun sectionLayout(
    saved: List<TaskSectionPreference>?,
    labels: Map<String, String>,
): List<TaskSectionPreference> =
    (saved.orEmpty() + labels.keys.map { TaskSectionPreference(it) })
        .filter { it.section in labels }
        .distinctBy { it.section }

/** Order and show or hide a page's sections; synced in the profile's settings. */
@Composable
internal fun SectionEditor(
    title: String,
    labels: Map<String, String>,
    sections: List<TaskSectionPreference>,
    onDismiss: () -> Unit,
    onSave: suspend (List<TaskSectionPreference>, Set<String>) -> Unit,
    /** Extra show/hide switches as (id, label), such as the grocery store sections. */
    toggles: List<Pair<String, String>> = emptyList(),
    toggleTitle: String = "",
    hidden: Set<String> = emptySet(),
) {
    var draft by remember { mutableStateOf(sections) }
    var hiddenDraft by remember { mutableStateOf(hidden) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                fun move(index: Int, next: Int) {
                    draft = draft.toMutableList().apply { add(next, removeAt(index)) }
                }
                draft.forEachIndexed { index, entry ->
                    val label = labels.getValue(entry.section)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = entry.visible,
                            enabled = !saving,
                            onCheckedChange = { visible ->
                                draft = draft.map {
                                    if (it.section == entry.section) it.copy(visible = visible)
                                    else it
                                }
                            },
                        )
                        Text(label, modifier = Modifier.weight(1f))
                        IconButton(
                            enabled = !saving && index > 0,
                            onClick = { move(index, index - 1) },
                        ) {
                            Icon(Icons.Rounded.KeyboardArrowUp, "Move $label up")
                        }
                        IconButton(
                            enabled = !saving && index < draft.lastIndex,
                            onClick = { move(index, index + 1) },
                        ) {
                            Icon(Icons.Rounded.KeyboardArrowDown, "Move $label down")
                        }
                    }
                }
                if (toggles.isNotEmpty()) {
                    Text(
                        toggleTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = Alles.Text,
                        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                    )
                    toggles.forEach { (id, label) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = id !in hiddenDraft,
                                enabled = !saving,
                                onCheckedChange = { shown ->
                                    hiddenDraft = if (shown) hiddenDraft - id else hiddenDraft + id
                                },
                            )
                            Text(label, modifier = Modifier.weight(1f))
                        }
                    }
                }
                error?.let { Text(it, color = Alles.Coral) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving,
                onClick = {
                    saving = true
                    error = null
                    scope.launch {
                        try {
                            onSave(draft, hiddenDraft)
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            error = failure.message ?: "Couldn't save the sections."
                        } finally {
                            saving = false
                        }
                    }
                },
            ) {
                Text("Save")
            }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = onDismiss) { Text("Cancel") } },
    )
}

/** A section's name with how many of its tasks are still open, as on the web. */
@Composable
private fun SectionHeading(title: String, open: Int, color: Color = Alles.Muted) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = 16.dp, bottom = 2.dp),
    ) {
        SectionLabel(title, color = color)
        Spacer(Modifier.width(8.dp))
        Text("$open", style = MaterialTheme.typography.labelMedium, color = Alles.Faint)
    }
}

private data class GroceryDrop(val section: String?, val before: String?)

private fun groceryHeaderKey(section: String?) = "grocery-header-${section.orEmpty()}"

private fun groceryFooterKey(section: String?) = "grocery-footer-${section.orEmpty()}"

/** A section with no items: a dashed slot that items can be dragged into, as on the web. */
@Composable
private fun EmptyGrocerySection(canDrop: Boolean, target: Boolean) {
    val outline by animateColorAsState(if (target) Alles.Lime else Alles.Outline, label = "Slot")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier.fillMaxWidth()
                .padding(top = 6.dp, bottom = 4.dp)
                .dashed(outline, 16.dp)
                .background(
                    if (target) Alles.Lime.copy(alpha = 0.06f) else Color.Transparent,
                    RoundedCornerShape(16.dp),
                )
                .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Icon(
            Icons.Rounded.ShoppingCart,
            null,
            tint = if (target) Alles.Lime else Alles.Faint,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            "Nothing here yet",
            color = if (target) Alles.Text else Alles.Muted,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        if (canDrop) {
            Text(
                "Drag items here",
                color = Alles.Faint,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
private fun GroceryDropLine() {
    Box(Modifier.fillMaxWidth().height(2.dp).background(Alles.Lime))
}

@Composable
private fun TaskRow(
    task: Task,
    done: Boolean,
    overdue: Boolean,
    onComplete: (String) -> Unit,
    onOpen: (String) -> Unit,
    menu: List<MenuEntry>,
    dragging: Boolean = false,
    modifier: Modifier = Modifier,
    preview: Boolean = false,
    onMenu: (() -> Unit)? = null,
    menuOpen: Boolean = false,
    onMenuDismiss: () -> Unit = {},
) {
    var showMenu by remember { mutableStateOf(false) }
    if (!preview)
        ItemMenu(
            showMenu || menuOpen,
            {
                showMenu = false
                onMenuDismiss()
            },
            task.content,
            menu,
        )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .fillMaxWidth()
                .alpha(if (dragging) 0.45f else 1f)
                .clip(RoundedCornerShape(22.dp))
                .background(
                    if (preview) Alles.SurfaceHigh else if (done) Alles.Ink else Alles.Surface
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.size(28.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .then(
                        if (done) Modifier.background(Alles.Lime)
                        else
                            Modifier.border(
                                BorderStroke(2.dp, if (overdue) Alles.Coral else Alles.Faint),
                                RoundedCornerShape(10.dp),
                            )
                    )
                    .pressable(
                        onClick = { if (!done) onComplete(task.id) },
                        label = "Complete ${task.content}",
                        enabled = !preview,
                    ),
        ) {
            if (done)
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    tint = Alles.Ink,
                    modifier = Modifier.size(18.dp),
                )
        }
        Column(
            Modifier.padding(start = 14.dp)
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .then(
                    if (onMenu != null)
                        Modifier.semantics {
                            onLongClick(label = "Open task menu") {
                                onMenu()
                                true
                            }
                        }
                    else Modifier
                )
                .pressable(
                    onClick = { onOpen(task.id) },
                    label = "Open ${task.content}",
                    onLongClick =
                        if (onMenu == null) {
                            { showMenu = true }
                        } else null,
                    enabled = !preview,
                )
        ) {
            Text(
                task.content,
                style = MaterialTheme.typography.titleMedium,
                color = if (done) Alles.Faint else Alles.Text,
            )
            val comments =
                task.commentCount
                    .takeIf { it > 0 }
                    ?.let { if (it == 1) "1 comment" else "$it comments" }
            val meta =
                listOfNotNull(task.due?.string, task.labels.firstOrNull(), comments)
                    .joinToString(" · ")
            if (meta.isNotEmpty() && !done) {
                Text(
                    meta,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                    color = Alles.Muted,
                )
            }
        }
        if (task.priority >= 4 && !done) {
            Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(Alles.Coral))
        }
    }
}

@Composable
private fun QuickAdd(
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Buy filters tomorrow 9am #Home",
    maxLength: Int = 2000,
    history: List<String> = emptyList(),
) {
    var text by rememberSaveable { mutableStateOf("") }
    fun submit() {
        if (text.isBlank()) return
        onSubmit(text.trim())
        text = ""
    }
    val query = text.trim()
    val matches =
        if (query.isEmpty()) emptyList()
        else
            history
                .asSequence()
                .filter {
                    !it.equals(query, ignoreCase = true) && it.contains(query, ignoreCase = true)
                }
                .sortedBy { !it.startsWith(query, ignoreCase = true) }
                .take(5)
                .toList()
    Column {
        OutlinedTextField(
            value = text,
            onValueChange = { if (it.length <= maxLength) text = it },
            placeholder = { Text(placeholder) },
            trailingIcon = {
                androidx.compose.material3.IconButton(
                    onClick = ::submit,
                    enabled = text.isNotBlank(),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add")
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            colors =
                OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Alles.Surface,
                    unfocusedContainerColor = Alles.Surface,
                    focusedBorderColor = Alles.Lime,
                    unfocusedBorderColor = Alles.Outline,
                ),
            modifier = modifier.fillMaxWidth(),
        )
        for (name in matches) {
            TextButton(onClick = { text = name }) {
                Text(
                    name,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
        }
    }
}
