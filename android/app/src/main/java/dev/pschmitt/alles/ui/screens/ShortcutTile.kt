package dev.pschmitt.alles.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pschmitt.alles.net.Shortcut
import dev.pschmitt.alles.ui.components.ItemMenu
import dev.pschmitt.alles.ui.components.MenuEntry
import dev.pschmitt.alles.ui.components.iconFor
import dev.pschmitt.alles.ui.components.pressable
import dev.pschmitt.alles.ui.theme.Alles

@Composable
internal fun ShortcutTile(
    shortcut: Shortcut,
    queued: Boolean,
    wide: Boolean,
    menu: List<MenuEntry>,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    // A toggle that is on lights up in lime, whatever its configured colour.
    val slot = if (shortcut.isOn) "lime" else shortcut.color
    val subtitle =
        when {
            queued -> "Queued"
            shortcut.state != null -> describe(shortcut)
            else -> shortcut.subtitle
        }
    DashboardTile(
        shortcut.title,
        subtitle,
        iconFor(shortcut.icon),
        slot,
        wide,
        menu,
        onClick,
        onLongClick,
    )
}

@Composable
internal fun DashboardTile(
    title: String,
    subtitle: String?,
    glyph: ImageVector,
    slot: String,
    wide: Boolean,
    menu: List<MenuEntry>,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    var showMenu by remember { mutableStateOf(false) }
    ItemMenu(showMenu, { showMenu = false }, title, menu)
    val background = Alles.slot(slot)
    val content = Alles.onSlot(slot)
    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        modifier =
            Modifier.fillMaxWidth()
                .height(if (wide) 132.dp else 150.dp)
                .clip(RoundedCornerShape(32.dp))
                .background(background)
                .pressable(
                    onClick = onClick,
                    label = title,
                    onLongClick =
                        onLongClick ?: if (menu.isNotEmpty()) ({ showMenu = true }) else null,
                )
                .padding(if (wide) 20.dp else 18.dp),
    ) {
        Icon(
            glyph,
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(30.dp),
        )
        if (wide) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineMedium.copy(fontSize = 30.sp),
                    color = content,
                    modifier = Modifier.weight(1f),
                )
                subtitle?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelMedium,
                        color = content.copy(alpha = 0.7f),
                    )
                }
            }
        } else {
            Column {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    color = content,
                    maxLines = 2,
                )
                subtitle?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                        color = content.copy(alpha = 0.7f),
                    )
                }
            }
        }
    }
}

private fun describe(shortcut: Shortcut): String {
    val state = shortcut.state ?: return ""
    return when (state.state) {
        "on" -> "On"
        "off" -> "Off"
        "unavailable" -> "Unavailable"
        else -> state.state + (state.unit ?: "")
    }
}
