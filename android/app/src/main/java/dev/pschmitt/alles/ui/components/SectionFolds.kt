package dev.pschmitt.alles.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import dev.pschmitt.alles.ui.theme.Alles

/**
 * Sections that fold to their header (as on the web): the user's choice in Edit says how a section
 * starts, tapping its header opens or closes it until the app restarts.
 */
object SectionFolds {
    private val now = mutableStateMapOf<String, Boolean>()

    fun byDefault(page: String, section: String): Boolean =
        (page == "admin" && section != "services") ||
            ((page == "tv" || page == "stash") && section == "downloads")

    fun collapsed(page: String, section: String, choice: Boolean?): Boolean =
        choice ?: byDefault(page, section)

    fun isOpen(page: String, section: String, choice: Boolean?): Boolean =
        now["$page:$section"] ?: !collapsed(page, section, choice)

    fun clearOverride(page: String, section: String) {
        now.remove("$page:$section")
    }

    fun toggle(page: String, section: String, choice: Boolean?) {
        now["$page:$section"] = !isOpen(page, section, choice)
    }
}

/** The arrow at the end of a foldable header: down while closed, up while open. */
@Composable
fun FoldChevron(open: Boolean, modifier: Modifier = Modifier) {
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "fold")
    Icon(
        Icons.Rounded.KeyboardArrowDown,
        if (open) "Collapse" else "Expand",
        tint = Alles.Muted,
        modifier = modifier.rotate(turn),
    )
}
