package dev.pschmitt.alles.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Stop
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pschmitt.alles.net.Highlight
import dev.pschmitt.alles.net.Person
import dev.pschmitt.alles.net.Shortcut
import dev.pschmitt.alles.ui.components.Avatar
import dev.pschmitt.alles.ui.components.ItemMenu
import dev.pschmitt.alles.ui.components.LocalCardMenu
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
    compact: Boolean = false,
    /** Sends a cover's open/stop/close: given, a cover tile shows Up, Stop and Down. */
    coverControl: ((Shortcut, String) -> Unit)? = null,
) {
    // A cover shows how far it is open, as its label and as a bar (or its buttons).
    val cover = shortcut.coverState()
    val buttons =
        if (cover == null || coverControl == null) emptyList()
        else
            listOf(
                    Triple("open", Icons.Rounded.KeyboardArrowUp, "Up"),
                    Triple("stop", Icons.Rounded.Stop, "Stop"),
                    Triple("close", Icons.Rounded.KeyboardArrowDown, "Down"),
                )
                .filter { (id) -> shortcut.controls.any { it.id == id } }
    // A toggle that is on (a cover that is open) lights up in lime, whatever its configured colour.
    val slot = if (shortcut.isOn || cover?.open == true) "lime" else shortcut.color
    val subtitle =
        when {
            queued -> "Queued"
            cover != null -> cover.label
            shortcut.state != null -> describe(shortcut)
            else -> shortcut.subtitle
        }
    DashboardTile(
        shortcut.title,
        subtitle,
        iconFor(shortcut.displayIcon),
        slot,
        wide,
        menu,
        onClick,
        onLongClick,
        compact,
        level = cover?.position?.takeIf { buttons.isEmpty() }?.let { it / 100f },
        actions =
            if (buttons.isEmpty() || coverControl == null) null
            else {
                { tint ->
                    CoverButtons(buttons, compact, tint) { coverControl(shortcut, it) }
                }
            },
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
    compact: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    /** A level from 0 to 1 as a thin bar under the text, such as how far a cover is open. */
    level: Float? = null,
    /** Buttons on the tile (a cover's Up, Stop, Down), given the tile's content color. */
    actions: (@Composable (Color) -> Unit)? = null,
) {
    var showMenu by remember { mutableStateOf(false) }
    ItemMenu(showMenu, { showMenu = false }, title, menu)
    // On Home the shared tile menu takes the long press.
    val cardMenu = LocalCardMenu.current
    // A tile turning on or off fades to its new color instead of jumping.
    val background by animateColorAsState(Alles.slot(slot), tween(300), label = "Tile color")
    val content by animateColorAsState(Alles.onSlot(slot), tween(300), label = "Tile content")
    if (compact) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier.fillMaxWidth()
                    .height(72.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .pressable(
                        onClick = onClick,
                        label = title,
                        onLongClick =
                            cardMenu
                                ?: onLongClick
                                ?: if (menu.isNotEmpty()) ({ showMenu = true }) else null,
                    )
                    // After pressable, so the whole tile springs in on a press.
                    .background(background, RoundedCornerShape(22.dp))
                    .padding(horizontal = 12.dp),
        ) {
            if (leading != null) leading()
            else
                Icon(
                    glyph,
                    contentDescription = null,
                    tint = content,
                    modifier = Modifier.size(24.dp),
                )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                subtitle?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = content.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                level?.let { LevelBar(it, content, Modifier.padding(top = 4.dp)) }
            }
            actions?.invoke(content)
        }
        return
    }
    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        modifier =
            Modifier.fillMaxWidth()
                .height(if (wide) 132.dp else 150.dp)
                .clip(RoundedCornerShape(32.dp))
                .pressable(
                    onClick = onClick,
                    label = title,
                    onLongClick =
                        cardMenu
                            ?: onLongClick
                            ?: if (menu.isNotEmpty()) ({ showMenu = true }) else null,
                )
                // After pressable, so the whole tile springs in on a press.
                .background(background, RoundedCornerShape(32.dp))
                .padding(if (wide) 20.dp else 18.dp),
    ) {
        if (leading != null) leading()
        else
            Icon(
                glyph,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(30.dp),
            )
        if (wide) {
            Column {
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
                level?.let { LevelBar(it, content, Modifier.padding(top = 8.dp)) }
                actions?.let { Box(Modifier.padding(top = 8.dp)) { it(content) } }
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
                level?.let { LevelBar(it, content, Modifier.padding(top = 8.dp)) }
                actions?.let { Box(Modifier.padding(top = 8.dp)) { it(content) } }
            }
        }
    }
}

/** A cover's Up, Stop and Down on its tile: a full-width row, or small ones on a compact tile. */
@Composable
private fun CoverButtons(
    buttons: List<Triple<String, ImageVector, String>>,
    compact: Boolean,
    tint: Color,
    send: (String) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
        modifier = if (compact) Modifier else Modifier.fillMaxWidth(),
    ) {
        buttons.forEach { (id, glyph, label) ->
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    (if (compact) Modifier.size(34.dp) else Modifier.weight(1f).height(32.dp))
                        .clip(CircleShape)
                        .background(tint.copy(alpha = 0.14f))
                        .pressable(
                            label = label,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                send(id)
                            },
                        ),
            ) {
                Icon(glyph, label, tint = tint, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** A thin bar filled to [level] (0 to 1) in [color], on a faint track of the same color. */
@Composable
private fun LevelBar(level: Float, color: Color, modifier: Modifier = Modifier) {
    val fill by animateFloatAsState(level.coerceIn(0f, 1f), tween(300), label = "Level")
    Box(
        modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(color.copy(alpha = 0.22f))
    ) {
        Box(Modifier.fillMaxWidth(fill).fillMaxHeight().background(color, CircleShape))
    }
}

/** Who is home: a person from the briefing as a Home tile. */
@Composable
internal fun PersonTile(person: Person, compact: Boolean, menu: List<MenuEntry>) {
    val look = LocalCardLook.current
    DashboardTile(
        title = look?.title ?: person.name,
        subtitle = if (person.home) "Home" else "Away",
        glyph = look?.icon?.let(::iconFor) ?: Icons.Rounded.Person,
        slot = look?.color ?: "surface",
        wide = false,
        menu = menu,
        onClick = {},
        onLongClick = null,
        compact = compact,
        leading = {
            Avatar(
                person.name,
                person.avatar,
                if (compact) 40.dp else 48.dp,
                modifier =
                    Modifier.border(
                            BorderStroke(2.dp, if (person.home) Alles.Lime else Alles.Faint),
                            CircleShape,
                        )
                        .graphicsLayer { alpha = if (person.home) 1f else 0.6f },
            )
        },
    )
}

/** A briefing highlight, such as the power draw, as a Home tile. */
@Composable
internal fun HighlightTile(highlight: Highlight, compact: Boolean) {
    val look = LocalCardLook.current
    DashboardTile(
        title = highlight.value,
        subtitle = look?.title ?: highlight.label,
        glyph = iconFor(look?.icon ?: highlight.icon ?: "bolt"),
        slot = look?.color ?: "surface",
        wide = false,
        menu = emptyList(),
        onClick = {},
        compact = compact,
        leading = {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.size(if (compact) 40.dp else 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Alles.Sun.copy(alpha = .16f)),
            ) {
                Icon(iconFor(highlight.icon ?: "bolt"), null, tint = Alles.Sun)
            }
        },
    )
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
