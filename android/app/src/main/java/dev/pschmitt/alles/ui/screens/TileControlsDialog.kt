package dev.pschmitt.alles.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.pschmitt.alles.net.Shortcut
import dev.pschmitt.alles.net.TileControl
import dev.pschmitt.alles.ui.components.CloseButton
import dev.pschmitt.alles.ui.components.iconFor
import dev.pschmitt.alles.ui.components.pressable
import dev.pschmitt.alles.ui.theme.Alles
import kotlin.math.roundToInt

/**
 * A Home Assistant tile's controls, as on the web: the tile's state with an on/off switch, cover
 * buttons, full-width fill sliders and color presets. Values are sent when a slider is let go.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun TileControlsDialog(
    shortcut: Shortcut,
    onDismiss: () -> Unit,
    writable: Boolean = true,
    onRun: (() -> Unit)? = null,
    onToggle: (() -> Unit)? = null,
    onEdit: (() -> Unit)? = null,
    /** More below the controls, such as an entity's recent activity. */
    extra: (@Composable () -> Unit)? = null,
    send: (String, Int?) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val accent = if (shortcut.color == "surface") Alles.TextSoft else Alles.slot(shortcut.color)
    var on by remember(shortcut.id) { mutableStateOf(shortcut.isOn) }
    val brightness = shortcut.controls.find { it.id == "brightness" }
    var level by remember(shortcut.id) { mutableStateOf(brightness?.value) }
    // A cover gets its own panel; its state line follows what was just sent.
    val cover = if (writable) shortcut.coverState() else null
    var coverLabel by remember(shortcut.id, shortcut.state) { mutableStateOf(cover?.label) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Alles.Surface,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier =
                Modifier.imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 20.dp)
                    .navigationBarsPadding(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.size(52.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (on) accent else accent.copy(alpha = .16f)),
                ) {
                    Icon(iconFor(shortcut.displayIcon), null, tint = if (on) Alles.Ink else accent)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        shortcut.title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = Alles.Text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val state =
                        coverLabel
                            ?: listOfNotNull(
                                    when {
                                        shortcut.state == null -> shortcut.subtitle
                                        on -> "On"
                                        shortcut.state.state == "off" -> "Off"
                                        else -> shortcut.state.state
                                    },
                                    level?.takeIf { on }?.let { "$it%" },
                                )
                                .joinToString(" · ")
                    if (state.isNotEmpty()) {
                        Text(
                            state,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Alles.Muted,
                        )
                    }
                }
                if (onToggle != null) {
                    Switch(
                        checked = on,
                        onCheckedChange = {
                            on = it
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onToggle()
                        },
                        colors =
                            SwitchDefaults.colors(
                                checkedThumbColor = Alles.Ink,
                                checkedTrackColor = accent,
                                uncheckedThumbColor = Alles.Muted,
                                uncheckedTrackColor = Alles.SurfaceHigh,
                                uncheckedBorderColor = Alles.Outline,
                            ),
                        modifier =
                            Modifier.semantics {
                                contentDescription = "Turn ${shortcut.title} on or off"
                            },
                    )
                }
                CloseButton(onDismiss)
            }

            // What the tile does, and an explicit way to do it for scripts and scenes.
            val kind = shortcut.action?.get("kind")?.toString()?.trim('"')
            val target =
                shortcut.action?.let { action ->
                    fun field(name: String) = action[name]?.toString()?.trim('"')
                    when (kind) {
                        "service" -> "${field("domain")}.${field("service")}"
                        "todoist_quick_add" -> field("text")
                        else -> field("entity_id")
                    }
                }
            val verb =
                when (kind) {
                    "toggle" -> "Toggles"
                    "script" -> "Runs a script"
                    "scene" -> "Activates a scene"
                    "service" -> "Calls a service"
                    "todoist_quick_add" -> "Adds to Todoist"
                    else -> null
                }
            if (verb != null && target != null) {
                // What it does as a small card: the action, its target on one line, Run.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(Alles.SurfaceHigh)
                            .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            verb,
                            style = MaterialTheme.typography.labelMedium,
                            color = Alles.Muted,
                        )
                        Text(
                            target,
                            style =
                                MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                                ),
                            color = Alles.TextSoft,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (kind != "toggle" && onRun != null) {
                        Spacer(Modifier.width(12.dp))
                        Button(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onRun()
                            },
                            colors =
                                ButtonDefaults.buttonColors(
                                    containerColor = Alles.Lime,
                                    contentColor = Alles.Ink,
                                ),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (kind == "scene") "Activate" else "Run")
                        }
                    }
                }
            }

            if (cover != null) CoverControl(shortcut, cover, send) { coverLabel = it }
            val commands =
                if (writable && cover == null) shortcut.controls.filter { it.min == null }
                else emptyList()
            if (commands.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier =
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(Alles.SurfaceHigh)
                            .padding(4.dp),
                ) {
                    commands.forEach { control ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier =
                                Modifier.weight(1f)
                                    .height(68.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .pressable(
                                        onClick = {
                                            haptics.performHapticFeedback(
                                                HapticFeedbackType.LongPress
                                            )
                                            send(control.id, null)
                                        },
                                        label = control.label,
                                    ),
                        ) {
                            Icon(
                                when (control.id) {
                                    "open" -> Icons.Rounded.KeyboardArrowUp
                                    "close" -> Icons.Rounded.KeyboardArrowDown
                                    "stop" -> Icons.Rounded.Stop
                                    "lock",
                                    "unlock" -> Icons.Rounded.Lock
                                    "return" -> Icons.Rounded.Home
                                    else -> Icons.Rounded.PlayArrow
                                },
                                null,
                                tint = Alles.TextSoft,
                            )
                            Text(
                                control.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = Alles.TextSoft,
                            )
                        }
                    }
                }
            }

            (if (writable && cover == null) shortcut.controls else emptyList()).forEach { control ->
                val min = control.min ?: return@forEach
                val max = control.max ?: return@forEach
                key(shortcut.id, shortcut.controlEntity, control.id) {
                    if (control.id == "color") {
                        ColorControl(control) { send(control.id, it) }
                    } else {
                        FillSlider(
                            label = control.label,
                            icon =
                                when (control.id) {
                                    "brightness" -> Icons.Rounded.WbSunny
                                    "temperature" -> Icons.Rounded.Thermostat
                                    else -> Icons.Rounded.UnfoldMore
                                },
                            min = min,
                            max = max,
                            initial = control.value ?: (min + (max - min + 1) / 2),
                            unit = if (control.id == "temperature") " K" else "%",
                            step = if (control.id == "temperature") 50 else 1,
                            bar = accent,
                            track =
                                if (control.id == "temperature")
                                    Brush.horizontalGradient(
                                        listOf(
                                            Color(0xFFFF9F43),
                                            Color(0xFFFFE2B8),
                                            Color(0xFFF4F7FF),
                                            Color(0xFFA9C8FF),
                                        )
                                    )
                                else null,
                        ) { value ->
                            if (control.id == "brightness") {
                                level = value
                                if (value > 0) on = true
                            }
                            send(control.id, value)
                        }
                    }
                }
            }

            extra?.invoke()

            if (onEdit != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onEdit) {
                        Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp), tint = Alles.TextSoft)
                        Spacer(Modifier.width(6.dp))
                        Text("Edit", color = Alles.TextSoft)
                    }
                }
            }
        }
    }
}

