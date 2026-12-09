package dev.pschmitt.alles.net

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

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
    val media: Boolean = false,
    /** The user's own Nextcloud, for the Files tab. */
    val files: Boolean = false,
    val stash: Boolean = false,
)

/** A file or folder in the user's Nextcloud. */
@Serializable
data class FileEntry(
    val name: String,
    /** From the user's root, starting with `/`. */
    val path: String,
    val dir: Boolean,
    val size: Long = 0,
    /** Last change, Unix milliseconds. */
    val modified: Long? = null,
    val mime: String? = null,
    val fileId: Long? = null,
    /** Nextcloud can draw a thumbnail of it. */
    val preview: Boolean = false,
    val favorite: Boolean = false,
    /** The user may rename or delete it. */
    val writable: Boolean = true,
)

/** A folder and what is in it: folders first, then files, by name. */
@Serializable
data class FileListing(
    val path: String,
    val writable: Boolean = true,
    val entries: List<FileEntry> = emptyList(),
)

/** Matches under a folder, recently changed ones first. */
@Serializable
data class FileSearchResults(
    val path: String,
    val entries: List<FileEntry> = emptyList(),
    val truncated: Boolean = false,
)

@Serializable
data class StashScene(
    val id: String,
    val title: String,
    val durationSeconds: Double? = null,
    val thumbnail: String? = null,
)

@Serializable data class StashResults(val scenes: List<StashScene>, val hasMore: Boolean)

@Serializable data class StashLink(val url: String)

@Serializable
data class Snapshot(
    val user: Me,
    val briefing: Briefing,
    val shortcuts: List<Shortcut> = emptyList(),
    val tasks: List<Task> = emptyList(),
    val groceries: List<Task>? = null,
    val grocerySections: List<GrocerySection> = emptyList(),
    val groceryHistory: List<String> = emptyList(),
    val groceriesOnly: Boolean = false,
    val health: HealthView = HealthView(),
    /** From the user's profile on the server; every device applies them. */
    val settings: ProfileSettings = ProfileSettings(),
    val profileVersion: Long = 0,
    val dashboard: List<DashboardSection<HomeSection>> = defaultDashboard(),
    val todayDashboard: List<DashboardSection<TodaySection>> = defaultTodayDashboard(),
    val mergedDashboard: List<DashboardSection<TodaySection>>? = null,
    val overviewCards: List<DashboardSection<OverviewCard>>? = null,
    val dashboardItems: List<DashboardItem>? = null,
    val homeLayout: List<HomeLayoutSection>? = null,
    /** Live state of the sensor tiles' entities. */
    val sensors: List<EntityState> = emptyList(),
    /** The tabs the user has; null from servers that predate access levels. */
    val tabs: List<TabInfo>? = null,
    /** Active announcements for this user on this device, most urgent first. */
    val announcements: List<Announcement> = emptyList(),
    val bookmarks: List<Bookmark> = emptyList(),
)

/** One tab the user has: `access` is `read` or `write`; `hidden` is the user's own choice. */
@Serializable
data class TabInfo(val id: String, val access: String = "write", val hidden: Boolean = false)

/** The tab ids, the same as the server's and the web app's. */
val TAB_IDS = listOf("home", "tasks", "chat", "tv", "files", "stash")

val TAB_LABELS =
    mapOf(
        "home" to "Home controls",
        "tasks" to "Tasks",
        "chat" to "Chat",
        "tv" to "TV",
        "files" to "Files",
        "stash" to "Stash",
    )

fun readOnlyText(tab: String) = "You can look at ${TAB_LABELS[tab] ?: tab} but not change anything."

/**
 * The tab's access and visibility, or null when the user doesn't have it. Snapshots from before
 * access levels have no `tabs`: every connected tab counts as read and write.
 */
fun Snapshot?.tabInfo(id: String): TabInfo? {
    if (this == null) return null
    tabs?.let { list ->
        return list.firstOrNull { it.id == id }
    }
    val connected =
        when (id) {
            "home" -> user.connectors.homeAssistant
            "tasks" -> user.connectors.todoist
            "chat" -> user.connectors.hermes
            "tv" -> user.connectors.media
            "files" -> user.connectors.files
            "stash" -> user.connectors.stash
            else -> false
        }
    return if (connected) TabInfo(id) else null
}

/** Can the user change things on this tab? False when it is read only or missing. */
fun Snapshot?.canWrite(id: String): Boolean = this?.tabInfo(id)?.access == "write"

