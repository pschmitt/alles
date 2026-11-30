package dev.pschmitt.alles.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Blinds
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DoorFront
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.SmartButton
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.ToggleOn
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.Window
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.pschmitt.alles.net.AllesApi
import dev.pschmitt.alles.net.EntityActivity
import dev.pschmitt.alles.net.EntityHistory
import dev.pschmitt.alles.net.EntityState
import dev.pschmitt.alles.net.EntityView
import dev.pschmitt.alles.net.Shortcut
import dev.pschmitt.alles.ui.components.CloseButton
import dev.pschmitt.alles.ui.components.Segmented
import dev.pschmitt.alles.ui.components.allesFieldColors
import dev.pschmitt.alles.ui.components.iconFor
import dev.pschmitt.alles.ui.components.pressable
import dev.pschmitt.alles.ui.theme.Alles
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** An entity's glyph from its device class, else its domain (as on the web). */
internal fun entityGlyph(
    entityId: String,
    deviceClass: String?,
    icon: String? = null,
): ImageVector =
    if (icon != null) iconFor(icon)
    else
        when (deviceClass) {
            "temperature" -> Icons.Rounded.Thermostat
            "humidity",
            "moisture" -> Icons.Rounded.WaterDrop
            "power",
            "energy" -> Icons.Rounded.Bolt
            "battery" -> Icons.Rounded.BatteryStd
            "illuminance" -> Icons.Rounded.LightMode
            "door",
            "garage_door" -> Icons.Rounded.DoorFront
            "window" -> Icons.Rounded.Window
            "lock" -> Icons.Rounded.Lock
            "motion",
            "occupancy",
            "presence" -> Icons.AutoMirrored.Rounded.DirectionsRun
            "timestamp",
            "duration" -> Icons.Rounded.Schedule
            else ->
                when (entityId.substringBefore('.')) {
                    "light" -> Icons.Rounded.Lightbulb
                    "switch",
                    "input_boolean" -> Icons.Rounded.ToggleOn
                    "fan" -> Icons.Rounded.Air
                    "cover" -> Icons.Rounded.Blinds
                    "lock" -> Icons.Rounded.Lock
                    "scene" -> Icons.Rounded.AutoAwesome
                    "script" -> Icons.Rounded.PlayArrow
                    "button",
                    "input_button" -> Icons.Rounded.SmartButton
                    "automation" -> Icons.Rounded.Autorenew
                    "media_player" -> Icons.Rounded.MusicNote
                    "vacuum" -> Icons.Rounded.CleaningServices
                    "climate" -> Icons.Rounded.Thermostat
                    "humidifier" -> Icons.Rounded.WaterDrop
                    "siren" -> Icons.Rounded.Notifications
                    else -> Icons.Rounded.Sensors
                }
        }

/** On and off as a binary sensor of that device class says it (as on the web). */
private val binaryWords =
    mapOf(
        "door" to ("Open" to "Closed"),
        "garage_door" to ("Open" to "Closed"),
        "window" to ("Open" to "Closed"),
        "opening" to ("Open" to "Closed"),
        "motion" to ("Detected" to "Clear"),
        "occupancy" to ("Detected" to "Clear"),
        "presence" to ("Home" to "Away"),
        "moisture" to ("Wet" to "Dry"),
        "lock" to ("Unlocked" to "Locked"),
        "battery" to ("Low" to "Normal"),
        "problem" to ("Problem" to "OK"),
        "smoke" to ("Smoke" to "Clear"),
        "connectivity" to ("Connected" to "Disconnected"),
        "plug" to ("Plugged in" to "Unplugged"),
        "running" to ("Running" to "Not running"),
    )

/** A reading as people say it: numbers rounded, units attached (as on the web). */
internal fun sensorValue(
    state: String?,
    unit: String?,
    entityId: String? = null,
    deviceClass: String? = null,
): String {
    if (state == null || state == "unavailable" || state == "unknown") return "—"
    if (entityId?.startsWith("binary_sensor.") == true && (state == "on" || state == "off")) {
        val words = binaryWords[deviceClass] ?: ("On" to "Off")
        return if (state == "on") words.first else words.second
    }
    val number = state.toDoubleOrNull()
    val text =
        if (number != null && number.isFinite())
            NumberFormat.getNumberInstance()
                .apply { maximumFractionDigits = if (abs(number) >= 100) 0 else 1 }
                .format(number)
        else state.replace('_', ' ')
    return when {
        unit.isNullOrEmpty() -> text
        unit == "%" || unit.startsWith("°") -> "$text$unit"
        else -> "$text $unit"
    }
}

internal val EntityState.name: String
    get() = friendlyName?.takeIf { it.isNotBlank() } ?: entityId

