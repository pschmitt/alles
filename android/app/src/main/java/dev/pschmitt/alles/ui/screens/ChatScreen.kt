package dev.pschmitt.alles.ui.screens

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mikepenz.markdown.m3.Markdown
import dev.pschmitt.alles.R
import dev.pschmitt.alles.data.Repository
import dev.pschmitt.alles.data.db.ConversationEntity
import dev.pschmitt.alles.data.db.MessageEntity
import dev.pschmitt.alles.net.ChatAttachment
import dev.pschmitt.alles.net.ChatUpload
import dev.pschmitt.alles.net.readOnlyText
import dev.pschmitt.alles.ui.components.Divider
import dev.pschmitt.alles.ui.components.ItemMenu
import dev.pschmitt.alles.ui.components.MenuEntry
import dev.pschmitt.alles.ui.components.pressable
import dev.pschmitt.alles.ui.theme.Alles
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okio.BufferedSink
import okio.source

@Composable
fun ChatScreen(
    repository: Repository,
    conversationId: String?,
    onConversation: (String) -> Unit,
    onMessage: (String) -> Unit,
    readOnly: Boolean = false,
    sharedFiles: List<Uri> = emptyList(),
    onSharedFilesHandled: () -> Unit = {},
) {
    val conversations by
        repository.conversations().collectAsStateWithLifecycle(initialValue = emptyList())
    // No conversation picked: continue the latest, or start a fresh one.
    var current by rememberSaveable(conversationId) { mutableStateOf(conversationId) }
    LaunchedEffect(conversations, conversationId) {
        if (current == null)
            current = conversations.firstOrNull()?.id ?: UUID.randomUUID().toString()
    }
    val id = current ?: return
    val messages by
        repository.conversation(id).collectAsStateWithLifecycle(initialValue = emptyList())
    val drafts by repository.drafts.collectAsStateWithLifecycle()
    val failed by repository.failedMessages.collectAsStateWithLifecycle()
    val draft = drafts[id]
    var pending by remember(id) { mutableStateOf<PendingAttachmentMessage?>(null) }
    var selectedAttachment by remember(id) { mutableStateOf<AttachmentRequest?>(null) }
    val outgoing = pending
    val hasOutgoing =
        outgoing?.let { pendingMessage -> messages.any { it.id == pendingMessage.id } } == true
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    LaunchedEffect(id) { repository.syncChat(id) }
    LaunchedEffect(messages.size, draft?.length, outgoing?.id) {
        val count =
            messages.size +
                (if (outgoing != null && !hasOutgoing) 1 else 0) +
                (if (draft != null && (outgoing == null || hasOutgoing)) 1 else 0)
        if (count > 0) list.animateScrollToItem(count - 1)
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier.fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 12.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(Alles.Sky),
            ) {
                Text("H", style = MaterialTheme.typography.headlineSmall, color = Alles.Ink)
            }
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text("Hermes", style = MaterialTheme.typography.headlineSmall, color = Alles.Text)
                Text(
                    "Knows your home and your tasks",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Alles.Muted,
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.size(44.dp)
                        .clip(CircleShape)
                        .border(BorderStroke(1.5.dp, Alles.Outline), CircleShape)
                        .pressable(
                            onClick = {
                                val fresh = UUID.randomUUID().toString()
                                current = fresh
                                onConversation(fresh)
                            },
                            label = "New chat",
                        ),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "New chat", tint = Alles.Text)
            }
        }
        var showArchived by remember { mutableStateOf(false) }
        if (showArchived) {
            ArchivedSheet(
                repository = repository,
                onOpen = {
                    showArchived = false
                    current = it
                    onConversation(it)
                },
                onMessage = onMessage,
                onDismiss = { showArchived = false },
            )
        }
        // The same entries as the web app's chat menu.
        fun menuFor(conversation: ConversationEntity) =
            listOf(
                MenuEntry("Open", Icons.Rounded.ChatBubble) {
                    current = conversation.id
                    onConversation(conversation.id)
                },
                MenuEntry("Archive", Icons.Rounded.Archive) {
                    scope.launch {
                        runCatching { repository.archiveConversation(conversation.id, true) }
                            .onSuccess {
                                onMessage("Conversation archived")
                                if (conversation.id == id) current = null
                            }
                            .onFailure { onMessage(it.message ?: "Couldn't archive") }
                    }
                },
                Divider,
                MenuEntry("Delete", Icons.Rounded.Delete, danger = true) {
                    scope.launch {
                        runCatching { repository.deleteConversation(conversation.id) }
                            .onSuccess {
                                onMessage("Conversation deleted")
                                if (conversation.id == id) current = null
                            }
                            .onFailure { onMessage(it.message ?: "Couldn't delete") }
                    }
                },
            )
        if (conversations.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 8.dp),
            ) {
                items(conversations.take(12), key = { it.id }) { conversation ->
                    val selected = conversation.id == id
                    var menu by remember { mutableStateOf(false) }
                    ItemMenu(menu, { menu = false }, conversation.title, menuFor(conversation))
                    Text(
                        conversation.title,
                        maxLines = 1,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) Alles.Ink else Alles.TextSoft,
                        modifier =
                            Modifier.widthIn(max = 180.dp)
                                .clip(CircleShape)
                                .background(if (selected) Alles.Text else Alles.Surface)
                                .pressable(
                                    onClick = {
                                        current = conversation.id
                                        onConversation(conversation.id)
                                    },
                                    onLongClick = { menu = true },
                                )
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                    )
                }
                item(key = "archived") {
                    Text(
                        "Archived",
                        maxLines = 1,
                        style = MaterialTheme.typography.labelLarge,
                        color = Alles.Muted,
                        modifier =
                            Modifier.clip(CircleShape)
                                .border(BorderStroke(1.dp, Alles.Outline), CircleShape)
                                .pressable(
                                    onClick = { showArchived = true },
                                    label = "Archived chats",
                                )
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                    )
                }
            }
        }

        LazyColumn(
            state = list,
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f),
        ) {
            if (messages.isEmpty() && draft == null && outgoing == null) {
                item {
                    Column(
                        modifier = Modifier.fillParentMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Image(painterResource(R.drawable.hermes), null, Modifier.size(96.dp))
                        Text(
                            "Ask Hermes.",
                            style = MaterialTheme.typography.headlineMedium,
                            color = Alles.Text,
                        )
                    }
                }
            }
            items(messages, key = { it.id }) { message ->
                if (outgoing != null && outgoing.id == message.id) {
                    PendingAttachmentBubble(
                        outgoing,
                        { selectedAttachment = it },
                        showProgress = false,
                    )
                } else {
                    Bubble(
                        message,
                        repository = repository,
                        onOpenAttachment = { selectedAttachment = it },
                        failed = message.id in failed,
                        onRetry = { if (!readOnly) scope.launch { repository.retry(message) } },
                    )
                }
            }
            if (outgoing != null && !hasOutgoing) {
                item(key = outgoing.id) {
                    PendingAttachmentBubble(outgoing, { selectedAttachment = it })
                }
            }
            if (draft != null && (outgoing == null || hasOutgoing)) {
                item(key = "draft") {
                    if (draft.isEmpty()) Typing()
                    else
                        Bubble(
                            MessageEntity("draft", id, "assistant", draft, 0),
                            repository = repository,
                            onOpenAttachment = { selectedAttachment = it },
                            failed = false,
                            onRetry = {},
                        )
                }
            }
        }

        if (readOnly) {
            Text(
                readOnlyText("chat"),
                style = MaterialTheme.typography.bodyMedium,
                color = Alles.Muted,
                modifier =
                    Modifier.navigationBarsPadding()
                        .padding(start = 20.dp, end = 20.dp, bottom = 96.dp, top = 8.dp),
            )
        } else {
            Composer(
                conversationId = id,
                enabled = draft == null,
                sharedFiles = sharedFiles,
                onSharedFilesHandled = onSharedFilesHandled,
                onPending = { pending = it },
                onOpenAttachment = { selectedAttachment = it },
                onSend = { text, messageId, attachments ->
                    repository.send(id, text, messageId, attachments)
                },
                onMessage = onMessage,
                modifier =
                    Modifier.navigationBarsPadding()
                        .imePadding()
                        .padding(start = 20.dp, end = 20.dp, bottom = 96.dp, top = 8.dp),
            )
        }
    }
    selectedAttachment?.let { request ->
        ChatAttachmentDialog(request, { selectedAttachment = null }, onMessage)
    }
}

