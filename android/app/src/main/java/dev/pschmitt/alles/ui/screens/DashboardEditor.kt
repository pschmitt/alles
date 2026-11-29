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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import dev.pschmitt.alles.net.AllesApi
import dev.pschmitt.alles.net.ApiException
import dev.pschmitt.alles.net.DashboardSection
import dev.pschmitt.alles.net.HomeSection
import dev.pschmitt.alles.net.Profile
import dev.pschmitt.alles.net.ProfileUpdate
import dev.pschmitt.alles.net.Snapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal fun HomeSection.label(): String =
    when (this) {
        HomeSection.Bookmarks -> "Bookmarks"
        HomeSection.Shortcuts -> "Home Assistant tiles"
    }

internal data class DashboardLayout<S>(
    val sections: List<DashboardSection<S>>,
    val open: () -> Unit,
)

@Composable
internal fun <S> dashboardLayout(
    snapshot: Snapshot?,
    sections: List<DashboardSection<S>>,
    view: String,
    labelFor: (S) -> String,
    api: AllesApi,
    online: Boolean,
    allowed: Boolean = true,
    fromProfile: (Profile) -> List<DashboardSection<S>>,
    update: (Long, List<DashboardSection<S>>) -> ProfileUpdate,
    onChanged: () -> Unit,
): DashboardLayout<S> {
    val username = snapshot?.user?.username
    val scope = rememberCoroutineScope()
    var opened by
        remember(username, allowed) { mutableStateOf<Pair<Long, List<DashboardSection<S>>>?>(null) }
    var saved by remember(username) { mutableStateOf<Profile?>(null) }
    var saving by remember(username) { mutableStateOf(false) }
    var error by remember(username) { mutableStateOf<String?>(null) }
    var stale by remember(username) { mutableStateOf(false) }
    val current = saved?.takeIf { it.version > (snapshot?.profileVersion ?: 0) }
    val layout = current?.let(fromProfile) ?: sections
    val draft = opened
    if (username != null && draft != null && allowed) {
        DashboardEditor(
            sections = draft.second,
            view = view,
            labelFor = labelFor,
            canSave = online && !stale,
            saving = saving,
            error = error,
            onDismiss = { opened = null },
            onSave = { next ->
                if (!saving) {
                    saving = true
                    error = null
                    scope.launch {
                        try {
                            saved = api.saveProfile(username, update(draft.first, next))
                            opened = null
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            stale = e is ApiException && e.code == 409
                            error =
                                if (stale)
                                    "The profile changed. Reopen Edit dashboard to try again."
                                else e.message ?: "Couldn't save the dashboard."
                        } finally {
                            saving = false
                            onChanged()
                        }
                    }
                }
            },
        )
    }
    return DashboardLayout(layout) {
        if (snapshot != null && online && allowed) {
            stale = false
            error = null
            opened = (current?.version ?: snapshot.profileVersion) to layout
        }
    }
}

@Composable
private fun <S> DashboardEditor(
    sections: List<DashboardSection<S>>,
    view: String,
    labelFor: (S) -> String,
    canSave: Boolean,
    saving: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (List<DashboardSection<S>>) -> Unit,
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
                Text("Choose which sections appear on $view and in what order.")
                draft.forEachIndexed { index, entry ->
                    val label = labelFor(entry.section)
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
