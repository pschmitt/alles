package dev.pschmitt.alles.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import dev.pschmitt.alles.net.DashboardSection
import dev.pschmitt.alles.net.HomeSection

internal fun HomeSection.label(): String =
    when (this) {
        HomeSection.Bookmarks -> "Bookmarks"
        HomeSection.Shortcuts -> "Home Assistant tiles"
    }

@Composable
internal fun DashboardEditor(
    sections: List<DashboardSection>,
    canSave: Boolean,
    saving: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (List<DashboardSection>) -> Unit,
) {
    var draft by remember { mutableStateOf(sections) }
    fun move(index: Int, delta: Int) {
        draft = draft.toMutableList().apply { add(index + delta, removeAt(index)) }
    }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Edit dashboard") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Choose which sections appear on Home and in what order.")
                draft.forEachIndexed { index, entry ->
                    val label = entry.section.label()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            modifier =
                                Modifier.weight(1f)
                                    .toggleable(
                                        value = entry.visible,
                                        enabled = !saving,
                                        role = Role.Checkbox,
                                        onValueChange = { visible ->
                                            draft = draft.map {
                                                if (it.section == entry.section)
                                                    it.copy(visible = visible)
                                                else it
                                            }
                                        },
                                    ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = entry.visible, onCheckedChange = null)
                            Text(label)
                        }
                        IconButton(
                            onClick = { move(index, -1) },
                            enabled = !saving && index > 0,
                        ) {
                            Icon(Icons.Rounded.KeyboardArrowUp, "Move $label up")
                        }
                        IconButton(
                            onClick = { move(index, 1) },
                            enabled = !saving && index < draft.lastIndex,
                        ) {
                            Icon(Icons.Rounded.KeyboardArrowDown, "Move $label down")
                        }
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(draft) }, enabled = canSave && !saving) {
                Text(if (saving) "Saving…" else "Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text("Cancel") } },
    )
}