@Composable
private fun Bubble(
    message: MessageEntity,
    repository: Repository,
    onOpenAttachment: (AttachmentRequest) -> Unit,
    failed: Boolean,
    onRetry: () -> Unit,
) {
    val mine = message.role == "user"
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
    ) {
        Box(
            modifier =
                Modifier.widthIn(max = 300.dp)
                    .clip(
                        if (mine) RoundedCornerShape(24.dp, 24.dp, 6.dp, 24.dp)
                        else RoundedCornerShape(24.dp, 24.dp, 24.dp, 6.dp)
                    )
                    .background(if (mine) Alles.Lime else Alles.Surface)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            if (mine) {
                val attachments =
                    remember(message.attachmentsJson) {
                        runCatching {
                                repository.api.json.decodeFromString<List<ChatAttachment>>(
                                    message.attachmentsJson
                                )
                            }
                            .getOrDefault(emptyList())
                    }
                if (attachments.isEmpty()) {
                    Text(
                        message.content,
                        style = MaterialTheme.typography.bodyLarge,
                        color = Alles.Ink,
                    )
                } else {
                    val label = "Attachments: " + attachments.joinToString(", ") { it.name }
                    val caption =
                        if (message.content == label) ""
                        else message.content.removeSuffix("\n\n$label")
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (caption.isNotBlank()) {
                            Text(
                                caption,
                                style = MaterialTheme.typography.bodyLarge,
                                color = Alles.Ink,
                            )
                        }
                        attachments.forEachIndexed { index, file ->
                            SentAttachment(repository, message, index, file, onOpenAttachment)
                        }
                    }
                }
            } else {
                Markdown(message.content)
            }
        }
        if (failed) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier.padding(top = 6.dp).pressable(onClick = onRetry, label = "Retry"),
            ) {
                Icon(
                    Icons.Rounded.Refresh,
                    contentDescription = null,
                    tint = Alles.Coral,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    " Not sent · tap to retry",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Alles.Coral,
                )
            }
        }
    }
}

