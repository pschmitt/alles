package dev.pschmitt.alles.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.pschmitt.alles.net.LiveEvent
import dev.pschmitt.alles.push.NotificationActions
import dev.pschmitt.alles.push.Notifications
import dev.pschmitt.alles.ui.theme.Alles
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

@Composable
internal fun RichNotification(
    notifications: Flow<LiveEvent>,
    onError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var current by remember { mutableStateOf<LiveEvent?>(null) }
    LaunchedEffect(notifications) {
        notifications.collectLatest { event ->
            current = event
            val timeout =
                event.options?.timeoutSeconds ?: if (event.options?.sticky == true) null else 8
            if (timeout != null) {
                delay(timeout * 1000)
                current = null
            }
        }
    }
    val event = current ?: return
    Surface(
        modifier.widthIn(max = 420.dp).fillMaxWidth(),
        color = Alles.SurfaceHigh,
        shape = MaterialTheme.shapes.large,
        shadowElevation = 8.dp,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(event.title.orEmpty(), style = MaterialTheme.typography.titleMedium)
            event.body
                ?.takeIf { it.isNotBlank() }
                ?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                event.url?.let { url ->
                    TextButton(
                        onClick = {
                            current = null
                            runCatching {
                                    context.startActivity(Notifications.openIntent(context, url))
                                }
                                .onFailure { onError() }
                        }
                    ) {
                        Text("Open")
                    }
                }
                event.actions.take(3).forEachIndexed { index, action ->
                    TextButton(
                        onClick = {
                            current = null
                            runCatching {
                                    val intent =
                                        NotificationActions.pendingIntent(
                                            context,
                                            "foreground",
                                            index,
                                            action,
                                        ) ?: error("Unsupported notification action")
                                    intent.send()
                                }
                                .onFailure { onError() }
                        }
                    ) {
                        Text(action.title)
                    }
                }
                TextButton(onClick = { current = null }) { Text("Dismiss") }
            }
        }
    }
}
