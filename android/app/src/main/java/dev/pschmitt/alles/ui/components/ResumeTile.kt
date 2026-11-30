package dev.pschmitt.alles.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.pschmitt.alles.net.TvItem
import dev.pschmitt.alles.ui.theme.Alles

/**
 * What Jellyfin would resume: the latest started movie or episode, its still behind the title, a
 * play button and its progress; a tap plays it on. Without one it says so and opens TV. As on the
 * web.
 */
@Composable
fun ResumeTile(
    item: TvItem?,
    compact: Boolean,
    modifier: Modifier = Modifier,
    onPlay: (TvItem) -> Unit,
    onOpenTv: () -> Unit,
) {
    val shape = RoundedCornerShape(if (compact) 22.dp else 32.dp)
    Box(
        modifier
            .fillMaxWidth()
            .height(if (compact) 72.dp else 150.dp)
            .clip(shape)
            .pressable(
                onClick = { if (item != null) onPlay(item) else onOpenTv() },
                onLongClick = LocalCardMenu.current,
                label = item?.let { "Resume ${it.title}" } ?: "Open TV",
            )
            .background(Alles.Surface)
    ) {
        if (item == null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxSize().padding(16.dp),
            ) {
                Icon(Icons.Rounded.PlayArrow, null, tint = Alles.Sky)
                Spacer(Modifier.width(10.dp))
                Text("Nothing to resume", color = Alles.TextSoft)
            }
            return@Box
        }
        Artwork(item.thumb ?: item.poster, Modifier.fillMaxSize(), item.title)
        Box(
            Modifier.fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.15f), Color.Black.copy(alpha = 0.85f))
                    )
                )
        )
        Row(
            verticalAlignment = Alignment.Bottom,
            modifier =
                Modifier.fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = if (compact) 10.dp else 14.dp),
        ) {
            Column(
                Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Bottom,
            ) {
                if (!compact)
                    Text(
                        "Resume",
                        color = Color.White.copy(alpha = 0.75f),
                        style = MaterialTheme.typography.labelMedium,
                    )
                Text(
                    item.title,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                item.subtitle?.let {
                    Text(
                        it,
                        color = Color.White.copy(alpha = 0.8f),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.size(if (compact) 38.dp else 44.dp)
                        .clip(CircleShape)
                        .background(Alles.Lime),
            ) {
                Icon(Icons.Rounded.PlayArrow, "Play", tint = Alles.Ink)
            }
        }
        // How far along it is.
        Box(
            Modifier.align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(4.dp)
                .background(Color.White.copy(alpha = 0.2f))
        ) {
            Box(
                Modifier.fillMaxWidth((item.progress ?: 0.0).toFloat().coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .background(Alles.Lime)
            )
        }
    }
}