/** True when the user has the tab but may only look. */
fun Snapshot?.readOnly(id: String): Boolean = this?.tabInfo(id)?.access == "read"

/** Settings in the user's server-side profile (the user and admins edit them). */
@Serializable
data class ProfileSettings(
    /** No longer used (pushes always go through the built-in FCM distributor); round-tripped. */
    val notificationMode: String? = null,
    val locationSharing: Boolean = false,
    /** Answer "Ask a phone" status requests automatically; only the user turns it on. */
    val deviceSharing: Boolean = false,
    val taskSections: List<TaskSectionPreference>? = null,
    /** The media page's sections in order, as on the web. */
    val tvSections: List<TaskSectionPreference>? = null,
    val stashSections: List<TaskSectionPreference>? = null,
    /** The Admin page's panels in order, as on the web. */
    val adminSections: List<TaskSectionPreference>? = null,
    /**
     * Grocery project sections left off the Tasks page; null keeps them, and is left out of saves.
     */
    val hiddenGrocerySections: List<String>? = null,
    /**
     * Accent color name (`lime`, `mint`, ...); null keeps the default, and is left out of saves.
     */
    val accent: String? = null,
)

/** A page section: shown or hidden, and whether it starts collapsed (null: the page's default). */
@Serializable
data class TaskSectionPreference(
    val section: String,
    val visible: Boolean = true,
    val collapsed: Boolean? = null,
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
    /** Asks before it runs, wherever it runs from. */
    val confirm: Boolean = false,
    val stateEntity: String? = null,
    val action: JsonObject,
)

@Serializable
data class Bookmark(val id: String, val title: String, val kind: BookmarkKind, val target: String)

@Serializable
enum class BookmarkKind {
    @SerialName("website") Website,
    @SerialName("androidApp") AndroidApp,
    /** A page or dialog of Alles itself (`alles://tasks`). */
    @SerialName("page") Page,
}

@Serializable
data class Profile(
    val username: String,
    val version: Long,
    val updatedAt: Long = 0,
    val updatedBy: String = "",
    val shortcuts: List<Tile> = emptyList(),
    val settings: ProfileSettings = ProfileSettings(),
    val tabs: ProfileTabs = ProfileTabs(),
    /** The tabs whose services the user has (read only). */
    val availableTabs: List<String> = emptyList(),
    val bookmarks: List<Bookmark> = emptyList(),
    val dashboard: List<DashboardSection<HomeSection>> = defaultDashboard(),
    val todayDashboard: List<DashboardSection<TodaySection>> = defaultTodayDashboard(),
    val mergedDashboard: List<DashboardSection<TodaySection>>? = null,
    val overviewCards: List<DashboardSection<OverviewCard>>? = null,
    val dashboardItems: List<DashboardItem>? = null,
    val homeLayout: List<HomeLayoutSection>? = null,
)

/** `access`: tab to `off`, `read` or `write` (a missing entry means write); `hidden`: tab ids. */
@Serializable
data class ProfileTabs(
    val access: Map<String, String> = emptyMap(),
    val hidden: List<String> = emptyList(),
    /** The user's tab bar order (tab ids); the server lists `tabs` in it. */
    val order: List<String> = emptyList(),
)

@Serializable
data class ProfileUpdate(
    val version: Long,
    val shortcuts: List<Tile>? = null,
    val settings: ProfileSettings? = null,
    val tabs: ProfileTabs? = null,
    /** Just the tab bar's order, without the access an admin set. */
    val tabOrder: List<String>? = null,
    val bookmarks: List<Bookmark>? = null,
    val dashboard: List<DashboardSection<HomeSection>>? = null,
    val todayDashboard: List<DashboardSection<TodaySection>>? = null,
    val mergedDashboard: List<DashboardSection<TodaySection>>? = null,
    val overviewCards: List<DashboardSection<OverviewCard>>? = null,
    val dashboardItems: List<DashboardItem>? = null,
    val homeLayout: List<HomeLayoutSection>? = null,
)

@Serializable
data class DashboardSection<S>(val section: S, val visible: Boolean, val title: String? = null)

