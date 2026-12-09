package dev.pschmitt.alles.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.zIndex
import dev.pschmitt.alles.net.AllesApi
import dev.pschmitt.alles.net.ApiException
import dev.pschmitt.alles.net.Bookmark
import dev.pschmitt.alles.net.BookmarkKind
import dev.pschmitt.alles.net.DashboardItem
import dev.pschmitt.alles.net.DashboardItemKind
import dev.pschmitt.alles.net.DashboardSection
import dev.pschmitt.alles.net.HomeCardKind
import dev.pschmitt.alles.net.HomeLayoutCard
import dev.pschmitt.alles.net.HomeLayoutSection
import dev.pschmitt.alles.net.HomeSection
import dev.pschmitt.alles.net.HomeSectionKind
import dev.pschmitt.alles.net.OverviewCard
import dev.pschmitt.alles.net.Profile
import dev.pschmitt.alles.net.ProfileUpdate
import dev.pschmitt.alles.net.Snapshot
import dev.pschmitt.alles.net.Tile
import dev.pschmitt.alles.net.TileSize
import dev.pschmitt.alles.net.TodaySection
import dev.pschmitt.alles.net.canWrite
import dev.pschmitt.alles.net.dashboardItemOrder
import dev.pschmitt.alles.net.dashboardSections
import dev.pschmitt.alles.net.defaultOverviewCards
import dev.pschmitt.alles.ui.components.AppIcon
import dev.pschmitt.alles.ui.components.CloseButton
import dev.pschmitt.alles.ui.components.IconChoice
import dev.pschmitt.alles.ui.components.SwitchRow
import dev.pschmitt.alles.ui.components.TileEditorSheet
import dev.pschmitt.alles.ui.components.allesFieldColors
import dev.pschmitt.alles.ui.components.confirmable
import dev.pschmitt.alles.ui.components.iconFor
import dev.pschmitt.alles.ui.components.pressable
import dev.pschmitt.alles.ui.components.tileColors
import dev.pschmitt.alles.ui.components.tileIcons
import dev.pschmitt.alles.ui.theme.Alles
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** What Home shows. [saved] is a profile newer than [snapshot] that an editor just stored. */
internal data class DashboardLayout(
    val sections: List<DashboardSection<TodaySection>>,
    val cards: List<DashboardSection<OverviewCard>>,
    val placedItems: List<DashboardItem>,
    val custom: List<HomeLayoutSection>?,
)

internal fun dashboardLayout(snapshot: Snapshot?, saved: Profile?): DashboardLayout {
    val current = saved?.takeIf { it.version > (snapshot?.profileVersion ?: 0) }
    return DashboardLayout(
        sections = snapshot?.dashboardSections().orEmpty(),
        cards = snapshot?.overviewCards ?: defaultOverviewCards(),
        placedItems = snapshot?.dashboardItems.orEmpty(),
        custom = current?.homeLayout ?: snapshot?.homeLayout,
    )
}

private fun Snapshot.legacyHomeLayout(): List<HomeLayoutSection> {
    val ordered = dashboardItemOrder(dashboardItems.orEmpty())
    val overview = overviewCards ?: defaultOverviewCards()
    return dashboardSections().map { (section, visible, title) ->
        val kind =
            when (section) {
                TodaySection.Briefing -> HomeSectionKind.Briefing
                TodaySection.NextUp -> HomeSectionKind.NextUp
                TodaySection.QuickActions -> HomeSectionKind.QuickActions
                TodaySection.AroundTheHouse -> HomeSectionKind.AroundTheHouse
                else -> HomeSectionKind.Cards
            }
        val group =
            when (section) {
                TodaySection.Bookmarks -> HomeSection.Bookmarks
                TodaySection.Shortcuts -> HomeSection.Shortcuts
                else -> null
            }
        val cards =
            if (section == TodaySection.Overview)
                overview.map { HomeLayoutCard(HomeCardKind.Overview, it.section.id, it.visible) }
            else ordered.filter { it.group == group }.map { it.toLayoutCard() }
        HomeLayoutSection(section.id, kind, title.orEmpty(), visible, cards)
    }
}

internal val TodaySection.id: String
    get() =
        when (this) {
            TodaySection.Briefing -> "briefing"
            TodaySection.NextUp -> "nextUp"
            TodaySection.Overview -> "overview"
            TodaySection.QuickActions -> "quickActions"
            TodaySection.AroundTheHouse -> "aroundTheHouse"
            TodaySection.Bookmarks -> "bookmarks"
            TodaySection.Shortcuts -> "shortcuts"
        }

internal val HomeLayoutSection.defaultTitle: String?
    get() = TodaySection.entries.find { it.id == id }?.label()

private val HomeLayoutSection.name: String
    get() = title.ifBlank { defaultTitle ?: "New section" }

internal fun DashboardItem.toLayoutCard(): HomeLayoutCard =
    HomeLayoutCard(
        if (kind == DashboardItemKind.Bookmark) HomeCardKind.Bookmark else HomeCardKind.Shortcut,
        id,
    )

internal val HomeLayoutCard.key: String
    get() = "${kind.name}:$id"

/**
 * Tiles a user restyles in place (label, icon, color): all but Home Assistant tiles, which have all
 * three in their own editor. As on the web.
 */
internal val HomeLayoutCard.customizable: Boolean
    get() = kind != HomeCardKind.Shortcut

/** A tile's custom look, handed to the tiles that draw it. */
internal data class CardLook(val title: String?, val icon: String?, val color: String?)

internal val LocalCardLook = androidx.compose.runtime.staticCompositionLocalOf<CardLook?> { null }

internal val HomeLayoutCard.look: CardLook?
    get() =
        CardLook(title, icon, color).takeIf {
            customizable && (title != null || icon != null || color != null)
        }

internal fun Snapshot.cardTitle(card: HomeLayoutCard, profile: Profile? = null): String? =
    card.title?.takeIf { card.customizable }
        ?: when (card.kind) {
            HomeCardKind.Bookmark ->
                (profile?.bookmarks ?: bookmarks).find { it.id == card.id }?.title
            HomeCardKind.Shortcut ->
                profile?.shortcuts?.find { it.id == card.id }?.title
                    ?: shortcuts.find { it.id == card.id }?.title
            HomeCardKind.Overview -> OverviewCard.entries.find { it.id == card.id }?.label
            HomeCardKind.Person -> briefing.people.find { it.entityId == card.id }?.name
            HomeCardKind.Highlight -> briefing.highlights.find { it.entityId == card.id }?.label
            HomeCardKind.Sensor -> sensors.find { it.entityId == card.id }?.name ?: card.id
            HomeCardKind.Group -> "Group"
        }

/**
 * Quick actions and Around the house used to be fixed panels. They are tile sections now, as on the
 * web: Quick actions holds the pinned Home Assistant tiles (moved there from other sections),
 * Around the house a tile per person and highlight, both with compact tiles. Saving stores it.
 */
internal fun Snapshot.normalizeHomeLayout(
    sections: List<HomeLayoutSection>
): List<HomeLayoutSection> {
    // The greeting card is gone (its summary cost tokens for nothing): drop it and its
    // section, as on the web. Next up is a tile now, wide in a section of its own.
    fun HomeLayoutCard.isGreeting() =
        kind == HomeCardKind.Overview && id == OverviewCard.Briefing.id
    val tiled =
        sections
            // A section that held only the greeting (stored as one since tiles came) goes too.
            .filter { section ->
                section.cards.any { !it.isGreeting() } ||
                    (section.kind != HomeSectionKind.Briefing &&
                        section.cards.none { it.isGreeting() })
            }
            .map { section ->
                val cards = section.cards.filterNot { it.isGreeting() }
                when (section.kind) {
                    HomeSectionKind.Briefing ->
                        section.copy(kind = HomeSectionKind.Cards, cards = cards)
                    HomeSectionKind.NextUp ->
                        section.copy(
                            kind = HomeSectionKind.Cards,
                            cards =
                                listOf(
                                    HomeLayoutCard(HomeCardKind.Overview, "nextUp", wide = true)
                                ) + cards,
                        )
                    else -> section.copy(cards = cards)
                }
            }
    return normalizePanels(tiled)
}

private fun Snapshot.normalizePanels(sections: List<HomeLayoutSection>): List<HomeLayoutSection> {
    val panels = setOf(HomeSectionKind.QuickActions, HomeSectionKind.AroundTheHouse)
    if (sections.none { it.kind in panels }) return sections
    val quick =
        if (sections.any { it.kind == HomeSectionKind.QuickActions })
            shortcuts
                .filter { it.pinned }
                .ifEmpty { shortcuts.take(4) }
                .map { HomeLayoutCard(HomeCardKind.Shortcut, it.id) }
        else emptyList()
    val house =
        if (sections.any { it.kind == HomeSectionKind.AroundTheHouse })
            briefing.people.mapNotNull { person ->
                person.entityId?.let { HomeLayoutCard(HomeCardKind.Person, it) }
            } + briefing.highlights.map { HomeLayoutCard(HomeCardKind.Highlight, it.entityId) }
        else emptyList()
    val moved = (quick + house).mapTo(mutableSetOf()) { it.key }
    return sections.map { section ->
        val cards = section.cards.withoutKeys(moved)
        when (section.kind) {
            HomeSectionKind.QuickActions ->
                section.copy(
                    kind = HomeSectionKind.Cards,
                    size = TileSize.Compact,
                    cards = quick + cards,
                )
            HomeSectionKind.AroundTheHouse ->
                section.copy(
                    kind = HomeSectionKind.Cards,
                    size = TileSize.Compact,
                    cards = house + cards,
                )
            else -> section.copy(cards = cards)
        }
    }
}

/** A section's tiles, two to a row, as Home shows them. */
/** A card's icon and colour slot, for the Add tile sheet and mini tiles. */
internal fun Snapshot.cardGlyph(
    card: HomeLayoutCard,
    profile: Profile? = null,
): Pair<ImageVector, String> {
    val (glyph, slot) = defaultCardGlyph(card, profile)
    if (!card.customizable) return glyph to slot
    return (card.icon?.let(::iconFor) ?: glyph) to (card.color ?: slot)
}

