package dev.pschmitt.alles.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import dev.pschmitt.alles.net.TileSize
import dev.pschmitt.alles.ui.components.pressable
import dev.pschmitt.alles.ui.theme.Alles

/** One of the (up to four) members in a group's preview: its icon and color slot. */
internal data class GroupPreviewItem(val glyph: ImageVector, val slot: String)

/**
 * A group on Home, like a folder on an Android home screen: a rounded square holding a 2x2 grid of
 * its members' icons. Mini shows just the preview, compact a row with the name, else the preview
 * above the name. [slot] is the tile's own color, if the user set one.
 */
@Composable
internal fun GroupTile(
    title: String,
    count: Int,
    items: List<GroupPreviewItem>,
    emptyGlyph: ImageVector,
    slot: String?,
    size: TileSize,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
) {
    val tile = slot ?: "surface"
    val fill = Alles.slot(tile)
    val content = Alles.onSlot(tile)
    val subtitle = groupCountLabel(count)
    val shape = RoundedCornerShape(if (size == TileSize.Regular) 32.dp else 22.dp)
    val press =
        Modifier.clip(shape)
            .pressable(
                onClick = onClick,
                onLongClick = onLongClick,
                label = "Open $title, $subtitle",
            )
            .background(fill, shape)
    when (size) {
        TileSize.Mini ->
            Box(Modifier.fillMaxSize().then(press).padding(8.dp)) {
                GroupPreview(items, emptyGlyph, content, Modifier.fillMaxSize(), 16.dp, 3.dp)
            }
        TileSize.Compact ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxSize().then(press).padding(horizontal = 12.dp),
            ) {
                GroupPreview(items, emptyGlyph, content, Modifier.size(48.dp), 14.dp, 3.dp)
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        color = content,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = content.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        TileSize.Regular ->
            Column(
                verticalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxSize().then(press).padding(18.dp),
            ) {
                GroupPreview(items, emptyGlyph, content, Modifier.size(56.dp), 16.dp, 4.dp)
                Column {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleLarge,
                        color = content,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = content.copy(alpha = 0.7f),
                        maxLines = 1,
                    )
                }
            }
    }
}

/** The folder icon: a darker rounded square with the members as small rounded squares. */
@Composable
internal fun GroupPreview(
    items: List<GroupPreviewItem>,
    emptyGlyph: ImageVector,
    tint: Color,
    modifier: Modifier,
    corner: Dp,
    gap: Dp,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .clip(RoundedCornerShape(corner))
                .background(Color.Black.copy(alpha = 0.28f))
                .padding(gap + 1.dp),
    ) {
        if (items.isEmpty()) {
            Icon(emptyGlyph, null, tint = tint, modifier = Modifier.fillMaxSize(0.6f))
            return@Box
        }
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
            for (row in 0..1) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(gap),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) {
                    for (column in 0..1) {
                        val item = items.getOrNull(row * 2 + column)
                        val cellShape = RoundedCornerShape(corner * 0.4f)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier =
                                Modifier.weight(1f)
                                    .fillMaxHeight()
                                    .clip(cellShape)
                                    .background(
                                        when {
                                            item == null -> Color.White.copy(alpha = 0.06f)
                                            item.slot == "surface" -> Alles.SurfaceHigh
                                            else -> Alles.slot(item.slot)
                                        }
                                    ),
                        ) {
                            if (item != null)
                                Icon(
                                    item.glyph,
                                    null,
                                    tint =
                                        if (item.slot == "surface") Alles.TextSoft
                                        else Alles.onSlot(item.slot),
                                    modifier = Modifier.fillMaxSize(0.62f),
                                )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The folder opened: a centered rounded panel over a scrim, scaling up from 85% and fading in. Tap
 * outside or Back closes it. [onEdit] (null when the user can't edit Home) shows a pencil.
 */
@Composable
internal fun GroupPanel(
    title: String,
    onEdit: (() -> Unit)?,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        // The scrim is ours, to fade in with the panel.
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0f) }
        val progress = remember { Animatable(0f) }
        LaunchedEffect(Unit) { progress.animateTo(1f, tween(220)) }
        val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.78f).dp
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.6f * progress.value))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClickLabel = "Close",
                        onClick = onDismiss,
                    ),
        ) {
            val shape = RoundedCornerShape(28.dp)
            Column(
                Modifier.padding(horizontal = 20.dp)
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .graphicsLayer {
                        val scale = 0.85f + 0.15f * progress.value
                        scaleX = scale
                        scaleY = scale
                        alpha = progress.value
                    }
                    .clip(shape)
                    .background(Alles.SurfaceHigh)
                    .border(1.dp, Alles.Outline, shape)
                    // Taps on the panel itself don't close it.
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 20.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(
                        title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = Alles.Text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (onEdit != null) {
                        IconButton(onClick = onEdit) {
                            Icon(Icons.Rounded.Edit, "Edit group", tint = Alles.TextSoft)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier.weight(1f, fill = false)
                        .padding(end = 8.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    content()
                }
            }
        }
    }
}
