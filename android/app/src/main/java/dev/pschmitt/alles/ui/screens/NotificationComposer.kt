package dev.pschmitt.alles.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.pschmitt.alles.net.AdminNotify
import dev.pschmitt.alles.net.NotificationDevice
import dev.pschmitt.alles.net.NotificationOptions
import dev.pschmitt.alles.net.PushAction
import dev.pschmitt.alles.ui.components.SwitchRow
import dev.pschmitt.alles.ui.components.allesFieldColors
import java.text.DateFormat
import java.util.Date

internal class NotificationDraft {
    var target by mutableStateOf("")
    var url by mutableStateOf("")
    var channel by mutableStateOf("")
    var tag by mutableStateOf("")
    var priority by mutableStateOf("")
    var timeout by mutableStateOf("")
    var ttl by mutableStateOf("")
    var silent by mutableStateOf(false)
    var sticky by mutableStateOf(false)
    var renotify by mutableStateOf(false)
    var buttons by mutableStateOf(emptyList<UrlButton>())

    fun apply(request: AdminNotify): AdminNotify {
        require(buttons.size + request.actions.size <= 3) {
            "A notification can have at most three buttons."
        }
        require(buttons.all { it.label.isNotBlank() && it.url.isNotBlank() }) {
            "Each URL button needs a label and URL."
        }
        require(!renotify || tag.isNotBlank()) { "Add a replacement tag to repeat alerts." }
        val options =
            NotificationOptions(
                channel = channel.trim().ifEmpty { null },
                timeoutSeconds = timeout.toLongOrNull(),
                ttlSeconds = ttl.toLongOrNull(),
                priority = priority.ifEmpty { null },
                silent = silent,
                sticky = sticky,
                renotify = renotify,
            )
        val platform = target.takeIf { it == "android" || it == "web" }
        return request.copy(
            url = url.trim().ifEmpty { null },
            tag = tag.trim().ifEmpty { null },
            options = options.takeUnless { it == NotificationOptions() },
            deviceIds = target.takeIf { it.isNotEmpty() && platform == null }?.let(::listOf),
            deviceTypes = platform?.let(::listOf),
            actions =
                request.actions +
                    buttons.mapIndexed { index, button ->
                        PushAction(
                            id = "open-${index + 1}",
                            title = button.label.trim(),
                            command = "open_url",
                            args = mapOf("url" to button.url.trim()),
                        )
                    },
        )
    }
}

internal data class UrlButton(val label: String = "", val url: String = "")

@Composable
internal fun NotificationComposer(
    draft: NotificationDraft,
    devices: List<NotificationDevice>,
    updateButton: Boolean,
    onExpand: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    TextButton(
        onClick = {
            expanded = !expanded
            if (expanded) onExpand()
        }
    ) {
        Text(if (expanded) "Hide notification options" else "Notification options")
    }
    if (!expanded) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val targets = buildList {
            add("" to "All devices")
            add("android" to "Android devices")
            add("web" to "Web devices")
            devices.forEach { device ->
                val platform = if (device.type == "web") "Web" else "Android"
                val seen =
                    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                        .format(Date(device.lastSeenAt))
                add(device.id to "${device.name} ($platform) · $seen · ${device.id.takeLast(4)}")
            }
        }
        SelectNotificationOption("Send to", draft.target, targets) { draft.target = it }
        NotificationField("Open URL on tap", draft.url, 2000) { draft.url = it }
        NotificationField("Android channel ID", draft.channel, 64) { draft.channel = it }
        NotificationField("Replacement tag", draft.tag, 100) { draft.tag = it }
        SelectNotificationOption(
            "Priority",
            draft.priority,
            listOf("" to "Default", "low" to "Low", "normal" to "Normal", "high" to "High"),
        ) {
            draft.priority = it
        }
        NotificationField("Display timeout (seconds)", draft.timeout, 5, true) {
            draft.timeout = it
        }
        NotificationField("Delivery TTL (seconds)", draft.ttl, 5, true) { draft.ttl = it }
        SwitchRow("Silent", null, draft.silent, enabled = true) { draft.silent = it }
        SwitchRow("Keep visible", null, draft.sticky, enabled = true) { draft.sticky = it }
        SwitchRow("Alert again when replaced", null, draft.renotify, enabled = true) {
            draft.renotify = it
        }
        draft.buttons.forEachIndexed { index, button ->
            fun replace(next: UrlButton) {
                draft.buttons = draft.buttons.toMutableList().apply { set(index, next) }
            }
            NotificationField("Button label", button.label, 40) { replace(button.copy(label = it)) }
            NotificationField("Button URL", button.url, 2000) { replace(button.copy(url = it)) }
            TextButton(
                onClick = {
                    draft.buttons = draft.buttons.toMutableList().apply { removeAt(index) }
                }
            ) {
                Text("Remove button")
            }
        }
        TextButton(
            onClick = { draft.buttons = draft.buttons + UrlButton() },
            enabled = draft.buttons.size + (if (updateButton) 1 else 0) < 3,
        ) {
            Text("Add URL button")
        }
    }
}

@Composable
private fun NotificationField(
    label: String,
    value: String,
    limit: Int,
    numeric: Boolean = false,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value,
        { next -> onChange((if (numeric) next.filter { it in '0'..'9' } else next).take(limit)) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions =
            KeyboardOptions(keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text),
        modifier = Modifier.fillMaxWidth(),
        colors = allesFieldColors(),
    )
}

@Composable
private fun SelectNotificationOption(
    label: String,
    selected: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Column {
        Text(label)
        OutlinedButton(onClick = { menuOpen = true }) {
            Text(options.firstOrNull { it.first == selected }?.second ?: options.first().second)
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            options.forEach { (value, title) ->
                DropdownMenuItem(
                    text = { Text(title) },
                    onClick = {
                        onSelect(value)
                        menuOpen = false
                    },
                )
            }
        }
    }
}