private fun Snapshot.defaultCardGlyph(
    card: HomeLayoutCard,
    profile: Profile? = null,
): Pair<ImageVector, String> =
    when (card.kind) {
        HomeCardKind.Overview ->
            (OverviewCard.entries.firstOrNull { it.id == card.id }?.glyph ?: iconFor("bolt")) to
                (if (card.id == OverviewCard.HaSearch.id) "sky" else "sun")
        HomeCardKind.Bookmark -> {
            val bookmark =
                profile?.bookmarks?.find { it.id == card.id } ?: bookmarks.find { it.id == card.id }
            bookmarkGlyph(bookmark) to "sky"
        }
        HomeCardKind.Shortcut -> {
            val icon =
                profile?.shortcuts?.find { it.id == card.id }?.icon
                    ?: shortcuts.find { it.id == card.id }?.icon
            val color =
                profile?.shortcuts?.find { it.id == card.id }?.color
                    ?: shortcuts.find { it.id == card.id }?.color
            val state = shortcuts.find { it.id == card.id }?.state
            iconFor(if (icon == "auto") state?.icon ?: "bulb" else icon ?: "bolt") to
                (color ?: "lime")
        }
        HomeCardKind.Person -> Icons.Rounded.People to "lime"
        HomeCardKind.Highlight ->
            iconFor(briefing.highlights.find { it.entityId == card.id }?.icon ?: "bolt") to "sun"
        HomeCardKind.Sensor ->
            sensors
                .find { it.entityId == card.id }
                .let {
                    entityGlyph(card.id, it?.deviceClass, it?.icon)
                } to "sun"
        HomeCardKind.Group -> Icons.Rounded.Folder to "surface"
    }

/** A tile's own size, else its section's. */
internal fun HomeLayoutCard.sizeIn(section: HomeLayoutSection?): TileSize =
    size ?: section?.size ?: TileSize.Regular

/** Small and mini tiles both use the compact layout. */
internal fun HomeLayoutCard.compactIn(section: HomeLayoutSection?): Boolean =
    displaySizeIn(section) != TileSize.Regular

/**
 * The layout a tile draws in, from its span (as on the web): one unit across just the icon, one row
 * the compact layout, else the large one.
 */
internal fun HomeLayoutCard.displaySizeIn(section: HomeLayoutSection?): TileSize {
    val span = spanIn(section)
    return when {
        span.columns == 1 -> TileSize.Mini
        span.rows == 1 -> TileSize.Compact
        else -> TileSize.Regular
    }
}

/** Three or four units across draw the wide layout. */
internal val HomeLayoutCard.isWide: Boolean
    get() = cols?.let { it >= 3 } ?: wide

/** The card at [span], with the nearest size and `wide` for older apps. */
internal fun HomeLayoutCard.withSpan(span: TileSpan, section: HomeLayoutSection?): HomeLayoutCard {
    val nearest =
        when {
            span.columns == 1 && span.rows == 1 -> TileSize.Mini
            span.rows == 1 -> TileSize.Compact
            else -> TileSize.Regular
        }
    return copy(
        cols = span.columns,
        rows = span.rows,
        size = nearest.takeIf { it != (section?.size ?: TileSize.Regular) },
        wide = span.columns >= 4,
    )
}

/** A cell of [TileGrid] in grid units: four across, 70 dp rows. */
internal data class TileSpan(val columns: Int, val rows: Int)

/**
 * Its own span, else from its size: mini is one unit, small two across, large two across and two
 * down; wide spans all four.
 */
internal fun HomeLayoutCard.spanIn(section: HomeLayoutSection?): TileSpan {
    val c = cols
    val r = rows
    if (c != null && r != null) return TileSpan(c.coerceIn(1, 4), r.coerceIn(1, 4))
    return when (sizeIn(section)) {
        TileSize.Mini -> TileSpan(1, 1)
        TileSize.Compact -> TileSpan(if (wide) 4 else 2, 1)
        TileSize.Regular -> TileSpan(if (wide) 4 else 2, 2)
    }
}

internal val TileRow = 70.dp
internal val TileGap = 10.dp

/**
 * Two columns of 70 dp rows, laid out like the web's CSS grid: a small tile takes one row, a large
 * one two (so two small tiles stack beside it), a wide one both columns. Tiles keep their order; a
 * later one never moves up into an earlier gap. Each child gets exactly its cell.
 */
@Composable
internal fun TileGrid(
    spans: List<TileSpan>,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(content, modifier) { measurables, constraints ->
        val gap = TileGap.roundToPx()
        val row = TileRow.roundToPx()
        val width = constraints.maxWidth
        val unit = (width - gap * (TILE_COLUMNS - 1)) / TILE_COLUMNS
        val cells = placeTiles(spans.take(measurables.size))
        val placeables = measurables.mapIndexed { index, measurable ->
            val span = cells.getOrNull(index)?.span ?: TileSpan(2, 1)
            val w =
                if (span.columns >= TILE_COLUMNS) width
                else span.columns * unit + (span.columns - 1) * gap
            val h = span.rows * row + (span.rows - 1) * gap
            measurable.measure(Constraints.fixed(w, h))
        }
        val rows = cells.maxOfOrNull { it.row + it.span.rows } ?: 0
        val height = if (rows == 0) 0 else rows * row + (rows - 1) * gap
        layout(width, height) {
            placeables.forEachIndexed { index, placeable ->
                val cell = cells.getOrNull(index) ?: return@forEachIndexed
                placeable.place(cell.column * (unit + gap), cell.row * (row + gap))
            }
        }
    }
}

private const val TILE_COLUMNS = 4

internal data class TileCell(val row: Int, val column: Int, val span: TileSpan)

/** CSS grid's sparse auto-placement on two columns. */
internal fun placeTiles(spans: List<TileSpan>): List<TileCell> {
    val taken = mutableSetOf<Pair<Int, Int>>()
    val placed = ArrayList<TileCell>(spans.size)
    var row = 0
    var column = 0
    for (span in spans) {
        val width = span.columns.coerceIn(1, TILE_COLUMNS)
        val height = span.rows.coerceAtLeast(1)
        fun cells() =
            (row until row + height).flatMap { r -> (column until column + width).map { r to it } }
        while (true) {
            if (column + width > TILE_COLUMNS) {
                row++
                column = 0
            } else if (cells().none { it in taken }) {
                break
            } else {
                column++
            }
        }
        taken += cells()
        placed += TileCell(row, column, span)
        column += width
    }
    return placed
}

/** Home's tiles outside edit mode. */
@Composable
internal fun HomeTileGrid(
    cards: List<HomeLayoutCard>,
    section: HomeLayoutSection?,
    card: @Composable (HomeLayoutCard, TileSize) -> Unit,
) {
    TileGrid(cards.map { it.spanIn(section) }, Modifier.fillMaxWidth()) {
        for (entry in cards) {
            key(entry.key) {
                Box(propagateMinConstraints = true) { card(entry, entry.displaySizeIn(section)) }
            }
        }
    }
}

private data class HistoryEntry(
    val layout: List<HomeLayoutSection>,
    val bookmarks: List<Bookmark>? = null,
    val shortcuts: List<Tile>? = null,
)

internal enum class SaveStatus {
    Idle,
    Saving,
    Saved,
    /** Kept on this phone, sent once online. */
    Offline,
    Failed,
}

private data class CardDrag(val card: HomeLayoutCard, val grab: Offset, val size: Size)

private data class SectionDrag(val id: String, val grab: Offset, val size: Size)

private sealed interface Editing {
    data class EditBookmark(val bookmark: Bookmark) : Editing

    /** [app]: an app bookmark, starting with the app picker; [page]: a page of Alles. */
    data class NewBookmark(
        val section: String,
        val app: Boolean = false,
        val page: Boolean = false,
    ) : Editing

    data class EditTile(val tile: Tile) : Editing

    data class NewTile(val section: String) : Editing
}

