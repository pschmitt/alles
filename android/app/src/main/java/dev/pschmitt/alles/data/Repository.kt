package dev.pschmitt.alles.data

import android.content.Context
import dev.pschmitt.alles.data.db.AllesDatabase
import dev.pschmitt.alles.data.db.CachedSnapshot
import dev.pschmitt.alles.data.db.ConversationEntity
import dev.pschmitt.alles.data.db.MessageEntity
import dev.pschmitt.alles.data.db.PendingAction
import dev.pschmitt.alles.net.AllesApi
import dev.pschmitt.alles.net.ApiException
import dev.pschmitt.alles.net.SendMessage
import dev.pschmitt.alles.net.Snapshot
import dev.pschmitt.alles.net.SnapshotFetch
import dev.pschmitt.alles.shortcuts.ShortcutPublisher
import dev.pschmitt.alles.sync.SyncWorker
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** What the screens render: the offline snapshot with queued actions applied. */
data class AppState(
    val snapshot: Snapshot?,
    val fetchedAt: Long?,
    val pending: List<PendingAction>,
    val online: Boolean,
) {
    val pendingTaskIds: Set<String> =
        pending.filter { it.kind == Kinds.TASK_CLOSE }.mapNotNull { it.targetId }.toSet()
    val pendingShortcutIds: Set<String> =
        pending.filter { it.kind == Kinds.RUN_SHORTCUT }.mapNotNull { it.targetId }.toSet()
}

object Kinds {
    const val RUN_SHORTCUT = "run_shortcut"
    const val TASK_CLOSE = "task_close"
    const val TASK_REOPEN = "task_reopen"
    const val TASK_ADD = "task_add"
    const val HOME_TOGGLE = "home_toggle"
}