@Serializable
enum class OverviewCard(val id: String, val label: String) {
    @SerialName("briefing") Briefing("briefing", "Greeting"),
    @SerialName("nextUp") NextUp("nextUp", "Next up"),
    @SerialName("weather") Weather("weather", "Weather"),
    @SerialName("tasks") Tasks("tasks", "Tasks"),
    @SerialName("peopleAtHome") PeopleAtHome("peopleAtHome", "People at home"),
    @SerialName("overdue") Overdue("overdue", "Overdue tasks"),
    @SerialName("groceries") Groceries("groceries", "Groceries"),
    @SerialName("haSearch") HaSearch("haSearch", "Search Home Assistant"),
    @SerialName("announcements") Announcements("announcements", "Announcements"),
    @SerialName("resume") Resume("resume", "Resume watching"),
}

/** An announcement an admin put on Home: info, warning or critical. */
@Serializable
data class Announcement(
    val id: String,
    val level: String = "info",
    val title: String = "",
    val message: String,
    val author: String = "",
    val authorName: String = "",
    val createdAt: Long = 0,
)

/** An announcement as the admin's list shows it, with who dismissed it. */
@Serializable
data class AdminAnnouncement(
    val id: String,
    val level: String = "info",
    val title: String = "",
    val message: String,
    val author: String = "",
    val createdAt: Long = 0,
    val recipient: String? = null,
    val deviceId: String? = null,
    val deviceName: String? = null,
    val dismissedBy: List<String> = emptyList(),
)

@Serializable
data class NewAnnouncement(
    val recipient: String? = null,
    val deviceId: String? = null,
    val level: String,
    val title: String,
    val message: String,
    val notify: Boolean,
)

fun defaultOverviewCards() =
    listOf(OverviewCard.Weather, OverviewCard.Tasks, OverviewCard.PeopleAtHome).map {
        DashboardSection(it, visible = true)
    }

@Serializable
enum class DashboardItemKind {
    @SerialName("bookmark") Bookmark,
    @SerialName("shortcut") Shortcut,
}

@Serializable
data class DashboardItem(val kind: DashboardItemKind, val id: String, val group: HomeSection)

fun Snapshot.dashboardItemOrder(placed: List<DashboardItem>): List<DashboardItem> {
    val defaults =
        bookmarks.map { DashboardItem(DashboardItemKind.Bookmark, it.id, HomeSection.Bookmarks) } +
            shortcuts.map {
                DashboardItem(DashboardItemKind.Shortcut, it.id, HomeSection.Shortcuts)
            }
    val keys = placed.mapTo(mutableSetOf()) { it.kind to it.id }
    return placed + defaults.filterNot { (it.kind to it.id) in keys }
}

@Serializable
enum class HomeSectionKind {
    @SerialName("briefing") Briefing,
    @SerialName("nextUp") NextUp,
    @SerialName("quickActions") QuickActions,
    @SerialName("aroundTheHouse") AroundTheHouse,
    @SerialName("cards") Cards,
}

@Serializable
enum class HomeCardKind {
    @SerialName("bookmark") Bookmark,
    @SerialName("shortcut") Shortcut,
    @SerialName("overview") Overview,
    @SerialName("person") Person,
    @SerialName("highlight") Highlight,
    /** Any Home Assistant sensor; it opens its history. */
    @SerialName("sensor") Sensor,
    /** A folder of tiles: its members are in [HomeLayoutCard.cards], one level deep. */
    @SerialName("group") Group,
}

@Serializable
enum class TileSize {
    @SerialName("regular") Regular,
    @SerialName("compact") Compact,
    /** A square half of a small tile: just the icon. */
    @SerialName("mini") Mini,
}

@Serializable
data class HomeLayoutCard(
    val kind: HomeCardKind,
    val id: String,
    val visible: Boolean = true,
    /** The tile's own size; null takes the section's. */
    val size: TileSize? = null,
    /** Spans two columns. */
    val wide: Boolean = false,
    /** Width and height in grid units (four across, a small tile one row high), 1 to 4 each. */
    val cols: Int? = null,
    val rows: Int? = null,
    /** The user's own label, icon and color; null shows the tile's default. */
    val title: String? = null,
    val icon: String? = null,
    val color: String? = null,
    /** Asks before the tile acts: Next up's check, Resume's play, a bookmark's open. */
    val confirm: Boolean = false,
    /** A group's members (never groups themselves); empty for every other card. */
    val cards: List<HomeLayoutCard> = emptyList(),
    /** A group's size for its members, as a section's; null is regular (2×2). */
    val memberSize: TileSize? = null,
)

@Serializable
data class HomeLayoutSection(
    val id: String,
    val kind: HomeSectionKind,
    val title: String,
    val visible: Boolean,
    val cards: List<HomeLayoutCard>,
    /** How big the section's tiles are. */
    val size: TileSize = TileSize.Regular,
    /** Starts collapsed to its heading on Home. */
    val collapsed: Boolean = false,
)

