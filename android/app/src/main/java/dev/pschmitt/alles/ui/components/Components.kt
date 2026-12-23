package dev.pschmitt.alles.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.pschmitt.alles.data.AppState
import dev.pschmitt.alles.ui.theme.Alles
import kotlin.math.abs
import kotlinx.coroutines.delay

/**
 * Opens a Home tile's shared menu (hold or right-click), when the tile is on Home: every tile's
 * long press goes there, so all show the same kind of menu.
 */
val LocalCardMenu = androidx.compose.runtime.compositionLocalOf<(() -> Unit)?> { null }

/** Server icon names to glyphs. */
fun iconFor(name: String?): ImageVector =
    // Home Assistant's icons come from the server (blank until loaded).
    if (name != null && (name.startsWith("mdi:") || name.startsWith("si:")))
        MdiIcons.get(name) ?: MdiIcons.Blank
    else
        when (name) {
            "moon" -> Icons.Rounded.Bedtime
            "auto",
            "bulb",
            "light" -> Icons.Rounded.Lightbulb
            "coffee" -> Icons.Rounded.Coffee
            "cart" -> Icons.Rounded.ShoppingCart
            "thermometer",
            "heating" -> Icons.Rounded.Thermostat
            "snow",
            "ac" -> Icons.Rounded.AcUnit
            "lock" -> Icons.Rounded.Lock
            "music" -> Icons.Rounded.MusicNote
            "home" -> Icons.Rounded.Home
            "sun" -> Icons.Rounded.WbSunny
            else -> Icons.Rounded.Bolt
        }

enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    Today("today", "Home", Icons.Rounded.Home),
    Home("home", "Home", Icons.Rounded.Home), // Restored from older saved navigation state.
    // The same order and icons as the web's tab bar.
    Tasks("tasks", "Tasks", Icons.Rounded.CheckBox),
    Chat("chat", "Chat", Icons.Rounded.ChatBubble),
    Tv("tv", "TV", Icons.Rounded.Tv),
    Files("files", "Files", Icons.Rounded.Folder),
    Stash("stash", "Stash", Icons.Rounded.Movie),
    Admin("admin", "Admin", Icons.Rounded.Shield);

    /** Connector tabs are subject to per-user access. */
    val isUserTab: Boolean
        get() = this != Today && this != Home && this != Admin
}

/**
 * The floating pill navigation: the selected tab grows into a labelled lime pill. Slide along the
 * bar to move the pill a tab at a time; the tab opens when the finger lifts, and a short flick
 * moves one tab.
 */