/**
 * Home in edit mode: the dashboard itself is the editor, as on the web. Hold a tile to drag it
 * within or between sections, drag a section by its handle, rename sections inline, tap a tile to
 * change it and the + tile to add one. Every change saves on its own.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun HomeEditMode(
    snapshot: Snapshot,
    api: AllesApi,
    online: Boolean,
    /** A layout edited offline and not on the server yet: the editor starts from it. */
    pendingLayout: List<HomeLayoutSection>? = null,
    /** Keep the layout on this phone until it is back online. */
    onQueueLayout: (List<HomeLayoutSection>) -> Unit = {},
    /** The layout reached the server: nothing is pending any more. */
    onLayoutSaved: () -> Unit = {},
    onDone: (Profile?) -> Unit,
    onMessage: (String) -> Unit,
    cardAvailable: (HomeLayoutCard) -> Boolean,
    card: @Composable (HomeLayoutCard, TileSize) -> Unit,
    panel: @Composable (HomeSectionKind) -> Unit,
    /** A tile's key to open its Customize sheet right away (a tile menu's Edit). */
    startStyling: String? = null,
    /** A group's key to open its editor right away (a group's pencil). */
    startGroup: String? = null,
    /**
     * Only [startGroup]'s editor, from the group's panel: Home stays as it is, not in edit mode,
     * and the changes save when the last sheet closes.
     */
    groupOnly: Boolean = false,
) {
    val username = snapshot.user.username
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val focus = LocalFocusManager.current
    val density = LocalDensity.current
    val canWriteHome = snapshot.canWrite("home")
    val hasTiles = snapshot.user.connectors.homeAssistant

    var profile by remember(username) { mutableStateOf<Profile?>(null) }
    var draft by remember(username) { mutableStateOf<List<HomeLayoutSection>>(emptyList()) }
    var status by remember(username) { mutableStateOf(SaveStatus.Idle) }
    var revision by remember(username) { mutableIntStateOf(0) }
    var dirty by remember(username) { mutableStateOf(false) }
    // Set when the editor opens with offline changes, to send them right away.
    var changedLater by remember(username) { mutableStateOf(false) }
    var editing by remember(username) { mutableStateOf<Editing?>(null) }
    var adding by remember(username) { mutableStateOf<String?>(null) }
    var pickingSensor by remember(username) { mutableStateOf<String?>(null) }
    var styling by remember(username) { mutableStateOf(startStyling) }
    var groupEditing by remember(username) { mutableStateOf(startGroup) }
    // Several Home Assistant tiles at once, into a section (its ID) or a group (its key).
    var pickingTiles by remember(username) { mutableStateOf<String?>(null) }
    var focusSection by remember(username) { mutableStateOf<String?>(null) }
    val mutex = remember(username) { Mutex() }
    // Undo history: states before each change, and undone states for redo. Bookmarks and tiles
    // are kept only for steps that changed them.
    val past = remember(username) { mutableStateListOf<HistoryEntry>() }
    val future = remember(username) { mutableStateListOf<HistoryEntry>() }
    fun record(entry: HistoryEntry) {
        past += entry
        if (past.size > 100) past.removeAt(0)
        future.clear()
    }

    // Offline (or a server that is down), the layout is edited from this phone's copy and kept
    // here until it is back online; bookmarks and tiles need the server.
    fun startOffline() {
        draft =
            snapshot.normalizeHomeLayout(
                pendingLayout ?: snapshot.homeLayout ?: snapshot.legacyHomeLayout()
            )
        status = SaveStatus.Offline
    }
    LaunchedEffect(username) {
        if (!online) {
            startOffline()
            return@LaunchedEffect
        }
        try {
            val loaded = api.profile(username)
            profile = loaded
            draft =
                snapshot.normalizeHomeLayout(
                    pendingLayout ?: loaded.homeLayout ?: snapshot.legacyHomeLayout()
                )
            // Changes made offline that have not been sent yet: send them now.
            if (pendingLayout != null) changedLater = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.serverDown) startOffline()
            else {
                onMessage(e.message ?: "Couldn't load Home.")
                onDone(null)
            }
        } catch (_: java.io.IOException) {
            startOffline()
        }
    }

    // Offline, a layout change waits on this phone; content (bookmarks, tiles) can't.
    fun queue(content: Boolean): Boolean {
        if (content) {
            status = SaveStatus.Failed
            onMessage("Bookmarks and tiles can only be changed online")
            return false
        }
        onQueueLayout(draft)
        status = SaveStatus.Offline
        return true
    }

    // Saves run one after another, each with the version the last one returned.
    suspend fun persist(content: Boolean = false, update: (Profile) -> ProfileUpdate): Boolean =
        mutex.withLock {
            dirty = false
            val current = profile
            if (current == null || !online) return@withLock queue(content)
            status = SaveStatus.Saving
            try {
                profile = api.saveProfile(username, update(current))
                status = SaveStatus.Saved
                onLayoutSaved()
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                status = SaveStatus.Failed
                if (e.code == 409) {
                    runCatching { api.profile(username) }
                        .getOrNull()
                        ?.let { fresh ->
                            profile = fresh
                            fresh.homeLayout?.let { draft = snapshot.normalizeHomeLayout(it) }
                            // The history no longer fits what is stored.
                            past.clear()
                            future.clear()
                            status = SaveStatus.Idle
                            onMessage("Home changed on another device. This is the latest version.")
                        }
                } else if (e.serverDown) return@withLock queue(content)
                else if (!content) onMessage(e.message ?: "Couldn't save Home")
                else onMessage(e.message ?: "Couldn't save")
                false
            } catch (_: java.io.IOException) {
                // The connection dropped: keep the layout here.
                queue(content)
            } catch (e: Exception) {
                status = SaveStatus.Failed
                if (content) onMessage(e.message ?: "Couldn't save")
                false
            }
        }

    fun saveLayout() = scope.launch { persist { ProfileUpdate(it.version, homeLayout = draft) } }

    fun changed() {
        dirty = true
        status = SaveStatus.Saving
        revision++
    }
    LaunchedEffect(changedLater) {
        if (changedLater) {
            changedLater = false
            saveLayout()
        }
    }
    LaunchedEffect(revision) {
        if (revision == 0) return@LaunchedEffect
        delay(350)
        if (dirty) saveLayout()
    }

    fun finish() {
        focus.clearFocus()
        scope.launch {
            if (dirty) persist { ProfileUpdate(it.version, homeLayout = draft) }
            onDone(profile)
        }
    }
    // Back leaves edit mode (saving, like Done) instead of the app.
    BackHandler(enabled = !groupOnly) { finish() }
    // Only a group's editor: done once it and every sheet opened from it are closed.
    val sheetOpen =
        groupEditing != null ||
            styling != null ||
            editing != null ||
            adding != null ||
            pickingSensor != null ||
            pickingTiles != null
    LaunchedEffect(groupOnly, sheetOpen) { if (groupOnly && !sheetOpen) finish() }

    fun update(transform: (List<HomeLayoutSection>) -> List<HomeLayoutSection>) {
        val next = transform(draft)
        if (next == draft) return
        record(HistoryEntry(draft))
        draft = next
        changed()
    }

    fun step(back: Boolean) {
        val current = profile
        val entry = (if (back) past else future).lastOrNull() ?: return
        val content = entry.bookmarks != null
        // Undoing a bookmark or tile change needs the server.
        if (content && current == null) {
            onMessage("Bookmarks and tiles can only be changed online")
            return
        }
        (if (back) past else future).removeAt((if (back) past else future).lastIndex)
        (if (back) future else past) +=
            HistoryEntry(
                draft,
                current?.bookmarks.takeIf { content },
                current?.shortcuts.takeIf { content },
            )
        draft = entry.layout
        status = SaveStatus.Saving
        scope.launch {
            persist(content = content) {
                ProfileUpdate(
                    it.version,
                    homeLayout = draft,
                    bookmarks = entry.bookmarks,
                    shortcuts = entry.shortcuts,
                )
            }
        }
    }

    fun updateSection(id: String, transform: (HomeLayoutSection) -> HomeLayoutSection) =
        update { sections ->
            sections.map { if (it.id == id) transform(it) else it }
        }

    // Out of its section or its group.
    fun withoutCard(sections: List<HomeLayoutSection>, card: HomeLayoutCard) =
        sections.withoutCard(card.key)

    fun open(card: HomeLayoutCard) {
        if (!card.visible) {
            update { sections ->
                sections.map { section ->
                    section.copy(
                        cards =
                            section.cards.map {
                                if (it.key == card.key) it.copy(visible = true) else it
                            }
                    )
                }
            }
            return
        }
        // A group opens its own editor, which works offline too: it only changes the layout.
        if (card.isGroup) {
            if (canWriteHome) groupEditing = card.key
            return
        }
        val current = profile
        if (!canWriteHome || !online || current == null) return
        when (card.kind) {
            HomeCardKind.Bookmark ->
                current.bookmarks
                    .find { it.id == card.id }
                    ?.let { editing = Editing.EditBookmark(it) }
            HomeCardKind.Shortcut ->
                if (hasTiles)
                    current.shortcuts
                        .find { it.id == card.id }
                        ?.let { editing = Editing.EditTile(it) }
            HomeCardKind.Overview,
            HomeCardKind.Person,
            HomeCardKind.Highlight,
            HomeCardKind.Group,
            HomeCardKind.Sensor -> if (card.customizable) styling = card.key
        }
    }

    // Where everything is, in root coordinates, for the drag gestures.
    var origin by remember { mutableStateOf(Offset.Zero) }
    var viewport by remember { mutableStateOf(Rect.Zero) }
    val sectionBounds = remember { mutableStateMapOf<String, Rect>() }
    val gridBounds = remember { mutableStateMapOf<String, Rect>() }
    val gripBounds = remember { mutableStateMapOf<String, Rect>() }
    val cardBounds = remember { mutableStateMapOf<String, Rect>() }
    val badgeBounds = remember { mutableStateMapOf<String, Rect>() }
    var cardDrag by remember { mutableStateOf<CardDrag?>(null) }
    var pressing by remember { mutableStateOf<String?>(null) }
    var sectionDrag by remember { mutableStateOf<SectionDrag?>(null) }
    var pointer by remember { mutableStateOf(Offset.Zero) }
    var settled by remember { mutableStateOf(0L) }
    var stale by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    var deleting by remember(username) { mutableStateOf<HomeLayoutSection?>(null) }
    fun addTileSection() {
        val id = "section-${UUID.randomUUID()}"
        update { it + HomeLayoutSection(id, HomeSectionKind.Cards, "", true, emptyList()) }
        focusSection = id
    }
    deleting?.let { section ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete ${section.name}?") },
            text = {
                Text(
                    if (section.kind == HomeSectionKind.Cards)
                        "Its tiles stay available: add them to another section with Add tile."
                    else "Bring it back any time with Add section."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleting = null
                        update { sections -> sections.filter { it.id != section.id } }
                    }
                ) {
                    Text("Delete", color = Alles.Coral)
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }

    fun reflow(): Boolean {
        val now = System.nanoTime()
        stale = now < settled
        if (stale) return false
        settled = now + 140_000_000L
        return true
    }

    fun moveDraggedCard() {
        val dragged = cardDrag?.card ?: return
        // Briefing and Next up take tiles only when they already have some, so nothing appears
        // or grows under the finger while dragging.
        val accepting = draft.filter { it.kind == HomeSectionKind.Cards || it.cards.isNotEmpty() }
        val target =
            accepting.firstOrNull { gridBounds[it.id]?.contains(pointer) == true }?.id
                ?: accepting.firstOrNull { sectionBounds[it.id]?.contains(pointer) == true }?.id
                ?: return
        val section = draft.find { it.id == target } ?: return
        val peers = section.cards.filter { it.key != dragged.key }
        var index = peers.size
        for ((at, peer) in peers.withIndex()) {
            val box = cardBounds[peer.key] ?: continue
            if (pointer.y < box.top || (pointer.y <= box.bottom && pointer.x < box.center.x)) {
                index = at
                break
            }
        }
        val current = draft.first { s -> s.cards.any { it.key == dragged.key } }
        if (
            current.id == target &&
                current.cards.filter { it.key != dragged.key } == peers &&
                current.cards.indexOfFirst { it.key == dragged.key } == index
        )
            return
        if (!reflow()) return
        val card = current.cards.first { it.key == dragged.key }
        draft =
            withoutCard(draft, card).map {
                if (it.id == target)
                    it.copy(cards = it.cards.toMutableList().apply { add(index, card) })
                else it
            }
    }

    fun moveDraggedSection() {
        val dragged = sectionDrag?.id ?: return
        val others = draft.filter { it.id != dragged }
        val index =
            others
                .indexOfFirst { other ->
                    sectionBounds[other.id]?.let { pointer.y < it.center.y } == true
                }
                .let { if (it < 0) others.size else it }
        if (draft.indexOfFirst { it.id == dragged } == index) return
        if (!reflow()) return
        val section = draft.first { it.id == dragged }
        draft = others.toMutableList().apply { add(index, section) }
    }

    val dragging = cardDrag != null || sectionDrag != null
    LaunchedEffect(dragging) {
        val edge = with(density) { 72.dp.toPx() }
        while (cardDrag != null || sectionDrag != null) {
            val delta =
                when {
                    pointer.y < viewport.top + edge ->
                        ((pointer.y - viewport.top - edge) / 3).coerceAtLeast(-18f)
                    pointer.y > viewport.bottom - edge ->
                        ((pointer.y - viewport.bottom + edge) / 3).coerceAtMost(18f)
                    else -> 0f
                }
            if (delta != 0f) scroll.scrollBy(delta)
            if (delta != 0f || (stale && System.nanoTime() >= settled)) {
                if (cardDrag != null) moveDraggedCard() else moveDraggedSection()
            }
            withFrameNanos {}
        }
    }

    val state by rememberUpdatedState(draft)
    val gestures =
        Modifier.pointerInput(username) {
            awaitEachGesture {
                val down =
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val start = down.position + origin
                val live = state.flatMap { it.cards }.mapTo(mutableSetOf()) { it.key }
                val grip = state.firstOrNull { gripBounds[it.id]?.contains(start) == true }?.id
                val hit =
                    if (grip != null) null
                    else
                        cardBounds.entries
                            .firstOrNull {
                                it.key in live &&
                                    it.value.contains(start) &&
                                    listOf(it.key, "${it.key}#size").none { badge ->
                                        badgeBounds[badge]?.contains(start) == true
                                    }
                            }
                            ?.key
                val held =
                    if (grip != null) true
                    else if (hit == null) return@awaitEachGesture
                    else {
                        // Hold a tile to lift it; a swipe still scrolls and a tap opens it.
                        // While the hold counts down, the tile sinks in a little.
                        pressing = hit
                        val outcome =
                            withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val change =
                                        event.changes.firstOrNull { it.id == down.id }
                                            ?: return@withTimeoutOrNull false
                                    if (!change.pressed) return@withTimeoutOrNull true
                                    if (
                                        change.isConsumed ||
                                            (change.position - down.position).getDistance() >
                                                viewConfiguration.touchSlop
                                    )
                                        return@withTimeoutOrNull false
                                }
                                @Suppress("UNREACHABLE_CODE") false
                            }
                        pressing = null
                        when (outcome) {
                            null -> true
                            true -> {
                                state
                                    .flatMap { it.cards }
                                    .firstOrNull { it.key == hit }
                                    ?.let { open(it) }
                                return@awaitEachGesture
                            }
                            else -> return@awaitEachGesture
                        }
                    }
                if (!held) return@awaitEachGesture
                focus.clearFocus()
                val before = state
                pointer = start
                if (grip != null) {
                    val box = sectionBounds[grip] ?: return@awaitEachGesture
                    val bar = gripBounds[grip] ?: return@awaitEachGesture
                    sectionDrag =
                        SectionDrag(
                            grip,
                            Offset(start.x - box.left, start.y - bar.top + 6f),
                            Size(box.width, bar.height + 12f),
                        )
                } else {
                    val card = state.flatMap { it.cards }.firstOrNull { it.key == hit }
                    val box = cardBounds[hit]
                    if (card == null || box == null) return@awaitEachGesture
                    cardDrag = CardDrag(card, start - box.topLeft, box.size)
                }
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    change.consume()
                    if (!change.pressed) break
                    pointer = change.position + origin
                    if (cardDrag != null) moveDraggedCard() else moveDraggedSection()
                }
                cardDrag = null
                sectionDrag = null
                if (state != before) {
                    record(HistoryEntry(before))
                    changed()
                }
            }
        }

    if (!groupOnly)
        Box(Modifier.fillMaxSize().statusBarsPadding()) {
            Box(
                Modifier.fillMaxSize()
                    .onGloballyPositioned {
                        origin = it.positionInRoot()
                        viewport = it.boundsInRoot()
                    }
                    .then(gestures)
            ) {
                Column(
                    Modifier.fillMaxSize()
                        .verticalScroll(scroll)
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 140.dp)
                ) {
                    // Room for the header, which stays at the top while the sections scroll.
                    Spacer(Modifier.height(64.dp))
                    Text(
                        "Hold a tile to move it, or drag a section by its handle. Tap a tile to change it.",
                        color = Alles.Muted,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp, bottom = 14.dp),
                    )
                    val current = profile
                    // Offline there is no profile: the layout comes from this phone's copy.
                    if (current == null && status != SaveStatus.Offline) {
                        Text("Loading…", color = Alles.Muted)
                        return@Column
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        for (section in draft) {
                            key(section.id) {
                                EditSection(
                                    section = section,
                                    collapsed = false,
                                    placeholder = sectionDrag?.id == section.id,
                                    cardDrag = cardDrag,
                                    pressingKey = pressing,
                                    focus = focusSection == section.id,
                                    onFocused = { focusSection = null },
                                    onTitle = { title ->
                                        updateSection(section.id) { it.copy(title = title) }
                                    },
                                    onVisible = { visible ->
                                        updateSection(section.id) { it.copy(visible = visible) }
                                    },
                                    onFolded = { folded ->
                                        updateSection(section.id) { it.copy(collapsed = folded) }
                                    },
                                    onSize = { size ->
                                        // The section's size applies to all its tiles again.
                                        updateSection(section.id) { s ->
                                            s.copy(
                                                size = size,
                                                cards =
                                                    s.cards.map {
                                                        it.copy(
                                                            size = null,
                                                            cols = null,
                                                            rows = null,
                                                        )
                                                    },
                                            )
                                        }
                                    },
                                    onRemove = {
                                        if (
                                            section.cards.isEmpty() &&
                                                section.kind == HomeSectionKind.Cards
                                        )
                                            update { sections ->
                                                sections.filter { it.id != section.id }
                                            }
                                        else deleting = section
                                    },
                                    onMove = { delta ->
                                        update { sections ->
                                            val at = sections.indexOfFirst { it.id == section.id }
                                            val to = (at + delta).coerceIn(0, sections.lastIndex)
                                            sections.toMutableList().apply { add(to, removeAt(at)) }
                                        }
                                    },
                                    // A group's members go back into the section in its place.
                                    onRemoveCard = { removed ->
                                        update { it.removeFromHome(removed) }
                                    },
                                    onResizeCard = { resized, span ->
                                        updateSection(section.id) { s ->
                                            s.copy(
                                                cards =
                                                    s.cards.map {
                                                        if (it.key != resized.key) it
                                                        else it.withSpan(span, s)
                                                    }
                                            )
                                        }
                                    },
                                    onAdd = { adding = section.id },
                                    onSection = { sectionBounds.track(section.id, it) },
                                    onGrid = { gridBounds.track(section.id, it) },
                                    onGrip = { gripBounds.track(section.id, it) },
                                    onCard = { key, bounds -> cardBounds.track(key, bounds) },
                                    onBadge = { key, bounds -> badgeBounds.track(key, bounds) },
                                    title = { snapshot.cardTitle(it, current) },
                                    cardAvailable = cardAvailable,
                                    card = card,
                                    panel = panel,
                                )
                            }
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier =
                            Modifier.fillMaxWidth()
                                .padding(top = 14.dp)
                                .height(56.dp)
                                .dashed(Alles.Outline, 24.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .pressable(
                                    onClick = ::addTileSection,
                                    label = "Add section",
                                    enabled = draft.size < 100,
                                ),
                    ) {
                        Icon(Icons.Rounded.Add, null, tint = Alles.Lime)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Add section",
                            color = Alles.TextSoft,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }

                // The lifted tile or section bar follows the finger.
                cardDrag?.let { drag ->
                    val lift = remember(drag.card.key) { Animatable(0f) }
                    LaunchedEffect(drag.card.key) {
                        lift.animateTo(
                            1f,
                            spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow),
                        )
                    }
                    val size = with(density) { drag.size.width.toDp() to drag.size.height.toDp() }
                    Box(
                        Modifier.offset {
                                (pointer - origin - drag.grab).round()
                            }
                            .size(size.first, size.second)
                            .zIndex(10f)
                            .graphicsLayer {
                                // Lifts with a spring: grows, tilts and casts its shadow.
                                val raised = lift.value
                                scaleX = 1f + 0.05f * raised
                                scaleY = 1f + 0.05f * raised
                                rotationZ = -1.5f * raised
                                shadowElevation = 22.dp.toPx() * raised
                                shape = RoundedCornerShape(32.dp)
                                clip = true
                            }
                    ) {
                        val compact =
                            drag.card.compactIn(
                                draft.find { s -> s.cards.any { it.key == drag.card.key } }
                            )
                        val size =
                            drag.card.displaySizeIn(
                                draft.find { s -> s.cards.any { it.key == drag.card.key } }
                            )
                        if (cardAvailable(drag.card)) card(drag.card, size)
                        else MissingTile(snapshot.cardTitle(drag.card, profile), compact)
                    }
                }
                sectionDrag?.let { drag ->
                    val section = draft.find { it.id == drag.id }
                    val size = with(density) { drag.size.width.toDp() to drag.size.height.toDp() }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier =
                            Modifier.offset { (pointer - origin - drag.grab).round() }
                                .size(size.first, size.second)
                                .zIndex(10f)
                                .graphicsLayer {
                                    shadowElevation = 22.dp.toPx()
                                    shape = RoundedCornerShape(20.dp)
                                    clip = true
                                }
                                .background(Alles.SurfaceHigh)
                                .border(1.5.dp, Alles.Lime, RoundedCornerShape(20.dp))
                                .padding(horizontal = 8.dp),
                    ) {
                        Icon(Icons.Rounded.DragIndicator, null, tint = Alles.Lime)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            section?.name.orEmpty(),
                            style = MaterialTheme.typography.titleLarge,
                            color = Alles.Text,
                            maxLines = 1,
                        )
                    }
                }
            }
            // Sticky: undo, redo and Done never scroll away.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier.fillMaxWidth()
                        .background(Alles.Ink)
                        .padding(horizontal = 16.dp)
                        .padding(top = 8.dp, bottom = 8.dp),
            ) {
                Text(
                    "Edit Home",
                    color = Alles.Text,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                SaveStatusLabel(status) { saveLayout() }
                IconButton(onClick = { step(back = true) }, enabled = past.isNotEmpty()) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, "Undo", tint = Alles.TextSoft)
                }
                IconButton(onClick = { step(back = false) }, enabled = future.isNotEmpty()) {
                    Icon(Icons.AutoMirrored.Rounded.Redo, "Redo", tint = Alles.TextSoft)
                }
                Spacer(Modifier.width(10.dp))
                TextButton(
                    onClick = ::finish,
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
        }

    // Null offline: placing, hiding and styling tiles still work; bookmarks and tiles don't.
    val current = profile
    // Tiles that are not on Home at all; a group's members count as placed.
    fun availableCards(): List<HomeLayoutCard> {
        val placed = draft.cardsDeep().mapTo(mutableSetOf()) { it.key }
        return (OverviewCard.entries
                .filter { it != OverviewCard.Briefing }
                .map { HomeLayoutCard(HomeCardKind.Overview, it.id) } +
                snapshot.dashboardItemOrder(snapshot.dashboardItems.orEmpty()).map {
                    it.toLayoutCard()
                } +
                (current?.bookmarks ?: snapshot.bookmarks).map {
                    HomeLayoutCard(HomeCardKind.Bookmark, it.id)
                } +
                (current?.shortcuts?.map { it.id } ?: snapshot.shortcuts.map { it.id }).map {
                    HomeLayoutCard(HomeCardKind.Shortcut, it)
                } +
                snapshot.briefing.people.mapNotNull { person ->
                    person.entityId?.let { HomeLayoutCard(HomeCardKind.Person, it) }
                } +
                snapshot.briefing.highlights.map {
                    HomeLayoutCard(HomeCardKind.Highlight, it.entityId)
                })
            .distinctBy { it.key }
            .filter { it.key !in placed && snapshot.cardTitle(it, current) != null }
    }
    adding?.let { target ->
        val section = draft.find { it.id == target }
        if (section == null) {
            adding = null
            return@let
        }
        val available = availableCards()
        AddTileSheet(
            sectionName = section.name,
            available = available,
            title = { snapshot.cardTitle(it, current).orEmpty() },
            glyph = { card -> snapshot.cardGlyph(card, current) },
            canCreate = canWriteHome && online,
            hasTiles = hasTiles,
            onDismiss = { adding = null },
            onPick = { card ->
                adding = null
                updateSection(section.id) { it.copy(cards = it.cards + card.copy(visible = true)) }
            },
            onNewBookmark = {
                adding = null
                editing = Editing.NewBookmark(section.id)
            },
            onNewApp = {
                adding = null
                editing = Editing.NewBookmark(section.id, app = true)
            },
            onNewPage = {
                adding = null
                editing = Editing.NewBookmark(section.id, page = true)
            },
            appOf = { card ->
                if (card.kind != HomeCardKind.Bookmark) null
                else
                    (current?.bookmarks ?: snapshot.bookmarks)
                        .find { it.id == card.id && it.kind == BookmarkKind.AndroidApp }
                        ?.target
            },
            onNewTile = {
                adding = null
                editing = Editing.NewTile(section.id)
            },
            onNewTiles = {
                adding = null
                pickingTiles = section.id
            },
            onNewSensor = {
                adding = null
                pickingSensor = section.id
            },
            onNewGroup = {
                adding = null
                val group = HomeLayoutCard(HomeCardKind.Group, newGroupId(), title = "Group")
                updateSection(section.id) { it.copy(cards = it.cards + group) }
                groupEditing = group.key
            },
        )
    }
    styling?.let { key ->
        val place = draft.findCard(key)
        val section = place?.section
        val card = place?.card
        if (section == null || card == null) {
            if (draft.isNotEmpty()) styling = null
            return@let
        }
        CardLookSheet(
            card = card,
            // A group's member sizes in its folder, as a tile in a section of that size.
            section = place.group?.asSection ?: section,
            sizable = true,
            name = snapshot.cardTitle(card.copy(title = null), profile) ?: "Tile",
            glyph = snapshot.cardGlyph(card.copy(icon = null, color = null), profile),
            api = api,
            onDismiss = { styling = null },
        ) { styled ->
            styling = null
            update { it.mapCard(key) { styled } }
        }
    }
    groupEditing?.let { key ->
        val group = draft.cardsDeep().firstOrNull { it.key == key && it.isGroup }
        if (group == null) {
            // Still loading: the editor opens once the layout is there.
            if (draft.isNotEmpty()) groupEditing = null
            return@let
        }
        val onHome =
            draft
                .flatMap { it.cards }
                .filter { !it.isGroup }
                .filter { snapshot.cardTitle(it, current) != null }
        GroupEditorSheet(
            group = group,
            title = { snapshot.cardTitle(it, current) ?: it.id },
            glyph = { snapshot.cardGlyph(it, current) },
            appOf = { card ->
                if (card.kind != HomeCardKind.Bookmark) null
                else
                    (current?.bookmarks ?: snapshot.bookmarks)
                        .find { it.id == card.id && it.kind == BookmarkKind.AndroidApp }
                        ?.target
            },
            candidates = availableCards(),
            onHome = onHome,
            onName = { name ->
                update { sections ->
                    sections.mapCard(key) { it.copy(title = name.ifEmpty { null }) }
                }
            },
            onRemove = { member -> update { it.moveOutOfGroup(key, member.key) } },
            onMove = { member, delta -> update { it.moveMember(key, member.key, delta) } },
            onAdd = { card -> update { it.moveIntoGroup(key, card) } },
            onCustomize = { styling = key },
            onCustomizeMember = { member -> styling = member.key },
            onMemberSize = { size ->
                update { sections ->
                    sections.mapCard(key) { group ->
                        group.copy(
                            memberSize = size.takeIf { it != TileSize.Regular },
                            cards =
                                group.cards.map {
                                    it.copy(size = null, wide = false, cols = null, rows = null)
                                },
                        )
                    }
                }
            },
            canCreate = canWriteHome && online,
            hasTiles = hasTiles,
            // New tiles go straight into the group, as + does for a section.
            onNewBookmark = {
                groupEditing = null
                editing = Editing.NewBookmark(key)
            },
            onNewApp = {
                groupEditing = null
                editing = Editing.NewBookmark(key, app = true)
            },
            onNewPage = {
                groupEditing = null
                editing = Editing.NewBookmark(key, page = true)
            },
            onNewTile = {
                groupEditing = null
                editing = Editing.NewTile(key)
            },
            onNewTiles = {
                groupEditing = null
                pickingTiles = key
            },
            onNewSensor = {
                groupEditing = null
                pickingSensor = key
            },
            onUngroup = {
                groupEditing = null
                update { it.ungroup(key) }
            },
            onDismiss = { groupEditing = null },
        )
    }
    pickingSensor?.let { target ->
        val placedSensors =
            draft
                .cardsDeep()
                .filter { it.kind == HomeCardKind.Sensor }
                .mapTo(mutableSetOf()) { it.id }
        EntitySearchSheet(
            api,
            online,
            title = "New sensor tile",
            placeholder = "Search temperature, power, doors…",
            kind = "sensor",
            onDismiss = { pickingSensor = null },
            exclude = placedSensors,
        ) { entity ->
            pickingSensor = null
            val sensor = HomeLayoutCard(HomeCardKind.Sensor, entity.entityId)
            if (':' in target) update { it.moveIntoGroup(target, sensor) }
            else updateSection(target) { it.copy(cards = it.cards + sensor) }
        }
    }

    var busy by remember { mutableStateOf(false) }
    // A bookmark or tile change is one undo step, with the content before it.
    fun saveContent(
        place: Pair<String, HomeLayoutCard>?,
        drop: HomeLayoutCard? = null,
        more: List<HomeLayoutCard> = emptyList(),
        update: (Profile) -> ProfileUpdate,
    ) {
        if (busy || current == null) return
        busy = true
        val previous = draft
        val entry = HistoryEntry(previous, current.bookmarks, current.shortcuts)
        record(entry)
        // The target is a section's ID or, for a tile made from a group's picker, the
        // group's key (`Group:group-…`; section IDs have no colon).
        place?.let { (target, card) ->
            val cards = listOf(card) + more
            draft =
                if (':' in target)
                    cards.fold(draft) { sections, next -> sections.moveIntoGroup(target, next) }
                else draft.map { if (it.id == target) it.copy(cards = it.cards + cards) else it }
        }
        drop?.let { draft = withoutCard(draft, it) }
        scope.launch {
            val ok = persist(content = true) { update(it).copy(homeLayout = draft) }
            busy = false
            if (ok) {
                editing = null
                pickingTiles = null
            } else {
                draft = previous
                past.remove(entry)
            }
        }
    }
    pickingTiles?.let { target ->
        val tiles = current?.shortcuts ?: emptyList()
        HaTilesPickerSheet(
            user = username,
            api = api,
            room = 100 - tiles.size,
            tiled =
                tiles.mapNotNullTo(mutableSetOf()) {
                    (it.action["entity_id"] as? JsonPrimitive)?.contentOrNull
                },
            saving = busy,
            onDismiss = { pickingTiles = null },
        ) { picked ->
            val cards = picked.map { HomeLayoutCard(HomeCardKind.Shortcut, it.id) }
            saveContent(target to cards.first(), more = cards.drop(1)) { p ->
                ProfileUpdate(p.version, shortcuts = p.shortcuts + picked)
            }
        }
    }
    if (current == null) return
    when (val target = editing) {
        null -> Unit
        is Editing.EditBookmark ->
            BookmarkEditor(
                bookmark = target.bookmark,
                existing = true,
                canEdit = online,
                saving = busy,
                onDismiss = { editing = null },
                // Its icon and color on Home: the Customize sheet.
                onCustomize = {
                    editing = null
                    styling = HomeLayoutCard(HomeCardKind.Bookmark, target.bookmark.id).key
                },
                onSave = { next ->
                    saveContent(null) { p ->
                        ProfileUpdate(
                            p.version,
                            bookmarks = p.bookmarks.map { if (it.id == next.id) next else it },
                        )
                    }
                },
                onDelete = {
                    saveContent(null, HomeLayoutCard(HomeCardKind.Bookmark, target.bookmark.id)) { p
                        ->
                        ProfileUpdate(
                            p.version,
                            bookmarks = p.bookmarks.filter { it.id != target.bookmark.id },
                        )
                    }
                },
            )
        is Editing.NewBookmark ->
            BookmarkEditor(
                bookmark = Bookmark(UUID.randomUUID().toString(), "", BookmarkKind.Website, ""),
                existing = false,
                pickApp = target.app,
                startPage = target.page,
                canEdit = online && current.bookmarks.size < 100,
                saving = busy,
                onDismiss = { editing = null },
                onSave = { next ->
                    saveContent(target.section to HomeLayoutCard(HomeCardKind.Bookmark, next.id)) {
                        p ->
                        ProfileUpdate(p.version, bookmarks = p.bookmarks + next)
                    }
                },
            )
        is Editing.EditTile -> {
            val key = HomeLayoutCard(HomeCardKind.Shortcut, target.tile.id).key
            val placed = draft.findCard(key)?.let { it.section to it.card }
            TileEditorSheet(
                user = username,
                tile = target.tile,
                admin = snapshot.user.admin,
                api = api,
                onDismiss = { editing = null },
                homeSize = placed?.let { (section, card) -> card.spanIn(section) },
                haIconOf = { id -> snapshot.shortcuts.find { it.id == id }?.state?.icon },
                // Part of the editor's draft, so undo covers it too.
                onHomeSize = { span ->
                    update { sections ->
                        sections.map { section ->
                            section.copy(
                                cards =
                                    section.cards.map {
                                        if (it.key != key) it else it.withSpan(span, section)
                                    }
                            )
                        }
                    }
                },
                onSave = { tile ->
                    saveContent(null) { p ->
                        ProfileUpdate(
                            p.version,
                            shortcuts = p.shortcuts.map { if (it.id == tile.id) tile else it },
                        )
                    }
                },
                onDelete = {
                    saveContent(null, HomeLayoutCard(HomeCardKind.Shortcut, target.tile.id)) { p ->
                        ProfileUpdate(
                            p.version,
                            shortcuts = p.shortcuts.filter { it.id != target.tile.id },
                        )
                    }
                },
            )
        }
        is Editing.NewTile ->
            TileEditorSheet(
                user = username,
                tile = null,
                admin = snapshot.user.admin,
                api = api,
                onDismiss = { editing = null },
                onSave = { tile ->
                    saveContent(target.section to HomeLayoutCard(HomeCardKind.Shortcut, tile.id)) {
                        p ->
                        ProfileUpdate(p.version, shortcuts = p.shortcuts + tile)
                    }
                },
                onDelete = null,
            )
    }
}