@Serializable
enum class HomeSection {
    @SerialName("bookmarks") Bookmarks,
    @SerialName("shortcuts") Shortcuts,
}

@Serializable
enum class TodaySection {
    @SerialName("briefing") Briefing,
    @SerialName("nextUp") NextUp,
    @SerialName("overview") Overview,
    @SerialName("quickActions") QuickActions,
    @SerialName("aroundTheHouse") AroundTheHouse,
    @SerialName("bookmarks") Bookmarks,
    @SerialName("shortcuts") Shortcuts,
}

private fun defaultTodayDashboard() =
    TodaySection.entries
        .filterNot { it == TodaySection.Shortcuts }
        .map { DashboardSection(it, visible = true) }

fun Snapshot.dashboardSections(): List<DashboardSection<TodaySection>> {
    val shortcutsVisible =
        dashboard.firstOrNull { it.section == HomeSection.Shortcuts }?.visible ?: true
    return mergedDashboard
        ?: (todayDashboard +
            DashboardSection(
                TodaySection.Shortcuts,
                shortcutsVisible && tabInfo("home")?.hidden != true,
            ))
}

private fun defaultDashboard() = HomeSection.entries.map { DashboardSection(it, visible = true) }

/** A user's picture: uploaded in Alles, else Gravatar, else Home Assistant. */
@Serializable data class AvatarInfo(val url: String? = null, val uploaded: Boolean = false)

/** An Alles user an admin can message, locate or manage. */
@Serializable
data class Recipient(
    val username: String,
    val displayName: String,
    val avatar: String? = null,
    val admin: Boolean = false,
)

@Serializable
data class AdminNotify(
    val users: List<String>,
    val title: String,
    val body: String,
    val tag: String? = null,
    val actions: List<PushAction> = emptyList(),
    val url: String? = null,
    val options: NotificationOptions? = null,
    val deviceIds: List<String>? = null,
    val deviceTypes: List<String>? = null,
)

@Serializable
data class NotificationDevice(
    val id: String,
    val username: String,
    val name: String,
    val type: String,
    val lastSeenAt: Long,
    val browser: String? = null,
)

@Serializable
data class NotificationOptions(
    val channel: String? = null,
    val timeoutSeconds: Long? = null,
    val ttlSeconds: Long? = null,
    val priority: String? = null,
    val silent: Boolean = false,
    val sticky: Boolean = false,
    val renotify: Boolean = false,
)

/** "Ask a phone": what to ask for, of all of the person's phones or one (`deviceId`). */
@Serializable
data class AdminDeviceRequest(
    val recipient: String,
    val property: String,
    val deviceId: String? = null,
)

/** Where a phone is, with its accuracy in meters. */
@Serializable
data class DeviceLocation(val latitude: Double, val longitude: Double, val accuracy: Double)

/** A choice in the "Ask a phone" picker, from the server. */
@Serializable data class DeviceProperty(val id: String, val label: String, val icon: String)

/** One line of a phone's answer: "Battery" "82 %". */
@Serializable data class DeviceFact(val label: String, val value: String, val icon: String? = null)

/** A status request this admin sent, with the phone's answer once shared. */
@Serializable
data class SentDevice(
    val id: String,
    val recipient: String,
    val property: String,
    val label: String,
    val icon: String,
    /** The phone asked, when it was one of them. */
    val deviceId: String? = null,
    val deviceName: String? = null,
    val createdAt: Long,
    val expiresAt: Long,
    val status: String,
    /** The phone that answered. */
    val device: String? = null,
    val facts: List<DeviceFact> = emptyList(),
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracy: Double? = null,
    val answeredAt: Long? = null,
)

@Serializable
data class SentDevices(
    val properties: List<DeviceProperty> = emptyList(),
    val requests: List<SentDevice> = emptyList(),
)

/** A status request waiting for this phone's answer. */
@Serializable
data class DeviceRequest(
    val id: String,
    val requester: String,
    val property: String,
    val expiresAt: Long,
)

@Serializable
data class DeviceAnswer(
    val decision: String,
    val device: String? = null,
    val facts: List<DeviceFact>? = null,
    val location: DeviceLocation? = null,
)

/** A Home Assistant entity for the tile editor's picker. */
@Serializable
data class HaEntity(
    val entityId: String,
    val name: String? = null,
    val state: String = "",
    /** Home Assistant's icon for it (its own, else the default for its kind). */
    val icon: String? = null,
)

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

