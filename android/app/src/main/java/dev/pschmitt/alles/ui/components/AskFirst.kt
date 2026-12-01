package dev.pschmitt.alles.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import dev.pschmitt.alles.net.HomeCardKind
import dev.pschmitt.alles.net.HomeLayoutCard
import dev.pschmitt.alles.net.Shortcut
import dev.pschmitt.alles.ui.theme.Alles

/** A question before a tile acts ("Ask first"): what, why, the button's word and the action. */
data class AskFirst(
    val title: String,
    val text: String,
    val action: String,
    val run: () -> Unit,
)

/** Shows an [AskFirst]; without a provider (previews) it just runs. */
val LocalAskFirst = compositionLocalOf<(AskFirst) -> Unit> { { it.run() } }

/** Tiles whose tap does something; Home Assistant tiles keep "Ask first" on the tile. */
fun HomeLayoutCard.confirmable(): Boolean =
    kind == HomeCardKind.Bookmark ||
        (kind == HomeCardKind.Overview && (id == "nextUp" || id == "resume"))

/** What a tile does, as a menu entry says it (web/app.js `tileActionLabel`). */
val Shortcut.actionLabel: String
    get() =
        when (action?.get("kind")?.toString()?.trim('"')) {
            "toggle" -> "Toggle"
            "scene" -> "Activate"
            "todoist_quick_add" -> "Add"
            else -> "Run"
        }

/** The question for a Home Assistant tile set to "Ask first", as on the web (`askTile`). */
fun Shortcut.askFirst(run: () -> Unit): AskFirst {
    val kind = action?.get("kind")?.toString()?.trim('"')
    val verb =
        when (kind) {
            "toggle" ->
                when {
                    state?.state == null -> "Toggle"
                    state.state in OnStates -> "Turn off"
                    else -> "Turn on"
                }
            "scene" -> "Activate"
            else -> "Run"
        }
    return AskFirst("$verb $title?", subtitle ?: "This tile asks first.", verb, run)
}

@Composable
fun AskFirstDialog(ask: AskFirst?, onDismiss: () -> Unit) {
    ask ?: return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(ask.title) },
        text = if (ask.text.isBlank()) null else ({ Text(ask.text, color = Alles.TextSoft) }),
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    ask.run()
                }
            ) {
                Text(ask.action)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** States that read as "on" (web/app.js `onStates`). */
private val OnStates = setOf("on", "open", "playing", "home", "unlocked", "heat", "cool", "auto")
