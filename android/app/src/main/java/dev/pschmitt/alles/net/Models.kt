package dev.pschmitt.alles.net

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

// Wire models of alles-server's /api/v1. Unknown fields are ignored, so the
// server can add fields without breaking installed apps.

@Serializable
data class Me(
    val username: String,
    val displayName: String,
    val connectors: Connectors = Connectors(),
    val admin: Boolean = false,
    val avatar: String? = null,
)

@Serializable
data class Connectors(
    val homeAssistant: Boolean = false,
    val todoist: Boolean = false,
    val hermes: Boolean = false,
)

@Serializable
data class Snapshot(
    val user: Me,
    val briefing: Briefing,
    val shortcuts: List<Shortcut> = emptyList(),
    val tasks: List<Task> = emptyList(),
    val health: HealthView = HealthView(),
    /** From the user's profile on the server; every device applies them. */
    val settings: ProfileSettings = ProfileSettings(),
    val profileVersion: Long = 0,
)

/** Settings in the user's server-side profile (the user and admins edit them). */
@Serializable
data class ProfileSettings(
    /** `direct` or `unifiedpush`; null until a device reports one. */
    val notificationMode: String? = null,
    val locationSharing: Boolean = false,
)

/** A Home tile as stored in the profile. */
@Serializable
data class Tile(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val icon: String = "bolt",
    val color: String = "surface",
    val pinned: Boolean = false,
    val stateEntity: String? = null,
    val action: JsonObject,
)

@Serializable
data class Profile(
    val username: String,
    val version: Long,
    val updatedAt: Long = 0,
    val updatedBy: String = "",
    val shortcuts: List<Tile> = emptyList(),
    val settings: ProfileSettings = ProfileSettings(),
)

@Serializable
data class ProfileUpdate(
    val version: Long,
    val shortcuts: List<Tile>? = null,
    val settings: ProfileSettings? = null,
)

/** A user's picture: uploaded in Alles, else Gravatar, else Home Assistant. */
@Serializable data class AvatarInfo(val url: String? = null, val uploaded: Boolean = false)

/** An Alles user an admin can message, locate or manage. */
@Serializable
data class Recipient(val username: String, val displayName: String, val avatar: String? = null)

@Serializable
data class AdminNotify(
    val users: List<String>,
    val title: String,
    val body: String,
    val tag: String? = null,
    val actions: List<PushAction> = emptyList(),
)

@Serializable data class AdminLocationRequest(val recipient: String)

/** A location request this admin sent, with the answer once shared. */
@Serializable
data class SentLocation(
    val id: String,
    val recipient: String,
    val expiresAt: Long,
    val status: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracy: Double? = null,
)

/** A Home Assistant entity for the tile editor's picker. */
@Serializable
data class HaEntity(val entityId: String, val name: String? = null, val state: String = "")

@Serializable
data class Briefing(
    val greeting: String,
    val dateLabel: String,
    val summary: String,
    val summarySource: String = "facts",
    val weather: Weather? = null,
    val tasksToday: Int = 0,
    val tasksOverdue: Int = 0,
    val nextTask: NextTask? = null,
    val people: List<Person> = emptyList(),
    val highlights: List<Highlight> = emptyList(),
)

@Serializable
data class Weather(val condition: String, val temperature: Double? = null, val unit: String? = null)

@Serializable data class NextTask(val id: String, val content: String, val time: String? = null)

@Serializable data class Person(val name: String, val home: Boolean, val avatar: String? = null)

@Serializable
data class Highlight(
    val entityId: String,
    val label: String,
    val value: String,
    val icon: String? = null,
)

@Serializable
data class Shortcut(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val icon: String = "bolt",
    val color: String = "surface",
    val pinned: Boolean = false,
    val stateEntity: String? = null,
    val action: JsonObject? = null,
    val state: EntityState? = null,
) {
    val isOn: Boolean
        get() = state?.state == "on"

    fun toTile(): Tile? = action?.let {
        Tile(id, title, subtitle, icon, color, pinned, stateEntity, it)
    }
}

