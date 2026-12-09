package dev.pschmitt.alles.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dev.pschmitt.alles.net.Shortcut
import dev.pschmitt.alles.ui.components.pressable
import dev.pschmitt.alles.ui.theme.Alles
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * A cover's state for its tile and sheet, as on the web: [position] (0 closed, 100 open) when it
 * reports one, a short [label] ("40%", "Open", "Closing…") and whether it counts as [open].
 */
internal data class CoverState(
    val position: Int?,
    val label: String,
    val open: Boolean,
    val moving: Boolean,
)

internal fun Shortcut.coverState(): CoverState? {
    val entity = controlEntity ?: (action?.get("entity_id") as? JsonPrimitive)?.contentOrNull ?: id
    if (
        !entity.startsWith("cover.") &&
            controls.none { it.id in setOf("open", "close", "position") }
    )
        return null
    val raw = state?.state.orEmpty()
    val position = controls.find { it.id == "position" }?.value
    val moving =
        when (raw) {
            "opening" -> "Opening…"
            "closing" -> "Closing…"
            else -> null
        }
    val label =
        moving
            ?: when {
                raw == "unavailable" || raw == "unknown" -> "Unavailable"
                position != null -> positionLabel(position)
                raw == "open" -> "Open"
                raw == "closed" -> "Closed"
                else -> raw
            }
    val open = if (position != null) position > 0 else raw == "open" || raw == "opening"
    return CoverState(position, label, open, moving != null)
}

private fun positionLabel(position: Int) =
    when {
        position >= 100 -> "Open"
        position <= 0 -> "Closed"
        else -> "$position%"
    }

/**
 * A cover's panel, as on the web: a window whose blind follows its position (drag it, or tap where
 * it should stop), Open/Stop/Close beside it and presets below. [onLabel] updates the sheet's state
 * line right away; the next snapshot brings the real state.
 */
@Composable
internal fun CoverControl(
    shortcut: Shortcut,
    cover: CoverState,
    send: (String, Int?) -> Unit,
    onLabel: (String) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val ids = shortcut.controls.map { it.id }.toSet()
    val positionable = "position" in ids
    var position by
        remember(shortcut.id) { mutableIntStateOf(cover.position ?: if (cover.open) 100 else 0) }
    var dragging by remember { mutableStateOf(false) }
    fun commit(value: Int) {
        position = value.coerceIn(0, 100)
        onLabel(positionLabel(position))
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        send("position", position)
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CoverWindow(
                position = position,
                animate = !dragging,
                modifier =
                    Modifier.weight(1f)
                        .height(240.dp)
                        .then(
                            if (!positionable) Modifier
                            else
                                Modifier.semantics {
                                        contentDescription = "${shortcut.title} position"
                                        stateDescription = positionLabel(position)
                                        progressBarRangeInfo =
                                            ProgressBarRangeInfo(position.toFloat(), 0f..100f, 99)
                                        setProgress { target ->
                                            commit(target.roundToInt())
                                            true
                                        }
                                    }
                                    .pointerInput(shortcut.id) {
                                        // The blind's lower edge follows the finger: the top of
                                        // the window is open, the bottom closed.
                                        fun at(y: Float) =
                                            (100 - (y / size.height).coerceIn(0f, 1f) * 100)
                                                .roundToInt()
                                        detectTapGestures { commit(at(it.y)) }
                                    }
                                    .pointerInput(shortcut.id) {
                                        fun at(y: Float) =
                                            (100 - (y / size.height).coerceIn(0f, 1f) * 100)
                                                .roundToInt()
                                        detectVerticalDragGestures(
                                            onDragStart = {
                                                dragging = true
                                                position = at(it.y)
                                            },
                                            onDragEnd = {
                                                dragging = false
                                                commit(position)
                                            },
                                            onDragCancel = { dragging = false },
                                        ) { change, _ ->
                                            change.consume()
                                            position = at(change.position.y)
                                        }
                                    }
                        ),
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.width(96.dp).height(240.dp),
            ) {
                listOf(
                        Triple("open", Icons.Rounded.KeyboardArrowUp, "Open") to 100,
                        Triple("stop", Icons.Rounded.Stop, "Stop") to null,
                        Triple("close", Icons.Rounded.KeyboardArrowDown, "Close") to 0,
                    )
                    .filter { (control, _) -> control.first in ids }
                    .forEach { (control, target) ->
                        val (id, glyph, label) = control
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier =
                                Modifier.weight(1f)
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Alles.SurfaceHigh)
                                    .pressable(
                                        label = label,
                                        onClick = {
                                            haptics.performHapticFeedback(
                                                HapticFeedbackType.LongPress
                                            )
                                            send(id, null)
                                            if (target != null) {
                                                position = target
                                                onLabel(if (target > 0) "Opening…" else "Closing…")
                                            }
                                        },
                                    ),
                        ) {
                            Icon(glyph, null, tint = Alles.TextSoft)
                            Text(
                                label,
                                style = MaterialTheme.typography.labelMedium,
                                color = Alles.TextSoft,
                            )
                        }
                    }
            }
        }
        if (positionable) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier =
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Alles.SurfaceHigh)
                        .padding(4.dp),
            ) {
                listOf("Closed" to 0, "25%" to 25, "50%" to 50, "75%" to 75, "Open" to 100)
                    .forEach { (label, value) ->
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier =
                                Modifier.weight(1f)
                                    .height(40.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (position == value) Alles.Lime else Color.Transparent
                                    )
                                    .pressable(
                                        label = "Set to $label",
                                        onClick = { commit(value) },
                                    ),
                        ) {
                            Text(
                                label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (position == value) Alles.Ink else Alles.TextSoft,
                            )
                        }
                    }
            }
        }
    }
}

