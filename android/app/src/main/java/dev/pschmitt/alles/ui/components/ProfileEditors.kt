package dev.pschmitt.alles.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.pschmitt.alles.net.AllesApi
import dev.pschmitt.alles.net.ApiException
import dev.pschmitt.alles.net.HaEntity
import dev.pschmitt.alles.net.Profile
import dev.pschmitt.alles.net.ProfileSettings
import dev.pschmitt.alles.net.ProfileUpdate
import dev.pschmitt.alles.net.Tile
import dev.pschmitt.alles.ui.screens.SizePicker
import dev.pschmitt.alles.ui.screens.TileSpan
import dev.pschmitt.alles.ui.theme.Alles
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

// The same tile editor and profile settings as the web app (web/app.js,
// "Profiles"): keep names, wording and rules in step.

internal val tileIcons =
    listOf(
        "bulb",
        "moon",
        "sun",
        "home",
        "thermometer",
        "snow",
        "lock",
        "music",
        "coffee",
        "cart",
        "bolt",
    )
internal val tileColors = listOf("lime", "coral", "sky", "sun", "surface")
private val toggleDomains =
    setOf(
        "light",
        "switch",
        "fan",
        "input_boolean",
        "cover",
        "media_player",
        "climate",
        "humidifier",
        "siren",
        "valve",
        "vacuum",
    )

private enum class Kind(
    val key: String,
    val label: String,
    val hint: String,
    val domains: Set<String>,
    val adminOnly: Boolean = false,
) {
    Toggle("toggle", "Toggle", "Turn a light, switch or device on and off.", toggleDomains),
    Script("script", "Script", "Run a Home Assistant script.", setOf("script")),
    Scene("scene", "Scene", "Activate a Home Assistant scene.", setOf("scene")),
    Service(
        "service",
        "Service",
        "Call any Home Assistant service. Admins only.",
        emptySet(),
        true,
    ),
}

private fun JsonObject.str(key: String) = this[key]?.jsonPrimitive?.content

private fun Tile.kind() = action.str("kind").orEmpty()

private fun describe(action: JsonObject): String =
    when (action.str("kind")) {
        "service" -> "${action.str("domain")}.${action.str("service")}"
        "todoist_quick_add" -> "Todoist: ${action.str("text")}"
        else -> action.str("entity_id").orEmpty()
    }