/** The whole bar is the control: drag or tap anywhere; the value is sent on release. */
@Composable
private fun FillSlider(
    label: String,
    icon: ImageVector,
    min: Int,
    max: Int,
    initial: Int,
    unit: String,
    step: Int,
    bar: Color,
    track: Brush?,
    onCommit: (Int) -> Unit,
) {
    var value by remember { mutableIntStateOf(initial.coerceIn(min, max)) }
    val commit by rememberUpdatedState(onCommit)
    val range = (max - min).coerceAtLeast(1)
    val fraction = (value - min).toFloat() / range
    val shape = RoundedCornerShape(20.dp)
    BoxWithConstraints(
        Modifier.fillMaxWidth()
            .height(62.dp)
            .clip(shape)
            .then(
                if (track != null) Modifier.background(track)
                else Modifier.background(Color(0xFF25252D))
            )
            .semantics {
                contentDescription = label
                stateDescription = "$value$unit"
                progressBarRangeInfo =
                    ProgressBarRangeInfo(value.toFloat(), min.toFloat()..max.toFloat())
                setProgress { target ->
                    value = target.roundToInt().coerceIn(min, max)
                    commit(value)
                    true
                }
            }
    ) {
        val width = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        fun at(x: Float): Int {
            val raw = min + (x / width).coerceIn(0f, 1f) * range
            return ((raw / step).roundToInt() * step).coerceIn(min, max)
        }
        val gestures =
            Modifier.pointerInput(min, max) {
                    detectTapGestures { offset ->
                        value = at(offset.x)
                        commit(value)
                    }
                }
                .pointerInput(min, max) {
                    detectHorizontalDragGestures(
                        onDragStart = { value = at(it.x) },
                        onDragEnd = { commit(value) },
                    ) { change, _ ->
                        change.consume()
                        value = at(change.position.x)
                    }
                }
        if (track == null) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(bar))
        } else {
            Box(
                Modifier.offset(x = maxWidth * fraction - 3.dp)
                    .align(Alignment.CenterStart)
                    .size(width = 6.dp, height = 42.dp)
                    .border(2.dp, Alles.Ink, CircleShape)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
        SliderText(label, icon, "$value$unit", if (track == null) Alles.Text else Alles.Ink)
        if (track == null) {
            // The same text in dark over the filled part.
            Box(
                Modifier.fillMaxSize().drawWithContent {
                    clipRect(right = size.width * fraction) { this@drawWithContent.drawContent() }
                }
            ) {
                SliderText(label, icon, "$value$unit", Alles.Ink)
            }
        }
        Box(Modifier.fillMaxSize().then(gestures))
    }
}