private val OverviewCard.glyph
    get() =
        when (this) {
            OverviewCard.Briefing -> iconFor("sun")
            // Material icons: Android's iconFor() knows only the tile icons.
            OverviewCard.NextUp -> Icons.Rounded.Check
            OverviewCard.Weather -> Icons.Rounded.Cloud
            OverviewCard.Tasks -> Icons.Rounded.CheckBox
            OverviewCard.PeopleAtHome -> iconFor("home")
            OverviewCard.Overdue -> Icons.Rounded.Warning
            OverviewCard.Groceries -> iconFor("cart")
            OverviewCard.HaSearch -> Icons.Rounded.Search
            OverviewCard.Announcements -> iconFor("mdi:bullhorn")
            OverviewCard.Resume -> Icons.Rounded.PlayArrow
        }

@Composable
internal fun SaveStatusLabel(status: SaveStatus, retry: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        when (status) {
            SaveStatus.Idle -> Unit
            SaveStatus.Saving -> {
                CircularProgressIndicator(
                    Modifier.size(14.dp),
                    color = Alles.Muted,
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.width(6.dp))
                Text("Saving…", color = Alles.Muted, style = MaterialTheme.typography.labelMedium)
            }
            SaveStatus.Saved -> {
                Icon(Icons.Rounded.Check, null, Modifier.size(16.dp), tint = Alles.Lime)
                Spacer(Modifier.width(4.dp))
                Text("Saved", color = Alles.Muted, style = MaterialTheme.typography.labelMedium)
            }
            SaveStatus.Offline -> {
                Icon(Icons.Rounded.CloudOff, null, Modifier.size(16.dp), tint = Alles.Sun)
                Spacer(Modifier.width(4.dp))
                Text(
                    "Saved on this phone",
                    color = Alles.Muted,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            SaveStatus.Failed -> {
                Icon(Icons.Rounded.ErrorOutline, null, Modifier.size(16.dp), tint = Alles.Coral)
                Spacer(Modifier.width(4.dp))
                Text("Not saved", color = Alles.Coral, style = MaterialTheme.typography.labelMedium)
                TextButton(onClick = retry) { Text("Retry") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditSection(
    section: HomeLayoutSection,
    collapsed: Boolean,
    placeholder: Boolean,
    cardDrag: CardDrag?,
    pressingKey: String?,
    focus: Boolean,
    onFocused: () -> Unit,
    onTitle: (String) -> Unit,
    onVisible: (Boolean) -> Unit,
    onFolded: (Boolean) -> Unit = {},
    onSize: (TileSize) -> Unit,
    onRemove: (() -> Unit)?,
    onMove: (Int) -> Unit,
    onRemoveCard: (HomeLayoutCard) -> Unit,
    onResizeCard: (HomeLayoutCard, TileSpan) -> Unit,
    onAdd: () -> Unit,
    onSection: (Rect?) -> Unit,
    onGrid: (Rect?) -> Unit,
    onGrip: (Rect?) -> Unit,
    onCard: (String, Rect?) -> Unit,
    onBadge: (String, Rect?) -> Unit,
    title: (HomeLayoutCard) -> String?,
    cardAvailable: (HomeLayoutCard) -> Boolean,
    card: @Composable (HomeLayoutCard, TileSize) -> Unit,
    panel: @Composable (HomeSectionKind) -> Unit,
) {
    val shape = RoundedCornerShape(26.dp)
    val compact = section.size == TileSize.Compact
    var name by remember(section.id) { mutableStateOf(section.title) }
    val requester = remember { FocusRequester() }
    LaunchedEffect(focus) {
        if (focus) {
            requester.requestFocus()
            onFocused()
        }
    }
    Column(
        Modifier.fillMaxWidth()
            .reportBounds(onSection)
            .then(
                if (placeholder)
                    Modifier.clip(shape)
                        .background(Alles.Lime.copy(alpha = .07f))
                        .border(2.dp, Alles.Lime.copy(alpha = .55f), shape)
                else Modifier.dashed(if (section.visible) Alles.Outline else Alles.Faint, 26.dp)
            )
            .padding(start = 6.dp, end = 6.dp, top = 4.dp, bottom = if (collapsed) 4.dp else 12.dp)
            .alpha(if (placeholder) 0f else 1f)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.size(width = 40.dp, height = 48.dp).reportBounds(onGrip).semantics {
                        contentDescription = "Move ${section.name}"
                        customActions =
                            listOf(
                                CustomAccessibilityAction("Move up") {
                                    onMove(-1)
                                    true
                                },
                                CustomAccessibilityAction("Move down") {
                                    onMove(1)
                                    true
                                },
                            )
                    },
            ) {
                Icon(Icons.Rounded.DragIndicator, null, tint = Alles.Muted)
            }
            Box(Modifier.weight(1f)) {
                BasicTextField(
                    value = name,
                    onValueChange = { if (it.length <= 80) name = it },
                    singleLine = true,
                    textStyle =
                        MaterialTheme.typography.titleLarge.copy(
                            color = if (section.visible) Alles.Text else Alles.Muted
                        ),
                    cursorBrush = SolidColor(Alles.Lime),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onTitle(name.trim()) }),
                    modifier =
                        Modifier.fillMaxWidth()
                            .focusRequester(requester)
                            .onFocusChanged {
                                if (!it.isFocused && name.trim() != section.title)
                                    onTitle(name.trim())
                            }
                            .semantics { contentDescription = "Section name" }
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                    decorationBox = { field ->
                        if (name.isEmpty()) {
                            Text(
                                section.defaultTitle ?: "Name this section",
                                style = MaterialTheme.typography.titleLarge,
                                color =
                                    if (section.defaultTitle != null) Alles.Text else Alles.Faint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        field()
                    },
                )
            }
            if (!section.visible) {
                Text(
                    "Hidden",
                    style = MaterialTheme.typography.labelSmall,
                    color = Alles.Muted,
                    modifier =
                        Modifier.clip(CircleShape)
                            .background(Alles.SurfaceHigh)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            if (section.visible && section.collapsed) {
                Text(
                    "Collapsed",
                    style = MaterialTheme.typography.labelSmall,
                    color = Alles.Muted,
                    modifier =
                        Modifier.clip(CircleShape)
                            .background(Alles.SurfaceHigh)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            if (!collapsed && section.kind == HomeSectionKind.Cards) {
                // Collapsed on Home: only the heading shows until it's tapped.
                IconButton(onClick = { onFolded(!section.collapsed) }) {
                    Icon(
                        if (section.collapsed) Icons.Rounded.UnfoldMore
                        else Icons.Rounded.UnfoldLess,
                        if (section.collapsed) "Show ${section.name} open"
                        else "Show ${section.name} collapsed",
                        tint = Alles.TextSoft,
                    )
                }
            }
            if (!collapsed && section.kind == HomeSectionKind.Cards) {
                IconButton(
                    onClick = { onSize(if (compact) TileSize.Regular else TileSize.Compact) }
                ) {
                    Icon(
                        if (compact) Icons.Rounded.ViewAgenda else Icons.Rounded.GridView,
                        if (compact) "Use large tiles in ${section.name}"
                        else "Use small tiles in ${section.name}",
                        tint = Alles.TextSoft,
                    )
                }
            }
            if (!collapsed) {
                IconButton(onClick = { onVisible(!section.visible) }) {
                    Icon(
                        if (section.visible) Icons.Rounded.Visibility
                        else Icons.Rounded.VisibilityOff,
                        if (section.visible) "Hide ${section.name}" else "Show ${section.name}",
                        tint = Alles.TextSoft,
                    )
                }
                onRemove?.let {
                    IconButton(onClick = it) {
                        Icon(Icons.Rounded.Delete, "Delete ${section.name}", tint = Alles.TextSoft)
                    }
                }
            }
        }
        if (collapsed) return@Column
        val dim = Modifier.alpha(if (section.visible) 1f else .35f)
        if (section.kind != HomeSectionKind.Cards) {
            Box(dim.padding(horizontal = 6.dp)) { panel(section.kind) }
        }
        val showGrid = section.cards.isNotEmpty() || section.kind == HomeSectionKind.Cards
        if (!showGrid) return@Column
        Box(dim.fillMaxWidth().padding(horizontal = 6.dp).padding(top = 8.dp)) {
            val adding = section.kind == HomeSectionKind.Cards
            val spans =
                section.cards.map { it.spanIn(section) } +
                    listOfNotNull(TileSpan(2, if (compact) 1 else 2).takeIf { adding })
            TileGrid(spans, Modifier.fillMaxWidth().reportBounds(onGrid)) {
                for (entry in section.cards) {
                    key(entry.key) {
                        EditCard(
                            entry = entry,
                            modifier = Modifier,
                            lifted = cardDrag?.card?.key == entry.key,
                            pressing = pressingKey == entry.key,
                            title = title(entry),
                            available = cardAvailable(entry),
                            compact = entry.compactIn(section),
                            size = entry.displaySizeIn(section),
                            span = entry.spanIn(section),
                            onRemove = { onRemoveCard(entry) },
                            onResize = { span -> onResizeCard(entry, span) },
                            onBounds = { onCard(entry.key, it) },
                            onBadge = { onBadge(entry.key, it) },
                            onSizeBadge = { onBadge("${entry.key}#size", it) },
                            card = card,
                        )
                    }
                }
                if (adding) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier =
                            Modifier.animatePlacement()
                                .alpha(if (cardDrag != null) .4f else 1f)
                                .dashed(Alles.Outline, if (compact) 22.dp else 32.dp)
                                .clip(RoundedCornerShape(if (compact) 22.dp else 32.dp))
                                .pressable(
                                    onClick = onAdd,
                                    label = "Add a tile to ${section.name}",
                                ),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier =
                                    Modifier.size(if (compact) 36.dp else 44.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Alles.SurfaceHigh),
                            ) {
                                Icon(Icons.Rounded.Add, null, tint = Alles.Lime)
                            }
                            if (compact) {
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    "Add tile",
                                    color = Alles.Muted,
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
                        if (!compact) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Add tile",
                                color = Alles.Muted,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditCard(
    entry: HomeLayoutCard,
    modifier: Modifier,
    lifted: Boolean,
    pressing: Boolean,
    title: String?,
    available: Boolean,
    compact: Boolean,
    size: TileSize,
    span: TileSpan,
    onRemove: () -> Unit,
    onResize: (TileSpan) -> Unit,
    onBounds: (Rect?) -> Unit,
    onBadge: (Rect?) -> Unit,
    onSizeBadge: (Rect?) -> Unit,
    card: @Composable (HomeLayoutCard, TileSize) -> Unit,
) {
    val shape = RoundedCornerShape(if (compact) 22.dp else 32.dp)
    val name = title ?: "Unavailable tile"
    val sink by
        animateFloatAsState(
            if (pressing) 0.95f else 1f,
            spring(dampingRatio = Spring.DampingRatioMediumBouncy),
            label = "Hold",
        )
    Box(
        modifier
            .animatePlacement()
            .graphicsLayer {
                scaleX = sink
                scaleY = sink
            }
            .onGloballyPositioned { onBounds(it.boundsInRoot()) }
            .semantics(mergeDescendants = true) {
                contentDescription = if (entry.visible) name else "$name, hidden"
                onClick(label = if (entry.visible) "Change" else "Show") { false }
                customActions =
                    listOf(
                        CustomAccessibilityAction("Remove from Home") {
                            onRemove()
                            true
                        }
                    )
            }
    ) {
        Box(
            Modifier.fillMaxSize().alpha(if (lifted) 0f else if (entry.visible) 1f else .35f),
            propagateMinConstraints = true,
        ) {
            if (available) card(entry, size) else MissingTile(title, compact)
        }
        if (lifted) {
            Box(
                Modifier.matchParentSize()
                    .clip(shape)
                    .background(Alles.Lime.copy(alpha = .07f))
                    .border(2.dp, Alles.Lime.copy(alpha = .55f), shape)
            )
            return@Box
        }
        if (!entry.visible) {
            Text(
                if (compact) "Hidden" else "Hidden · tap to show",
                style = MaterialTheme.typography.labelSmall,
                color = Alles.TextSoft,
                modifier =
                    Modifier.align(if (compact) Alignment.CenterEnd else Alignment.BottomCenter)
                        .padding(
                            bottom = if (compact) 0.dp else 10.dp,
                            end = if (compact) 10.dp else 0.dp,
                        )
                        .clip(CircleShape)
                        .background(Alles.SurfaceHigh)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.align(Alignment.TopStart)
                    .offset(x = (-8).dp, y = (-8).dp)
                    .size(40.dp)
                    .onGloballyPositioned { onBadge(it.boundsInRoot()) }
                    .clip(CircleShape)
                    .pressable(onClick = onRemove, label = "Remove $name from Home"),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.size(26.dp)
                        .border(2.5.dp, Alles.Ink, CircleShape)
                        .clip(CircleShape)
                        .background(Color(0xFF25252D)),
            ) {
                Icon(Icons.Rounded.Remove, null, Modifier.size(16.dp), tint = Alles.Text)
            }
        }
        var sizing by remember { mutableStateOf(false) }
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.align(Alignment.TopEnd)
                    .offset(x = 8.dp, y = (-8).dp)
                    .size(40.dp)
                    .onGloballyPositioned { onSizeBadge(it.boundsInRoot()) }
                    .clip(CircleShape)
                    .pressable(onClick = { sizing = true }, label = "Resize $name"),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.size(26.dp)
                        .border(2.5.dp, Alles.Ink, CircleShape)
                        .clip(CircleShape)
                        .background(Color(0xFF25252D)),
            ) {
                Icon(Icons.Rounded.OpenInFull, null, Modifier.size(14.dp), tint = Alles.Text)
            }
            if (sizing) {
                SizeSheet(
                    name,
                    span,
                    narrowest = if (entry.canBeMini) 1 else 2,
                    onDismiss = {
                        sizing = false
                    },
                ) {
                    sizing = false
                    onResize(it)
                }
            }
        }
    }
}

/** Label, icon, color and size of a tile without an editor of its own; empty means its default. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CardLookSheet(
    card: HomeLayoutCard,
    section: HomeLayoutSection,
    name: String,
    glyph: Pair<ImageVector, String>,
    api: AllesApi,
    onDismiss: () -> Unit,
    sizable: Boolean = true,
    onSave: (HomeLayoutCard) -> Unit,
) {
    var label by remember { mutableStateOf(card.title.orEmpty()) }
    var icon by remember { mutableStateOf(card.icon) }
    var color by remember { mutableStateOf(card.color) }
    var confirm by remember { mutableStateOf(card.confirm) }
    var span by remember { mutableStateOf(card.spanIn(section)) }
    var query by remember { mutableStateOf("") }
    val found by
        produceState(emptyList<String>(), query) {
            value =
                if (query.isBlank()) emptyList()
                else {
                    kotlinx.coroutines.delay(200)
                    runCatching { api.mdiSearch(query.trim()) }.getOrDefault(emptyList())
                }
        }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Alles.Surface,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier =
                Modifier.imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
                    .navigationBarsPadding(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Customize",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Alles.Text,
                    modifier = Modifier.weight(1f),
                )
                CloseButton(onDismiss)
            }
            OutlinedTextField(
                label,
                { label = it.take(80) },
                label = { Text("Label") },
                placeholder = { Text(name) },
                singleLine = true,
                colors = allesFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
            Text("Icon", style = MaterialTheme.typography.titleSmall, color = Alles.Text)
            OutlinedTextField(
                query,
                { query = it.take(40) },
                placeholder = { Text("Search Home Assistant's icons") },
                singleLine = true,
                colors = allesFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Its own icon first, the app's, then Home Assistant's from the search.
                val names: List<String?> =
                    (listOf(null) +
                            tileIcons +
                            listOfNotNull(icon?.takeIf { it.startsWith("mdi:") && it !in found }))
                        .distinct()
                names.forEach { name ->
                    val selected = name == icon
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier.size(46.dp)
                                .clip(RoundedCornerShape(15.dp))
                                .border(
                                    1.5.dp,
                                    if (selected) Alles.Lime else Alles.Outline,
                                    RoundedCornerShape(15.dp),
                                )
                                .background(
                                    if (selected) Alles.Lime.copy(alpha = 0.14f)
                                    else Color.Transparent
                                )
                                .pressable(
                                    onClick = { icon = name },
                                    label = name?.removePrefix("mdi:") ?: "Its own icon",
                                ),
                    ) {
                        Icon(
                            if (name == null) glyph.first else iconFor(name),
                            null,
                            tint = if (selected) Alles.Lime else Alles.TextSoft,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
            // The search's results get a box of their own: nothing above moves while typing.
            if (query.isNotBlank()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier =
                        Modifier.fillMaxWidth()
                            .height(150.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Alles.Ink)
                            .verticalScroll(rememberScrollState())
                            .padding(6.dp),
                ) {
                    found.take(60).forEach { name ->
                        IconChoice(name, name == icon) { icon = name }
                    }
                }
            }
            Text("Color", style = MaterialTheme.typography.titleSmall, color = Alles.Text)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                (listOf<String?>(null) + tileColors).forEach { name ->
                    val selected = name == color
                    Box(
                        Modifier.size(40.dp)
                            .clip(CircleShape)
                            .border(
                                if (selected) 3.dp else 1.5.dp,
                                if (selected) Alles.Lime else Alles.Outline,
                                CircleShape,
                            )
                            .background(
                                when (name) {
                                    null -> Color.Transparent
                                    "surface" -> Alles.SurfaceHigh
                                    else -> Alles.slot(name)
                                }
                            )
                            .pressable(onClick = { color = name }, label = name ?: "Its own color")
                    )
                }
            }
            if (sizable) {
                Text("Size", style = MaterialTheme.typography.titleSmall, color = Alles.Text)
                SizePicker(span, narrowest = if (card.canBeMini) 1 else 2) { span = it }
            }
            if (card.confirmable())
                SwitchRow(
                    "Ask first",
                    when {
                        card.kind == HomeCardKind.Bookmark -> "Asks before it opens."
                        card.id == "nextUp" -> "Asks before the check marks the task done."
                        else -> "Asks before it plays."
                    },
                    confirm,
                    true,
                ) {
                    confirm = it
                }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = { onSave(card.copy(title = null, icon = null, color = null)) }
                ) {
                    Text("Reset", color = Alles.TextSoft)
                }
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = {
                        onSave(
                            card
                                .copy(
                                    title = label.trim().ifEmpty { null },
                                    icon = icon,
                                    color = color,
                                    confirm = confirm && card.confirmable(),
                                )
                                .let {
                                    if (span != card.spanIn(section)) it.withSpan(span, section)
                                    else it
                                }
                        )
                    },
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = Alles.Lime,
                            contentColor = Alles.Ink,
                        ),
                ) {
                    Text("Done")
                }
            }
        }
    }
}

/** A 4×4 grid of units: tap a cell to make the tile that wide and high (as on the web). */
@Composable
internal fun SizePicker(current: TileSpan, narrowest: Int = 1, onPick: (TileSpan) -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        for (rows in 1..4) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (columns in 1..4) {
                    val inSpan = columns <= current.columns && rows <= current.rows
                    val enabled = columns >= narrowest
                    Box(
                        Modifier.size(width = 52.dp, height = 40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                when {
                                    inSpan -> Alles.Lime.copy(alpha = .35f)
                                    else -> Alles.Ink
                                }
                            )
                            .border(
                                1.dp,
                                if (inSpan) Alles.Lime else Alles.Outline,
                                RoundedCornerShape(10.dp),
                            )
                            .alpha(if (enabled) 1f else .35f)
                            .pressable(
                                onClick = { if (enabled) onPick(TileSpan(columns, rows)) },
                                label = "$columns wide, $rows high",
                                enabled = enabled,
                            )
                    )
                }
            }
        }
        Text(
            "${current.columns} × ${current.rows}",
            style = MaterialTheme.typography.titleMedium,
            color = Alles.Text,
        )
    }
}

/** The size sheet of a tile in the Home editor. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SizeSheet(
    name: String,
    current: TileSpan,
    narrowest: Int,
    onDismiss: () -> Unit,
    onPick: (TileSpan) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Alles.Surface,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier =
                Modifier.padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
                    .navigationBarsPadding(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Size", style = MaterialTheme.typography.headlineSmall, color = Alles.Text)
                    Text(name, color = Alles.Muted, style = MaterialTheme.typography.bodyMedium)
                }
                CloseButton(onDismiss)
            }
            SizePicker(current, narrowest, onPick)
        }
    }
}

/** The greeting and Next up mean nothing as an icon alone. */
internal val HomeLayoutCard.canBeMini: Boolean
    get() = !(kind == HomeCardKind.Overview && id in setOf("briefing", "nextUp"))

@Composable
private fun MissingTile(title: String?, compact: Boolean) {
    DashboardTile(
        title = title ?: "Unavailable tile",
        subtitle = "Not shown right now",
        glyph = Icons.Rounded.VisibilityOff,
        slot = "surface",
        wide = false,
        menu = emptyList(),
        onClick = {},
        compact = compact,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddTileSheet(
    sectionName: String,
    available: List<HomeLayoutCard>,
    title: (HomeLayoutCard) -> String,
    glyph: (HomeLayoutCard) -> Pair<androidx.compose.ui.graphics.vector.ImageVector, String>,
    canCreate: Boolean,
    hasTiles: Boolean,
    onDismiss: () -> Unit,
    onPick: (HomeLayoutCard) -> Unit,
    onNewBookmark: () -> Unit,
    onNewApp: () -> Unit,
    onNewPage: () -> Unit,
    appOf: (HomeLayoutCard) -> String?,
    onNewTile: () -> Unit,
    onNewTiles: () -> Unit,
    onNewSensor: () -> Unit,
    onNewGroup: () -> Unit,
) {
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
                    "Add to $sectionName",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f),
                )
                CloseButton(onDismiss)
            }
            Spacer(Modifier.height(12.dp))
            // One row style for everything: new tiles first, then the ones not on Home yet.
            if (canCreate) {
                AddTileRow(
                    Icons.AutoMirrored.Rounded.OpenInNew,
                    Alles.Sky,
                    "New bookmark",
                    "A link to any web page",
                    onClick = onNewBookmark,
                )
                AddTileRow(
                    Icons.Rounded.Apps,
                    Alles.Sky,
                    "New app",
                    "Opens an app on this phone",
                    onClick = onNewApp,
                )
                AddTileRow(
                    Icons.Rounded.Explore,
                    Alles.Sky,
                    "New page",
                    "Opens a page of Alles",
                    onClick = onNewPage,
                )
                if (hasTiles)
                    AddTileRow(
                        iconFor("si:homeassistant"),
                        HomeAssistantBlue,
                        "New Home Assistant tile",
                        "A light, switch, scene or script",
                        onClick = onNewTile,
                    )
                if (hasTiles)
                    AddTileRow(
                        Icons.Rounded.LibraryAdd,
                        HomeAssistantBlue,
                        "Several Home Assistant tiles",
                        "Pick lights, switches and scenes at once",
                        onClick = onNewTiles,
                    )
                if (hasTiles)
                    AddTileRow(
                        Icons.Rounded.Thermostat,
                        Alles.Sun,
                        "New sensor tile",
                        "A reading with its history",
                        onClick = onNewSensor,
                    )
            }
            // A group is only layout: it can be made offline too, as on the web.
            AddTileRow(
                Icons.Rounded.Folder,
                Alles.TextSoft,
                "New group",
                "A folder of tiles",
                onClick = onNewGroup,
            )
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Alles.Outline))
            Spacer(Modifier.height(10.dp))
            if (available.isEmpty()) {
                Text("Everything is on Home already.", color = Alles.Muted)
            }
            Column(
                Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                for (card in available) {
                    val (icon, slot) = glyph(card)
                    AddTileRow(
                        icon,
                        if (slot == "surface") Alles.TextSoft else Alles.slot(slot),
                        title(card),
                        card.kindNote(),
                        app = appOf(card),
                    ) {
                        onPick(card)
                    }
                }
            }
        }
    }
}

/** Home Assistant's own blue, for its logo. */
internal val HomeAssistantBlue = Color(0xFF18BCF2)

/** A row of the Add tile sheet: glyph, name and what it is, and a +. */
@Composable
internal fun AddTileRow(
    icon: ImageVector,
    accent: Color,
    title: String,
    note: String,
    app: String? = null,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .pressable(onClick = onClick, label = "Add $title")
                .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.size(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = .16f)),
        ) {
            if (app != null) AppIcon(app, 30.dp) { Icon(icon, null, tint = accent) }
            else Icon(icon, null, tint = accent)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Alles.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(note, color = Alles.Muted, style = MaterialTheme.typography.bodySmall)
        }
        Icon(Icons.Rounded.Add, null, tint = Alles.Lime)
    }
}