class Repository(
    private val context: Context,
    private val db: AllesDatabase,
    val api: AllesApi,
    val session: SessionStore,
) {
    private val online = MutableStateFlow(true)
    private val refreshLock = Mutex()
    private val flushLock = Mutex()
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** One-off messages for a snackbar ("Couldn't run Good night: ..."). */
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    fun showNotification(title: String, body: String) {
        _messages.tryEmit(listOf(title, body).filter { it.isNotBlank() }.joinToString(" · "))
    }

    /** Reply text as it streams in, per conversation. */
    private val _drafts = MutableStateFlow<Map<String, String>>(emptyMap())
    val drafts: StateFlow<Map<String, String>> = _drafts.asStateFlow()

    private val _failedMessages = MutableStateFlow<Set<String>>(emptySet())
    val failedMessages: StateFlow<Set<String>> = _failedMessages.asStateFlow()

    val state: Flow<AppState> =
        combine(db.snapshots().observe(), db.outbox().observe(), online) { cached, pending, isOnline
            ->
            AppState(
                snapshot = cached?.let { decode(it.json) },
                fetchedAt = cached?.fetchedAt,
                pending = pending,
                online = isOnline,
            )
        }

    private fun decode(json: String): Snapshot? =
        runCatching { api.json.decodeFromString<Snapshot>(json) }.getOrNull()

    /** Fetch the snapshot (conditional). False when offline or rejected. */
    suspend fun refresh(): Boolean = refreshLock.withLock {
        if (session.token.value == null) return false
        val cached = db.snapshots().get()
        try {
            when (val result = api.snapshot(cached?.etag)) {
                is SnapshotFetch.Fresh -> {
                    db.snapshots()
                        .put(
                            CachedSnapshot(
                                json = result.json,
                                etag = result.etag,
                                fetchedAt = now(),
                            )
                        )
                    decode(result.json)?.let { ShortcutPublisher.publish(context, it.shortcuts) }
                }
                SnapshotFetch.NotModified -> db.snapshots().touch(now())
            }
            online.value = true
            true
        } catch (e: ApiException) {
            if (e.unauthorized) signOutLocally()
            false
        } catch (_: java.io.IOException) {
            online.value = false
            false
        }
    }

    fun markOffline() {
        online.value = false
    }

    // --- Outbox -------------------------------------------------------------

    suspend fun enqueue(kind: String, params: JsonObject, targetId: String?) {
        db.outbox()
            .add(
                PendingAction(
                    id = UUID.randomUUID().toString(),
                    kind = kind,
                    paramsJson = params.toString(),
                    targetId = targetId,
                    createdAt = now(),
                )
            )
        SyncWorker.kick(context)
    }

    suspend fun runShortcut(id: String) =
        enqueue(Kinds.RUN_SHORTCUT, buildJsonObject { put("shortcutId", id) }, id)

    suspend fun closeTask(id: String) =
        enqueue(Kinds.TASK_CLOSE, buildJsonObject { put("taskId", id) }, id)

    suspend fun addTask(text: String) =
        enqueue(Kinds.TASK_ADD, buildJsonObject { put("text", text) }, null)

    /**
     * Upload queued actions in order. Returns false when it stopped on a transient failure (the
     * worker retries with backoff).
     */
    suspend fun flush(): Boolean = flushLock.withLock {
        var changed = false
        for (action in db.outbox().all()) {
            val params = api.json.decodeFromString<JsonObject>(action.paramsJson)
            try {
                val result = api.action(action.id, action.kind, params, action.createdAt)
                db.outbox().remove(action.id)
                changed = true
                if (result.status != "done") {
                    _messages.tryEmit(
                        "Couldn't ${describe(action)}: ${result.error ?: result.status}"
                    )
                }
            } catch (e: ApiException) {
                if (e.unauthorized) {
                    signOutLocally()
                    return false
                }
                if (e.permanent) {
                    db.outbox().remove(action.id)
                    _messages.tryEmit("Couldn't ${describe(action)}")
                } else {
                    db.outbox().failed(action.id, e.message)
                    online.value = true
                    return false
                }
            } catch (e: java.io.IOException) {
                db.outbox().failed(action.id, e.message)
                online.value = false
                return false
            }
        }
        if (changed) refresh()
        true
    }

    private fun describe(action: PendingAction): String =
        when (action.kind) {
            Kinds.RUN_SHORTCUT -> "run ${action.targetId}"
            Kinds.TASK_CLOSE -> "complete the task"
            Kinds.TASK_ADD -> "add the task"
            else -> "sync a change"
        }

    // --- Chat ---------------------------------------------------------------

    fun conversations(): Flow<List<ConversationEntity>> = db.chat().conversations()

    fun conversation(id: String): Flow<List<MessageEntity>> = db.chat().messages(id)

    suspend fun syncChat(conversationId: String? = null) {
        runCatching {
            val conversations = api.conversations()
            db.chat()
                .putConversations(
                    conversations.map { ConversationEntity(it.id, it.title, it.updatedAt) }
                )
            val ids = listOfNotNull(conversationId).ifEmpty { conversations.take(3).map { it.id } }
            for (id in ids) {
                val messages = api.messages(id)
                db.chat()
                    .putMessages(
                        messages.map {
                            MessageEntity(
                                it.id,
                                it.conversationId,
                                it.role,
                                it.content,
                                it.createdAt,
                            )
                        }
                    )
            }
        }
    }

    /** Send and stream the reply. The user's message stays visible if it fails. */
    suspend fun send(
        conversationId: String,
        text: String,
        messageId: String = UUID.randomUUID().toString(),
    ) {
        val now = now()
        db.chat()
            .putMessages(
                listOf(MessageEntity(messageId, conversationId, "user", text, now, pending = true))
            )
        db.chat().addConversation(ConversationEntity(conversationId, text.take(60), now))
        _failedMessages.update { it - messageId }
        _drafts.update { it + (conversationId to "") }
        try {
            api.sendMessage(SendMessage(messageId, conversationId, text)).collect { event ->
                when (event.type) {
                    "delta" ->
                        _drafts.update {
                            it +
                                (conversationId to
                                    (it[conversationId].orEmpty() + event.text.orEmpty()))
                        }
                    "done" ->
                        event.message?.let { reply ->
                            db.chat()
                                .putMessages(
                                    listOf(
                                        MessageEntity(messageId, conversationId, "user", text, now),
                                        MessageEntity(
                                            reply.id,
                                            reply.conversationId,
                                            reply.role,
                                            reply.content,
                                            reply.createdAt,
                                        ),
                                    )
                                )
                        }
                    "error" -> {
                        _failedMessages.update { it + messageId }
                        _messages.tryEmit(event.errorText ?: "Hermes is unavailable")
                    }
                }
            }
        } catch (_: Exception) {
            _failedMessages.update { it + messageId }
            online.value = false
        } finally {
            _drafts.update { it - conversationId }
        }
    }

    suspend fun retry(message: MessageEntity) =
        send(message.conversationId, message.content, message.id)

    // --- Session ------------------------------------------------------------

    suspend fun signOut() {
        runCatching { api.unsubscribePush() }
        runCatching { api.logout() }
        signOutLocally()
    }

    private suspend fun signOutLocally() {
        session.signOut()
        db.snapshots().clear()
        db.outbox().clear()
        db.chat().clearMessages()
        db.chat().clearConversations()
        ShortcutPublisher.publish(context, emptyList())
    }

    private fun now() = System.currentTimeMillis()
}