@Composable
private fun Typing() {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(8.dp)) {
        listOf(Alles.Muted, Alles.Faint, Alles.Outline).forEach {
            Box(Modifier.size(8.dp).clip(CircleShape).background(it))
        }
    }
}

private const val chatUploadLimit = 100L * 1024 * 1024
private const val chatFileLimit = 4

private data class ChatFile(
    val uri: Uri,
    val name: String,
    val size: Long?,
    val mimeType: String?,
) {
    val extension: String
        get() = name.substringAfterLast('.', "").lowercase()
}

private val chatFilesSaver =
    listSaver<List<ChatFile>, Any>(
        save = { files ->
            files.flatMap { listOf(it.uri, it.name, it.size ?: -1L, it.mimeType.orEmpty()) }
        },
        restore = { values ->
            values.chunked(4).map {
                ChatFile(
                    it[0] as Uri,
                    it[1] as String,
                    (it[2] as Long).takeIf { size -> size >= 0 },
                    (it[3] as String).takeIf(String::isNotEmpty),
                )
            }
        },
    )

@Composable
private fun Composer(
    conversationId: String,
    enabled: Boolean,
    sharedFiles: List<Uri>,
    onSharedFilesHandled: () -> Unit,
    onPending: (PendingAttachmentMessage?) -> Unit,
    onOpenAttachment: (AttachmentRequest) -> Unit,
    onSend: suspend (String, String, List<ChatUpload>) -> Boolean,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var text by rememberSaveable(conversationId) { mutableStateOf("") }
    var messageId by
        rememberSaveable(conversationId) { mutableStateOf(UUID.randomUUID().toString()) }
    var files by
        rememberSaveable(conversationId, stateSaver = chatFilesSaver) {
            mutableStateOf(emptyList())
        }
    var sending by remember(conversationId) { mutableStateOf(false) }
    var picking by remember(conversationId) { mutableStateOf(false) }
    val context = LocalContext.current
    val resolver = context.contentResolver
    val scope = rememberCoroutineScope()
    suspend fun addFiles(uris: List<Uri>) {
        val selection = uris.distinct().filter { uri -> files.none { it.uri == uri } }
        if (selection.isEmpty()) return
        if (files.size + selection.size > chatFileLimit) {
            onMessage("Attach up to 4 files totaling 100 MiB or less.")
            return
        }
        picking = true
        try {
            val picked =
                withContext(Dispatchers.IO) { selection.map { attachmentInfo(resolver, it) } }
            val allFiles = files + picked
            if (allFiles.sumOf { it.size ?: 0L } > chatUploadLimit) {
                onMessage("Attach up to 4 files totaling 100 MiB or less.")
            } else {
                files = allFiles
                messageId = UUID.randomUUID().toString()
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            onMessage(error.message ?: "Could not open the attachment.")
        } finally {
            picking = false
        }
    }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            scope.launch { addFiles(uris) }
        }
    LaunchedEffect(conversationId, sharedFiles) {
        if (sharedFiles.isNotEmpty()) {
            addFiles(sharedFiles)
            onSharedFilesHandled()
        }
    }
    val ready = enabled && !sending && !picking
    val canSend = ready && (text.isNotBlank() || files.isNotEmpty())
    val send: () -> Unit = {
        if (canSend) {
            sending = true
            val submittedText = text
            val submittedId = messageId
            val submittedFiles = files
            val outgoing =
                PendingAttachmentMessage(submittedId, submittedText.trim(), submittedFiles)
            text = ""
            files = emptyList()
            onPending(outgoing.takeIf { submittedFiles.isNotEmpty() })
            scope.launch {
                var accepted = false
                try {
                    val attachments = submittedFiles.mapIndexed { index, file ->
                        file.toUpload(resolver) {
                            if (index == submittedFiles.lastIndex) {
                                scope.launch {
                                    if (sending) onPending(outgoing.copy(uploading = false))
                                }
                            }
                        }
                    }
                    accepted = onSend(submittedText.trim(), submittedId, attachments)
                    if (accepted) {
                        messageId = UUID.randomUUID().toString()
                    } else {
                        files = submittedFiles
                        if (text.isBlank()) text = submittedText
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    files = submittedFiles
                    if (text.isBlank()) text = submittedText
                    onMessage(error.message ?: "Could not send the attachments.")
                } finally {
                    sending = false
                    onPending(
                        outgoing.copy(uploading = false, failed = true).takeIf {
                            !accepted && submittedFiles.isNotEmpty() && files.isNotEmpty()
                        }
                    )
                }
            }
        }
    }
    Column(modifier.fillMaxWidth()) {
        if (files.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(files, key = { it.uri.toString() }) { file ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier =
                            Modifier.widthIn(max = 240.dp)
                                .border(1.dp, Alles.Outline, CircleShape)
                                .padding(start = 5.dp),
                    ) {
                        Row(
                            modifier =
                                Modifier.weight(1f, fill = false)
                                    .clip(RoundedCornerShape(12.dp))
                                    .pressable(
                                        label = "Open ${file.name}",
                                        onClick = {
                                            onOpenAttachment(file.previewRequest())
                                        },
                                    )
                                    .height(44.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AttachmentPreview(file, resolver)
                            Text(
                                file.name,
                                color = Alles.Text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false).padding(start = 7.dp),
                            )
                        }
                        IconButton(
                            onClick = {
                                files = files - file
                                messageId = UUID.randomUUID().toString()
                            },
                            enabled = ready,
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Remove ${file.name}",
                                tint = Alles.Muted,
                            )
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = { picker.launch(arrayOf("*/*")) }, enabled = ready) {
                Icon(
                    Icons.Rounded.AttachFile,
                    contentDescription = "Attach files",
                    tint = Alles.Text,
                )
            }
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    messageId = UUID.randomUUID().toString()
                },
                placeholder = { Text("Ask Hermes anything") },
                shape = RoundedCornerShape(28.dp),
                maxLines = 5,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
                colors =
                    OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = Alles.Surface,
                        unfocusedContainerColor = Alles.Surface,
                        focusedBorderColor = Alles.Lime,
                        unfocusedBorderColor = Alles.Outline,
                    ),
                modifier = Modifier.weight(1f),
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.padding(start = 8.dp)
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(if (canSend) Alles.Lime else Alles.Faint)
                        .pressable(onClick = send, label = "Send", enabled = canSend),
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = "Send",
                    tint = Alles.Ink,
                )
            }
        }
    }
}

