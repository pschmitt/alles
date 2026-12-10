package dev.pschmitt.alles.ui.screens

import android.annotation.SuppressLint
import android.graphics.drawable.GradientDrawable
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GroupWork
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.doOnLayout
import dev.pschmitt.alles.data.SessionStore
import dev.pschmitt.alles.net.AdminAnnouncement
import dev.pschmitt.alles.net.AdminNotify
import dev.pschmitt.alles.net.AllesApi
import dev.pschmitt.alles.net.ApiException
import dev.pschmitt.alles.net.DeviceProperty
import dev.pschmitt.alles.net.NewAnnouncement
import dev.pschmitt.alles.net.NotificationDevice
import dev.pschmitt.alles.net.Profile
import dev.pschmitt.alles.net.ProfileUpdate
import dev.pschmitt.alles.net.Recipient
import dev.pschmitt.alles.net.SentDevice
import dev.pschmitt.alles.net.SentDevices
import dev.pschmitt.alles.net.TaskSectionPreference
import dev.pschmitt.alles.ui.components.AccessCard
import dev.pschmitt.alles.ui.components.Avatar
import dev.pschmitt.alles.ui.components.AvatarEditor
import dev.pschmitt.alles.ui.components.FoldChevron
import dev.pschmitt.alles.ui.components.HomeEditor
import dev.pschmitt.alles.ui.components.ManagedSettingsCard
import dev.pschmitt.alles.ui.components.SectionFolds
import dev.pschmitt.alles.ui.components.allesFieldColors
import dev.pschmitt.alles.ui.components.announcementLevel
import dev.pschmitt.alles.ui.components.iconFor
import dev.pschmitt.alles.ui.components.pressable
import dev.pschmitt.alles.ui.theme.Alles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon

/**
 * The Admin tab, like the web Admin page: pick a recipient, send a notification, ask for a
 * location, and manage anyone's app (Home tiles and phone settings).
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun AdminScreen(
    topBar: @Composable () -> Unit = {},
    api: AllesApi,
    session: SessionStore,
    me: String,
    /** The panels' order and visibility from the profile (Edit), as on the web. */
    sections: List<TaskSectionPreference>? = null,
    canEdit: Boolean = false,
    onMessage: (String) -> Unit,
    onOwnProfileChanged: () -> Unit,
    onImpersonate: suspend (String) -> Unit,
    onChooseLink: ((String) -> Unit) -> Unit,
    manageRequest: String? = null,
    onManageHandled: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val sectionOrder = sectionLayout(sections, adminSectionLabels)
    var editingSections by rememberSaveable { mutableStateOf(false) }
    if (editingSections) {
        SectionEditMode(
            title = "Admin",
            labels = adminSectionLabels,
            sections = sectionOrder,
            page = "admin",
            onDone = { editingSections = false },
            onSave = { draft, _ ->
                val current = api.profile(me)
                api.saveProfile(
                    me,
                    ProfileUpdate(
                        current.version,
                        settings = current.settings.copy(adminSections = draft),
                    ),
                )
                onOwnProfileChanged()
            },
        )
        return
    }
    var recipients by remember { mutableStateOf<List<Recipient>?>(null) }
    var notifyRecipient by rememberSaveable { mutableStateOf(session.lastRecipient) }
    var locateRecipient by rememberSaveable {
        mutableStateOf(session.lastLocationRecipient ?: session.lastRecipient)
    }
    // "Ask a phone": one of the person's phones, or all of them (null).
    var askDevice by rememberSaveable { mutableStateOf<String?>(null) }
    var asked by remember { mutableStateOf(SentDevices()) }
    var property by rememberSaveable { mutableStateOf(session.lastDeviceProperty ?: "location") }
    var managing by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(manageRequest) {
        manageRequest?.let {
            managing = it
            onManageHandled()
        }
    }
    var title by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf(NotificationDraft()) }
    var devices by remember { mutableStateOf<List<NotificationDevice>>(emptyList()) }
    var impersonateTarget by remember { mutableStateOf<Recipient?>(null) }
    var starting by remember { mutableStateOf(false) }
    impersonateTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { if (!starting) impersonateTarget = null },
            title = { Text("Impersonate this user?") },
            text = {
                Text(
                    "Changes made during this session will apply to ${target.displayName}’s account."
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !starting,
                    onClick = {
                        starting = true
                        scope.launch {
                            try {
                                onImpersonate(target.username)
                                impersonateTarget = null
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                onMessage(e.message ?: "Couldn't start impersonation.")
                            } finally {
                                starting = false
                            }
                        }
                    },
                ) {
                    Text("Impersonate user")
                }
            },
            dismissButton = {
                TextButton(enabled = !starting, onClick = { impersonateTarget = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    // Pull to refresh reloads the users, devices and sent requests.
    var reload by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    LaunchedEffect(reload) {
        recipients =
            try {
                api.recipients()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                onMessage("Couldn't load the users. Pull down to try again.")
                recipients ?: emptyList()
            } finally {
                refreshing = false
            }
        val available = recipients.orEmpty()
        if (available.none { it.username == notifyRecipient })
            notifyRecipient = available.firstOrNull()?.username
        if (available.none { it.username == locateRecipient })
            locateRecipient = available.firstOrNull()?.username
        locateRecipient?.let { session.lastLocationRecipient = it }
    }
    LaunchedEffect(reload) {
        try {
            devices = api.notificationDevices()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            onMessage("Couldn't load individual devices")
        }
    }
    var services by remember {
        mutableStateOf<Result<dev.pschmitt.alles.net.ServicesReport>?>(null)
    }
    LaunchedEffect(reload) {
        services = null
        services =
            try {
                // The last check at first; a pull or Check again probes live.
                Result.success(api.adminServices(fresh = reload > 0))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
    }
    // Answers arrive within seconds; poll while the tab is open.
    LaunchedEffect(reload) {
        while (true) {
            runCatching { api.sentDevices() }.onSuccess { asked = it }
            val pending = asked.requests.any { it.status == "pending" }
            delay(if (pending) 4_000 else 20_000)
        }
    }
    val nameOf = { user: String ->
        recipients?.firstOrNull { it.username == user }?.displayName ?: user
    }

    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            refreshing = true
            reload++
        },
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
        ) {
            // The panels by key, then shown in the order the user chose (Edit).
            val bodies = linkedMapOf<String, @Composable () -> Unit>()
            fun section(key: String, body: @Composable () -> Unit) {
                bodies[key] = body
            }
            item { topBar() }
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                ) {
                    Text(
                        "Admin",
                        style = MaterialTheme.typography.displayMedium,
                        color = Alles.Text,
                        modifier = Modifier.weight(1f),
                    )
                    if (canEdit)
                        TextButton(onClick = { editingSections = true }) {
                            Icon(Icons.Rounded.Edit, null, tint = Alles.Lime)
                            Spacer(Modifier.width(6.dp))
                            Text("Edit", color = Alles.Lime)
                        }
                }
            }
            section("services") { ServicesPanel(services) { reload++ } }
            section("notify") {
                Panel(Icons.Rounded.Notifications, Alles.Sky, "Send a notification") {
                    Text(
                        "Sends to all of the recipient’s devices by default.",
                        color = Alles.Muted,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    RecipientPicker(recipients.orEmpty(), notifyRecipient) {
                        if (notifyRecipient != it) draft.target = ""
                        notifyRecipient = it
                        session.lastRecipient = it
                    }
                    NotificationTargetPicker(
                        draft.target,
                        devices.filter { it.username == notifyRecipient },
                    ) {
                        draft.target = it
                    }
                    OutlinedTextField(
                        title,
                        { title = it.take(200) },
                        label = { Text("Title") },
                        keyboardOptions =
                            KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Next,
                            ),
                        singleLine = true,
                        colors = allesFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        body,
                        { body = it.take(2000) },
                        label = { Text("Message (optional)") },
                        keyboardOptions =
                            KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        minLines = 2,
                        colors = allesFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    NotificationComposer(draft, onChooseLink)
                    PrimaryButton(
                        Icons.AutoMirrored.Rounded.Send,
                        "Send notification",
                        enabled = !sending && title.isNotBlank() && notifyRecipient != null,
                    ) {
                        val to = notifyRecipient ?: return@PrimaryButton
                        sending = true
                        scope.launch {
                            try {
                                api.adminNotify(
                                    draft.apply(AdminNotify(listOf(to), title.trim(), body.trim()))
                                )
                                title = ""
                                body = ""
                                draft = NotificationDraft()
                                onMessage("Notification sent to ${nameOf(to)}")
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                onMessage(
                                    "Couldn't send: ${(e as? ApiException)?.readable ?: e.message}"
                                )
                            } finally {
                                sending = false
                            }
                        }
                    }
                }
            }
            section("location") {
                Panel(Icons.Rounded.PhoneAndroid, Alles.Coral, "Ask a phone") {
                    Text(
                        "Ask for a location, the battery, the network and more. Alles for Android answers by itself when the person turned that on. Answers expire after 15 minutes.",
                        color = Alles.Muted,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    RecipientPicker(recipients.orEmpty(), locateRecipient) {
                        locateRecipient = it
                        session.lastLocationRecipient = it
                        askDevice = null
                    }
                    val phones = devices.filter {
                        it.username == locateRecipient && it.type == "android"
                    }
                    if (phones.none { it.id == askDevice }) askDevice = null
                    PhonePicker(phones, askDevice) { askDevice = it }
                    val properties =
                        asked.properties.ifEmpty {
                            listOf(DeviceProperty("location", "Location", "mdi:map-marker"))
                        }
                    val choice = properties.firstOrNull { it.id == property } ?: properties.first()
                    PropertyPicker(properties, choice.id) {
                        property = it
                        session.lastDeviceProperty = it
                    }
                    PrimaryButton(Icons.Rounded.MyLocation, "Ask", locateRecipient != null) {
                        val to = locateRecipient ?: return@PrimaryButton
                        scope.launch {
                            try {
                                api.requestDevice(to, choice.id, askDevice)
                                onMessage("Asked ${nameOf(to)}: ${choice.label}")
                                asked = api.sentDevices()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                onMessage(
                                    "Couldn't ask: ${(e as? ApiException)?.readable ?: e.message}"
                                )
                            }
                        }
                    }
                    val now = System.currentTimeMillis()
                    asked.requests
                        .filter { it.expiresAt > now }
                        .forEach { request -> DeviceResult(request, nameOf(request.recipient)) }
                }
            }
            section("announcements") {
                Panel(iconFor("mdi:bullhorn"), Alles.Sun, "Announcements") {
                    AnnouncePanel(api, recipients.orEmpty(), devices, nameOf, onMessage)
                }
            }
            section("manage") {
                Panel(Icons.Rounded.GroupWork, Alles.Lime, "Manage apps") {
                    Text(
                        "Edit someone's Home tiles and phone settings. They see the changes right away.",
                        color = Alles.Muted,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    recipients.orEmpty().forEach { recipient ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier =
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Alles.SurfaceHigh)
                                    .pressable(
                                        onClick = { managing = recipient.username },
                                        label = "Manage ${recipient.displayName}",
                                    )
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Avatar(recipient.displayName, recipient.avatar, 36.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                recipient.displayName,
                                color = Alles.Text,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = Alles.Muted)
                        }
                    }
                }
            }
            section("impersonate") {
                Panel(Icons.Rounded.GroupWork, Alles.Coral, "Impersonate a user") {
                    Text("Open Alles as another user on this device.", color = Alles.Muted)
                    recipients
                        .orEmpty()
                        .filter { it.username != me && !it.admin }
                        .forEach { recipient ->
                            TextButton(onClick = { impersonateTarget = recipient }) {
                                Avatar(recipient.displayName, recipient.avatar, 28.dp)
                                Spacer(Modifier.width(10.dp))
                                Text("Impersonate ${recipient.displayName}")
                            }
                        }
                }
            }
            for (entry in sectionOrder) {
                if (!entry.visible) continue
                val body = bodies[entry.section] ?: continue
                item(key = "admin-${entry.section}") {
                    CompositionLocalProvider(LocalPanelFold provides entry) { body() }
                }
            }
        }

        AnimatedVisibility(
            managing != null,
            enter = slideInHorizontally { it } + fadeIn(),
            exit = slideOutHorizontally { it } + fadeOut(),
        ) {
            val user = managing
            if (user != null) {
                val recipient = recipients?.firstOrNull { it.username == user }
                ManageScreen(
                    user = user,
                    name = recipient?.displayName ?: user,
                    avatar = recipient?.avatar,
                    api = api,
                    onMessage = onMessage,
                    onChanged = { if (user == me) onOwnProfileChanged() },
                    self = user == me,
                    onBack = { managing = null },
                )
            }
        }
    }
}

