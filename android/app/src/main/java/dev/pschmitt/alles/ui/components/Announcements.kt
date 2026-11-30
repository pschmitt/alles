package dev.pschmitt.alles.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.pschmitt.alles.net.Announcement
import dev.pschmitt.alles.ui.theme.Alles
import java.text.DateFormat
import java.util.Date

/** How a level looks, as on the web: info (sky), warning (sun), critical (coral). */
data class AnnouncementLevel(val label: String, val icon: String, val color: Color)

fun announcementLevel(level: String): AnnouncementLevel =
    when (level) {
        "critical" -> AnnouncementLevel("Critical", "mdi:alert-octagon", Alles.Coral)
        "warning" -> AnnouncementLevel("Warning", "mdi:alert", Alles.Sun)
        else -> AnnouncementLevel("Info", "mdi:information", Alles.Sky)
    }

/** The most urgent announcement (and how many more); a tap lists them all. */
@Composable
fun AnnouncementTile(
    announcements: List<Announcement>,
    compact: Boolean,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
) {
    val top = announcements.firstOrNull() ?: return
    val level = announcementLevel(top.level)
    val shape = RoundedCornerShape(if (compact) 22.dp else 28.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .pressable(
                    onClick = onOpen,
                    onLongClick = LocalCardMenu.current,
                    label =
                        "${announcements.size} announcements: ${top.title.ifBlank { level.label }}",
                )
                .background(level.color.copy(alpha = 0.16f).compositeOverSurface(), shape)
                .then(
                    if (top.level == "critical")
                        Modifier.border(2.dp, level.color.copy(alpha = 0.6f), shape)
                    else Modifier
                )
                .padding(14.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.size(if (compact) 36.dp else 42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(level.color.copy(alpha = 0.22f)),
        ) {
            Icon(iconFor(level.icon), null, tint = level.color)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                top.title.ifBlank { level.label },
                color = Alles.Text,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                top.message,
                color = Alles.TextSoft,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = if (compact) 1 else 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (announcements.size > 1) {
            Spacer(Modifier.width(8.dp))
            Text(
                "+${announcements.size - 1}",
                color = level.color,
                style = MaterialTheme.typography.labelLarge,
                modifier =
                    Modifier.clip(RoundedCornerShape(50))
                        .background(level.color.copy(alpha = 0.22f))
                        .padding(horizontal = 9.dp, vertical = 3.dp),
            )
        }
    }
}

private fun Color.compositeOverSurface(): Color {
    val base = Alles.Surface
    val a = alpha
    return Color(
        red = red * a + base.red * (1 - a),
        green = green * a + base.green * (1 - a),
        blue = blue * a + base.blue * (1 - a),
    )
}

/** Every active announcement, each with Dismiss (hides it for this user). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnnouncementsSheet(
    announcements: List<Announcement>,
    online: Boolean,
    onDismissAnnouncement: (Announcement) -> Unit,
    onClose: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Alles.Surface,
    ) {
        Column(
            Modifier.padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Announcements", style = MaterialTheme.typography.headlineSmall)
            if (announcements.isEmpty()) Text("Nothing to see.", color = Alles.Muted)
            for (item in announcements) {
                val level = announcementLevel(item.level)
                Row(
                    verticalAlignment = Alignment.Top,
                    modifier =
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(Alles.SurfaceHigh)
                            .padding(14.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier.size(40.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(level.color.copy(alpha = 0.22f)),
                    ) {
                        Icon(iconFor(level.icon), null, tint = level.color)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            item.title.ifBlank { level.label },
                            color = Alles.Text,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(item.message, color = Alles.TextSoft)
                        Text(
                            listOf(
                                    level.label,
                                    item.authorName.ifBlank { item.author },
                                    DateFormat.getDateTimeInstance(
                                            DateFormat.MEDIUM,
                                            DateFormat.SHORT,
                                        )
                                        .format(Date(item.createdAt)),
                                )
                                .filter { it.isNotBlank() }
                                .joinToString(" · "),
                            color = Alles.Muted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    TextButton(onClick = { onDismissAnnouncement(item) }, enabled = online) {
                        Icon(Icons.Rounded.Check, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Dismiss")
                    }
                }
            }
        }
    }
}
