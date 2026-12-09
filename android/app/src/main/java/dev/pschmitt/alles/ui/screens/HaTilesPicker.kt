package dev.pschmitt.alles.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.pschmitt.alles.net.AllesApi
import dev.pschmitt.alles.net.HaEntity
import dev.pschmitt.alles.net.Tile
import dev.pschmitt.alles.ui.components.CloseButton
import dev.pschmitt.alles.ui.components.allesFieldColors
import dev.pschmitt.alles.ui.components.iconFor
import dev.pschmitt.alles.ui.components.newHaTile
import dev.pschmitt.alles.ui.components.pressable
import dev.pschmitt.alles.ui.components.tileEntityDomains
import dev.pschmitt.alles.ui.theme.Alles
import kotlinx.coroutines.CancellationException

/**
 * Several Home Assistant tiles at once, as on the web: search, tap the entities to pick them, then
 * add a tile for each. [room] is how many more tiles fit; [tiled] are entities that already have a
 * tile. [onSave] gets the new tiles in the order they were picked; the caller closes the sheet once
 * they are saved.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HaTilesPickerSheet(
    user: String,
    api: AllesApi,
    room: Int,
    tiled: Set<String>,
    saving: Boolean,
    onDismiss: () -> Unit,
    onSave: (List<Tile>) -> Unit,
) {
    var entities by remember { mutableStateOf<List<HaEntity>?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    val chosen = remember { mutableStateListOf<HaEntity>() }
    LaunchedEffect(user) {
        entities =
            try {
                api.entities(user)
                    .filter { it.entityId.substringBefore('.') in tileEntityDomains }
                    .sortedBy { (it.name ?: it.entityId).lowercase() }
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
            Modifier.padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
                .navigationBarsPadding()
                .imePadding()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Several Home Assistant tiles",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Alles.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                CloseButton(onDismiss)
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                query,
                { query = it.take(80) },
                placeholder = { Text("Search lights, switches, scripts, scenes…") },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Alles.Muted) },
                singleLine = true,
                keyboardOptions =
                    KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                colors = allesFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            val words = query.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
            val all = entities
            val matches =
                all.orEmpty().filter { entity ->
                    val text = "${entity.name.orEmpty()} ${entity.entityId}".lowercase()
                    words.all { it in text }
                }
            LazyColumn(
                Modifier.heightIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                when {
                    all == null -> item { Text("Loading entities…", color = Alles.Muted) }
                    problem != null -> item { Text(problem.orEmpty(), color = Alles.Coral) }
                    matches.isEmpty() -> item { Text("No matching entities.", color = Alles.Muted) }
                }
                items(matches, key = { it.entityId }) { entity ->
                    val already = entity.entityId in tiled
                    val picked = chosen.any { it.entityId == entity.entityId }
                    EntityPickRow(entity, already, picked) {
                        if (picked) chosen.removeAll { it.entityId == entity.entityId }
                        else chosen += entity
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val count = chosen.size
                Text(
                    when {
                        saving -> "Saving…"
                        count > room ->
                            "Only $room more ${if (room == 1) "tile fits" else "tiles fit"}."
                        count > 0 -> "$count selected"
                        else -> ""
                    },
                    color = if (count > room) Alles.Coral else Alles.Muted,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = { onSave(chosen.map(::newHaTile)) },
                    enabled = count in 1..room && !saving,
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = Alles.Lime,
                            contentColor = Alles.Ink,
                        ),
                ) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        when (count) {
                            0 -> "Add tiles"
                            1 -> "Add 1 tile"
                            else -> "Add $count tiles"
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun EntityPickRow(
    entity: HaEntity,
    already: Boolean,
    picked: Boolean,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(if (picked) Alles.Lime.copy(alpha = .12f) else Alles.Surface)
                .then(
                    if (already) Modifier.alpha(.5f)
                    else
                        Modifier.pressable(
                            onClick = onClick,
                            label = entity.name ?: entity.entityId,
                        )
                )
                .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.size(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(HomeAssistantBlue.copy(alpha = .16f)),
        ) {
            Icon(iconFor(entity.icon ?: "mdi:home-assistant"), null, tint = HomeAssistantBlue)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                entity.name ?: entity.entityId,
                color = Alles.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (already) "Already a tile · ${entity.entityId}" else entity.entityId,
                color = Alles.Muted,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!already)
            Icon(
                if (picked) Icons.Rounded.Check else Icons.Rounded.Add,
                if (picked) "Picked" else null,
                tint = Alles.Lime,
            )
    }
}
