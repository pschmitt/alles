package dev.pschmitt.alles.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import dev.pschmitt.alles.data.MediaDownloads
import dev.pschmitt.alles.data.formatBytes
import dev.pschmitt.alles.ui.theme.Alles

/** Progress, size and speed of a running download, or why it failed; nothing otherwise. */
@Composable
fun DownloadProgress(
    status: MediaDownloads.Status?,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (status) {
        is MediaDownloads.Status.Downloading ->
            Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val fraction = status.fraction
                if (fraction != null)
                    LinearProgressIndicator(
                        progress = { fraction },
                        color = Alles.Lime,
                        trackColor = Alles.SurfaceHigh,
                        strokeCap = StrokeCap.Round,
                        modifier = Modifier.fillMaxWidth().height(6.dp),
                    )
                else
                    LinearProgressIndicator(
                        color = Alles.Lime,
                        trackColor = Alles.SurfaceHigh,
                        strokeCap = StrokeCap.Round,
                        modifier = Modifier.fillMaxWidth().height(6.dp),
                    )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        downloadSummary(status),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Alles.Muted,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onCancel) { Text("Cancel") }
                }
            }
        is MediaDownloads.Status.Failed ->
            Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    status.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Alles.Coral,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onCancel) { Text("Dismiss") }
            }
        null -> Unit
    }
}

/** "34% · 2.1 GB of 6.3 GB · 12 MB/s", as on the notification. */
fun downloadSummary(status: MediaDownloads.Status.Downloading): String =
    listOfNotNull(
            status.fraction?.let { "${(it * 100).toInt()}%" },
            when {
                status.received == 0L -> "Starting…"
                status.total != null ->
                    "${formatBytes(status.received)} of ${formatBytes(status.total)}"
                else -> formatBytes(status.received)
            },
            status.bytesPerSecond.takeIf { it > 0 }?.let { "${formatBytes(it)}\u2060/\u2060s" },
        )
        .joinToString(" · ")

/** The label of the Download button for a status. */
fun downloadLabel(status: MediaDownloads.Status?): String =
    when (status) {
        is MediaDownloads.Status.Downloading -> "Downloading…"
        is MediaDownloads.Status.Failed -> "Retry download"
        null -> "Download"
    }
