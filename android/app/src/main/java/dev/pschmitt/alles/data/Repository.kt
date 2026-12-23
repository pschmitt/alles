package dev.pschmitt.alles.data

import android.content.Context
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.room.Room
import dev.pschmitt.alles.data.db.AllesDatabase
import dev.pschmitt.alles.data.db.CachedSnapshot
import dev.pschmitt.alles.data.db.ConversationEntity
import dev.pschmitt.alles.data.db.MessageEntity
import dev.pschmitt.alles.data.db.PendingAction
import dev.pschmitt.alles.net.AllesApi
import dev.pschmitt.alles.net.ApiException
import dev.pschmitt.alles.net.ChatUpload
import dev.pschmitt.alles.net.HomeLayoutSection
import dev.pschmitt.alles.net.LiveEvent
import dev.pschmitt.alles.net.Profile
import dev.pschmitt.alles.net.ProfileSettings
import dev.pschmitt.alles.net.ProfileUpdate
import dev.pschmitt.alles.net.PushPayload
import dev.pschmitt.alles.net.SendMessage
import dev.pschmitt.alles.net.Shortcut
import dev.pschmitt.alles.net.Snapshot
import dev.pschmitt.alles.net.SnapshotFetch
import dev.pschmitt.alles.net.Tile
import dev.pschmitt.alles.net.TokenResponse
import dev.pschmitt.alles.net.TvOverview
import dev.pschmitt.alles.push.Notifications
import dev.pschmitt.alles.shortcuts.ShortcutPublisher
import dev.pschmitt.alles.sync.SyncWorker
import java.util.UUID
import kotlinx.coroutines.CancellationException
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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** What the screens render: the offline snapshot with queued actions applied. */
data class AppState(
    val snapshot: Snapshot?,
    val fetchedAt: Long?,
    val pending: List<PendingAction>,
    val online: Boolean,
    /** Online, but the server is restarting or down ("Reconnecting"). */
    val serverDown: Boolean = false,
    /** The last refresh reached the server, but it could not answer. */
    val refreshFailed: Boolean = false,
    /** Actions given up on, until the person retries or discards them. */
    val failed: List<PendingAction> = emptyList(),
) {
    val pendingTaskIds: Set<String> =
        pending.filter { it.kind == Kinds.TASK_CLOSE }.mapNotNull { it.targetId }.toSet()
    val pendingShortcutIds: Set<String> =
        pending.filter { it.kind == Kinds.RUN_SHORTCUT }.mapNotNull { it.targetId }.toSet()
}

/** The text of a task being added. */
val PendingAction.addedText: String?
    get() =
        if (kind != Kinds.TASK_ADD) null
        else
            runCatching {
                    Json.parseToJsonElement(paramsJson)
                        .jsonObject["text"]
                        ?.jsonPrimitive
                        ?.contentOrNull
                }
                .getOrNull()

object Kinds {
    const val RUN_SHORTCUT = "run_shortcut"
    const val TASK_CLOSE = "task_close"
    const val TASK_REOPEN = "task_reopen"
    const val TASK_ADD = "task_add"
    const val GROCERY_PLACE = "grocery_place"
    const val TILE_CONTROL = "tile_control"
    const val HOME_TOGGLE = "home_toggle"
    const val ENTITY_CONTROL = "entity_control"
}

