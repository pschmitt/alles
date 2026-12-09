package dev.pschmitt.alles.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.pschmitt.alles.net.TaskSectionPreference
import dev.pschmitt.alles.ui.components.SectionFolds
import dev.pschmitt.alles.ui.theme.Alles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Edit mode for Tasks and the media page, the same as Home's and the web's: each section a card
 * with a handle to drag and an eye to hide, saved as it changes, Done (or Back) to leave. Store
 * sections of the grocery list ([stores], shown inside [storesIn]) get their own eyes.
 */
@Composable
internal fun SectionEditMode(
    title: String,
    labels: Map<String, String>,
    sections: List<TaskSectionPreference>,
    onSave: suspend (List<TaskSectionPreference>, Set<String>) -> Unit,
    onDone: () -> Unit,
    stores: List<Pair<String, String>> = emptyList(),
    storesIn: String? = null,
    hiddenStores: Set<String> = emptySet(),
    /** The page, for which sections start collapsed by default (see [SectionFolds]). */
    page: String = "",
) {
    var draft by remember { mutableStateOf(sections) }
    var hidden by remember { mutableStateOf(hiddenStores) }
    var status by remember { mutableStateOf(SaveStatus.Idle) }
    var changes by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    suspend fun persist() {
        status = SaveStatus.Saving
        status =
            try {
                onSave(draft, hidden)
                SaveStatus.Saved
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                SaveStatus.Failed
            }
    }
    fun changed() {
        status = SaveStatus.Saving
        changes++
    }
    // Saved shortly after the last change, so a drag saves once.
    LaunchedEffect(changes) {
        if (changes == 0) return@LaunchedEffect
        delay(400)
        persist()
    }
    fun done() {
        scope.launch {
            if (status == SaveStatus.Saving) persist()
            onDone()
        }
    }
    BackHandler { done() }

    val density = LocalDensity.current
    val gap = 10.dp
    val heights = remember { mutableStateMapOf<String, Int>() }
    var dragging by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableStateOf(0f) }

    Column(
        Modifier.fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 140.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(top = 40.dp, bottom = 8.dp),
        ) {
            Text(
                title,
                style = MaterialTheme.typography.displayMedium,
                color = Alles.Text,
                modifier = Modifier.weight(1f),
            )
            SaveStatusLabel(status) { scope.launch { persist() } }
            Spacer(Modifier.width(8.dp))
            TextButton(
                onClick = ::done,
                colors =
                    ButtonDefaults.textButtonColors(
                        containerColor = Alles.Lime,
                        contentColor = Alles.Ink,
                    ),
            ) {
                Icon(Icons.Rounded.Check, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Done")
            }
        }
        Text(
            "Drag sections to move them. The arrow shows a section collapsed, the eye hides it.",
            color = Alles.Muted,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(bottom = 14.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            draft.forEach { entry ->
                // Keyed by section, so a row keeps its drag gesture while it moves.
                key(entry.section) {
                    val key = entry.section
                    val name = labels[key] ?: key
                    val lifted = dragging == key
                    Column(
                        Modifier.fillMaxWidth()
                            .onSizeChanged { heights[key] = it.height }
                            .zIndex(if (lifted) 1f else 0f)
                            .graphicsLayer {
                                if (lifted) {
                                    translationY = dragOffset
                                    scaleX = 1.02f
                                    scaleY = 1.02f
                                    shadowElevation = 16.dp.toPx()
                                    shape = RoundedCornerShape(26.dp)
                                    clip = true
                                }
                            }
                            .clip(RoundedCornerShape(26.dp))
                            .background(if (lifted) Alles.SurfaceHigh else Alles.Ink)
                            .dashed(Alles.Outline, 26.dp)
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier =
                                    Modifier.size(44.dp).pointerInput(key) {
                                        val spacing = with(density) { gap.toPx() }
                                        detectDragGestures(
                                            onDragStart = {
                                                dragging = key
                                                dragOffset = 0f
                                            },
                                            onDragEnd = {
                                                dragging = null
                                                dragOffset = 0f
                                                changed()
                                            },
                                            onDragCancel = {
                                                dragging = null
                                                dragOffset = 0f
                                            },
                                        ) { change, amount ->
                                            change.consume()
                                            dragOffset += amount.y
                                            // Swap with a neighbour once past half of it.
                                            val list = draft.toMutableList()
                                            val at = list.indexOfFirst { it.section == key }
                                            val below = list.getOrNull(at + 1)
                                            val above = list.getOrNull(at - 1)
                                            val down = below?.let { heights[it.section] } ?: 0
                                            val up = above?.let { heights[it.section] } ?: 0
                                            if (below != null && dragOffset > down / 2f) {
                                                list.add(at + 1, list.removeAt(at))
                                                draft = list
                                                dragOffset -= down + spacing
                                            } else if (above != null && dragOffset < -up / 2f) {
                                                list.add(at - 1, list.removeAt(at))
                                                draft = list
                                                dragOffset += up + spacing
                                            }
                                        }
                                    },
                            ) {
                                Icon(Icons.Rounded.DragIndicator, "Drag $name", tint = Alles.Muted)
                            }
                            Text(
                                name,
                                style = MaterialTheme.typography.titleLarge,
                                color = if (entry.visible) Alles.Text else Alles.Muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(start = 4.dp),
                            )
                            if (!entry.visible) HiddenBadge()
                            val folded = SectionFolds.collapsed(page, key, entry.collapsed)
                            if (entry.visible && folded) HiddenBadge("Collapsed")
                            // Collapsed: only the header shows until it's tapped.
                            IconButton(
                                onClick = {
                                    draft = draft.map {
                                        if (it.section == key) it.copy(collapsed = !folded) else it
                                    }
                                    SectionFolds.clearOverride(page, key)
                                    changed()
                                }
                            ) {
                                Icon(
                                    if (folded) Icons.Rounded.UnfoldMore
                                    else Icons.Rounded.UnfoldLess,
                                    if (folded) "Show $name open" else "Show $name collapsed",
                                    tint = Alles.TextSoft,
                                )
                            }
                            IconButton(
                                onClick = {
                                    draft = draft.map {
                                        if (it.section == key) it.copy(visible = !it.visible)
                                        else it
                                    }
                                    changed()
                                }
                            ) {
                                Icon(
                                    if (entry.visible) Icons.Rounded.Visibility
                                    else Icons.Rounded.VisibilityOff,
                                    if (entry.visible) "Hide $name" else "Show $name",
                                    tint = Alles.TextSoft,
                                )
                            }
                        }
                        if (key == storesIn && stores.isNotEmpty()) {
                            Column(
                                Modifier.fillMaxWidth()
                                    .padding(start = 48.dp, end = 0.dp, bottom = 4.dp)
                                    .alpha(if (entry.visible) 1f else 0.5f)
                            ) {
                                Box(Modifier.fillMaxWidth().height(1.dp).background(Alles.Outline))
                                Text(
                                    "Store sections",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Alles.Muted,
                                    modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                                )
                                stores.forEach { (id, label) ->
                                    val off = id in hidden
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            label,
                                            color = if (off) Alles.Muted else Alles.Text,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (off) HiddenBadge()
                                        IconButton(
                                            onClick = {
                                                hidden = if (off) hidden - id else hidden + id
                                                changed()
                                            }
                                        ) {
                                            Icon(
                                                if (off) Icons.Rounded.VisibilityOff
                                                else Icons.Rounded.Visibility,
                                                if (off) "Show $label" else "Hide $label",
                                                tint = Alles.TextSoft,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HiddenBadge(text: String = "Hidden") {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = Alles.Muted,
        modifier =
            Modifier.clip(CircleShape)
                .background(Alles.SurfaceHigh)
                .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}