private fun MutableMap<String, Rect>.track(key: String, bounds: Rect?) {
    if (bounds == null) remove(key) else if (this[key] != bounds) this[key] = bounds
}

/** Reports where this is on screen, and null once it leaves the composition. */
private fun Modifier.reportBounds(report: (Rect?) -> Unit): Modifier = composed {
    val latest by rememberUpdatedState(report)
    DisposableEffect(Unit) { onDispose { latest(null) } }
    onGloballyPositioned { latest(it.boundsInRoot()) }
}

/** A dashed rounded outline, like the web editor's. */
internal fun Modifier.dashed(color: Color, radius: androidx.compose.ui.unit.Dp): Modifier =
    drawBehind {
        val stroke = 1.5.dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(stroke / 2, stroke / 2),
            size = Size(size.width - stroke, size.height - stroke),
            cornerRadius = CornerRadius(radius.toPx()),
            style =
                Stroke(
                    width = stroke,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())),
                ),
        )
    }

/** Slides to a new place in its parent instead of jumping there. */
private fun Modifier.animatePlacement(): Modifier = composed {
    val scope = rememberCoroutineScope()
    var target by remember { mutableStateOf<IntOffset?>(null) }
    val animation = remember { mutableStateOf<Animatable<IntOffset, *>?>(null) }
    onPlaced { target = it.positionInParent().round() }
        .offset {
            val goal = target ?: return@offset IntOffset.Zero
            val anim =
                animation.value
                    ?: Animatable(goal, IntOffset.VectorConverter).also { animation.value = it }
            if (anim.targetValue != goal) {
                scope.launch {
                    anim.animateTo(goal, spring(stiffness = Spring.StiffnessMediumLow))
                }
            }
            anim.value - goal
        }
}
