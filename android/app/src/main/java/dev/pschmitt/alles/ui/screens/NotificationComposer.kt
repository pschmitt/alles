package dev.pschmitt.alles.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.pschmitt.alles.R
import dev.pschmitt.alles.net.AdminNotify
import dev.pschmitt.alles.net.NotificationDevice
import dev.pschmitt.alles.net.NotificationOptions
import dev.pschmitt.alles.net.PushAction
import dev.pschmitt.alles.ui.components.SwitchRow
import dev.pschmitt.alles.ui.components.allesFieldColors
import dev.pschmitt.alles.ui.theme.Alles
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
        require(buttons.size <= 3) {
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
    onChooseLink: ((String) -> Unit) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }) {
        Text(if (expanded) "Hide notification options" else "Notification options")
    }
    if (!expanded) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NotificationUrlField("Open URL on tap", draft.url, onChooseLink) { draft.url = it }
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
            NotificationUrlField("Button URL", button.url, onChooseLink) {
                replace(button.copy(url = it))
            }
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
            enabled = draft.buttons.size < 3,
        ) {
            Text("Add URL button")
        }
    }
}

private data class DeviceTarget(
    val id: String,
    val title: String,
    val brand: String = "web",
    val detail: String? = null,
)

private val platformTargets =
    listOf(
        DeviceTarget("", "All devices", "all"),
        DeviceTarget("android", "Android devices", "android"),
        DeviceTarget("web", "Web devices"),
    )

private fun deviceTarget(device: NotificationDevice): DeviceTarget {
    val browser =
        when (device.browser) {
            "chrome" -> "Chrome"
            "chromium" -> "Chromium"
            "edge" -> "Microsoft Edge"
            "firefox" -> "Firefox"
            "opera" -> "Opera"
            "safari" -> "Safari"
            "samsung" -> "Samsung Internet"
            "vivaldi" -> "Vivaldi"
            else -> null
        }
    val seen =
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
            .format(Date(device.lastSeenAt))
    return DeviceTarget(
        id = device.id,
        title = browser ?: device.name,
        brand = if (device.type == "android") "android" else device.browser ?: "web",
        detail = "$seen · ${device.id.takeLast(4)}",
    )
}

@Composable
internal fun NotificationTargetPicker(
    selected: String,
    devices: List<NotificationDevice>,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val individual = remember(devices) { devices.map(::deviceTarget) }
    val choice =
        (platformTargets + individual).firstOrNull { it.id == selected }
            ?: DeviceTarget(selected, "Device unavailable")
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Send to", color = Alles.Text, style = MaterialTheme.typography.labelLarge)
        Box {
            OutlinedButton(
                onClick = { expanded = true },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                DeviceTargetContent(choice, Modifier.weight(1f))
                Icon(Icons.Rounded.KeyboardArrowDown, null)
            }
            DropdownMenu(expanded, { expanded = false }, containerColor = Alles.SurfaceHigh) {
                fun select(target: DeviceTarget) {
                    onSelect(target.id)
                    expanded = false
                }
                platformTargets.forEach { target ->
                    val available = target.id.isEmpty() || devices.any { it.type == target.id }
                    DeviceTargetItem(
                        if (available) target else target.copy(detail = "No registered devices"),
                        target.id == selected,
                        enabled = available,
                    ) {
                        select(target)
                    }
                }
                if (individual.isNotEmpty()) {
                    Text(
                        "Individual devices",
                        Modifier.padding(start = 12.dp, top = 12.dp, bottom = 4.dp),
                        color = Alles.Muted,
                        style = MaterialTheme.typography.labelMedium,
                    )
                    individual.forEach { target ->
                        DeviceTargetItem(target, target.id == selected) { select(target) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceTargetItem(
    target: DeviceTarget,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { DeviceTargetContent(target) },
        enabled = enabled,
        trailingIcon = { if (selected) Icon(Icons.Rounded.Check, "Selected", tint = Alles.Lime) },
        onClick = onClick,
    )
}

@Composable
private fun DeviceTargetContent(target: DeviceTarget, modifier: Modifier = Modifier) {
    val brandIcon =
        when (target.brand) {
            "android" -> R.drawable.ic_device_android to Alles.Lime
            "chrome" -> R.drawable.ic_device_chrome to Alles.Sun
            "chromium" -> R.drawable.ic_device_chrome to Alles.Sky
            "firefox" -> R.drawable.ic_device_firefox to Alles.Coral
            "opera" -> R.drawable.ic_device_opera to Color(0xFFFF6785)
            "safari" -> R.drawable.ic_device_safari to Alles.Sky
            "vivaldi" -> R.drawable.ic_device_vivaldi to Color(0xFFFF6785)
            else -> null
        }
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val color = brandIcon?.second ?: Alles.Sky
        Box(
            Modifier.size(32.dp).background(color.copy(alpha = .14f), RoundedCornerShape(9.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (brandIcon != null) {
                Icon(painterResource(brandIcon.first), null, Modifier.size(18.dp), tint = color)
            } else {
                Icon(
                    if (target.brand == "all") Icons.Rounded.Devices else Icons.Rounded.Language,
                    null,
                    Modifier.size(18.dp),
                    tint = color,
                )
            }
        }
        Column {
            Text(target.title, color = Alles.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            target.detail?.let {
                Text(it, color = Alles.Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun NotificationUrlField(
    label: String,
    value: String,
    onChooseLink: ((String) -> Unit) -> Unit,
    onChange: (String) -> Unit,
) {
    Column {
        NotificationField(label, value, 2000, onChange = onChange)
        TextButton(onClick = { onChooseLink(onChange) }) { Text("Choose Alles page") }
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
