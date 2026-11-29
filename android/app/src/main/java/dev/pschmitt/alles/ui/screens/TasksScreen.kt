package dev.pschmitt.alles.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pschmitt.alles.data.AppState
import dev.pschmitt.alles.net.AllesApi
import dev.pschmitt.alles.net.Task
import dev.pschmitt.alles.net.readOnlyText
import dev.pschmitt.alles.ui.components.Divider
import dev.pschmitt.alles.ui.components.ItemMenu
import dev.pschmitt.alles.ui.components.MenuEntry
import dev.pschmitt.alles.ui.components.SectionLabel
import dev.pschmitt.alles.ui.components.pressable
import dev.pschmitt.alles.ui.theme.Alles
import java.time.LocalDate
import kotlinx.coroutines.launch

@Composable
fun TasksScreen(
    state: AppState,
    api: AllesApi,
    openTaskId: String?,
    onOpenTask: (String?) -> Unit,
    onComplete: (String) -> Unit,
    onAdd: (String, Boolean, String?) -> Unit,
    onMessage: (String) -> Unit,
    onChanged: () -> Unit,
    readOnly: Boolean = false,
) {
    val tasks = state.snapshot?.tasks.orEmpty()
    val groceries = state.snapshot?.groceries
    val grocerySections = state.snapshot?.grocerySections.orEmpty()
    val groceriesBySection =
        groceries.orEmpty().groupBy { task ->
            task.sectionId?.takeIf { id -> grocerySections.any { it.id == id } }
        }
    var selectedSectionId by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedSection = grocerySections.firstOrNull { it.id == selectedSectionId }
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
    fun menuFor(task: Task): List<MenuEntry> {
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
        return listOf(
            MenuEntry("Open", Icons.Rounded.CheckBox) { onOpenTask(task.id) },
            MenuEntry("Complete", Icons.Rounded.Check) { onComplete(task.id) },
            Divider,
        ) +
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
    val done = tasks.count { it.id in state.pendingTaskIds }
    var adding by rememberSaveable { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 200.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier.padding(top = 40.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        SectionLabel("Todoist")
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (groceriesOnly) "Tasks" else "Today",
                            style = MaterialTheme.typography.displayMedium,
                            color = Alles.Text,
                        )
                    }
                    if (!groceriesOnly)
                        Text(
                            "$done/${tasks.size}",
                            style = MaterialTheme.typography.displayMedium,
                            color = Alles.Outline,
                        )
                }
                Spacer(Modifier.height(18.dp))
                if (!groceriesOnly)
                    Progress(if (tasks.isEmpty()) 0f else done.toFloat() / tasks.size)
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
            if (groceries != null) {
                item {
                    SectionLabel(
                        "Groceries",
                        modifier = Modifier.padding(top = 16.dp, bottom = 2.dp),
                    )
                }
                if (!readOnly) {
                    item {
                        var sectionMenu by remember { mutableStateOf(false) }
                        if (grocerySections.isNotEmpty()) {
                            Box {
                                TextButton(onClick = { sectionMenu = true }) {
                                    Text(selectedSection?.name ?: "No section")
                                    Icon(
                                        Icons.Rounded.ArrowDropDown,
                                        contentDescription = "Grocery section",
                                    )
                                }
                                DropdownMenu(
                                    expanded = sectionMenu,
                                    onDismissRequest = { sectionMenu = false },
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("No section") },
                                        onClick = {
                                            selectedSectionId = null
                                            sectionMenu = false
                                        },
                                    )
                                    for (section in grocerySections) {
                                        DropdownMenuItem(
                                            text = { Text(section.name) },
                                            onClick = {
                                                selectedSectionId = section.id
                                                sectionMenu = false
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        QuickAdd(
                            onSubmit = { onAdd(it, true, selectedSection?.id) },
                            placeholder = "Add a grocery item",
                            maxLength = 500,
                        )
                    }
                }
                if (groceries.isEmpty()) {
                    item { Text("No grocery items.", color = Alles.Muted) }
                }
                for ((sectionId, heading) in
                    listOf(null to null) + grocerySections.map { it.id to it.name }) {
                    if (heading != null) {
                        item(key = "grocery-section-$sectionId") {
                            SectionLabel(heading, modifier = Modifier.padding(top = 12.dp))
                        }
                    }
                    items(groceriesBySection[sectionId].orEmpty(), key = { it.id }) {
                        TaskRow(
                            it,
                            it.id in state.pendingTaskIds,
                            false,
                            onComplete,
                            onOpenTask,
                            menuFor(it),
                        )
                    }
                }
            }
            if (overdue.isNotEmpty()) {
                item {
                    SectionLabel(
                        "Overdue",
                        color = Alles.Coral,
                        modifier = Modifier.padding(top = 16.dp, bottom = 2.dp),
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
            if (due.isNotEmpty()) {
                item {
                    SectionLabel("Today", modifier = Modifier.padding(top = 16.dp, bottom = 2.dp))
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

        if (!readOnly && !groceriesOnly && adding) {
            QuickAdd(
                onSubmit = {
                    onAdd(it, false, null)
                    adding = false
                },
                modifier =
                    Modifier.align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(start = 20.dp, end = 20.dp, bottom = 100.dp),
            )
        } else if (!readOnly && !groceriesOnly) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 20.dp, bottom = 100.dp)
                        .size(68.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Alles.Lime)
                        .pressable(onClick = { adding = true }, label = "Add task"),
            ) {
                Icon(
                    Icons.Rounded.Add,
                    contentDescription = "Add task",
                    tint = Alles.Ink,
                    modifier = Modifier.size(30.dp),
                )
            }
        }
    }
}

@Composable
private fun Progress(fraction: Float) {
    Box(
        Modifier.fillMaxWidth()
            .height(10.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(Alles.SurfaceHigh)
    ) {
        Box(
            Modifier.fillMaxWidth(fraction)
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(Alles.Lime)
                .animateContentSize()
        )
    }
}

@Composable
private fun TaskRow(
    task: Task,
    done: Boolean,
    overdue: Boolean,
    onComplete: (String) -> Unit,
    onOpen: (String) -> Unit,
    menu: List<MenuEntry>,
) {
    var showMenu by remember { mutableStateOf(false) }
    ItemMenu(showMenu, { showMenu = false }, task.content, menu)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(if (done) Alles.Ink else Alles.Surface)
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
                .pressable(
                    onClick = { onOpen(task.id) },
                    label = "Open ${task.content}",
                    onLongClick = { showMenu = true },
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
) {
    var text by rememberSaveable { mutableStateOf("") }
    fun submit() {
        if (text.isBlank()) return
        onSubmit(text.trim())
        text = ""
    }
    OutlinedTextField(
        value = text,
        onValueChange = { if (it.length <= maxLength) text = it },
        placeholder = { Text(placeholder) },
        trailingIcon = {
            androidx.compose.material3.IconButton(onClick = ::submit, enabled = text.isNotBlank()) {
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
}