/** One user's app, as an admin edits it. */
@Composable
private fun ManageScreen(
    user: String,
    name: String,
    avatar: String?,
    api: AllesApi,
    onMessage: (String) -> Unit,
    onChanged: () -> Unit,
    self: Boolean,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    var profile by remember(user) { mutableStateOf<Profile?>(null) }
    LaunchedEffect(user) {
        profile =
            try {
                api.profile(user)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onMessage("Couldn't load $name's app: ${e.message}")
                null
            }
    }
    val update = { next: Profile ->
        profile = next
        onChanged()
    }
    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize().background(Alles.Ink).statusBarsPadding(),
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier.padding(top = 16.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .background(Alles.Sun.copy(alpha = 0.14f))
                        .border(
                            BorderStroke(1.dp, Alles.Sun.copy(alpha = 0.4f)),
                            RoundedCornerShape(28.dp),
                        )
                        .padding(14.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.size(40.dp)
                            .clip(CircleShape)
                            .pressable(onClick = onBack, label = "Back"),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Alles.Text)
                }
                Spacer(Modifier.width(6.dp))
                Avatar(name, avatar, 48.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        "Managing the app of",
                        color = Alles.Muted,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(name, color = Alles.Text, style = MaterialTheme.typography.headlineSmall)
                }
            }
        }
        item {
            Text("Photo", style = MaterialTheme.typography.titleLarge, color = Alles.Text)
            Spacer(Modifier.height(8.dp))
            AvatarEditor(user, name, api, onChanged, onMessage)
        }
        val current = profile
        if (current == null) {
            item { Text("Loading…", color = Alles.Muted) }
        } else {
            item {
                Text(
                    "$name's Home",
                    style = MaterialTheme.typography.titleLarge,
                    color = Alles.Text,
                )
                Text(
                    "Changes appear on their phones and browsers right away.",
                    color = Alles.Muted,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            item {
                HomeEditor(
                    current,
                    admin = true,
                    api = api,
                    onProfile = update,
                    onMessage = onMessage,
                )
            }
            item {
                ManagedSettingsCard(current, name, api, onProfile = update, onMessage = onMessage)
            }
            item {
                AccessCard(
                    current,
                    name,
                    self,
                    api,
                    onProfile = update,
                    onMessage = onMessage,
                )
            }
        }
    }
}