@Serializable
data class Person(
    val name: String,
    val home: Boolean,
    val avatar: String? = null,
    /** The `person.*` entity, which a Home person tile refers to. */
    val entityId: String? = null,
)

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
    /** Asks before it runs (a tap, a launcher shortcut, Quick Settings). */
    val confirm: Boolean = false,
    val stateEntity: String? = null,
    val action: JsonObject? = null,
    val state: EntityState? = null,
    val controls: List<TileControl> = emptyList(),
    val controlEntity: String? = null,
) {
    val isOn: Boolean
        get() = state?.state == "on"

    /** Its icon: its own, or for `auto` its entity's icon in Home Assistant. */
    val displayIcon: String
        get() = if (icon == "auto") state?.icon ?: "bulb" else icon

    fun toTile(): Tile? = action?.let {
        Tile(id, title, subtitle, icon, color, pinned, confirm, stateEntity, it)
    }
}

@Serializable
data class TileControl(
    val id: String,
    val label: String,
    val min: Int? = null,
    val max: Int? = null,
    val value: Int? = null,
)

@Serializable
data class EntityState(
    val entityId: String,
    val state: String,
    val friendlyName: String? = null,
    val unit: String? = null,
    val attributes: JsonObject? = null,
    /** Home Assistant's icon for it (`mdi:lightbulb`). */
    val icon: String? = null,
) {
    val deviceClass: String?
        get() = (attributes?.get("device_class") as? JsonPrimitive)?.contentOrNull
}

/** An entity from the Home Assistant search, with what its dialog can do. */
@Serializable
data class EntityView(
    val entityId: String,
    val name: String,
    val domain: String,
    val state: String,
    val unit: String? = null,
    val deviceClass: String? = null,
    val icon: String? = null,
    val toggle: Boolean = false,
    val on: Boolean = false,
    val controls: List<TileControl> = emptyList(),
)

/** A sensor's graph and what happened to it. */
@Serializable
data class EntityHistory(
    val entity: EntityView,
    val since: Long,
    /** `[ms, value]` for numeric states. */
    val points: List<List<Double>> = emptyList(),
    val states: List<StateChange> = emptyList(),
    val activity: List<EntityActivity> = emptyList(),
)

@Serializable data class StateChange(val at: Long, val state: String)

@Serializable data class HaDirectAccess(val url: String, val token: String)

/** One service alles talks to, as the Admin page shows it (`/admin/services`). */
@Serializable
data class ServiceStatus(
    val name: String,
    val connection: String = "",
    /** `ok`, `degraded` or `down`. */
    val status: String,
    val detail: String = "",
    val latencyMs: Long? = null,
    /** Its logo (`si:jellyfin`) or a fitting icon (`mdi:robot-happy-outline`). */
    val icon: String = "mdi:server",
)

@Serializable
data class ServicesReport(val services: List<ServiceStatus> = emptyList(), val checkedAt: Long = 0)

@Serializable data class EntityActivity(val at: Long, val message: String)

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
    val sectionId: String? = null,
    val parentId: String? = null,
)

@Serializable data class GrocerySection(val id: String, val name: String)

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

@Serializable
data class TaskAttachment(
    val fileName: String? = null,
    val fileUrl: String? = null,
    val fileType: String? = null,
    /** An image: shown as a thumbnail, fetched through alles. */
    val image: Boolean = false,
)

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
    val attachments: List<ChatAttachment> = emptyList(),
)

@Serializable data class ChatAttachment(val name: String, val preview: Boolean = false)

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
    val url: String? = null,
    val actions: List<PushAction> = emptyList(),
    val options: NotificationOptions? = null,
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
    val options: NotificationOptions? = null,
    val expiresAt: Long? = null,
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

@Serializable data class InboxEntry(val id: Long, val payload: PushPayload)

// --- TV (Jellyfin, Seerr, Transmission, Sonarr/Radarr) -----------------------------

@Serializable
data class TvOverview(
    val watching: TvWatching? = null,
    val requests: List<TvRequest>? = null,
    val downloads: List<TvDownload>? = null,
    val upcoming: List<TvUpcoming>? = null,
    val unavailable: List<String> = emptyList(),
    val canRequest: Boolean = false,
    val jellyfinUrl: String? = null,
    val access: String = "write",
)

