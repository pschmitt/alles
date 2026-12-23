package dev.pschmitt.alles.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.pschmitt.alles.data.db.PendingAction
import dev.pschmitt.alles.ui.theme.Alles

/** Opens the list of failed actions from anywhere. */
val LocalShowFailed = staticCompositionLocalOf<() -> Unit> { {} }

/** Actions that were given up on, each with Retry and Discard. */
@Composable
fun FailedActionsDialog(
    actions: List<PendingAction>,
    describe: (PendingAction) -> String,
    onRetry: (String) -> Unit,
    onDiscard: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Not done") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
            ) {
                for (action in actions) {
                    Column {
                        Text(
                            describe(action).replaceFirstChar(Char::uppercase),
                            style = MaterialTheme.typography.titleMedium,
                            color = Alles.Text,
                        )
                        Text(
                            listOfNotNull(action.lastError, ago(action.createdAt))
                                .joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Alles.TextSoft,
                        )
                        Row {
                            TextButton(onClick = { onRetry(action.id) }) {
                                Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Retry")
                            }
                            TextButton(onClick = { onDiscard(action.id) }) {
                                Icon(Icons.Rounded.Delete, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Discard")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