/** A search field over the Home Assistant entities of [kind]; [onPick] gets the one tapped. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EntitySearchSheet(
    api: AllesApi,
    online: Boolean,
    title: String,
    placeholder: String,
    kind: String,
    onDismiss: () -> Unit,
    exclude: Set<String> = emptySet(),
    onPick: (EntityView) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val results by
        produceState<Result<List<EntityView>>?>(null, query, online) {
            if (!online) {
                value = Result.failure(IllegalStateException("Search needs a connection."))
                return@produceState
            }
            delay(if (query.isEmpty()) 0 else 180)
            value =
                try {
                    Result.success(api.haEntities(query, kind).filter { it.entityId !in exclude })
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
        }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Alles.Surface,
    ) {
        Column(
            Modifier.padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
                .navigationBarsPadding()
                .imePadding()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = Alles.Text,
                    modifier = Modifier.weight(1f),
                )
                CloseButton(onDismiss)
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                query,
                { query = it.take(80) },
                placeholder = { Text(placeholder) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Alles.Muted) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {}),
                colors = allesFieldColors(),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            Spacer(Modifier.height(8.dp))
            Column(
                Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                val current = results
                when {
                    current == null -> Muted("Searching…")
                    current.isFailure ->
                        Muted(
                            current.exceptionOrNull()?.message ?: "Couldn't search Home Assistant."
                        )
                    current.getOrThrow().isEmpty() ->
                        Muted(
                            if (query.isBlank()) "Nothing to show."
                            else "Nothing matches “${query.trim()}”."
                        )
                    else ->
                        current.getOrThrow().forEach { entity ->
                            EntityRow(entity) { onPick(entity) }
                        }
                }
            }
        }
    }
}

@Composable
private fun Muted(text: String) {
    Text(
        text,
        color = Alles.Muted,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(vertical = 12.dp),
    )
}

@Composable
private fun EntityRow(entity: EntityView, onClick: () -> Unit) {
    val accent = if (entity.toggle && entity.on) Alles.Lime else Alles.Sky
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .pressable(onClick = onClick, label = entity.name)
                .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.size(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = .16f)),
        ) {
            Icon(entityGlyph(entity.entityId, entity.deviceClass, entity.icon), null, tint = accent)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(entity.name, color = Alles.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${sensorValue(entity.state, entity.unit, entity.entityId, entity.deviceClass)} · ${entity.entityId}",
                color = Alles.Muted,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The search tile: find an entity, then its controls. */
@Composable
internal fun HomeAssistantSearch(
    api: AllesApi,
    online: Boolean,
    writable: Boolean,
    onDismiss: () -> Unit,
    onControl: (String, String, Int?) -> Unit,
) {
    var picked by remember { mutableStateOf<EntityView?>(null) }
    val entity = picked
    if (entity == null) {
        EntitySearchSheet(
            api,
            online,
            title = "Home Assistant",
            placeholder = "Search lights, switches, scenes…",
            kind = "actionable",
            onDismiss = onDismiss,
        ) {
            picked = it
        }
    } else {
        EntitySheet(entity, api, online, writable, onDismiss = { picked = null }) { control, value
            ->
            onControl(entity.entityId, control, value)
        }
    }
}

/** An entity's controls, as a tile's, and what happened to it lately. */
@Composable
internal fun EntitySheet(
    entity: EntityView,
    api: AllesApi,
    online: Boolean,
    writable: Boolean,
    onDismiss: () -> Unit,
    onControl: (String, Int?) -> Unit,
) {
    val shortcut =
        Shortcut(
            id = entity.entityId,
            title = entity.name,
            subtitle = entity.entityId,
            icon = entity.icon ?: "bolt",
            color = if (entity.on) "lime" else "sky",
            action = if (entity.toggle) buildJsonObject { put("kind", "toggle") } else null,
            state = EntityState(entity.entityId, if (entity.on) "on" else entity.state),
            controls = entity.controls,
        )
    TileControlsDialog(
        shortcut,
        onDismiss = onDismiss,
        writable = writable,
        onToggle = if (entity.toggle && writable) ({ onControl("toggle", null) }) else null,
        extra = { RecentActivity(api, online, entity.entityId) },
    ) { control, value ->
        onControl(control, value)
    }
}

@Composable
private fun RecentActivity(api: AllesApi, online: Boolean, entityId: String) {
    val history by
        produceState<Result<EntityHistory>?>(null, entityId, online) {
            value = loadHistory(api, online, entityId, 24)
        }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // The last day as a band of states, then what happened, as a timeline.
        history
            ?.getOrNull()
            ?.takeIf { it.states.isNotEmpty() }
            ?.let {
                Text(
                    "Last 24 hours",
                    style = MaterialTheme.typography.titleSmall,
                    color = Alles.Text,
                )
                SensorChart(it, 24)
            }
        Text("Recent activity", style = MaterialTheme.typography.titleSmall, color = Alles.Text)
        ActivityList(history)
    }
}