/**
 * Home tiles in edit mode: tap to edit, arrows to reorder, a tile to add more. [profile] is hoisted
 * so other editors of the same profile share its version.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeEditor(
    profile: Profile,
    admin: Boolean,
    api: AllesApi,
    onProfile: (Profile) -> Unit,
    onMessage: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<Tile?>(null) }
    var adding by remember { mutableStateOf(false) }

    fun commit(next: List<Tile>, done: String? = null) {
        scope.launch {
            try {
                onProfile(
                    api.saveProfile(
                        profile.username,
                        ProfileUpdate(profile.version, shortcuts = next),
                    )
                )
                done?.let(onMessage)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (e.code == 409) {
                    runCatching { api.profile(profile.username) }.getOrNull()?.let(onProfile)
                    onMessage("Someone changed this in the meantime. Reloaded the latest version.")
                } else onMessage(e.message ?: "Couldn't save")
            } catch (_: java.io.IOException) {
                onMessage("You're offline. Connect to change tiles.")
            }
        }
    }

    val tiles = profile.shortcuts
    FlowRow(
        maxItemsInEachRow = 2,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        tiles.forEachIndexed { index, tile ->
            EditCard(
                tile = tile,
                canEarlier = index > 0,
                canLater = index < tiles.lastIndex,
                onOpen = { editing = tile },
                onMove = { delta ->
                    val next = tiles.toMutableList()
                    next.add(index + delta, next.removeAt(index))
                    commit(next)
                },
                modifier = Modifier.weight(1f),
            )
        }
        Column(
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier =
                Modifier.weight(1f)
                    .height(150.dp)
                    .clip(RoundedCornerShape(32.dp))
                    .border(BorderStroke(1.5.dp, Alles.Outline), RoundedCornerShape(32.dp))
                    .pressable(onClick = { adding = true }, label = "Add tile"),
        ) {
            Icon(Icons.Rounded.Add, null, tint = Alles.Lime, modifier = Modifier.size(30.dp))
            Spacer(Modifier.height(8.dp))
            Text("Add tile", style = MaterialTheme.typography.titleMedium, color = Alles.TextSoft)
        }
        if (tiles.size % 2 == 0) Spacer(Modifier.weight(1f))
    }

    if (adding || editing != null) {
        val tile = editing
        TileEditorSheet(
            user = profile.username,
            tile = tile,
            admin = admin,
            api = api,
            onDismiss = {
                adding = false
                editing = null
            },
            onSave = { saved ->
                commit(
                    if (tile == null) tiles + saved
                    else tiles.map { if (it.id == tile.id) saved else it },
                    if (tile == null) "Tile added" else "Tile saved",
                )
                adding = false
                editing = null
            },
            onDelete =
                tile?.let {
                    {
                        commit(tiles.filterNot { t -> t.id == it.id }, "Tile removed")
                        editing = null
                    }
                },
        )
    }
}

@Composable
private fun EditCard(
    tile: Tile,
    canEarlier: Boolean,
    canLater: Boolean,
    onOpen: () -> Unit,
    onMove: (Int) -> Unit,
    modifier: Modifier,
) {
    val accent = Alles.slot(tile.color).takeIf { tile.color != "surface" } ?: Alles.TextSoft
    Box(
        modifier
            .height(150.dp)
            .clip(RoundedCornerShape(32.dp))
            .background(Alles.Surface)
            .border(BorderStroke(1.5.dp, accent.copy(alpha = 0.45f)), RoundedCornerShape(32.dp))
            .pressable(onClick = onOpen, label = "Edit ${tile.title}")
    ) {
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.padding(18.dp).heightIn(min = 114.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.size(44.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(accent.copy(alpha = 0.16f)),
            ) {
                Icon(iconFor(tile.icon), null, tint = accent, modifier = Modifier.size(24.dp))
            }
            Column {
                Text(
                    tile.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Alles.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    describe(tile.action),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Alles.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(Modifier.align(Alignment.TopEnd).padding(8.dp)) {
            SmallIcon(Icons.AutoMirrored.Rounded.ArrowBack, "Move earlier", canEarlier) {
                onMove(-1)
            }
            SmallIcon(Icons.AutoMirrored.Rounded.ArrowForward, "Move later", canLater) { onMove(1) }
        }
    }
}

@Composable
private fun SmallIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.size(36.dp)
                .clip(CircleShape)
                .pressable(onClick = onClick, label = label, enabled = enabled),
    ) {
        Icon(
            icon,
            label,
            tint = if (enabled) Alles.TextSoft else Alles.Faint,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
fun allesFieldColors() =
    OutlinedTextFieldDefaults.colors(
        focusedBorderColor = Alles.Lime,
        unfocusedBorderColor = Alles.Outline,
        focusedLabelColor = Alles.Lime,
        unfocusedLabelColor = Alles.Muted,
        cursorColor = Alles.Lime,
        focusedTextColor = Alles.Text,
        unfocusedTextColor = Alles.Text,
        focusedContainerColor = Alles.Ink,
        unfocusedContainerColor = Alles.Ink,
    )

@Composable
fun allesSwitchColors() =
    SwitchDefaults.colors(
        checkedThumbColor = Alles.Ink,
        checkedTrackColor = Alles.Lime,
        uncheckedThumbColor = Alles.Muted,
        uncheckedTrackColor = Alles.SurfaceHigh,
        uncheckedBorderColor = Alles.Outline,
    )

/** The tile editor: what the tile does, which entity, how it looks. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun TileEditorSheet(
    user: String,
    tile: Tile?,
    admin: Boolean,
    api: AllesApi,
    onDismiss: () -> Unit,
    onSave: (Tile) -> Unit,
    onDelete: (() -> Unit)?,
    /** Its span on Home, where it is placed; null hides the choice. */
    homeSize: TileSpan? = null,
    /** Called before [onSave] when the size changed. */
    onHomeSize: (TileSpan) -> Unit = {},
    /** Home Assistant's icon for a tile's entity, to preview the `auto` icon. */
    haIconOf: (String) -> String? = { null },
) {
    var size by remember { mutableStateOf(homeSize) }
    val locked =
        tile != null && (tile.kind() == "todoist_quick_add" || (tile.kind() == "service" && !admin))
    var title by remember { mutableStateOf(tile?.title.orEmpty()) }
    var subtitle by remember { mutableStateOf(tile?.subtitle.orEmpty()) }
    var kind by remember {
        mutableStateOf(Kind.entries.firstOrNull { it.key == tile?.kind() } ?: Kind.Toggle)
    }
    var entity by remember { mutableStateOf(tile?.action?.str("entity_id").orEmpty()) }
    var domain by remember { mutableStateOf(tile?.action?.str("domain").orEmpty()) }
    var service by remember { mutableStateOf(tile?.action?.str("service").orEmpty()) }
    var data by remember {
        mutableStateOf(tile?.action?.get("data")?.toString()?.takeUnless { it == "null" } ?: "{}")
    }
    // New tiles show Home Assistant's icon for their entity.
    var iconName by remember { mutableStateOf(tile?.icon ?: "auto") }
    var iconQuery by remember { mutableStateOf("") }
    val foundIcons by
        produceState(emptyList<String>(), iconQuery) {
            value =
                if (iconQuery.isBlank()) emptyList()
                else {
                    kotlinx.coroutines.delay(200)
                    runCatching { api.mdiSearch(iconQuery.trim()) }.getOrDefault(emptyList())
                }
        }
    var color by remember { mutableStateOf(tile?.color ?: "lime") }
    var pinned by remember { mutableStateOf(tile?.pinned ?: false) }
    var confirm by remember { mutableStateOf(tile?.confirm ?: false) }
    var query by remember { mutableStateOf("") }
    var entities by remember { mutableStateOf<List<HaEntity>?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(user) {
        entities =
            try {
                api.entities(user)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                problem = "Couldn't load Home Assistant entities."
                emptyList()
            }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Alles.Surface,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier =
                Modifier.imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp)
                    .padding(bottom = 24.dp)
                    .navigationBarsPadding(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (tile == null) "New tile" else "Edit tile",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Alles.Text,
                    modifier = Modifier.weight(1f),
                )
                CloseButton(onDismiss)
            }
            OutlinedTextField(
                title,
                { title = it.take(80) },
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
                subtitle,
                { subtitle = it.take(120) },
                label = { Text("Subtitle (optional)") },
                keyboardOptions =
                    KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Next,
                    ),
                singleLine = true,
                colors = allesFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )

            Heading("What it does")
            if (locked) {
                Text(
                    if (tile?.kind() == "todoist_quick_add")
                        "Adds \"${tile.action.str("text")}\" to Todoist."
                    else
                        "Calls ${tile?.let { describe(it.action) }}. Only an admin can change this.",
                    color = Alles.Muted,
                )
            } else {
                // Pick an entity and the action follows from it (as on the web); admins can
                // call any service instead.
                if (admin) {
                    TextButton(
                        onClick = {
                            kind = if (kind == Kind.Service) Kind.Toggle else Kind.Service
                            entity = ""
                        },
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        Text(
                            if (kind == Kind.Service) "Pick an entity instead"
                            else "Call a service instead",
                            color = Alles.Lime,
                        )
                    }
                }
                if (kind == Kind.Service) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            domain,
                            { domain = it.trim() },
                            label = { Text("Domain") },
                            keyboardOptions =
                                KeyboardOptions(
                                    capitalization = KeyboardCapitalization.None,
                                    autoCorrectEnabled = false,
                                    keyboardType = KeyboardType.Ascii,
                                    imeAction = ImeAction.Next,
                                ),
                            singleLine = true,
                            colors = allesFieldColors(),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            service,
                            { service = it.trim() },
                            label = { Text("Service") },
                            keyboardOptions =
                                KeyboardOptions(
                                    capitalization = KeyboardCapitalization.None,
                                    autoCorrectEnabled = false,
                                    keyboardType = KeyboardType.Ascii,
                                    imeAction = ImeAction.Next,
                                ),
                            singleLine = true,
                            colors = allesFieldColors(),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    OutlinedTextField(
                        data,
                        { data = it },
                        label = { Text("Data (JSON)") },
                        minLines = 3,
                        textStyle =
                            MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = FontFamily.Monospace
                            ),
                        colors = allesFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Text(
                        if (entity.isEmpty()) "Search for what this tile should control."
                        else
                            "${
                                when (kind) {
                                    Kind.Script -> "Runs"
                                    Kind.Scene -> "Activates"
                                    else -> "Turns"
                                }
                            } $entity${if (kind == Kind.Toggle) " on and off" else ""}.",
                        color = if (entity.isEmpty()) Alles.Muted else Alles.TextSoft,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedTextField(
                        query,
                        { query = it },
                        label = { Text("Search lights, switches, scripts, scenes…") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        singleLine = true,
                        colors = allesFieldColors(),
                        modifier =
                            Modifier.fillMaxWidth().semantics {
                                contentDescription = "Search entities"
                            },
                    )
                    val list = entities
                    val words = query.trim().lowercase().split(' ').filter { it.isNotEmpty() }
                    val pickable = Kind.entries.flatMap { it.domains }.toSet()
                    // As the Home Assistant search: every word matches, a word naming the domain
                    // ranks it first, then names starting with the query; the chosen one on top.
                    val all =
                        list
                            ?.filter { it.entityId.substringBefore('.') in pickable }
                            ?.filter { item ->
                                val hay = "${item.name.orEmpty()} ${item.entityId}".lowercase()
                                words.all { it in hay }
                            }
                            ?.sortedWith(
                                compareBy(
                                    { it.entityId != entity },
                                    { item ->
                                        val domain = item.entityId.substringBefore('.')
                                        words.none {
                                            it == domain ||
                                                it in domain.replace('_', ' ').split(' ')
                                        }
                                    },
                                    {
                                        !(it.name ?: it.entityId)
                                            .lowercase()
                                            .startsWith(query.trim().lowercase())
                                    },
                                    { (it.name ?: it.entityId).lowercase() },
                                )
                            )
                    val matches = all?.take(ENTITY_PICKER_ROWS)
                    val more = (all?.size ?: 0) - (matches?.size ?: 0)
                    Column(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Alles.Ink)
                            .padding(4.dp)
                    ) {
                        when {
                            matches == null -> Muted("Loading entities…")
                            problem != null -> Muted(problem!!)
                            matches.isEmpty() -> Muted("No matching entities.")
                            else -> {
                                matches.forEach { item ->
                                    EntityRow(item, item.entityId == entity) {
                                        entity = item.entityId
                                        // Scripts run, scenes activate, everything else toggles.
                                        kind =
                                            when (item.entityId.substringBefore('.')) {
                                                "script" -> Kind.Script
                                                "scene" -> Kind.Scene
                                                else -> Kind.Toggle
                                            }
                                        if (title.isBlank()) title = item.name ?: item.entityId
                                    }
                                }
                                if (more > 0) Muted("$more more: type to narrow down.")
                            }
                        }
                    }
                }
            }

            Heading("Look")
            OutlinedTextField(
                iconQuery,
                { iconQuery = it.take(40) },
                placeholder = { Text("Search Home Assistant's icons") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                colors = allesFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Home Assistant's own icon first, the app's icons, then the search's.
                // The chosen entity's icon right away, before the tile is saved.
                val haIcon =
                    entities?.find { it.entityId == entity }?.icon
                        ?: tile?.id?.let { haIconOf(it) }
                        ?: "mdi:home-assistant"
                val names =
                    (listOf("auto") +
                            tileIcons +
                            listOfNotNull(
                                iconName.takeIf { it.startsWith("mdi:") && it !in foundIcons }
                            ))
                        .distinct()
                names.forEach { name ->
                    val selected = name == iconName
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier.size(46.dp)
                                .clip(RoundedCornerShape(15.dp))
                                .border(
                                    BorderStroke(
                                        1.5.dp,
                                        if (selected) Alles.Lime else Alles.Outline,
                                    ),
                                    RoundedCornerShape(15.dp),
                                )
                                .background(
                                    if (selected) Alles.Lime.copy(alpha = 0.14f)
                                    else Color.Transparent
                                )
                                .pressable(
                                    onClick = { iconName = name },
                                    label =
                                        if (name == "auto") "Home Assistant's icon"
                                        else name.removePrefix("mdi:"),
                                ),
                    ) {
                        Icon(
                            iconFor(if (name == "auto") haIcon else name),
                            name,
                            tint = if (selected) Alles.Lime else Alles.TextSoft,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
            // The search's results get a box of their own: nothing above moves while typing.
            if (iconQuery.isNotBlank()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier =
                        Modifier.fillMaxWidth()
                            .height(150.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Alles.Ink)
                            .verticalScroll(rememberScrollState())
                            .padding(6.dp),
                ) {
                    foundIcons.take(60).forEach { name ->
                        IconChoice(name, name == iconName) { iconName = name }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                tileColors.forEach { name ->
                    val selected = name == color
                    Box(
                        Modifier.size(42.dp)
                            .border(
                                BorderStroke(
                                    2.dp,
                                    if (selected)
                                        Alles.slot(name).takeIf { name != "surface" }
                                            ?: Alles.TextSoft
                                    else Color.Transparent,
                                ),
                                CircleShape,
                            )
                            .padding(4.dp)
                            .clip(CircleShape)
                            .background(
                                if (name == "surface") Alles.SurfaceHigh else Alles.slot(name)
                            )
                            .pressable(onClick = { color = name }, label = name)
                    )
                }
            }
            size?.let { current ->
                Heading("Size on Home")
                SizePicker(current) { size = it }
            }
            SwitchRow(
                "Pin",
                "Comes first in app shortcuts and the Quick Settings tile.",
                pinned,
                true,
            ) {
                pinned = it
            }
            SwitchRow("Ask first", "Asks before it runs, wherever you start it.", confirm, true) {
                confirm = it
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 8.dp),
            ) {
                if (onDelete != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier =
                            Modifier.clip(RoundedCornerShape(24.dp))
                                .pressable(onClick = onDelete, label = "Delete")
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        Icon(Icons.Rounded.Delete, null, tint = Alles.Coral)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Delete",
                            color = Alles.Coral,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                        Modifier.clip(RoundedCornerShape(28.dp))
                            .background(Alles.Lime)
                            .pressable(
                                label = "Save",
                                onClick = {
                                    val action: JsonObject? =
                                        when {
                                            locked -> tile?.action
                                            kind == Kind.Service ->
                                                runCatching {
                                                        Json.parseToJsonElement(
                                                                data.ifBlank { "{}" }
                                                            )
                                                            .jsonObject
                                                    }
                                                    .getOrNull()
                                                    ?.takeIf {
                                                        domain.isNotBlank() && service.isNotBlank()
                                                    }
                                                    ?.let { parsed ->
                                                        buildJsonObject {
                                                            put("kind", "service")
                                                            put("domain", domain)
                                                            put("service", service)
                                                            put("data", parsed)
                                                        }
                                                    }
                                            entity.isNotBlank() ->
                                                buildJsonObject {
                                                    put("kind", kind.key)
                                                    put("entity_id", entity)
                                                }
                                            else -> null
                                        }
                                    when {
                                        title.isBlank() -> problem = "Give the tile a title."
                                        action == null ->
                                            problem =
                                                if (kind == Kind.Service)
                                                    "Enter the service and valid JSON data."
                                                else "Pick an entity for this tile."
                                        else -> {
                                            size?.takeIf { it != homeSize }?.let(onHomeSize)
                                            onSave(
                                                Tile(
                                                    id = tile?.id ?: newId(title),
                                                    title = title.trim(),
                                                    subtitle = subtitle.trim().ifEmpty { null },
                                                    icon = iconName,
                                                    color = color,
                                                    pinned = pinned,
                                                    confirm = confirm,
                                                    stateEntity = tile?.stateEntity,
                                                    action = action,
                                                )
                                            )
                                        }
                                    }
                                },
                            )
                            .padding(horizontal = 22.dp, vertical = 14.dp),
                ) {
                    Icon(Icons.Rounded.Check, null, tint = Alles.Ink)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (tile == null) "Add tile" else "Save",
                        color = Alles.Ink,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
            problem
                ?.takeIf { entities != null }
                ?.let { Text(it, color = Alles.Coral, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

/** The entities a Home Assistant tile can use: what toggles, scripts and scenes. */
internal val tileEntityDomains = toggleDomains + setOf("script", "scene")

/** A tile for [entity] as the tile editor makes it: its name, Home Assistant's icon, lime. */
internal fun newHaTile(entity: HaEntity): Tile {
    val title = (entity.name ?: entity.entityId).take(80)
    val kind =
        when (entity.entityId.substringBefore('.')) {
            "script" -> "script"
            "scene" -> "scene"
            else -> "toggle"
        }
    return Tile(
        id = newId(title),
        title = title,
        icon = "auto",
        color = "lime",
        action =
            buildJsonObject {
                put("kind", kind)
                put("entity_id", entity.entityId)
            },
    )
}

private fun newId(title: String): String {
    val slug =
        title.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(48).ifEmpty { "tile" }
    return "$slug-${UUID.randomUUID().toString().take(4)}"
}

@Composable
private fun EntityRow(entity: HaEntity, selected: Boolean, onClick: () -> Unit) {
    val background by
        animateColorAsState(
            if (selected) Alles.Lime.copy(alpha = 0.14f) else Color.Transparent,
            label = "entity",
        )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(background)
                .pressable(onClick = onClick, label = entity.name ?: entity.entityId)
                .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(Alles.SurfaceHigh),
        ) {
            Icon(
                iconFor(entity.icon ?: "mdi:home-assistant"),
                null,
                tint = Alles.TextSoft,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                entity.name ?: entity.entityId,
                color = Alles.Text,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                entity.entityId,
                color = Alles.Muted,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(entity.state, color = Alles.TextSoft, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun Muted(text: String) {
    Text(text, color = Alles.Muted, modifier = Modifier.padding(12.dp))
}

@Composable
private fun Heading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = Alles.TextSoft,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
fun <T> Segmented(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Alles.Ink)
            .border(BorderStroke(1.dp, Alles.Outline), RoundedCornerShape(28.dp))
            .padding(4.dp)
    ) {
        options.forEach { option ->
            val on = option == selected
            val background by
                animateColorAsState(if (on) Alles.Lime else Color.Transparent, label = "segment")
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(background)
                        .pressable(onClick = { onSelect(option) }, label = label(option)),
            ) {
                Text(
                    label(option),
                    color = if (on) Alles.Ink else Alles.Muted,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
fun SwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .pressable(onClick = { onChange(!checked) }, label = title, enabled = enabled)
                .padding(vertical = 10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Alles.Text, style = MaterialTheme.typography.titleMedium)
            subtitle?.let {
                Text(it, color = Alles.Muted, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked, onChange, enabled = enabled, colors = allesSwitchColors())
    }
}

/**
 * Settings in someone else's profile, as an admin sees them: notification delivery, and location
 * sharing, which an admin can turn off but never on.
 */
@Composable
fun ManagedSettingsCard(
    profile: Profile,
    name: String,
    api: AllesApi,
    onProfile: (Profile) -> Unit,
    onMessage: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    fun save(settings: ProfileSettings) {
        scope.launch {
            try {
                onProfile(
                    api.saveProfile(
                        profile.username,
                        ProfileUpdate(profile.version, settings = settings),
                    )
                )
                onMessage("Settings saved")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is ApiException && e.code == 409) {
                    runCatching { api.profile(profile.username) }.getOrNull()?.let(onProfile)
                }
                onMessage(e.message ?: "Couldn't save")
            }
        }
    }
    val settings = profile.settings
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Alles.Surface)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("On $name's phones", style = MaterialTheme.typography.titleLarge, color = Alles.Text)
        Text(
            "Alles for Android applies these on $name's phones the next time they sync.",
            color = Alles.Muted,
            style = MaterialTheme.typography.bodyMedium,
        )
        Heading("Location")
        SwitchRow(
            "Answer location requests",
            if (settings.locationSharing)
                "$name shares their location on request. You can turn this off."
            else "Only $name can turn this on.",
            settings.locationSharing,
            enabled = settings.locationSharing,
        ) {
            save(settings.copy(locationSharing = it))
        }
        Heading("Status")
        SwitchRow(
            "Answer status requests",
            if (settings.deviceSharing)
                "$name's phone tells you its battery, network and similar on request. You can turn this off."
            else "Only $name can turn this on.",
            settings.deviceSharing,
            enabled = settings.deviceSharing,
        ) {
            save(settings.copy(deviceSharing = it))
        }
    }
}

/**
 * A person's picture with Change photo / Remove photo, like the web app. Without an uploaded photo
 * the server falls back to Gravatar, then Home Assistant.
 */
@Composable
fun AvatarEditor(
    user: String,
    name: String,
    api: AllesApi,
    onChanged: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var info by remember(user) { mutableStateOf<dev.pschmitt.alles.net.AvatarInfo?>(null) }
    LaunchedEffect(user) { info = runCatching { api.avatar(user) }.getOrNull() }
    val picker =
        androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
        ) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                try {
                    val jpeg =
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            squarePhoto(context, uri)
                        }
                    info = api.uploadAvatar(user, jpeg)
                    onMessage("Photo updated")
                    onChanged()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    onMessage(e.message ?: "Couldn't upload the photo")
                }
            }
        }
    Row(verticalAlignment = Alignment.CenterVertically) {
        // The photo is the button: tap it to choose a new one (as on the web).
        val choose = {
            picker.launch(
                androidx.activity.result.PickVisualMediaRequest(
                    androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
                        .ImageOnly
                )
            )
        }
        Box(
            Modifier.pressable(
                onClick = choose,
                label = if (info?.uploaded == true) "Change photo" else "Set photo",
            )
        ) {
            Avatar(name, info?.url, 64.dp)
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.align(Alignment.BottomEnd)
                        .size(24.dp)
                        .border(BorderStroke(2.dp, Alles.Surface), CircleShape)
                        .clip(CircleShape)
                        .background(Alles.Lime),
            ) {
                Icon(
                    Icons.Rounded.PhotoCamera,
                    null,
                    tint = Alles.Ink,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (info?.uploaded == true) {
                TextAction("Remove photo", Alles.Coral) {
                    scope.launch {
                        try {
                            info = api.removeAvatar(user)
                            onMessage("Photo removed")
                            onChanged()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            onMessage(e.message ?: "Couldn't remove the photo")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TextAction(label: String, color: Color, onClick: () -> Unit) {
    Text(
        label,
        color = color,
        style = MaterialTheme.typography.labelLarge,
        modifier =
            Modifier.clip(RoundedCornerShape(16.dp))
                .pressable(onClick = onClick, label = label)
                .padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

/** Centre-crop to a square, scale to 256 px and re-encode as JPEG (drops EXIF). */
private fun squarePhoto(context: android.content.Context, uri: android.net.Uri): ByteArray {
    val source = android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
    val bitmap =
        android.graphics.ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
            val longest = maxOf(info.size.width, info.size.height)
            if (longest > 1024) {
                val scale = 1024f / longest
                decoder.setTargetSize(
                    (info.size.width * scale).toInt(),
                    (info.size.height * scale).toInt(),
                )
            }
        }
    val side = minOf(bitmap.width, bitmap.height)
    val square =
        android.graphics.Bitmap.createBitmap(
            bitmap,
            (bitmap.width - side) / 2,
            (bitmap.height - side) / 2,
            side,
            side,
        )
    val scaled = android.graphics.Bitmap.createScaledBitmap(square, 256, 256, true)
    return java.io.ByteArrayOutputStream().use { out ->
        scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, out)
        out.toByteArray()
    }
}

/** How many entities the tile editor lists before asking to search, as on the web. */
private const val ENTITY_PICKER_ROWS = 8

/** One icon of a picker: framed, lime when chosen. */
@Composable
internal fun IconChoice(name: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.size(46.dp)
                .clip(RoundedCornerShape(15.dp))
                .border(
                    BorderStroke(1.5.dp, if (selected) Alles.Lime else Alles.Outline),
                    RoundedCornerShape(15.dp),
                )
                .background(if (selected) Alles.Lime.copy(alpha = 0.14f) else Color.Transparent)
                .pressable(onClick = onClick, label = name.removePrefix("mdi:")),
    ) {
        Icon(
            iconFor(name),
            name,
            tint = if (selected) Alles.Lime else Alles.TextSoft,
            modifier = Modifier.size(22.dp),
        )
    }
}