@Composable
private fun SliderText(label: String, icon: ImageVector, value: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = color)
        Spacer(Modifier.width(10.dp))
        Text(
            label,
            color = color,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.weight(1f),
        )
        Text(value, color = color, style = MaterialTheme.typography.labelLarge)
    }
}

private val lightPresets =
    listOf(
        0xFFB46B,
        0xFFF4E5,
        0xFF3B30,
        0xFF9500,
        0xFFD60A,
        0x34C759,
        0x32D1FF,
        0x0A84FF,
        0xBF5AF2,
        0xFF375F,
    )

/** Light colors: common presets, and a hue slider for anything else. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorControl(control: TileControl, send: (Int) -> Unit) {
    var current by remember { mutableStateOf(control.value) }
    var custom by remember { mutableStateOf(false) }
    fun near(rgb: Int): Boolean {
        val value = current ?: return false
        return listOf(16, 8, 0).all { shift ->
            kotlin.math.abs(((value shr shift) and 255) - ((rgb shr shift) and 255)) < 12
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(control.label, style = MaterialTheme.typography.labelLarge, color = Alles.TextSoft)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            lightPresets.forEach { rgb ->
                val selected = near(rgb)
                Box(
                    Modifier.size(42.dp)
                        .then(
                            if (selected)
                                Modifier.border(2.dp, Alles.Text, CircleShape).padding(4.dp)
                            else Modifier
                        )
                        .clip(CircleShape)
                        .background(Color(rgb or (0xff shl 24)))
                        .pressable(
                            onClick = {
                                current = rgb
                                send(rgb)
                            },
                            label = "Color #%06X".format(rgb),
                        )
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.size(42.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.sweepGradient(
                                listOf(
                                    Color(0xFFFF3B30),
                                    Color(0xFFFFD60A),
                                    Color(0xFF34C759),
                                    Color(0xFF32D1FF),
                                    Color(0xFF0A84FF),
                                    Color(0xFFBF5AF2),
                                    Color(0xFFFF3B30),
                                )
                            )
                        )
                        .pressable(onClick = { custom = !custom }, label = "Other color"),
            ) {
                Icon(Icons.Rounded.Add, null, tint = Alles.Ink)
            }
        }
        if (custom) {
            val hues = (0..6).map { Color.hsv(it * 60f % 360f, 1f, 1f) }
            FillSlider(
                label = "Hue",
                icon = Icons.Rounded.WbSunny,
                min = 0,
                max = 359,
                initial = 0,
                unit = "°",
                step = 1,
                bar = Color.Transparent,
                track = Brush.horizontalGradient(hues),
            ) { hue ->
                val rgb =
                    android.graphics.Color.HSVToColor(floatArrayOf(hue.toFloat(), 1f, 1f)) and
                        0xFFFFFF
                current = rgb
                send(rgb)
            }
        }
    }
}