@Serializable
data class EntityState(
    val entityId: String,
    val state: String,
    val friendlyName: String? = null,
    val unit: String? = null,
)

@Serializable
data class Task(
    val id: String,
    val content: String,
    val description: String = "",
    val priority: Int = 1,
    val due: Due? = null,
    val labels: List<String> = emptyList(),
    val projectId: String = "",
    val commentCount: Int = 0,
)

/** One task with what its detail view shows (`GET /api/v1/tasks/{id}`). */
@Serializable
data class TaskDetail(
    val id: String,
    val content: String,
    val description: String = "",
    val priority: Int = 1,
    val due: Due? = null,
    val labels: List<String> = emptyList(),
    val projectName: String? = null,
    val url: String? = null,
    val subtasks: List<Task> = emptyList(),
    val comments: List<TaskComment> = emptyList(),
)

@Serializable
data class TaskComment(
    val id: String,
    val content: String,
    val postedAt: String? = null,
    val attachment: TaskAttachment? = null,
)

@Serializable data class TaskAttachment(val fileName: String? = null, val fileUrl: String? = null)

/** A task edit; null fields stay as they are. `dueString` takes natural language. */
@Serializable
data class TaskUpdate(
    val content: String? = null,
    val description: String? = null,
    val dueString: String? = null,
    val priority: Int? = null,
)

@Serializable data class NewComment(val content: String)

@Serializable
data class Due(val date: String, val string: String? = null, val isRecurring: Boolean = false)

@Serializable
data class HealthView(
    val homeAssistant: String? = null,
    val todoist: String? = null,
    val hermes: Boolean = false,
)

@Serializable
data class TokenRequest(val code: String, val codeVerifier: String, val deviceName: String)

@Serializable data class TokenResponse(val token: String, val user: Me)

@Serializable
data class ActionResult(
    val id: String,
    val status: String,
    val error: String? = null,
    val replayed: Boolean = false,
)

@Serializable
data class Conversation(val id: String, val title: String, val createdAt: Long, val updatedAt: Long)

@Serializable
data class ChatMessage(
    val id: String,
    val conversationId: String,
    val role: String,
    val content: String,
    val createdAt: Long,
)

@Serializable
data class SendMessage(val id: String, val conversationId: String, val content: String)

@Serializable
data class PushSubscription(val endpoint: String, val p256dh: String, val auth: String)

@Serializable data class Vapid(val publicKey: String)

/** Live events from GET /api/v1/events. */
@Serializable
data class LiveEvent(
    val type: String,
    val reason: String? = null,
    val entityId: String? = null,
    val state: String? = null,
    val conversationId: String? = null,
    val messageId: String? = null,
    val title: String? = null,
    val body: String? = null,
)

/** Chat reply stream events. */
@Serializable
data class StreamEvent(
    val type: String,
    val text: String? = null,
    val message: ChatMessage? = null,
    @SerialName("error") val errorText: String? = null,
)

/** A decrypted background push. */
@Serializable
data class PushPayload(
    val type: String,
    val title: String? = null,
    val body: String? = null,
    val tag: String? = null,
    val url: String? = null,
    val reason: String? = null,
    val actions: List<PushAction> = emptyList(),
)

/**
 * A notification button (see the server's `NotificationAction`): `update_app`, `open_url`,
 * `run_shortcut` or `complete_task`, with its arguments.
 */
@Serializable
data class PushAction(
    val id: String,
    val title: String,
    val command: String,
    val args: Map<String, String> = emptyMap(),
)

@Serializable data class LocationRequest(val id: String, val requester: String, val expiresAt: Long)

@Serializable
data class LocationResponse(
    val decision: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracy: Float? = null,
)

@Serializable data class InboxEntry(val id: Long, val payload: PushPayload)