@Composable
private fun RecipientPicker(
    recipients: List<Recipient>,
    selected: String?,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val recipient = recipients.firstOrNull { it.username == selected }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Recipient", color = Alles.Text, style = MaterialTheme.typography.labelLarge)
        Box {
            OutlinedButton(
                onClick = { expanded = true },
                enabled = recipients.isNotEmpty(),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                recipient?.let {
                    Avatar(it.displayName, it.avatar, 32.dp)
                    Spacer(Modifier.width(10.dp))
                }
                Text(recipient?.displayName ?: "Choose a recipient", Modifier.weight(1f))
                Icon(Icons.Rounded.KeyboardArrowDown, null)
            }
            DropdownMenu(expanded, { expanded = false }, containerColor = Alles.SurfaceHigh) {
                for (choice in recipients) {
                    DropdownMenuItem(
                        text = { Text(choice.displayName) },
                        leadingIcon = { Avatar(choice.displayName, choice.avatar, 32.dp) },
                        trailingIcon = {
                            if (choice.username == selected)
                                Icon(Icons.Rounded.Check, "Selected", tint = Alles.Lime)
                        },
                        onClick = {
                            expanded = false
                            onSelect(choice.username)
                        },
                    )
                }
            }
        }
    }
}

/**
 * Put an announcement on people's Home (everyone, one person or one of their devices) at a level,
 * optionally also as a notification; the active ones with Clear. As on the web.
 */