private val imageExtensions =
    setOf("avif", "bmp", "gif", "heic", "heif", "jpeg", "jpg", "png", "webp")
private val spreadsheetExtensions = setOf("csv", "tsv", "xls", "xlsx", "ods")
private val archiveExtensions = setOf("zip", "rar", "7z", "tar", "gz")

@Composable
private fun AttachmentPreview(file: ChatFile, resolver: ContentResolver) {
    val previewSize = 32.dp
    val pixels = with(LocalDensity.current) { previewSize.roundToPx().coerceAtLeast(1) }
    val isImage = file.mimeType?.startsWith("image/") == true || file.extension in imageExtensions
    val bitmap by
        produceState<ImageBitmap?>(null, file.uri, pixels) {
            value = null
            if (isImage) {
                value =
                    withContext(Dispatchers.IO) {
                        loadAttachmentPreview(resolver, file.uri, pixels)
                    }
            }
        }
    AttachmentArtwork(file.name, file.mimeType, bitmap)
}

@Composable
private fun AttachmentArtwork(name: String, mimeType: String?, bitmap: ImageBitmap?) {
    val extension = name.substringAfterLast('.', "").lowercase()
    val previewSize = 32.dp
    val pdf = mimeType.equals("application/pdf", ignoreCase = true) || extension == "pdf"
    Box(
        modifier =
            Modifier.size(previewSize)
                .clip(RoundedCornerShape(9.dp))
                .background(if (pdf) Alles.Coral.copy(alpha = 0.12f) else Alles.SurfaceHigh),
        contentAlignment = Alignment.Center,
    ) {
        val thumbnail = bitmap
        if (thumbnail != null) {
            Image(
                bitmap = thumbnail,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector =
                    when {
                        pdf -> Icons.Rounded.PictureAsPdf
                        extension in spreadsheetExtensions -> Icons.Rounded.TableChart
                        extension in archiveExtensions -> Icons.Rounded.FolderZip
                        else -> Icons.AutoMirrored.Rounded.InsertDriveFile
                    },
                contentDescription = null,
                tint = if (pdf) Alles.Coral else Alles.Muted,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

@Composable
private fun SentAttachment(
    repository: Repository,
    message: MessageEntity,
    index: Int,
    file: ChatAttachment,
    onOpenAttachment: (AttachmentRequest) -> Unit,
) {
    val context = LocalContext.current
    val thumbnail by
        produceState<ImageBitmap?>(null, repository, message.id, index, file.preview) {
            if (file.preview) {
                value =
                    try {
                        val bytes =
                            repository.api.chatThumbnail(message.conversationId, message.id, index)
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                    } catch (_: IOException) {
                        null
                    }
            }
        }
    Row(
        modifier =
            Modifier.clip(RoundedCornerShape(14.dp))
                .background(Alles.Ink.copy(alpha = 0.09f))
                .pressable(
                    label = "Open ${file.name}",
                    onClick = {
                        onOpenAttachment(
                            AttachmentRequest(file.name) {
                                fetchOriginal(context, repository, message, index, file)
                            }
                        )
                    },
                )
                .padding(5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        AttachmentArtwork(file.name, null, thumbnail)
        Text(
            file.name,
            color = Alles.Ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).padding(end = 5.dp),
        )
    }
}

private suspend fun fetchOriginal(
    context: Context,
    repository: Repository,
    message: MessageEntity,
    index: Int,
    attachment: ChatAttachment,
): AttachmentSource {
    val (target, mime) =
        withContext(Dispatchers.IO) {
            val root = File(context.cacheDir, "chat-attachments").apply { mkdirs() }
            val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
            root
                .listFiles()
                ?.filter { it.lastModified() < cutoff }
                ?.forEach { it.deleteRecursively() }
            val directory = File(root, UUID.randomUUID().toString()).apply { mkdir() }
            val name =
                attachment.name.substringAfterLast('/').substringAfterLast('\\').take(200).takeIf {
                    it.isNotBlank() && it != "." && it != ".."
                } ?: "attachment"
            val destination = File(directory, name)
            try {
                val type =
                    repository.api.downloadChatAttachment(
                        message.conversationId,
                        message.id,
                        index,
                        destination,
                    )
                destination to type
            } catch (error: Exception) {
                destination.delete()
                directory.delete()
                throw error
            }
        }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.chat-attachments", target)
    return AttachmentSource(uri, resolvedAttachmentType(mime, target.name))
}

private fun resolvedAttachmentType(mime: String?, name: String): String {
    val extension = name.substringAfterLast('.', "").lowercase()
    return mime?.takeIf { it.isNotEmpty() && it != "application/octet-stream" }
        ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
        ?: "application/octet-stream"
}

private fun openAttachmentUri(context: Context, source: AttachmentSource) {
    context.startActivity(
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(source.uri, source.mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    )
}

private data class AttachmentSource(val uri: Uri, val mime: String)

private class AttachmentRequest(val name: String, val load: suspend () -> AttachmentSource)

private fun ChatFile.previewRequest() =
    AttachmentRequest(name) {
        AttachmentSource(uri, resolvedAttachmentType(mimeType, name))
    }

private data class PendingAttachmentMessage(
    val id: String,
    val text: String,
    val files: List<ChatFile>,
    val uploading: Boolean = true,
    val failed: Boolean = false,
)

@Composable
private fun PendingAttachmentBubble(
    pending: PendingAttachmentMessage,
    onOpenAttachment: (AttachmentRequest) -> Unit,
    showProgress: Boolean = true,
) {
    val resolver = LocalContext.current.contentResolver
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        Column(
            modifier =
                Modifier.widthIn(max = 300.dp)
                    .clip(RoundedCornerShape(24.dp, 24.dp, 6.dp, 24.dp))
                    .background(Alles.Lime)
                    .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (pending.text.isNotBlank()) Text(pending.text, color = Alles.Ink)
            pending.files.forEach { file ->
                Row(
                    modifier =
                        Modifier.clip(RoundedCornerShape(12.dp))
                            .background(Alles.Ink.copy(alpha = 0.09f))
                            .pressable(
                                label = "Open ${file.name}",
                                onClick = { onOpenAttachment(file.previewRequest()) },
                            )
                            .padding(5.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AttachmentPreview(file, resolver)
                    Text(
                        file.name,
                        color = Alles.Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (showProgress) {
                Text(
                    when {
                        pending.failed -> "Not sent"
                        pending.uploading -> "Uploading files…"
                        else -> "Waiting for Hermes…"
                    },
                    color = Alles.Ink,
                    style = MaterialTheme.typography.labelSmall,
                )
                if (pending.uploading)
                    LinearProgressIndicator(
                        modifier = Modifier.widthIn(max = 125.dp),
                        color = Alles.Ink,
                        trackColor = Alles.Ink.copy(alpha = 0.18f),
                    )
            }
        }
    }
}

@Composable
private fun ChatAttachmentDialog(
    request: AttachmentRequest,
    onDismiss: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val resolver = context.contentResolver
    val scope = rememberCoroutineScope()
    val loaded by
        produceState<Result<AttachmentSource>?>(null, request) {
            value =
                try {
                    Result.success(request.load())
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Result.failure(error)
                }
        }
    val source = loaded?.getOrNull()
    val image by
        produceState<ImageBitmap?>(null, source) {
            value = source?.let { file ->
                withContext(Dispatchers.IO) {
                    when {
                        file.mime.startsWith("image/") ->
                            loadAttachmentPreview(resolver, file.uri, 480)
                        file.mime == "application/pdf" -> pdfPreview(resolver, file.uri)
                        else -> null
                    }
                }
            }
        }
    val download =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument(source?.mime ?: "application/octet-stream")
        ) { destination ->
            if (destination != null && source != null) {
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            val input = resolver.openInputStream(source.uri) ?: throw IOException()
                            input.use {
                                val output =
                                    resolver.openOutputStream(destination) ?: throw IOException()
                                output.use { itOut -> input.copyTo(itOut) }
                            }
                        }
                        onMessage("Attachment saved.")
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        onMessage("Could not save the attachment.")
                    }
                }
            }
        }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(request.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            val thumbnail = image
            if (thumbnail != null) {
                Image(
                    thumbnail,
                    request.name,
                    Modifier.fillMaxWidth().heightIn(max = 360.dp),
                    contentScale = ContentScale.Fit,
                )
            } else {
                Text(
                    when {
                        loaded == null -> "Opening attachment…"
                        source == null -> "This attachment is unavailable."
                        else -> "Open the file in another app for a full preview."
                    }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { download.launch(request.name) }, enabled = source != null) {
                Text("Download")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDismiss) { Text("Close") }
                if (source != null) {
                    TextButton(
                        onClick = {
                            try {
                                openAttachmentUri(context, source)
                            } catch (_: android.content.ActivityNotFoundException) {
                                onMessage("No app can open this file.")
                            } catch (_: SecurityException) {
                                onMessage("This attachment is no longer readable.")
                            }
                        }
                    ) {
                        Text("Open")
                    }
                }
            }
        },
    )
}

private fun pdfPreview(resolver: ContentResolver, uri: Uri): ImageBitmap? =
    try {
        resolver.openFileDescriptor(uri, "r")?.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                if (renderer.pageCount == 0) null
                else
                    renderer.openPage(0).use { page ->
                        val scale = 768.0 / maxOf(page.width, page.height)
                        Bitmap.createBitmap(
                                (page.width * scale).roundToInt().coerceAtLeast(1),
                                (page.height * scale).roundToInt().coerceAtLeast(1),
                                Bitmap.Config.ARGB_8888,
                            )
                            .apply {
                                eraseColor(android.graphics.Color.WHITE)
                                page.render(
                                    this,
                                    null,
                                    null,
                                    PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY,
                                )
                            }
                            .asImageBitmap()
                    }
            }
        }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

private fun loadAttachmentPreview(
    resolver: ContentResolver,
    uri: Uri,
    pixels: Int,
): ImageBitmap? =
    try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                val scale = minOf(1.0, pixels * 2.0 / maxOf(info.size.width, info.size.height))
                decoder.setTargetSize(
                    (info.size.width * scale).roundToInt().coerceAtLeast(1),
                    (info.size.height * scale).roundToInt().coerceAtLeast(1),
                )
            }
            .asImageBitmap()
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

private fun attachmentInfo(resolver: ContentResolver, uri: Uri): ChatFile =
    resolver
        .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
        ?.use { cursor ->
            if (!cursor.moveToFirst()) throw IOException("Could not read the attachment name.")
            val name =
                cursor.getString(0)?.trim()?.takeIf(String::isNotEmpty)
                    ?: throw IOException("Could not read the attachment name.")
            val size = if (cursor.isNull(1)) null else cursor.getLong(1).takeIf { it >= 0 }
            ChatFile(uri, name, size, resolver.getType(uri))
        } ?: throw IOException("Could not open the attachment.")

private fun ChatFile.toUpload(resolver: ContentResolver, onUploaded: () -> Unit): ChatUpload {
    val body =
        object : RequestBody() {
            override fun contentType() = "application/octet-stream".toMediaType()

            override fun contentLength() = size ?: -1L

            override fun writeTo(sink: BufferedSink) {
                val stream =
                    resolver.openInputStream(uri) ?: throw IOException("Could not open $name.")
                stream.source().use { source ->
                    var remaining = chatUploadLimit
                    while (true) {
                        val count = source.read(sink.buffer, minOf(remaining + 1, 8192))
                        if (count < 0) break
                        remaining -= count
                        if (remaining < 0)
                            throw IOException("Attachments must total 100 MiB or less.")
                        sink.emitCompleteSegments()
                    }
                }
                onUploaded()
            }
        }
    return ChatUpload(name, body)
}

/** Archived conversations, fetched on demand; open one or bring it back. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ArchivedSheet(
    repository: Repository,
    onOpen: (String) -> Unit,
    onMessage: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<dev.pschmitt.alles.net.Conversation>?>(null) }
    LaunchedEffect(Unit) {
        items =
            runCatching { repository.api.conversations(archived = true) }
                .onFailure { onMessage("Archived chats need a connection.") }
                .getOrDefault(emptyList())
    }
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Alles.Surface,
    ) {
        Column(
            Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp).navigationBarsPadding()
        ) {
            Text("Archived", style = MaterialTheme.typography.headlineSmall, color = Alles.Text)
            Spacer(Modifier.height(12.dp))
            val list = items
            when {
                list == null -> Text("Loading…", color = Alles.Muted)
                list.isEmpty() -> Text("Nothing archived.", color = Alles.Muted)
                else ->
                    list.forEach { conversation ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        ) {
                            Text(
                                conversation.title.ifBlank { "Untitled" },
                                color = Alles.Text,
                                maxLines = 1,
                                modifier =
                                    Modifier.weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .pressable(
                                            onClick = {
                                                scope.launch {
                                                    repository.syncChat(conversation.id)
                                                    onOpen(conversation.id)
                                                }
                                            },
                                            label = "Open",
                                        )
                                        .padding(vertical = 8.dp),
                            )
                            Text(
                                "Unarchive",
                                color = Alles.Lime,
                                style = MaterialTheme.typography.labelLarge,
                                modifier =
                                    Modifier.clip(RoundedCornerShape(12.dp))
                                        .pressable(
                                            onClick = {
                                                scope.launch {
                                                    runCatching {
                                                            repository.archiveConversation(
                                                                conversation.id,
                                                                false,
                                                            )
                                                        }
                                                        .onSuccess {
                                                            items = list.filterNot {
                                                                it.id == conversation.id
                                                            }
                                                            onMessage("Conversation unarchived")
                                                        }
                                                        .onFailure {
                                                            onMessage(
                                                                it.message ?: "Couldn't unarchive"
                                                            )
                                                        }
                                                }
                                            },
                                            label = "Unarchive",
                                        )
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                            )
                        }
                    }
            }
        }
    }
}
