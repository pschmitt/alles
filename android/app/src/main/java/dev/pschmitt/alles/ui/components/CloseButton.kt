package dev.pschmitt.alles.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.pschmitt.alles.ui.theme.Alles

/** The one close button of every dialog and sheet: an × in the corner, as on the web. */
@Composable
fun CloseButton(onClick: () -> Unit, modifier: Modifier = Modifier, label: String = "Close") {
    IconButton(onClick = onClick, modifier = modifier) {
        Icon(Icons.Rounded.Close, label, tint = Alles.TextSoft)
    }
}