/** The window: sky behind cross bars, and a slatted blind down to the closed share. */
@Composable
private fun CoverWindow(position: Int, animate: Boolean, modifier: Modifier = Modifier) {
    val target = 1f - position.coerceIn(0, 100) / 100f
    val animated by animateFloatAsState(target, tween(300), label = "Blind")
    val closed = if (animate) animated else target
    val sky = lerp(Alles.SurfaceHigh, Alles.Sky, .38f)
    val slat = Alles.Outline
    val gap = lerp(Alles.Outline, Color.Black, .35f)
    val rail = Alles.Lime
    val frame = Alles.Outline
    Box(modifier.clip(RoundedCornerShape(20.dp)).border(2.dp, frame, RoundedCornerShape(20.dp))) {
        Canvas(Modifier.fillMaxSize()) {
            // Sky fading to the surface, and the window's cross bars.
            drawRect(
                androidx.compose.ui.graphics.Brush.verticalGradient(listOf(sky, Alles.SurfaceHigh))
            )
            drawRect(
                frame,
                Offset(size.width / 2 - 1.dp.toPx(), 0f),
                Size(2.dp.toPx(), size.height),
            )
            drawRect(
                frame,
                Offset(0f, size.height / 2 - 1.dp.toPx()),
                Size(size.width, 2.dp.toPx()),
            )
            // The blind: slats down to its lower edge, then the rail you pull.
            val edge = size.height * closed
            if (edge > 0f) {
                drawRect(gap, Offset.Zero, Size(size.width, edge))
                val pitch = 16.dp.toPx()
                val slatHeight = 13.6.dp.toPx()
                var y = 0f
                while (y < edge) {
                    drawRect(slat, Offset(0f, y), Size(size.width, minOf(slatHeight, edge - y)))
                    y += pitch
                }
                val railHeight = 5.dp.toPx()
                drawRect(
                    rail,
                    Offset(0f, (edge - railHeight).coerceAtLeast(0f)),
                    Size(size.width, railHeight),
                )
            }
        }
        Text(
            positionLabelLong(position),
            style = MaterialTheme.typography.labelLarge,
            color = Alles.Text,
            modifier =
                Modifier.align(Alignment.BottomStart)
                    .padding(10.dp)
                    .clip(CircleShape)
                    .background(Alles.Surface.copy(alpha = .85f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

private fun positionLabelLong(position: Int) =
    when {
        position >= 100 -> "Open"
        position <= 0 -> "Closed"
        else -> "$position% open"
    }