@Composable
fun PillNav(
    current: Tab,
    onSelect: (Tab) -> Unit,
    tabs: List<Tab>,
    onSwipeUp: () -> Unit,
    modifier: Modifier = Modifier,
    onTripleTap: (Tab) -> Unit = {},
    onReorder: ((List<Tab>) -> Unit)? = null,
) {
    // Flick up on the bar for the command palette (taps on tabs still work).
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val gesture =
        Modifier.pointerInput(Unit) {
            var travelled = 0f
            var fired = false
            detectVerticalDragGestures(
                onDragStart = {
                    travelled = 0f
                    fired = false
                },
                onVerticalDrag = { change, amount ->
                    travelled += amount
                    if (!fired && travelled < -48.dp.toPx()) {
                        fired = true
                        change.consume()
                        haptics.performHapticFeedback(
                            androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress
                        )
                        onSwipeUp()
                    }
                },
            )
        }
    val latestTabs by rememberUpdatedState(tabs)
    val latestCurrent by rememberUpdatedState(current)
    val latestSelect by rememberUpdatedState(onSelect)
    // A quick switcher: every half tab (at most 48 dp) of sliding switches at once, with a tick;
    // a short flick switches one tab.
    val slide =
        Modifier.pointerInput(Unit) {
            var travelled = 0f
            var start = 0
            var moved = 0
            fun go(steps: Int) {
                val list = latestTabs
                moved = steps
                val target = list[(start + steps).coerceIn(0, list.lastIndex)]
                if (target != latestCurrent) {
                    haptics.performHapticFeedback(
                        androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove
                    )
                    latestSelect(target)
                }
            }
            detectHorizontalDragGestures(
                onDragStart = {
                    travelled = 0f
                    moved = 0
                    start = latestTabs.indexOf(latestCurrent).coerceAtLeast(0)
                },
                onHorizontalDrag = { change, amount ->
                    change.consume()
                    travelled += amount
                    val step =
                        minOf(48.dp.toPx(), size.width / latestTabs.size.coerceAtLeast(1) / 2f)
                    val steps = (travelled / step).toInt()
                    if (steps != moved) go(steps)
                },
                onDragEnd = {
                    if (moved == 0 && abs(travelled) > 20.dp.toPx())
                        go(if (travelled > 0) 1 else -1)
                },
            )
        }
    // Long-press a tab, then drag it to its new place; the others make room as it passes.
    // One state for the bar's life: the gesture below keeps writing to it across reorders
    // (a state keyed on `tabs` would be replaced under it after the first one).
    var order by remember { mutableStateOf(tabs) }
    var dragging by remember { mutableStateOf<Tab?>(null) }
    LaunchedEffect(tabs) { if (dragging == null) order = tabs }
    val spans = remember { mutableStateMapOf<Tab, ClosedFloatingPointRange<Float>>() }
    var barLeft by remember { mutableFloatStateOf(0f) }
    val latestOrder by rememberUpdatedState(order)
    val latestReorder by rememberUpdatedState(onReorder)
    val reorder =
        Modifier.pointerInput(onReorder != null) {
            if (onReorder == null) return@pointerInput
            awaitEachGesture {
                val down =
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                // Null: held still long enough. False: lifted or moved first (a tap or a slide).
                val early =
                    withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        var gone = false
                        while (!gone) {
                            val change =
                                awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull {
                                    it.id == down.id
                                }
                            gone =
                                change == null ||
                                    !change.pressed ||
                                    (change.position - down.position).getDistance() >
                                        viewConfiguration.touchSlop
                        }
                        false
                    }
                if (early != null) return@awaitEachGesture
                val tab =
                    latestOrder.firstOrNull { spans[it]?.contains(down.position.x) == true }
                        ?: return@awaitEachGesture
                haptics.performHapticFeedback(
                    androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress
                )
                dragging = tab
                val before = latestOrder
                while (true) {
                    val change =
                        awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull {
                            it.id == down.id
                        } ?: break
                    change.consume()
                    if (!change.pressed) break
                    val x = change.position.x
                    val list = latestOrder
                    val from = list.indexOf(tab)
                    val target =
                        list
                            .indexOfFirst { other ->
                                spans[other]?.let { x < (it.start + it.endInclusive) / 2 } == true
                            }
                            .let { if (it < 0) list.lastIndex else it }
                            .let { if (it > from) it - 1 else it }
                            .coerceIn(0, list.lastIndex)
                    if (target != from) {
                        order = list.toMutableList().apply { add(target, removeAt(from)) }
                        haptics.performHapticFeedback(
                            androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove
                        )
                    }
                }
                dragging = null
                if (latestOrder != before) latestReorder?.invoke(latestOrder)
            }
        }
    // Three quick taps on a tab (TV shows Stash for now, Stash hides it again).
    var lastTap by remember { mutableStateOf<Tab?>(null) }
    var taps by remember { mutableIntStateOf(0) }
    var tapAt by remember { mutableLongStateOf(0L) }
    fun tapped(tab: Tab) {
        val now = android.os.SystemClock.uptimeMillis()
        taps = if (tab == lastTap && now - tapAt < 450) taps + 1 else 1
        lastTap = tab
        tapAt = now
        onSelect(tab)
        if (taps == 3) {
            taps = 0
            onTripleTap(tab)
        }
    }
    Surface(
        color = Alles.SurfaceHigh,
        shape = RoundedCornerShape(34.dp),
        shadowElevation = 12.dp,
        modifier =
            modifier
                .fillMaxWidth()
                .height(68.dp)
                .onGloballyPositioned { barLeft = it.boundsInRoot().left }
                .then(gesture)
                .then(slide)
                .then(reorder),
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp),
        ) {
            val compact = order.size > 5
            order.forEach { tab ->
                // Keyed, so a tab keeps its node (and its measured place) when the order changes.
                key(tab) {
                    val selected = tab == current
                    val lifted by
                        animateFloatAsState(if (tab == dragging) 1.12f else 1f, label = "lift")
                    val background by
                        animateColorAsState(
                            if (selected) Alles.Lime else Color.Transparent,
                            label = "tab",
                        )
                    val content by
                        animateColorAsState(
                            if (selected) Alles.Ink else Alles.TextSoft,
                            label = "tabContent",
                        )
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier =
                            Modifier.height(52.dp)
                                .then(if (compact) Modifier.weight(1f) else Modifier)
                                .onGloballyPositioned {
                                    val box = it.boundsInRoot()
                                    spans[tab] = (box.left - barLeft)..(box.right - barLeft)
                                }
                                .scale(lifted)
                                .clip(RoundedCornerShape(26.dp))
                                .background(
                                    if (tab == dragging) Alles.Outline.copy(alpha = 0.5f)
                                    else background
                                )
                                .pressable(onClick = { tapped(tab) }, label = tab.label)
                                .padding(
                                    horizontal =
                                        if (compact) 0.dp else if (selected) 18.dp else 14.dp
                                ),
                    ) {
                        Icon(
                            tab.icon,
                            contentDescription = null,
                            tint = content,
                            modifier = Modifier.size(24.dp),
                        )
                        AnimatedContent(selected && !compact, label = "tabLabel") { show ->
                            if (show) {
                                Row {
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        tab.label,
                                        color = content,
                                        style = MaterialTheme.typography.labelLarge,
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

/** Click with a springy press-in, the house interaction. */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun Modifier.pressable(
    onClick: () -> Unit,
    label: String? = null,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by
        animateFloatAsState(
            if (pressed) 0.94f else 1f,
            spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium,
            ),
            label = "press",
        )
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    return this.scale(scale)
        .semantics { role = Role.Button }
        .then(
            if (onLongClick == null)
                Modifier.clickable(
                    interactionSource = interaction,
                    indication = ripple(),
                    enabled = enabled,
                    onClickLabel = label,
                    onClick = onClick,
                )
            else
                Modifier.combinedClickable(
                    interactionSource = interaction,
                    indication = ripple(),
                    enabled = enabled,
                    onClickLabel = label,
                    onLongClickLabel = "More",
                    onLongClick = {
                        haptics.performHapticFeedback(
                            androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress
                        )
                        onLongClick()
                    },
                    onClick = onClick,
                )
        )
}

/** Shows whether the dashboard is up to date, syncing, or offline. */
enum class SyncTone {
    Good,
    Waiting,
    Alert,
}

data class SyncStatus(val text: String, val tone: SyncTone)

/** Data older than this is no longer "Up to date": the app refreshes every 30 minutes. */
private const val STALE_MS = 45 * 60_000L

/** What the pill says (web/app.js `updateSync`). */
fun syncStatus(
    online: Boolean,
    serverDown: Boolean,
    refreshFailed: Boolean,
    fetchedAt: Long?,
    pending: Int,
    failed: Int,
    now: Long,
): SyncStatus {
    val label = if (serverDown) "Reconnecting" else "Offline"
    return when {
        failed > 0 -> SyncStatus("$failed not done", SyncTone.Alert)
        !online && pending > 0 -> SyncStatus("$label · $pending queued", SyncTone.Alert)
        !online -> SyncStatus("$label · ${ago(fetchedAt, now)}", SyncTone.Alert)
        pending > 0 -> SyncStatus("Syncing $pending…", SyncTone.Alert)
        fetchedAt == null -> SyncStatus("Connecting…", SyncTone.Waiting)
        refreshFailed -> SyncStatus("Can't update · ${ago(fetchedAt, now)}", SyncTone.Alert)
        now - fetchedAt > STALE_MS -> SyncStatus("Updated ${ago(fetchedAt, now)}", SyncTone.Waiting)
        else -> SyncStatus("Up to date", SyncTone.Good)
    }
}

/** The sync status; with failed actions a tap shows them. */
@Composable
fun SyncPill(state: AppState, onFailed: () -> Unit, modifier: Modifier = Modifier) {
    // Ages while the page stays open.
    val now by
        produceState(System.currentTimeMillis(), state.fetchedAt) {
            while (true) {
                value = System.currentTimeMillis()
                delay(30_000)
            }
        }
    val status =
        syncStatus(
            state.online,
            state.serverDown,
            state.refreshFailed,
            state.fetchedAt,
            state.pending.size,
            state.failed.size,
            now,
        )
    val dot =
        when (status.tone) {
            SyncTone.Alert -> Alles.Coral
            SyncTone.Waiting -> Alles.Muted
            SyncTone.Good -> Alles.Lime
        }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .clip(CircleShape)
                .background(Alles.Surface)
                .then(
                    if (state.failed.isEmpty()) Modifier
                    else Modifier.pressable(onClick = onFailed, label = "Show what wasn't done")
                )
                .padding(start = 10.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(8.dp))
        Text(status.text, style = MaterialTheme.typography.bodyMedium, color = Alles.TextSoft)
    }
}

fun ago(timestamp: Long?, now: Long = System.currentTimeMillis()): String {
    if (timestamp == null) return "never"
    val minutes = (now - timestamp) / 60_000
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> "$minutes min ago"
        minutes < 24 * 60 -> "${minutes / 60} h ago"
        else -> "${minutes / (24 * 60)} d ago"
    }
}

@Composable
fun SectionLabel(text: String, color: Color = Alles.Muted, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = color,
        modifier = modifier,
    )
}
