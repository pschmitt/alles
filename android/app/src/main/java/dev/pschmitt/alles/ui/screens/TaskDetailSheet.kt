package dev.pschmitt.alles.ui.screens

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.mikepenz.markdown.m3.Markdown
import dev.pschmitt.alles.net.AllesApi
import dev.pschmitt.alles.net.ApiException
import dev.pschmitt.alles.net.Task
import dev.pschmitt.alles.net.TaskAttachment
import dev.pschmitt.alles.net.TaskComment
import dev.pschmitt.alles.net.TaskDetail
import dev.pschmitt.alles.net.TaskUpdate
import dev.pschmitt.alles.net.readOnlyText
import dev.pschmitt.alles.ui.components.CloseButton
import dev.pschmitt.alles.ui.components.Segmented
import dev.pschmitt.alles.ui.components.allesFieldColors
import dev.pschmitt.alles.ui.components.pressable
import dev.pschmitt.alles.ui.theme.Alles
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// The same task view as the web app (web/app.js, "Task details").

private val priorities = listOf(4 to "P1", 3 to "P2", 2 to "P3", 1 to "P4")

/** Like Todoist's task view: details, subtasks and comments, editable. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskDetailSheet(
    id: String,
    cached: Task?,
    api: AllesApi,
    onComplete: (String) -> Unit,
    onDismiss: () -> Unit,
    onMessage: (String) -> Unit,
    onChanged: () -> Unit,
    readOnly: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var detail by remember(id) { mutableStateOf<TaskDetail?>(null) }
    var offline by remember(id) { mutableStateOf(false) }
    var missing by remember(id) { mutableStateOf(false) }
    var opening by remember(id) { mutableStateOf<AttachmentRequest?>(null) }
    opening?.let { ChatAttachmentDialog(it, { opening = null }, onMessage) }
    // Offline copies and read-only access look the same: nothing can be changed.
    val locked = offline || readOnly
    LaunchedEffect(id) {
        try {
            detail = api.task(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            when {
                e.code == 404 -> missing = true
                // A restarting server is like being offline: the saved copy, locked.
                e.serverDown -> {
                    offline = true
                    detail = cached?.let {
                        TaskDetail(
                            it.id,
                            it.content,
                            it.description,
                            it.priority,
                            it.due,
                            it.labels,
                        )
                    }
                }
                else -> onMessage(e.message ?: "Couldn't load the task")
            }
        } catch (_: java.io.IOException) {
            offline = true
            detail = cached?.let {
                TaskDetail(it.id, it.content, it.description, it.priority, it.due, it.labels)
            }
        }
    }

    fun save(update: TaskUpdate) {
        scope.launch {
            try {
                detail = api.updateTask(id, update)
                onMessage("Task saved")
                onChanged()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onMessage(e.message ?: "Couldn't save the task")
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Alles.Surface,
    ) {
        val current = detail
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier =
                Modifier.imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp)
                    .padding(bottom = 24.dp)
                    .navigationBarsPadding(),
        ) {
            when {
                missing ->
                    Text(
                        "This task is gone: it was completed or deleted in Todoist.",
                        color = Alles.Muted,
                    )
                current == null && offline ->
                    Text(
                        "This task can't be loaded right now: the server is unreachable.",
                        color = Alles.Muted,
                    )
                current == null -> Text("Loading…", color = Alles.Muted)
                else -> {
                    var title by remember(current.content) { mutableStateOf(current.content) }
                    var due by
                        remember(current.due) {
                            mutableStateOf(current.due?.string ?: current.due?.date.orEmpty())
                        }
                    var description by
                        remember(current.description) { mutableStateOf(current.description) }
                    Row(verticalAlignment = Alignment.Top) {
                        if (!readOnly) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier =
                                    Modifier.padding(top = 14.dp)
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .border(
                                            BorderStroke(2.dp, priorityColor(current.priority)),
                                            CircleShape,
                                        )
                                        .pressable(
                                            onClick = {
                                                onComplete(current.id)
                                                onDismiss()
                                            },
                                            label = "Complete task",
                                        ),
                            ) {
                                Icon(
                                    Icons.Rounded.Check,
                                    null,
                                    tint = Alles.Faint,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                        }
                        OutlinedTextField(
                            title,
                            { title = it.take(500) },
                            readOnly = locked,
                            textStyle = MaterialTheme.typography.headlineSmall,
                            keyboardOptions =
                                KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Sentences,
                                    imeAction = ImeAction.Done,
                                ),
                            keyboardActions =
                                KeyboardActions(
                                    onDone = {
                                        if (title.isNotBlank() && title != current.content)
                                            save(TaskUpdate(content = title.trim()))
                                    }
                                ),
                            colors = allesFieldColors(),
                            modifier =
                                Modifier.weight(1f).onFocusChanged {
                                    if (
                                        !it.isFocused &&
                                            title.isNotBlank() &&
                                            title.trim() != current.content
                                    )
                                        save(TaskUpdate(content = title.trim()))
                                },
                        )
                        CloseButton(onDismiss, Modifier.padding(top = 6.dp))
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        current.projectName?.let { Fact(it, folder = true) }
                        current.labels.forEach { Fact("@$it") }
                    }
                    OutlinedTextField(
                        due,
                        { due = it.take(200) },
                        readOnly = locked,
                        label = { Text("Due") },
                        placeholder = { Text("e.g. tomorrow 9am") },
                        singleLine = true,
                        keyboardOptions =
                            KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Done,
                            ),
                        keyboardActions =
                            KeyboardActions(
                                onDone = {
                                    save(TaskUpdate(dueString = due.trim().ifEmpty { "no date" }))
                                }
                            ),
                        colors = allesFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "Priority",
                        color = Alles.TextSoft,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Segmented(
                        options = priorities,
                        selected = priorities.firstOrNull { it.first == current.priority },
                        label = { it?.second.orEmpty() },
                        onSelect = { choice ->
                            if (!locked && choice != null && choice.first != current.priority)
                                save(TaskUpdate(priority = choice.first))
                        },
                    )
                    OutlinedTextField(
                        description,
                        { description = it.take(16_000) },
                        readOnly = locked,
                        label = { Text("Description") },
                        minLines = 3,
                        colors = allesFieldColors(),
                        modifier =
                            Modifier.fillMaxWidth().onFocusChanged {
                                if (!it.isFocused && description != current.description)
                                    save(TaskUpdate(description = description))
                            },
                    )
                    if (current.subtasks.isNotEmpty()) {
                        Text(
                            "Subtasks · ${current.subtasks.size}",
                            color = Alles.TextSoft,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        current.subtasks.forEach { sub ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .pressable(
                                            enabled = !readOnly,
                                            onClick = {
                                                onComplete(sub.id)
                                                detail =
                                                    current.copy(
                                                        subtasks =
                                                            current.subtasks.filterNot {
                                                                it.id == sub.id
                                                            }
                                                    )
                                            },
                                            label = "Complete ${sub.content}",
                                        )
                                        .padding(vertical = 8.dp),
                            ) {
                                Box(
                                    Modifier.size(22.dp)
                                        .border(BorderStroke(2.dp, Alles.Faint), CircleShape)
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(sub.content, color = Alles.Text)
                            }
                        }
                    }
                    Text(
                        if (current.comments.isEmpty()) "Comments"
                        else "Comments · ${current.comments.size}",
                        color = Alles.TextSoft,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (current.comments.isEmpty()) {
                        Text(
                            if (offline) "Comments need a connection." else "No comments yet.",
                            color = Alles.Muted,
                        )
                    }
                    current.comments.forEach { comment ->
                        CommentCard(comment, { api.commentThumbnail(id, comment.id) }) {
                            opening =
                                AttachmentRequest(it.fileName ?: "Image") {
                                    cachedAttachment(context, it.fileName ?: "attachment") { target
                                        ->
                                        api.downloadCommentFile(id, comment.id, target)
                                    }
                                }
                        }
                    }
                    if (locked) {
                        Text(
                            if (offline)
                                "You're offline: showing the saved copy. Connect to edit or comment."
                            else readOnlyText("tasks"),
                            color = Alles.Muted,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    } else {
                        var comment by remember { mutableStateOf("") }
                        var sending by remember { mutableStateOf(false) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                comment,
                                { comment = it.take(15_000) },
                                placeholder = { Text("Comment") },
                                colors = allesFieldColors(),
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier =
                                    Modifier.size(48.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (comment.isBlank()) Alles.SurfaceHigh else Alles.Lime
                                        )
                                        .pressable(
                                            enabled = comment.isNotBlank() && !sending,
                                            label = "Add comment",
                                            onClick = {
                                                sending = true
                                                scope.launch {
                                                    try {
                                                        val saved =
                                                            api.addTaskComment(id, comment.trim())
                                                        detail =
                                                            current.copy(
                                                                comments = current.comments + saved
                                                            )
                                                        comment = ""
                                                        onChanged()
                                                    } catch (e: CancellationException) {
                                                        throw e
                                                    } catch (e: Exception) {
                                                        onMessage(
                                                            e.message ?: "Couldn't add the comment"
                                                        )
                                                    } finally {
                                                        sending = false
                                                    }
                                                }
                                            },
                                        ),
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.Send,
                                    "Add comment",
                                    tint = if (comment.isBlank()) Alles.Faint else Alles.Ink,
                                )
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        current.url?.let { url ->
                            Text(
                                "Open in Todoist",
                                color = Alles.TextSoft,
                                style = MaterialTheme.typography.labelLarge,
                                modifier =
                                    Modifier.clip(RoundedCornerShape(20.dp))
                                        .pressable(
                                            onClick = {
                                                context.startActivity(
                                                    Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                                )
                                            },
                                            label = "Open in Todoist",
                                        )
                                        .padding(horizontal = 12.dp, vertical = 12.dp),
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        if (!readOnly)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier =
                                    Modifier.clip(RoundedCornerShape(28.dp))
                                        .background(Alles.Lime)
                                        .pressable(
                                            onClick = {
                                                onComplete(current.id)
                                                onDismiss()
                                            },
                                            label = "Complete",
                                        )
                                        .padding(horizontal = 20.dp, vertical = 13.dp),
                            ) {
                                Icon(Icons.Rounded.Check, null, tint = Alles.Ink)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "Complete",
                                    color = Alles.Ink,
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

private fun priorityColor(priority: Int) =
    when (priority) {
        4 -> Alles.Coral
        3 -> Alles.Sun
        2 -> Alles.Sky
        else -> Alles.Faint
    }

@Composable
private fun Fact(text: String, folder: Boolean = false) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier.clip(RoundedCornerShape(14.dp))
                .background(Alles.SurfaceHigh)
                .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        if (folder) {
            Icon(Icons.Rounded.Folder, null, tint = Alles.Muted, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
        }
        Text(text, color = Alles.TextSoft, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun CommentCard(
    comment: TaskComment,
    loadThumbnail: suspend () -> ByteArray,
    onOpenImage: (TaskAttachment) -> Unit,
) {
    val context = LocalContext.current
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Alles.SurfaceHigh)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Markdown(comment.content)
        val attachment = comment.attachment
        if (attachment?.image == true) {
            CommentImage(attachment, loadThumbnail) { onOpenImage(attachment) }
        } else
            attachment?.fileUrl?.let { url ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                        Modifier.padding(top = 6.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .pressable(
                                onClick = {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                    )
                                },
                                label = "Open attachment",
                            ),
                ) {
                    Icon(
                        Icons.Rounded.AttachFile,
                        null,
                        tint = Alles.Sky,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(comment.attachment.fileName ?: "Attachment", color = Alles.Sky)
                }
            }
        comment.postedAt?.let { posted ->
            val label =
                runCatching {
                        OffsetDateTime.parse(posted)
                            .atZoneSameInstant(java.time.ZoneId.systemDefault())
                            .format(DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm"))
                    }
                    .getOrDefault(posted)
            Text(
                label,
                color = Alles.Muted,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** An image on a comment: Todoist's thumbnail, opening the viewer on tap. */
@Composable
private fun CommentImage(
    attachment: TaskAttachment,
    load: suspend () -> ByteArray,
    onOpen: () -> Unit,
) {
    val name = attachment.fileName ?: "Image"
    val thumbnail by
        produceState<ImageBitmap?>(null, attachment) {
            value =
                try {
                    val bytes = load()
                    withContext(Dispatchers.Default) {
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    null
                }
        }
    val waiting = rememberInfiniteTransition(label = "Thumbnail")
    val glow by
        waiting.animateFloat(
            0.55f,
            1f,
            infiniteRepeatable(tween(700), RepeatMode.Reverse),
            label = "Thumbnail glow",
        )
    Box(
        Modifier.padding(top = 8.dp)
            .widthIn(max = 240.dp)
            .fillMaxWidth()
            .aspectRatio(4f / 3f)
            .clip(RoundedCornerShape(14.dp))
            .background(Alles.Surface.copy(alpha = if (thumbnail == null) glow else 1f))
            .pressable(onClick = onOpen, label = "Open $name")
    ) {
        val image = thumbnail
        if (image != null) {
            Image(image, name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}