class Repository(
    private val context: Context,
    private val db: AllesDatabase,
    val api: AllesApi,
    val session: SessionStore,
    val impersonating: Boolean = false,
) {
    /** How the last contact with the server went. */
    private data class Reach(
        val online: Boolean = true,
        val serverDown: Boolean = false,
        val refreshFailed: Boolean = false,
    )

    private val reach = MutableStateFlow(Reach())
    private val refreshLock = Mutex()
    private val flushLock = Mutex()
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** One-off messages for a snackbar ("Couldn't run Good night: ..."). */
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _notifications = MutableSharedFlow<LiveEvent>(extraBufferCapacity = 8)
    val notifications: SharedFlow<LiveEvent> = _notifications.asSharedFlow()

    fun showNotification(event: LiveEvent) {
        if (
            event.url != "alles://location" &&
                (event.actions.isNotEmpty() || event.options != null || event.url != null)
        ) {
            _notifications.tryEmit(event)
        } else {
            _messages.tryEmit(
                listOfNotNull(event.title, event.body)
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
            )
        }
    }

    /** Reply text as it streams in, per conversation. */
    private val _drafts = MutableStateFlow<Map<String, String>>(emptyMap())
    val drafts: StateFlow<Map<String, String>> = _drafts.asStateFlow()

    private val _failedMessages = MutableStateFlow<Set<String>>(emptySet())
    val failedMessages: StateFlow<Set<String>> = _failedMessages.asStateFlow()

    /**
     * Messages on their way right now. A stored one that is `pending` but not in here was never
     * confirmed, for example because the app was closed.
     */
    private val _sendingMessages = MutableStateFlow<Set<String>>(emptySet())
    val sendingMessages: StateFlow<Set<String>> = _sendingMessages.asStateFlow()

    private val _tv =
        MutableStateFlow(
            session.tvCache?.let {
                runCatching { api.json.decodeFromString<TvOverview>(it) }.getOrNull()
            }
        )

    private val _pendingHome =
        MutableStateFlow(
            session.pendingHomeLayout?.let {
                runCatching { api.json.decodeFromString<List<HomeLayoutSection>>(it) }.getOrNull()
            }
        )

    /**
     * Home's layout as edited on this phone and not on the server yet (edited offline). Home shows
     * it instead of the server's until [flushHome] saves it.
     */
    val pendingHome: StateFlow<List<HomeLayoutSection>?> = _pendingHome.asStateFlow()

    /** Keep an edited Home layout on this phone and send it once online. */
    fun queueHomeLayout(layout: List<HomeLayoutSection>) {
        session.pendingHomeLayout = api.json.encodeToString(layout)
        _pendingHome.value = layout
        SyncWorker.upload(context)
    }

    /** The editor saved the layout on the server itself: nothing is pending any more. */
    fun homeLayoutSaved() {
        session.pendingHomeLayout = null
        _pendingHome.value = null
    }

    /**
     * Send the Home layout edited offline. The latest edit wins over the server's layout. False to
     * try again later (offline).
     */
    suspend fun flushHome(): Boolean {
        val layout = _pendingHome.value ?: return true
        if (session.token.value == null) return true
        val user =
            decode(db.snapshots().get()?.json ?: return false)?.user?.username ?: return false
        repeat(2) {
            try {
                val current = api.profile(user)
                api.saveProfile(user, ProfileUpdate(current.version, homeLayout = layout))
                // Edited again meanwhile: that one goes next time.
                if (_pendingHome.value == layout) homeLayoutSaved()
                _messages.tryEmit("Saved your offline changes to Home")
                return true
            } catch (e: ApiException) {
                if (e.serverDown || e.code == 429) return false
                // 409: the profile moved on between reading and writing; read again.
                if (e.code != 409) {
                    homeLayoutSaved()
                    _messages.tryEmit("Couldn't save your offline changes to Home: ${e.message}")
                    return true
                }
            } catch (_: java.io.IOException) {
                return false
            }
        }
        return false
    }

    /** The last TV overview, kept for offline use; the TV screen and the palette read it. */
    val tv: StateFlow<TvOverview?> = _tv.asStateFlow()

    /** Fetch the TV overview and keep it. False when it could not be fetched. */
    suspend fun refreshTv(): Boolean =
        try {
            val fresh = api.tv()
            session.tvCache = api.json.encodeToString(fresh)
            _tv.value = fresh
            true
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }

    /** Live Home Assistant states for the entities on Home (started while the app is in front). */
    val live =
        HaLive(
            session,
            kotlinx.coroutines.CoroutineScope(
                kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
            ),
        )

    val state: Flow<AppState>
        get() =
            combine(baseState, _pendingHome) { state, pending ->
                // A layout edited offline shows until the server has it.
                if (pending == null) state
                else state.copy(snapshot = state.snapshot?.copy(homeLayout = pending))
            }

    private val baseState: Flow<AppState> =
        combine(db.snapshots().observe(), db.outbox().observe(), reach, live.states) {
            cached,
            actions,
            reach,
            liveStates ->
            val decoded = cached?.let { decode(it.json) }
            if (decoded != null) live.watch(decoded.homeEntities())
            AppState(
                snapshot = decoded?.withLive(liveStates),
                fetchedAt = cached?.fetchedAt,
                pending = actions.filter { it.failedAt == null },
                online = reach.online,
                serverDown = reach.serverDown,
                refreshFailed = reach.refreshFailed,
                failed = actions.filter { it.failedAt != null },
            )
        }

    /** A server that is restarting or down counts as offline, like on the web. */
    private fun reachable(reached: Boolean, down: Boolean = false) {
        reach.update { it.copy(online = reached, serverDown = down) }
    }

    private fun decode(json: String): Snapshot? =
        runCatching { api.json.decodeFromString<Snapshot>(json) }.getOrNull()

    /** The entities on Home whose states Home Assistant streams to [live]. */
    private fun Snapshot.homeEntities(): Set<String> =
        (shortcuts.mapNotNull { it.state?.entityId ?: it.stateEntity } +
                sensors.map { it.entityId })
            .toSet()

    /** The snapshot with Home Assistant's live states for its tiles and sensors. */
    private fun Snapshot.withLive(live: Map<String, HaLive.Entity>): Snapshot {
        if (live.isEmpty()) return this
        return copy(
            shortcuts =
                shortcuts.map { shortcut ->
                    val state = shortcut.state ?: return@map shortcut
                    val entity = live[state.entityId] ?: return@map shortcut
                    val on = entity.state == "on"
                    shortcut.copy(
                        state = state.copy(state = entity.state ?: state.state),
                        controls =
                            shortcut.controls.map { control ->
                                val brightness = entity.brightness
                                if (control.id == "brightness" && on && brightness != null)
                                    control.copy(value = (minOf(brightness, 255) * 100 + 127) / 255)
                                else control
                            },
                    )
                },
            sensors =
                sensors.map { sensor ->
                    live[sensor.entityId]?.state?.let { sensor.copy(state = it) } ?: sensor
                },
        )
    }

    /**
     * Send a setting changed on this phone to the profile, now or at the next refresh when offline.
     * Only the changed fields are sent, so an admin's change to another setting survives.
     */
    suspend fun pushSettings(vararg fields: String) {
        session.unsentSettings = session.unsentSettings + fields
        uploadSettings()
    }

    private suspend fun uploadSettings(): Boolean {
        val unsent = session.unsentSettings
        if (unsent.isEmpty() || session.token.value == null) return true
        val user =
            decode(db.snapshots().get()?.json ?: return false)?.user?.username ?: return false
        repeat(2) {
            try {
                val current = api.profile(user)
                var settings = current.settings
                if (LOCATION_SHARING in unsent) {
                    settings = settings.copy(locationSharing = session.automaticLocationSharing)
                }
                if (DEVICE_SHARING in unsent) {
                    settings = settings.copy(deviceSharing = session.automaticDeviceSharing)
                }
                api.saveProfile(user, ProfileUpdate(current.version, settings = settings))
                session.unsentSettings = emptySet()
                return true
            } catch (e: ApiException) {
                // A restarting server: keep the settings for the next try.
                if (e.serverDown || e.code == 429) return false
                // 409: the profile moved on between reading and writing; read again.
                if (e.code != 409) {
                    session.unsentSettings = emptySet()
                    _messages.tryEmit("Couldn't save your settings on the server")
                    return false
                }
            } catch (_: java.io.IOException) {
                return false
            }
        }
        return false
    }

    /** Apply settings from the server, except fields this phone has not sent yet. */
    private fun applySettings(settings: ProfileSettings) {
        val unsent = session.unsentSettings
        if (
            LOCATION_SHARING !in unsent &&
                settings.locationSharing != session.automaticLocationSharing
        ) {
            session.automaticLocationSharing = settings.locationSharing
            if (settings.locationSharing) SyncWorker.kick(context)
        }
        if (DEVICE_SHARING !in unsent && settings.deviceSharing != session.automaticDeviceSharing) {
            session.automaticDeviceSharing = settings.deviceSharing
            if (settings.deviceSharing) SyncWorker.kick(context)
        }
    }

    /** Save the order of the tab bar (tab ids, `home` for Home). */
    suspend fun saveTabOrder(order: List<String>) {
        val user = decode(db.snapshots().get()?.json ?: return)?.user?.username ?: return
        repeat(2) {
            try {
                val current = api.profile(user)
                api.saveProfile(user, ProfileUpdate(current.version, tabOrder = order))
                refresh()
                return
            } catch (e: ApiException) {
                if (e.code != 409) {
                    _messages.tryEmit("Couldn't save the tab order")
                    return
                }
            } catch (_: java.io.IOException) {
                _messages.tryEmit("Couldn't save the tab order while offline")
                return
            }
        }
    }

    /** Replace the user's Home tiles (or, for admins, anyone's via [user]). */
    suspend fun saveTiles(user: String, version: Long, tiles: List<Tile>): Profile {
        val saved = api.saveProfile(user, ProfileUpdate(version, shortcuts = tiles))
        refresh()
        return saved
    }

    /** Fetch the snapshot (conditional). False when offline or rejected. */
    suspend fun refresh(): Boolean = refreshLock.withLock {
        if (session.token.value == null) return false
        uploadSettings()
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
                    if (!impersonating)
                        decode(result.json)?.let {
                            ShortcutPublisher.publish(context, it.shortcuts)
                            applySettings(it.settings)
                        }
                }
                SnapshotFetch.NotModified -> db.snapshots().touch(now())
            }
            reach.value = Reach()
            if (!haChecked) loadHaDirect()
            true
        } catch (e: ApiException) {
            // A user removed from the server gets a 403 here, and loses the offline copy too.
            if (e.unauthorized || e.refusedByServer) signOutLocally()
            if (e.serverDown) reachable(false, down = true)
            else reach.value = Reach(refreshFailed = true)
            false
        } catch (_: java.io.IOException) {
            reachable(false)
            false
        }
    }

    /** Asked once per run: Home Assistant's address and token, kept for calling it directly. */
    private var haChecked = false

    private suspend fun loadHaDirect() {
        try {
            val access = api.haDirect()
            session.haDirect = access.url to access.token
            haChecked = true
            // New credentials: reconnect the live states with them.
            live.reconnect()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: ApiException) {
            // Refused (no token of one's own, no Home tab): the outbox it is.
            if (e.permanent) {
                session.haDirect = null
                haChecked = true
            }
        } catch (_: java.io.IOException) {
            // Unreachable: keep what we have and ask next time.
        }
    }

    fun markOffline() {
        reachable(false, down = reach.value.serverDown)
    }

    // --- Outbox -------------------------------------------------------------

    /** Queues an action and returns its ID. */
    suspend fun enqueue(kind: String, params: JsonObject, targetId: String?): String {
        val id = UUID.randomUUID().toString()
        db.outbox()
            .add(
                PendingAction(
                    id = id,
                    kind = kind,
                    paramsJson = params.toString(),
                    targetId = targetId,
                    createdAt = now(),
                )
            )
        if (impersonating) flush() else SyncWorker.upload(context)
        return id
    }

    /**
     * Takes back a completion: while it is still queued it is dropped, once sent the task is
     * reopened. The flush lock makes sure it is not being sent at that moment.
     */
    suspend fun undoClose(actionId: String, taskId: String) {
        val dropped = flushLock.withLock {
            val queued = db.outbox().all().any { it.id == actionId }
            if (queued) db.outbox().remove(actionId)
            queued
        }
        if (!dropped) enqueue(Kinds.TASK_REOPEN, buildJsonObject { put("taskId", taskId) }, taskId)
    }

    suspend fun runShortcut(id: String) =
        enqueue(Kinds.RUN_SHORTCUT, buildJsonObject { put("shortcutId", id) }, id)

    suspend fun controlTile(shortcutId: String, entityId: String, control: String, value: Int?) =
        enqueue(
            Kinds.TILE_CONTROL,
            buildJsonObject {
                put("shortcutId", shortcutId)
                put("entityId", entityId)
                put("control", control)
                if (value != null) put("value", value)
            },
            shortcutId,
        )

    suspend fun controlEntity(entityId: String, control: String, value: Int?) =
        enqueue(
            Kinds.ENTITY_CONTROL,
            buildJsonObject {
                put("entityId", entityId)
                put("control", control)
                if (value != null) put("value", value)
            },
            entityId,
        )

    suspend fun closeTask(id: String) =
        enqueue(Kinds.TASK_CLOSE, buildJsonObject { put("taskId", id) }, id)

    suspend fun addTask(text: String, groceries: Boolean = false, sectionId: String? = null) =
        enqueue(
            Kinds.TASK_ADD,
            buildJsonObject {
                put("text", text)
                if (groceries) put("groceries", true)
                if (sectionId != null) put("sectionId", sectionId)
            },
            null,
        )

    suspend fun placeGrocery(taskId: String, sectionId: String?, beforeTaskId: String?) =
        enqueue(
            Kinds.GROCERY_PLACE,
            buildJsonObject {
                put("taskId", taskId)
                put("sectionId", sectionId)
                put("beforeTaskId", beforeTaskId)
            },
            taskId,
        )

    /**
     * Upload queued actions in order. Returns false when it stopped on a transient failure (the
     * worker retries with backoff).
     */
    suspend fun flush(): Boolean = flushLock.withLock {
        val homeSent = flushHome()
        val access = session.haDirect
        // Home Assistant tiles' actions, for sending them to Home Assistant directly.
        var shortcuts: List<Shortcut>? = null
        val sender =
            OutboxSender(
                outbox = db.outbox(),
                now = ::now,
                callFor = { action ->
                    val tiles =
                        shortcuts
                            ?: db.snapshots()
                                .get()
                                ?.let { decode(it.json) }
                                ?.shortcuts
                                .orEmpty()
                                .also { shortcuts = it }
                    HaDirect.callFor(action.kind, params(action)) { id ->
                        tiles.firstOrNull { it.id == id }?.action
                    }
                },
                direct =
                    access?.let { (url, token) -> { call -> HaDirect.send(url, token, call) } },
                server = { api.action(it.id, it.kind, params(it), it.createdAt) },
                onFailed = ::actionFailed,
            )
        val result = sender.run()
        val error = result.error
        if (error is ApiException && error.unauthorized) {
            signOutLocally()
            return false
        }
        if (error is ApiException) reachable(!error.serverDown, down = error.serverDown)
        else if (error != null) reachable(false)
        if (result.changed && error == null) {
            // A direct call skipped alles: give the change a moment to reach it, else the
            // snapshot still shows the old state (its live event refreshes too).
            if (result.sentDirectly) kotlinx.coroutines.delay(1_500)
            refresh()
        }
        homeSent && error == null
    }

    private fun params(action: PendingAction): JsonObject =
        api.json.decodeFromString<JsonObject>(action.paramsJson)

    private suspend fun actionFailed(action: PendingAction, reason: String) {
        val text = "Couldn't ${describe(action)}: $reason"
        // Nobody sees a snackbar while the app is closed.
        if (impersonating || inFront()) _messages.tryEmit(text)
        else Notifications.show(context, failureNotice(action.id, text))
    }

    private fun inFront() =
        ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    private fun failureNotice(id: String, text: String) =
        PushPayload(
            type = "notification",
            title = "Alles couldn't do something",
            body = text,
            tag = "action-$id",
        )

    /** Queue a failed action again, as a new one. */
    suspend fun retryFailed(id: String) {
        db.outbox().retry(id, UUID.randomUUID().toString(), now())
        if (impersonating) flush() else SyncWorker.upload(context)
    }

    suspend fun discardFailed(id: String) = db.outbox().remove(id)

    /** What an action does, in words, with the names from the last snapshot. */
    fun describe(action: PendingAction, snapshot: Snapshot?): String {
        val tile = snapshot?.shortcuts?.firstOrNull { it.id == action.targetId }?.title
        val task =
            (snapshot?.tasks.orEmpty() + snapshot?.groceries.orEmpty())
                .firstOrNull { it.id == action.targetId }
                ?.content
        return when (action.kind) {
            Kinds.TILE_CONTROL -> if (tile != null) "control $tile" else "apply the tile control"
            Kinds.ENTITY_CONTROL -> "control ${action.targetId}"
            Kinds.RUN_SHORTCUT -> "run ${tile ?: "the tile"}"
            Kinds.TASK_CLOSE -> "complete ${task?.let { "“$it”" } ?: "the task"}"
            Kinds.TASK_REOPEN -> "reopen ${task?.let { "“$it”" } ?: "the task"}"
            Kinds.TASK_ADD -> "add ${action.addedText?.let { "“$it”" } ?: "the task"}"
            Kinds.GROCERY_PLACE -> "move ${task?.let { "“$it”" } ?: "the grocery item"}"
            else -> "sync a change"
        }
    }

    private suspend fun describe(action: PendingAction): String =
        describe(action, db.snapshots().get()?.let { decode(it.json) })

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
            // Keep brand-new local ones that the server has not stored yet.
            db.chat().pruneConversations(conversations.map { it.id }, now() - 60_000)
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
                                attachmentsJson = api.json.encodeToString(it.attachments),
                            )
                        }
                    )
            }
        }
    }

    /** Archive (or bring back) a conversation; it leaves the list here right away. */
    suspend fun archiveConversation(id: String, archived: Boolean) {
        api.archiveConversation(id, archived)
        if (archived) db.chat().removeConversation(id) else syncChat(id)
    }

    suspend fun deleteConversation(id: String) {
        api.deleteConversation(id)
        db.chat().removeMessagesOf(id)
        db.chat().removeConversation(id)
    }

    /** Send and stream the reply. The user's message stays visible if it fails. */
    suspend fun send(
        conversationId: String,
        text: String,
        messageId: String = UUID.randomUUID().toString(),
        attachments: List<ChatUpload> = emptyList(),
    ): Boolean {
        val display =
            if (attachments.isEmpty()) text
            else {
                listOf(text, "Attachments: " + attachments.joinToString(", ") { it.name.trim() })
                    .filter { it.isNotEmpty() }
                    .joinToString("\n\n")
            }
        val uploaded = attachments.isNotEmpty()
        _sendingMessages.update { it + messageId }
        var accepted = false
        val now = now()
        if (!uploaded) {
            db.chat()
                .putMessages(
                    listOf(
                        MessageEntity(
                            messageId,
                            conversationId,
                            "user",
                            display,
                            now,
                            pending = true,
                        )
                    )
                )
            db.chat().addConversation(ConversationEntity(conversationId, display.take(60), now))
        }
        _failedMessages.update { it - messageId }
        _drafts.update { it + (conversationId to "") }
        try {
            api.sendMessage(SendMessage(messageId, conversationId, text), attachments).collect {
                event ->
                if (uploaded && !accepted) {
                    db.chat()
                        .putMessages(
                            listOf(MessageEntity(messageId, conversationId, "user", display, now))
                        )
                    db.chat()
                        .addConversation(ConversationEntity(conversationId, display.take(60), now))
                    accepted = true
                }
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
                                        MessageEntity(
                                            messageId,
                                            conversationId,
                                            "user",
                                            display,
                                            now,
                                        ),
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
                        if (!uploaded) _failedMessages.update { it + messageId }
                        _messages.tryEmit(event.errorText ?: "Hermes is unavailable")
                    }
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if (!uploaded) _failedMessages.update { it + messageId }
            if (error !is ApiException || error.serverDown) markOffline()
            if (uploaded) {
                val reason = (error as? ApiException)?.readable
                _messages.tryEmit(reason ?: "Could not send the attachments. Try again.")
            }
        } finally {
            _drafts.update { it - conversationId }
            _sendingMessages.update { it - messageId }
        }
        if (uploaded && accepted) syncChat(conversationId)
        return !uploaded || accepted
    }

    suspend fun retry(message: MessageEntity) =
        send(message.conversationId, message.content, message.id)

    // --- Session ------------------------------------------------------------

    fun impersonated(result: TokenResponse): Repository {
        val temporary = SessionStore(context, temporary = true)
        temporary.setServerUrl(session.serverUrl)
        temporary.signIn(result.token, result.user.displayName)
        return Repository(
            context,
            Room.inMemoryDatabaseBuilder(context, AllesDatabase::class.java).build(),
            AllesApi(temporary),
            temporary,
            impersonating = true,
        )
    }

    fun closeImpersonation() {
        if (impersonating) {
            session.signOut()
            db.close()
        }
    }

    suspend fun signOut() {
        if (!impersonating) runCatching { api.unsubscribePush() }
        runCatching { api.logout() }
        signOutLocally()
    }

    private suspend fun signOutLocally() {
        _tv.value = null
        db.snapshots().clear()
        db.outbox().clear()
        db.chat().clearMessages()
        db.chat().clearConversations()
        if (!impersonating) ShortcutPublisher.publish(context, emptyList())
        session.signOut()
    }

    private fun now() = System.currentTimeMillis()

    companion object {
        const val LOCATION_SHARING = "locationSharing"
        const val DEVICE_SHARING = "deviceSharing"
    }
}
