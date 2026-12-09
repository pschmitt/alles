package dev.pschmitt.alles.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.pschmitt.alles.net.HomeLayoutCard
import dev.pschmitt.alles.net.TileSize
import dev.pschmitt.alles.ui.components.AppIcon
import dev.pschmitt.alles.ui.components.CloseButton
import dev.pschmitt.alles.ui.components.allesFieldColors
import dev.pschmitt.alles.ui.components.iconFor
import dev.pschmitt.alles.ui.components.pressable
import dev.pschmitt.alles.ui.theme.Alles
import kotlinx.coroutines.delay

/**
 * "Edit group": its name, its members (reorder, take out), adding tiles, Customize (the group
 * tile's own label, icon, color and size) and Ungroup. Every change goes to the Home editor's
 * draft, so undo and saving work as for any other edit.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun GroupEditorSheet(
    group: HomeLayoutCard,
    title: (HomeLayoutCard) -> String,
    glyph: (HomeLayoutCard) -> Pair<ImageVector, String>,
    appOf: (HomeLayoutCard) -> String?,
    /** Tiles that are not on Home at all. */
    candidates: List<HomeLayoutCard>,
    /** Tiles on Home in sections (not groups, not other groups' members). */
    onHome: List<HomeLayoutCard>,
    /** The name, trimmed; blank means the default "Group". */
    onName: (String) -> Unit,
    onRemove: (HomeLayoutCard) -> Unit,
    onMove: (HomeLayoutCard, Int) -> Unit,
    onAdd: (HomeLayoutCard) -> Unit,
    onCustomize: () -> Unit,
    onUngroup: () -> Unit,
    onDismiss: () -> Unit,
    canCreate: Boolean = false,
    hasTiles: Boolean = false,
    onNewBookmark: () -> Unit = {},
    onNewApp: () -> Unit = {},
    onNewPage: () -> Unit = {},
    onNewTile: () -> Unit = {},
    onNewTiles: () -> Unit = {},
    onNewSensor: () -> Unit = {},
    /** Its tiles' size, as a section's: resets every member's own size. */
    onMemberSize: (TileSize) -> Unit = {},
    /** A member's Customize sheet (its label, icon, color and size in the folder). */
    onCustomizeMember: (HomeLayoutCard) -> Unit = {},
) {
    var name by remember(group.key) { mutableStateOf(group.title.orEmpty()) }
    fun commit() {
        val next = name.trim()
        if (next != group.title.orEmpty().trim()) onName(next)
    }
    // Typing is one undo step once it pauses, not one per letter.
    LaunchedEffect(name) {
        delay(600)
        commit()
    }
    var picking by remember(group.key) { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = {
            commit()
            onDismiss()
        },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Alles.Surface,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier =
                Modifier.imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
                    .navigationBarsPadding(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Edit group",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Alles.Text,
                    modifier = Modifier.weight(1f),
                )
                CloseButton({
                    commit()
                    onDismiss()
                })
            }
            OutlinedTextField(
                name,
                { name = it.take(80) },
                label = { Text("Name") },
                placeholder = { Text("Group") },
                singleLine = true,
                colors = allesFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
            // Its tiles' size, as a section's on Home: large (2×2) or small (2×1); each tile can
            // still have its own (Customize), and switching resets them all to this one.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Tile size", color = Alles.Muted, modifier = Modifier.weight(1f))
                val current = group.memberSize ?: TileSize.Regular
                listOf(TileSize.Regular to "Large", TileSize.Compact to "Small").forEach {
                    (size, label) ->
                    val chosen = current == size
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier.clip(CircleShape)
                                .background(if (chosen) Alles.Lime else Alles.SurfaceHigh)
                                .pressable(label = "$label tiles", onClick = { onMemberSize(size) })
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(
                            label,
                            color = if (chosen) Alles.Ink else Alles.TextSoft,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
            if (group.cards.isEmpty()) {
                Text("No tiles in this group yet.", color = Alles.Muted)
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                group.cards.forEachIndexed { index, member ->
                    val (icon, slot) = glyph(member)
                    val memberTitle = title(member)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    ) {
                        val accent = if (slot == "surface") Alles.TextSoft else Alles.slot(slot)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier =
                                Modifier.size(42.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(accent.copy(alpha = .16f)),
                        ) {
                            val app = appOf(member)
                            if (app != null) AppIcon(app, 30.dp) { Icon(icon, null, tint = accent) }
                            else Icon(icon, null, tint = accent)
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            memberTitle,
                            color = if (member.visible) Alles.Text else Alles.Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        val span = member.spanIn(group.asSection)
                        Text(
                            "${span.columns} × ${span.rows}",
                            color = Alles.Muted,
                            style = MaterialTheme.typography.labelMedium,
                        )
                        IconButton(
                            onClick = {
                                commit()
                                onCustomizeMember(member)
                            }
                        ) {
                            Icon(
                                Icons.Rounded.Palette,
                                "Customize $memberTitle",
                                tint = Alles.TextSoft,
                            )
                        }
                        IconButton(onClick = { onMove(member, -1) }, enabled = index > 0) {
                            Icon(
                                Icons.Rounded.KeyboardArrowUp,
                                "Move $memberTitle up",
                                tint = if (index > 0) Alles.TextSoft else Alles.Faint,
                            )
                        }
                        IconButton(
                            onClick = { onMove(member, 1) },
                            enabled = index < group.cards.lastIndex,
                        ) {
                            Icon(
                                Icons.Rounded.KeyboardArrowDown,
                                "Move $memberTitle down",
                                tint =
                                    if (index < group.cards.lastIndex) Alles.TextSoft
                                    else Alles.Faint,
                            )
                        }
                        IconButton(onClick = { onRemove(member) }) {
                            Icon(
                                Icons.Rounded.Close,
                                "Remove $memberTitle from the group",
                                tint = Alles.TextSoft,
                            )
                        }
                    }
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                OutlinedButton(onClick = { picking = true }) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add tile")
                }
                TextButton(
                    onClick = {
                        commit()
                        onCustomize()
                    }
                ) {
                    Text("Customize")
                }
                TextButton(onClick = onUngroup) { Text("Ungroup") }
            }
        }
    }
    if (picking) {
        GroupPickerSheet(
            heading = "Add to ${name.trim().ifEmpty { "Group" }}",
            create = {
                if (canCreate) {
                    val close = { picking = false }
                    AddTileRow(
                        Icons.AutoMirrored.Rounded.OpenInNew,
                        Alles.Sky,
                        "New bookmark",
                        "A link to any web page",
                    ) {
                        close()
                        onNewBookmark()
                    }
                    AddTileRow(
                        Icons.Rounded.Apps,
                        Alles.Sky,
                        "New app",
                        "Opens an app on this phone",
                    ) {
                        close()
                        onNewApp()
                    }
                    AddTileRow(
                        Icons.Rounded.Explore,
                        Alles.Sky,
                        "New page",
                        "Opens a page of Alles",
                    ) {
                        close()
                        onNewPage()
                    }
                    if (hasTiles) {
                        AddTileRow(
                            iconFor("si:homeassistant"),
                            HomeAssistantBlue,
                            "New Home Assistant tile",
                            "A light, switch, scene or script",
                        ) {
                            close()
                            onNewTile()
                        }
                        AddTileRow(
                            Icons.Rounded.LibraryAdd,
                            HomeAssistantBlue,
                            "Several Home Assistant tiles",
                            "Pick lights, switches and scenes at once",
                        ) {
                            close()
                            onNewTiles()
                        }
                        AddTileRow(
                            Icons.Rounded.Thermostat,
                            Alles.Sun,
                            "New sensor tile",
                            "A reading with its history",
                        ) {
                            close()
                            onNewSensor()
                        }
                    }
                }
            },
            candidates = candidates,
            onHome = onHome,
            title = title,
            glyph = glyph,
            appOf = appOf,
            onDismiss = { picking = false },
            onPick = {
                picking = false
                onAdd(it)
            },
        )
    }
}

/** "Add tile" of a group: tiles not on Home, then the ones on Home under "On Home". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupPickerSheet(
    heading: String,
    /** Rows that make a new tile straight into the group; hidden while searching. */
    create: @Composable () -> Unit,
    candidates: List<HomeLayoutCard>,
    onHome: List<HomeLayoutCard>,
    title: (HomeLayoutCard) -> String,
    glyph: (HomeLayoutCard) -> Pair<ImageVector, String>,
    appOf: (HomeLayoutCard) -> String?,
    onDismiss: () -> Unit,
    onPick: (HomeLayoutCard) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Alles.Surface,
    ) {
        Column(
            Modifier.padding(horizontal = 20.dp).padding(bottom = 20.dp).navigationBarsPadding()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    heading,
                    style = MaterialTheme.typography.headlineSmall,
                    color = Alles.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                CloseButton(onDismiss)
            }
            Spacer(Modifier.height(12.dp))
            // A search over both lists: every word must match the tile's name or kind.
            var query by remember { mutableStateOf("") }
            OutlinedTextField(
                query,
                { query = it.take(80) },
                placeholder = { Text("Search tiles") },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Alles.Muted) },
                singleLine = true,
                keyboardOptions =
                    KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                colors = allesFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            val words = query.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
            val matches = { card: HomeLayoutCard ->
                val text = "${title(card)} ${card.kindNote()}".lowercase()
                words.all { it in text }
            }
            val shownCandidates = candidates.filter(matches)
            val shownOnHome = onHome.filter(matches)
            Column(
                Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                val row: @Composable (HomeLayoutCard) -> Unit = { card ->
                    val (icon, slot) = glyph(card)
                    AddTileRow(
                        icon,
                        if (slot == "surface") Alles.TextSoft else Alles.slot(slot),
                        title(card),
                        card.kindNote(),
                        app = appOf(card),
                    ) {
                        onPick(card)
                    }
                }
                if (words.isEmpty()) create()
                shownCandidates.forEach { row(it) }
                if (shownOnHome.isNotEmpty()) {
                    Text(
                        "On Home",
                        style = MaterialTheme.typography.titleSmall,
                        color = Alles.Text,
                        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp, start = 8.dp),
                    )
                    shownOnHome.forEach { row(it) }
                }
                if (shownCandidates.isEmpty() && shownOnHome.isEmpty()) {
                    Text(
                        if (words.isEmpty()) "Everything is in a group already."
                        else "No matching tiles.",
                        color = Alles.Muted,
                        modifier = Modifier.padding(8.dp),
                    )
                }
            }
        }
    }
}