@Composable
private fun AnnouncePanel(
    api: AllesApi,
    recipients: List<Recipient>,
    devices: List<NotificationDevice>,
    nameOf: (String) -> String,
    onMessage: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var recipient by rememberSaveable { mutableStateOf<String?>(null) }
    var device by rememberSaveable { mutableStateOf<String?>(null) }
    var level by rememberSaveable { mutableStateOf("info") }
    var title by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf("") }
    var notify by rememberSaveable { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var active by remember { mutableStateOf<List<AdminAnnouncement>>(emptyList()) }
    suspend fun reload() {
        runCatching { api.adminAnnouncements() }.onSuccess { active = it }
    }
    LaunchedEffect(Unit) { reload() }
    Text(
        "Shows on Home until you clear it or the person dismisses it.",
        color = Alles.Muted,
        style = MaterialTheme.typography.bodyMedium,
    )
    val everyone = Recipient("", "Everyone")
    RecipientPicker(listOf(everyone) + recipients, recipient ?: "") {
        recipient = it.ifEmpty { null }
        device = null
    }
    recipient?.let { user ->
        PhonePicker(devices.filter { it.username == user }, device, allLabel = "All devices") {
            device = it
        }
    }
    Text("Level", color = Alles.Text, style = MaterialTheme.typography.labelLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (option in listOf("info", "warning", "critical")) {
            val style = announcementLevel(option)
            val selected = option == level
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier.weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(if (selected) style.color else Alles.SurfaceHigh)
                        .pressable(onClick = { level = option }, label = style.label)
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    iconFor(style.icon),
                    null,
                    tint = if (selected) Alles.Ink else style.color,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    style.label,
                    color = if (selected) Alles.Ink else Alles.TextSoft,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
    OutlinedTextField(
        title,
        { if (it.length <= 120) title = it },
        label = { Text("Title") },
        placeholder = { Text("Optional") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        message,
        { if (it.length <= 2000) message = it },
        label = { Text("Message") },
        placeholder = { Text("The washing machine is done") },
        minLines = 2,
        modifier = Modifier.fillMaxWidth(),
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier.fillMaxWidth()
                .pressable(onClick = { notify = !notify }, label = "Also send a notification"),
    ) {
        Column(Modifier.weight(1f)) {
            Text("Also send a notification", color = Alles.Text)
            Text(
                "Off: it only shows on Home.",
                color = Alles.Muted,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Switch(checked = notify, onCheckedChange = { notify = it })
    }
    PrimaryButton(iconFor("mdi:bullhorn"), "Announce", message.isNotBlank() && !sending) {
        sending = true
        scope.launch {
            try {
                api.announce(
                    NewAnnouncement(
                        recipient = recipient,
                        deviceId = device.takeIf { recipient != null },
                        level = level,
                        title = title.trim(),
                        message = message.trim(),
                        notify = notify,
                    )
                )
                onMessage("Announced to ${recipient?.let(nameOf) ?: "everyone"}")
                title = ""
                message = ""
                notify = false
                reload()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onMessage("Couldn't announce: ${(e as? ApiException)?.readable ?: e.message}")
            } finally {
                sending = false
            }
        }
    }
    for (item in active) {
        val style = announcementLevel(item.level)
        Row(
            verticalAlignment = Alignment.Top,
            modifier =
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Alles.SurfaceHigh)
                    .padding(12.dp),
        ) {
            Icon(iconFor(style.icon), null, tint = style.color, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(item.title.ifBlank { style.label }, color = Alles.Text)
                Text(
                    item.message,
                    color = Alles.TextSoft,
                    style = MaterialTheme.typography.bodyMedium,
                )
                val target =
                    item.recipient?.let {
                        nameOf(it) + (item.deviceName?.let { d -> " ($d)" } ?: "")
                    } ?: "Everyone"
                val seen =
                    if (item.dismissedBy.isEmpty()) ""
                    else " · dismissed by ${item.dismissedBy.joinToString { nameOf(it) }}"
                Text(
                    "$target$seen",
                    color = Alles.Muted,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            TextButton(
                onClick = {
                    scope.launch {
                        try {
                            api.clearAnnouncement(item.id)
                            onMessage("Announcement cleared")
                            reload()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            onMessage("Couldn't clear: ${e.message}")
                        }
                    }
                }
            ) {
                Text("Clear", color = Alles.Coral)
            }
        }
    }
}

/** Which of the person's phones to ask: all of them (null) or one, as on the web. */
@Composable
private fun PhonePicker(
    phones: List<NotificationDevice>,
    selected: String?,
    allLabel: String = "All phones",
    onSelect: (String?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val choice = phones.firstOrNull { it.id == selected }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Device", color = Alles.Text, style = MaterialTheme.typography.labelLarge)
        Box {
            OutlinedButton(
                onClick = { expanded = true },
                enabled = phones.isNotEmpty(),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    if (choice == null) Icons.Rounded.Devices else Icons.Rounded.PhoneAndroid,
                    null,
                    tint = Alles.Coral,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(choice?.name ?: allLabel, Modifier.weight(1f))
                Icon(Icons.Rounded.KeyboardArrowDown, null)
            }
            DropdownMenu(expanded, { expanded = false }, containerColor = Alles.SurfaceHigh) {
                val options = listOf<NotificationDevice?>(null) + phones
                for (option in options) {
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(option?.name ?: allLabel)
                                option?.let {
                                    Text(
                                        "Seen ${
                                            android.text.format.DateUtils.getRelativeTimeSpanString(it.lastSeenAt)
                                        } · ${it.id.takeLast(4)}",
                                        color = Alles.Muted,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        },
                        leadingIcon = {
                            Icon(
                                if (option == null) Icons.Rounded.Devices
                                else Icons.Rounded.PhoneAndroid,
                                null,
                                tint = Alles.Coral,
                            )
                        },
                        trailingIcon = {
                            if (option?.id == selected)
                                Icon(Icons.Rounded.Check, "Selected", tint = Alles.Lime)
                        },
                        onClick = {
                            expanded = false
                            onSelect(option?.id)
                        },
                    )
                }
            }
        }
    }
}

/** What to ask a phone, as on the web: the server's list, Location first. */
@Composable
private fun PropertyPicker(
    properties: List<DeviceProperty>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val choice = properties.firstOrNull { it.id == selected }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Ask for", color = Alles.Text, style = MaterialTheme.typography.labelLarge)
        Box {
            OutlinedButton(
                onClick = { expanded = true },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                choice?.let {
                    Icon(
                        iconFor(it.icon),
                        null,
                        tint = Alles.Coral,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Text(choice?.label ?: "Choose", Modifier.weight(1f))
                Icon(Icons.Rounded.KeyboardArrowDown, null)
            }
            DropdownMenu(expanded, { expanded = false }, containerColor = Alles.SurfaceHigh) {
                for (option in properties) {
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        leadingIcon = { Icon(iconFor(option.icon), null, tint = Alles.Coral) },
                        trailingIcon = {
                            if (option.id == selected)
                                Icon(Icons.Rounded.Check, "Selected", tint = Alles.Lime)
                        },
                        onClick = {
                            expanded = false
                            onSelect(option.id)
                        },
                    )
                }
            }
        }
    }
}

/** A status request and, once the phone answered, its facts. */
@Composable
private fun DeviceResult(request: SentDevice, name: String) {
    val minutes = ((request.expiresAt - System.currentTimeMillis()) / 60_000).coerceAtLeast(1)
    val statusColor =
        when (request.status) {
            "shared" -> Alles.Lime
            "pending" -> Alles.Sun
            else -> Alles.Coral
        }
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Alles.SurfaceHigh)
                .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(iconFor(request.icon), null, tint = Alles.Coral, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                "${request.deviceName?.let { "$name ($it)" } ?: name} · ${request.label}",
                color = Alles.Text,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            Box(Modifier.size(8.dp).clip(CircleShape).background(statusColor))
            Spacer(Modifier.width(6.dp))
            Text(
                if (request.status == "shared") "Answered"
                else request.status.replaceFirstChar { it.uppercase() },
                color = statusColor,
                style = MaterialTheme.typography.labelMedium,
            )
        }
        if (request.status == "shared") {
            Text(
                listOfNotNull(request.device, "visible for $minutes more min").joinToString(" · "),
                color = Alles.Muted,
                style = MaterialTheme.typography.bodySmall,
            )
            request.facts.forEach { fact ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        iconFor(fact.icon ?: request.icon),
                        null,
                        tint = Alles.Muted,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        fact.label,
                        color = Alles.Muted,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(0.42f),
                    )
                    Text(
                        fact.value,
                        color = Alles.Text,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(0.58f),
                    )
                }
            }
            val lat = request.latitude
            val lon = request.longitude
            if (lat != null && lon != null) LocationMap(lat, lon, request.accuracy ?: 0.0)
        } else {
            Text(
                if (request.status == "pending") "Waiting for the phone · expires in $minutes min"
                else "Declined",
                color = Alles.Muted,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun Panel(
    icon: ImageVector,
    tint: Color,
    title: String,
    content: @Composable () -> Unit,
) {
    // The page section this panel is (Admin's list): its title row folds it.
    val fold = LocalPanelFold.current
    val expanded = fold?.let { SectionFolds.isOpen("admin", it.section, it.collapsed) } ?: true
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(Alles.Surface)
                .padding(horizontal = 18.dp, vertical = if (expanded) 18.dp else 4.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier.fillMaxWidth()
                    .then(
                        if (fold == null) Modifier
                        else
                            Modifier.clip(RoundedCornerShape(14.dp))
                                .clickable(
                                    onClickLabel =
                                        if (expanded) "Collapse $title" else "Expand $title"
                                ) {
                                    SectionFolds.toggle("admin", fold.section, fold.collapsed)
                                }
                                .padding(vertical = if (expanded) 0.dp else 12.dp)
                    ),
        ) {
            Icon(icon, null, tint = tint)
            Spacer(Modifier.width(10.dp))
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                color = Alles.Text,
                modifier = Modifier.weight(1f),
            )
            if (fold != null) FoldChevron(expanded)
        }
        if (expanded) content()
    }
}

/** Which Admin section a [Panel] is, so it can fold; null outside the section list. */
private val LocalPanelFold = compositionLocalOf<TaskSectionPreference?> { null }

@Composable
private fun PrimaryButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier.clip(RoundedCornerShape(28.dp))
                .background(if (enabled) Alles.Lime else Alles.Lime.copy(alpha = 0.4f))
                .pressable(onClick = onClick, label = label, enabled = enabled)
                .padding(horizontal = 20.dp, vertical = 13.dp),
    ) {
        Icon(icon, null, tint = Alles.Ink, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = Alles.Ink, style = MaterialTheme.typography.labelLarge)
    }
}

/** OpenStreetMap with the reported point and its accuracy circle; pinch and drag to explore. */
@SuppressLint("ClickableViewAccessibility")
@Composable
private fun LocationMap(latitude: Double, longitude: Double, accuracy: Double) {
    val context = LocalContext.current
    val point = remember(latitude, longitude) { GeoPoint(latitude, longitude) }
    val map = remember {
        Configuration.getInstance().userAgentValue = context.packageName
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(
                org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER
            )
            // Let the map, not the surrounding list, handle drags.
            setOnTouchListener { view, _ ->
                view.parent?.requestDisallowInterceptTouchEvent(true)
                false
            }
        }
    }
    DisposableEffect(map) {
        map.onResume()
        onDispose { map.onDetach() }
    }
    val recenter = {
        val radius = maxOf(400.0, accuracy * 2)
        val box =
            BoundingBox.fromGeoPoints(
                listOf(
                    point.destinationPoint(radius, 0.0),
                    point.destinationPoint(radius, 180.0),
                    point.destinationPoint(radius, 90.0),
                    point.destinationPoint(radius, 270.0),
                )
            )
        // Only once the map has a size: zooming a 0×0 map spins on the main thread (ANR).
        map.doOnLayout { view ->
            if (view.width > 0 && view.height > 0) map.zoomToBoundingBox(box, false, 24)
        }
    }
    Box(Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(18.dp))) {
        AndroidView(
            factory = { map },
            update = {
                it.overlays.clear()
                it.overlays.add(
                    Polygon(it).apply {
                        points = Polygon.pointsAsCircle(point, maxOf(accuracy, 8.0))
                        fillPaint.color = Color(0x352465CF).toArgb()
                        outlinePaint.color = Color(0xFF2465CF).toArgb()
                        outlinePaint.strokeWidth = 4f
                    }
                )
                val density = it.resources.displayMetrics.density
                it.overlays.add(
                    Marker(it).apply {
                        position = point
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        setInfoWindow(null)
                        icon =
                            GradientDrawable().apply {
                                shape = GradientDrawable.OVAL
                                setColor(Color(0xFF123F88).toArgb())
                                setStroke((2 * density).toInt(), Color.White.toArgb())
                                setSize((16 * density).toInt(), (16 * density).toInt())
                            }
                    }
                )
                it.invalidate()
            },
            modifier = Modifier.fillMaxSize(),
        )
        LaunchedEffect(point) { recenter() }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier.align(Alignment.BottomStart)
                    .padding(10.dp)
                    .clip(CircleShape)
                    .background(Alles.SurfaceHigh)
                    .pressable(onClick = { recenter() }, label = "Center on location")
                    .padding(horizontal = 14.dp, vertical = 9.dp),
        ) {
            Icon(Icons.Rounded.MyLocation, null, tint = Alles.Text, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                "Center on location",
                color = Alles.Text,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

/** Whether each service alles talks to answers right now (as on the web). */
@Composable
private fun ServicesPanel(
    report: Result<dev.pschmitt.alles.net.ServicesReport>?,
    onCheck: () -> Unit,
) {
    // One status line ("All good", "2 services are down"); the services behind it on demand.
    var expanded by remember { mutableStateOf(false) }
    Panel(Icons.Rounded.Bolt, Alles.Lime, "Services") {
        val items = report?.getOrNull()?.services
        val down = items?.filter { it.status == "down" }.orEmpty()
        val unhappy = items?.filter { it.status == "degraded" }.orEmpty()
        // One or two services by name, more by count (as on the web).
        fun say(list: List<dev.pschmitt.alles.net.ServiceStatus>) =
            if (list.size <= 2) list.joinToString(" and ") { it.name } else "${list.size} services"
        val (summary, tint, glyph) =
            when {
                report == null -> Triple("Checking…", Alles.Muted, "mdi:progress-clock")
                report.isFailure ->
                    Triple(
                        report.exceptionOrNull()?.message ?: "Couldn't check the services.",
                        Alles.Coral,
                        "mdi:close-circle",
                    )
                items.isNullOrEmpty() ->
                    Triple("No services are configured.", Alles.Muted, "mdi:server")
                down.isNotEmpty() ->
                    Triple(
                        "${say(down)} ${if (down.size == 1) "is" else "are"} down" +
                            if (unhappy.isNotEmpty())
                                "; ${say(unhappy)} ${if (unhappy.size == 1) "isn't" else "aren't"} happy"
                            else "",
                        Alles.Coral,
                        "mdi:close-circle",
                    )
                unhappy.isNotEmpty() ->
                    Triple(
                        "${say(unhappy)} ${if (unhappy.size == 1) "isn't" else "aren't"} happy",
                        Alles.Sun,
                        "mdi:alert-circle",
                    )
                else -> Triple("All good", Color(0xFF4ADE80), "mdi:check-circle")
            }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier.fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .pressable(
                        onClick = { expanded = !expanded },
                        label = if (expanded) "Hide the services" else "Show the services",
                    ),
        ) {
            // Same column as the title's icon, the text under the title's text.
            Icon(iconFor(glyph), null, tint = tint, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                summary,
                color = Alles.Text,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            Icon(
                if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                null,
                tint = Alles.Muted,
            )
        }
        if (expanded && items != null) {
            run {
                items.forEach { item ->
                    val several = items.count { it.name == item.name } > 1
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp),
                    ) {
                        // The logo carries the state: green up, amber not happy, red down.
                        Icon(
                            iconFor(item.icon),
                            item.status,
                            tint =
                                when (item.status) {
                                    "ok" -> Color(0xFF4ADE80)
                                    "degraded" -> Alles.Sun
                                    else -> Alles.Coral
                                },
                            modifier = Modifier.padding(horizontal = 2.dp).size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            item.name,
                            color = Alles.Text,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                        )
                        if (several && item.connection.isNotEmpty()) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                item.connection,
                                color = Alles.Muted,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        // Up: how fast. Otherwise: why.
                        Text(
                            if (item.status == "ok") item.latencyMs?.let { "$it ms" }.orEmpty()
                            else
                                item.detail.ifEmpty {
                                    if (item.status == "degraded") "reachable, not happy"
                                    else "down"
                                },
                            color =
                                when (item.status) {
                                    "ok" -> Alles.Muted
                                    "degraded" -> Alles.Sun
                                    else -> Alles.Coral
                                },
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                val at = report?.getOrNull()?.checkedAt ?: 0L
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Checked ${
                            java.text.DateFormat.getTimeInstance(
                                    java.text.DateFormat.MEDIUM,
                                    androidx.compose.ui.platform.LocalConfiguration.current.locales[0],
                                )
                                .format(java.util.Date(at))
                        }",
                        color = Alles.Muted,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onCheck) { Text("Check again", color = Alles.Lime) }
                }
            }
        }
    }
}

/** The Admin page's panels, as on the web. */
internal val adminSectionLabels =
    linkedMapOf(
        "services" to "Services",
        "notify" to "Send a notification",
        "location" to "Ask a phone",
        "announcements" to "Announcements",
        "manage" to "Manage apps",
        "impersonate" to "Impersonate",
    )