/** How a state reads at a glance: on (lime), gone (unavailable, unknown) or off. */
private fun stateTone(state: String): Color =
    when (state) {
        "on",
        "open",
        "playing",
        "home",
        "unlocked",
        "detected",
        "heat",
        "cool",
        "auto" -> Alles.Lime
        "unavailable",
        "unknown",
        "" -> Alles.Coral
        else -> Alles.Muted
    }

/** A state as a small colored pill. */
@Composable
private fun StatePill(state: String) {
    val tone = stateTone(state)
    Text(
        state.replace('_', ' ').replaceFirstChar { it.uppercase() },
        color = if (tone == Alles.Muted) Alles.TextSoft else tone,
        style = MaterialTheme.typography.labelMedium,
        modifier =
            Modifier.clip(RoundedCornerShape(50))
                .background(
                    if (tone == Alles.Muted) Alles.SurfaceHigh else tone.copy(alpha = 0.18f)
                )
                .padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

private suspend fun loadHistory(
    api: AllesApi,
    online: Boolean,
    entityId: String,
    hours: Int,
): Result<EntityHistory> =
    if (!online) Result.failure(IllegalStateException("History needs a connection."))
    else
        try {
            Result.success(api.haHistory(entityId, hours))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

@Composable
private fun ActivityList(history: Result<EntityHistory>?) {
    when {
        history == null -> Muted("Loading…")
        history.isFailure ->
            Muted(history.exceptionOrNull()?.message ?: "Couldn't load the activity.")
        history.getOrThrow().activity.isEmpty() -> Muted("Nothing happened in this period.")
        else -> history.getOrThrow().activity.take(20).forEach { ActivityRow(it) }
    }
}

@Composable
private fun ActivityRow(item: EntityActivity) {
    val locale = LocalConfiguration.current.locales[0]
    val at = Date(item.at)
    val day = DateFormat.getDateInstance(DateFormat.MEDIUM, locale)
    val time =
        if (day.format(at) == day.format(Date()))
            DateFormat.getTimeInstance(DateFormat.SHORT, locale).format(at)
        else java.text.SimpleDateFormat("EEE HH:mm", locale).format(at)
    // "changed to on" (Home Assistant's logbook): the state as a pill.
    val state =
        Regex("^changed to (.+)$").find(item.message)?.groupValues?.get(1)
            ?: mapOf("turned on" to "on", "turned off" to "off")[item.message]
    // A timeline: time, a dot on a line, then the change.
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
    ) {
        Text(
            time,
            color = Alles.Muted,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.width(80.dp),
        )
        Box(Modifier.width(20.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
            Box(Modifier.width(2.dp).fillMaxHeight().background(Alles.Outline))
            Box(
                Modifier.size(10.dp)
                    .clip(CircleShape)
                    .background(state?.let(::stateTone) ?: Alles.Muted)
            )
        }
        Spacer(Modifier.width(10.dp))
        Box(Modifier.padding(vertical = 5.dp)) {
            if (state != null) StatePill(state)
            else
                Text(
                    item.message,
                    color = Alles.TextSoft,
                    style = MaterialTheme.typography.bodyMedium,
                )
        }
    }
}

/** A sensor's reading, its graph for a day or a week and what happened. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SensorSheet(
    entityId: String,
    cached: EntityState?,
    api: AllesApi,
    online: Boolean,
    onDismiss: () -> Unit,
) {
    var hours by remember { mutableIntStateOf(24) }
    // Both periods load at once, so switching to the week is instant.
    val periods = remember(entityId) { mutableStateMapOf<Int, Result<EntityHistory>>() }
    LaunchedEffect(entityId, online) {
        listOf(24, 168).forEach { span ->
            launch { periods[span] = loadHistory(api, online, entityId, span) }
        }
    }
    val history = periods[hours]
    val entity = history?.getOrNull()?.entity
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Alles.Surface,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier =
                Modifier.verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
                    .navigationBarsPadding(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    entity?.name ?: cached?.name ?: entityId,
                    style = MaterialTheme.typography.headlineSmall,
                    color = Alles.Text,
                    modifier = Modifier.weight(1f),
                )
                CloseButton(onDismiss)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.size(48.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Alles.Sun.copy(alpha = .16f)),
                ) {
                    Icon(
                        entityGlyph(
                            entityId,
                            entity?.deviceClass ?: cached?.deviceClass,
                            entity?.icon ?: cached?.icon,
                        ),
                        null,
                        tint = Alles.Sun,
                    )
                }
                Spacer(Modifier.width(14.dp))
                Text(
                    sensorValue(
                        entity?.state ?: cached?.state,
                        entity?.unit ?: cached?.unit,
                        entityId,
                        entity?.deviceClass ?: cached?.deviceClass,
                    ),
                    style = MaterialTheme.typography.displaySmall,
                    color = Alles.Text,
                )
            }
            Segmented(
                listOf(24, 168),
                hours,
                { if (it == 24) "24 hours" else "7 days" },
            ) {
                hours = it
            }
            val current = history
            when {
                current == null -> Muted("Loading…")
                current.isFailure ->
                    Muted(current.exceptionOrNull()?.message ?: "Couldn't load the history.")
                else -> SensorChart(current.getOrThrow(), hours)
            }
            Text("Activity", style = MaterialTheme.typography.titleSmall, color = Alles.Text)
            ActivityList(history)
        }
    }
}

/** A line for numbers, a band of states for the rest (as on the web). */
@Composable
private fun SensorChart(history: EntityHistory, hours: Int) {
    val start = history.since
    val end = remember(history) { System.currentTimeMillis() }
    val unit = history.entity.unit
    val points =
        history.points.mapNotNull { point ->
            val at = point.getOrNull(0)?.toLong() ?: return@mapNotNull null
            val value = point.getOrNull(1) ?: return@mapNotNull null
            at to value
        }
    if (points.isEmpty() && history.states.isEmpty()) {
        Muted("No history in this period.")
        return
    }
    val line = Alles.Sun
    val on = Alles.Lime
    val off = Alles.SurfaceHigh
    val gone = Alles.Outline
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        var min = 0.0
        var max = 0.0
        if (points.isNotEmpty()) {
            min = points.minOf { it.second }
            max = points.maxOf { it.second }
            if (max - min < 1e-9) {
                min -= 1
                max += 1
            }
            Text(
                sensorValue(max.toString(), unit),
                color = Alles.Muted,
                style = MaterialTheme.typography.labelSmall,
            )
        }
        Canvas(Modifier.fillMaxWidth().height(160.dp)) {
            fun x(at: Long) =
                ((at.coerceAtLeast(start) - start).toFloat() / (end - start).coerceAtLeast(1)) *
                    size.width
            if (points.isNotEmpty()) {
                val all = points + (end to points.last().second)
                fun y(value: Double) = ((1 - (value - min) / (max - min)) * size.height).toFloat()
                val path = Path()
                all.forEachIndexed { index, (at, value) ->
                    if (index == 0) path.moveTo(x(at), y(value)) else path.lineTo(x(at), y(value))
                }
                val area =
                    Path().apply {
                        addPath(path)
                        lineTo(size.width, size.height)
                        lineTo(x(all.first().first), size.height)
                        close()
                    }
                drawPath(area, line.copy(alpha = .14f))
                drawPath(
                    path,
                    line,
                    style =
                        Stroke(
                            width = 2.5.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                )
            } else {
                val changes = history.states
                val top = size.height * .25f
                val band = size.height * .5f
                changes.forEachIndexed { index, change ->
                    val from = x(change.at)
                    val to = x(changes.getOrNull(index + 1)?.at ?: end)
                    if (to - from < .5f) return@forEachIndexed
                    val color: Color =
                        when (change.state) {
                            "on",
                            "open",
                            "playing",
                            "home",
                            "unlocked",
                            "detected" -> on
                            "unavailable",
                            "unknown" -> gone
                            else -> off
                        }
                    drawRoundRect(
                        color,
                        topLeft = Offset(from, top),
                        size = Size(to - from, band),
                        cornerRadius = CornerRadius(4.dp.toPx()),
                    )
                }
            }
        }
        if (points.isNotEmpty())
            Text(
                sensorValue(min.toString(), unit),
                color = Alles.Muted,
                style = MaterialTheme.typography.labelSmall,
            )
        val locale = LocalConfiguration.current.locales[0]
        val format =
            if (hours > 24) java.text.SimpleDateFormat("EEE", locale)
            else DateFormat.getTimeInstance(DateFormat.SHORT, locale)
        Row(Modifier.fillMaxWidth()) {
            Text(
                format.format(Date(start)),
                color = Alles.Muted,
                style = MaterialTheme.typography.labelSmall,
            )
            Spacer(Modifier.weight(1f))
            Text(
                format.format(Date((start + end) / 2)),
                color = Alles.Muted,
                style = MaterialTheme.typography.labelSmall,
            )
            Spacer(Modifier.weight(1f))
            Text(
                format.format(Date(end)),
                color = Alles.Muted,
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}