@Serializable
data class TvWatching(
    val resume: List<TvItem> = emptyList(),
    val nextUp: List<TvItem> = emptyList(),
    val latest: List<TvItem> = emptyList(),
)

@Serializable
data class TvItem(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val kind: String = "",
    val progress: Double? = null,
    val poster: String? = null,
    val thumb: String? = null,
    val url: String = "",
    val seriesId: String? = null,
)

@Serializable
data class TvItemDetails(
    val item: TvItem,
    val overview: String? = null,
    val genres: List<String> = emptyList(),
    val rating: String? = null,
    val runtimeMinutes: Long? = null,
    val downloadName: String? = null,
    val episodes: List<TvItem> = emptyList(),
)

@Serializable data class TvDownloadLink(val url: String, val filename: String)

/** Movies and episodes play; so does a show (its next-up episode, or its first). */
val TvItem.playable: Boolean
    get() = kind == "movie" || kind == "episode" || kind == "series"

@Serializable
data class TvRequest(
    val id: Long,
    val mediaType: String,
    val tmdbId: Long,
    val title: String,
    val year: String? = null,
    val poster: String? = null,
    val status: String = "pending",
    val availability: String = "unknown",
    val canRemove: Boolean = false,
    val requestedAt: Long? = null,
    val url: String = "",
)

@Serializable
data class TvDownload(
    val id: Long,
    val name: String,
    val progress: Double = 0.0,
    val status: String = "queued",
    val rateDown: Long = 0,
    val rateUp: Long = 0,
    val eta: Long? = null,
    val size: Long = 0,
    val error: String? = null,
    val addedAt: Long? = null,
    val labels: List<String> = emptyList(),
)

@Serializable
data class TvDownloadDetails(val download: TvDownload, val files: List<TvDownloadFile>)

@Serializable data class TvDownloadFile(val name: String, val size: Long, val completed: Long)

@Serializable
data class TvRequestDetails(
    val request: TvRequest,
    val overview: String? = null,
    val seasons: List<Int> = emptyList(),
)

@Serializable
data class TvUpcoming(
    val kind: String,
    val title: String,
    val subtitle: String? = null,
    val at: Long,
    val release: String? = null,
    val poster: String? = null,
    val hasFile: Boolean = false,
)

@Serializable
data class TvSearchResult(
    val mediaType: String,
    val tmdbId: Long,
    val title: String,
    val year: String? = null,
    val overview: String? = null,
    val poster: String? = null,
    val availability: String? = null,
)

/** `POST /api/v1/tv/play`. */
@Serializable
data class TvPlayRequest(
    val itemId: String,
    val audioIndex: Int? = null,
    val subtitleIndex: Int? = null,
    val burn: Boolean = false,
    val startMs: Long? = null,
)

@Serializable
data class TvTrack(
    val index: Int,
    val label: String,
    val language: String? = null,
    val default: Boolean = false,
    /** Subtitles only: a WebVTT file. None means an image subtitle, burned in when chosen. */
    val url: String? = null,
)

/** How to play an item: a stream token and URL (relative to the server) and its tracks. */
@Serializable
data class TvPlayback(
    val token: String,
    val url: String,
    val kind: String = "hls",
    val startMs: Long = 0,
    val durationMs: Long? = null,
    val title: String = "",
    val subtitle: String? = null,
    val backdrop: String? = null,
    val audio: List<TvTrack> = emptyList(),
    val subtitles: List<TvTrack> = emptyList(),
    val audioIndex: Int? = null,
    val subtitleIndex: Int? = null,
    val next: TvItem? = null,
    val jellyfinUrl: String = "",
)

@Serializable data class TvProgress(val positionMs: Long, val stopped: Boolean)

@Serializable data class TvRequestBody(val mediaType: String, val tmdbId: Long)

/** The weather tile's details, from `GET /api/v1/weather`. */
@Serializable
data class WeatherDetail(
    val name: String? = null,
    val condition: String,
    val temperature: Double? = null,
    val apparentTemperature: Double? = null,
    val temperatureUnit: String? = null,
    val humidity: Double? = null,
    val windSpeed: Double? = null,
    val windSpeedUnit: String? = null,
    val pressure: Double? = null,
    val pressureUnit: String? = null,
    val hourly: List<WeatherForecast> = emptyList(),
    val daily: List<WeatherForecast> = emptyList(),
)

@Serializable
data class WeatherForecast(
    val datetime: String,
    val condition: String? = null,
    val temperature: Double? = null,
    val templow: Double? = null,
    val precipitationProbability: Double? = null,
)
