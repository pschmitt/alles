package dev.pschmitt.alles.ui.player

import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import dev.pschmitt.alles.net.TvItem
import dev.pschmitt.alles.ui.components.Artwork
import dev.pschmitt.alles.ui.components.pressable
import dev.pschmitt.alles.ui.theme.Alles
import kotlin.math.roundToInt

private enum class PlayerMenu(val title: String) {
    Subtitles("Subtitles"),
    Audio("Audio"),
    Speed("Speed"),
}

private data class Choice(val label: String, val current: Boolean, val run: () -> Unit)

private data class Flash(val forward: Boolean, val id: Int)

private val speeds = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)

@androidx.annotation.OptIn(UnstableApi::class)
private fun speedLabel(rate: Float) =
    if (rate == 1f) "Normal"
    else if (rate == rate.toInt().toFloat()) "${rate.toInt()}×" else "$rate×"

/** 12:03, or 1:02:03 from an hour on. */
@androidx.annotation.OptIn(UnstableApi::class)
private fun clockTime(ms: Long): String {
    val seconds = (ms.coerceAtLeast(0) / 1000)
    val s = seconds % 60
    val m = (seconds / 60) % 60
    val h = seconds / 3600
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

@androidx.annotation.OptIn(UnstableApi::class)
private fun openUrl(context: Context, url: String) {
    if (url.isBlank()) return
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}

/** The same player as the web app (web/app.js "Player"): black stage, lime accent. */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    session: PlayerSession,
    title: String,
    subtitle: String?,
    inPip: Boolean,
    landscape: Boolean,
    onClose: () -> Unit,
    onPip: (() -> Unit)?,
    onRotate: () -> Unit,
) {
    val context = LocalContext.current
    var controls by remember { mutableStateOf(true) }
    var interaction by remember { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf<PlayerMenu?>(null) }
    var flash by remember { mutableStateOf<Flash?>(null) }
    var scrub by remember { mutableStateOf<Long?>(null) }
    val playback = session.playback
    val error = session.error
    val paused = !session.playWhenReady || session.ended
    val shown = (controls || paused || error != null) && !inPip

    // Controls hide after about 3 s of playing; any touch or menu keeps them.
    LaunchedEffect(controls, paused, interaction, menu, scrub) {
        if (controls && !paused && menu == null && scrub == null) {
            kotlinx.coroutines.delay(3000)
            controls = false
        }
    }
    fun touch() {
        controls = true
        interaction += 1
    }

    // Closing a menu goes back before the player closes.
    androidx.activity.compose.BackHandler(enabled = menu != null) { menu = null }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    player = session.player
                    setShutterBackgroundColor(AndroidColor.BLACK)
                    keepScreenOn = true
                    subtitleView?.apply {
                        setStyle(
                            CaptionStyleCompat(
                                AndroidColor.WHITE,
                                0x8C000000.toInt(),
                                AndroidColor.TRANSPARENT,
                                CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW,
                                0xCC000000.toInt(),
                                null,
                            )
                        )
                        setFractionalTextSize(0.055f)
                    }
                }
            },
            // Subtitles sit above the controls while those show.
            update = { it.subtitleView?.setBottomPaddingFraction(if (shown) 0.2f else 0.06f) },
            modifier = Modifier.fillMaxSize(),
        )

        // Tap toggles the controls; double-tap seeks 10 s to either side.
        Box(
            Modifier.fillMaxSize().pointerInput(inPip) {
                if (inPip) return@pointerInput
                detectTapGestures(
                    onTap = {
                        if (menu != null) menu = null
                        else if (controls) controls = false else touch()
                    },
                    onDoubleTap = { at ->
                        val forward = at.x > size.width / 2
                        session.skip(if (forward) 10 else -10)
                        flash = Flash(forward, (flash?.id ?: 0) + 1)
                        touch()
                    },
                )
            }
        )

        if ((session.loading || session.buffering) && error == null) {
            CircularProgressIndicator(
                color = Alles.Lime,
                trackColor = Color.Transparent,
                strokeWidth = 4.dp,
                modifier = Modifier.align(Alignment.Center).size(56.dp),
            )
        }

        flash?.let { SeekFlash(it) }

        if (!inPip) {
            AnimatedVisibility(
                visible = shown,
                enter = fadeIn(tween(250)),
                exit = fadeOut(tween(350)),
                modifier = Modifier.fillMaxSize(),
            ) {
                Controls(
                    session = session,
                    title = playback?.title?.takeIf { it.isNotBlank() } ?: title,
                    subtitle = if (playback != null) playback.subtitle else subtitle,
                    scrub = scrub,
                    landscape = landscape,
                    canPip = onPip != null,
                    onScrub = {
                        scrub = it
                        interaction += 1
                    },
                    onSeek = {
                        session.seek(it)
                        touch()
                    },
                    onTouch = ::touch,
                    onClose = onClose,
                    onOpenJellyfin = { openUrl(context, session.jellyfinUrl) },
                    onMenu = {
                        menu = it
                        interaction += 1
                    },
                    onPip = { onPip?.invoke() },
                    onRotate = onRotate,
                    showCentre = error == null && !session.loading && !session.buffering,
                )
            }

            session.upNext?.let { up ->
                UpNextCard(
                    up,
                    shown,
                    onPlay = session::playNext,
                    modifier = Modifier.align(Alignment.BottomEnd),
                )
            }

            session.notice?.let { text ->
                Text(
                    text,
                    color = Alles.Text,
                    style = MaterialTheme.typography.labelLarge,
                    modifier =
                        Modifier.align(Alignment.TopCenter)
                            .padding(top = 72.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Alles.Surface.copy(alpha = 0.92f))
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }

            menu?.let { kind ->
                val entries =
                    when (kind) {
                        PlayerMenu.Subtitles ->
                            buildList {
                                add(
                                    Choice("Off", session.subtitleIndex == null) {
                                        session.chooseSubtitle(null)
                                    }
                                )
                                playback?.subtitles.orEmpty().forEach { track ->
                                    add(
                                        Choice(
                                            if (track.url != null) track.label
                                            else "${track.label} (burned in)",
                                            session.subtitleIndex == track.index,
                                        ) {
                                            session.chooseSubtitle(track)
                                        }
                                    )
                                }
                            }
                        PlayerMenu.Audio ->
                            playback?.audio.orEmpty().map { track ->
                                Choice(track.label, playback?.audioIndex == track.index) {
                                    session.chooseAudio(track)
                                }
                            }
                        PlayerMenu.Speed ->
                            speeds.map { rate ->
                                Choice(speedLabel(rate), session.speed == rate) {
                                    session.changeSpeed(rate)
                                }
                            }
                    }
                MenuSheet(kind.title, entries, onDismiss = { menu = null })
            }

            if (error != null) {
                ErrorCard(
                    error,
                    session.jellyfinUrl,
                    onJellyfin = { openUrl(context, session.jellyfinUrl) },
                    onClose = onClose,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun SeekFlash(flash: Flash) {
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(flash.id) {
        alpha.snapTo(1f)
        alpha.animateTo(0f, tween(650))
    }
    Box(Modifier.fillMaxSize().alpha(alpha.value)) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.align(if (flash.forward) Alignment.CenterEnd else Alignment.CenterStart)
                    .padding(horizontal = 72.dp)
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f)),
        ) {
            Icon(
                if (flash.forward) Icons.Rounded.Forward10 else Icons.Rounded.Replay10,
                null,
                tint = Alles.Lime,
                modifier = Modifier.size(36.dp),
            )
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun Controls(
    session: PlayerSession,
    title: String,
    subtitle: String?,
    scrub: Long?,
    landscape: Boolean,
    canPip: Boolean,
    onScrub: (Long?) -> Unit,
    onSeek: (Long) -> Unit,
    onTouch: () -> Unit,
    onClose: () -> Unit,
    onOpenJellyfin: () -> Unit,
    onMenu: (PlayerMenu) -> Unit,
    onPip: () -> Unit,
    onRotate: () -> Unit,
    showCentre: Boolean,
) {
    val playback = session.playback
    val position = scrub ?: session.positionMs
    val captionsOn = session.subtitleIndex != null
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout)) {
        // Top: back, title, Jellyfin.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier =
                Modifier.align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent)
                        )
                    )
                    .padding(horizontal = 12.dp, vertical = 12.dp),
        ) {
            PlayerButton(Icons.AutoMirrored.Rounded.ArrowBack, "Close player", onClick = onClose)
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    color = Alles.Text,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        subtitle,
                        color = Alles.TextSoft,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (session.jellyfinUrl.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                        Modifier.clip(RoundedCornerShape(20.dp))
                            .background(Color.White.copy(alpha = 0.14f))
                            .pressable(onClick = onOpenJellyfin, label = "Watch in Jellyfin")
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.OpenInNew,
                        null,
                        tint = Alles.Text,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Jellyfin",
                        color = Alles.Text,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }

        // Centre: the big play/pause.
        if (showCentre) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.align(Alignment.Center)
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.6f))
                        .pressable(
                            onClick = {
                                session.toggle()
                                onTouch()
                            },
                            label =
                                if (session.playWhenReady && !session.ended) "Pause" else "Play",
                        ),
            ) {
                Icon(
                    if (session.playWhenReady && !session.ended) Icons.Rounded.Pause
                    else Icons.Rounded.PlayArrow,
                    null,
                    tint = Alles.Lime,
                    modifier = Modifier.size(44.dp),
                )
            }
        }

        // Bottom: seek bar and buttons.
        Column(
            modifier =
                Modifier.align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                        )
                    )
                    .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            SeekBar(
                position = position,
                buffered = session.bufferedMs,
                duration = session.durationMs,
                onScrub = onScrub,
                onSeek = onSeek,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlayerButton(Icons.Rounded.Replay10, "Back 10 seconds") {
                    session.skip(-10)
                    onTouch()
                }
                PlayerButton(Icons.Rounded.Forward10, "Forward 10 seconds") {
                    session.skip(10)
                    onTouch()
                }
                Text(
                    "${clockTime(position)} / ${clockTime(session.durationMs)}",
                    color = Alles.Text,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(start = 8.dp),
                )
                Spacer(Modifier.weight(1f))
                if (!playback?.subtitles.isNullOrEmpty()) {
                    PlayerButton(
                        Icons.Rounded.ClosedCaption,
                        "Subtitles",
                        tint = if (captionsOn) Alles.Lime else Alles.Text,
                    ) {
                        onMenu(PlayerMenu.Subtitles)
                    }
                }
                if ((playback?.audio?.size ?: 0) >= 2) {
                    PlayerButton(Icons.Rounded.Audiotrack, "Audio") { onMenu(PlayerMenu.Audio) }
                }
                PlayerButton(Icons.Rounded.Speed, "Playback speed") { onMenu(PlayerMenu.Speed) }
                if (canPip)
                    PlayerButton(
                        Icons.Rounded.PictureInPictureAlt,
                        "Picture in picture",
                        onClick = onPip,
                    )
                PlayerButton(
                    Icons.Rounded.ScreenRotation,
                    if (landscape) "Portrait" else "Landscape",
                    onClick = onRotate,
                )
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun PlayerButton(
    icon: ImageVector,
    label: String,
    tint: Color = Alles.Text,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.size(44.dp)
                .clip(CircleShape)
                .pressable(onClick = onClick, label = label)
                .semantics { contentDescription = label },
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(26.dp))
    }
}

/** Buffered (lighter) and played (lime) parts and a draggable knob. */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun SeekBar(
    position: Long,
    buffered: Long,
    duration: Long,
    onScrub: (Long?) -> Unit,
    onSeek: (Long) -> Unit,
) {
    var width by remember { mutableIntStateOf(1) }
    val scrubbing = rememberUpdatedState(onScrub)
    val seeking = rememberUpdatedState(onSeek)
    val total = duration.coerceAtLeast(1)
    fun fraction(x: Float) = (x / width).coerceIn(0f, 1f)
    val played = (position.toFloat() / total).coerceIn(0f, 1f)
    val ahead = (buffered.toFloat() / total).coerceIn(0f, 1f)
    val knob = 16.dp
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier =
            Modifier.fillMaxWidth()
                .height(32.dp)
                .onSizeChanged { width = it.width.coerceAtLeast(1) }
                .semantics { contentDescription = "Position" }
                .pointerInput(duration) {
                    detectTapGestures { at -> seeking.value((fraction(at.x) * total).toLong()) }
                }
                .pointerInput(duration) {
                    var last: Long? = null
                    detectHorizontalDragGestures(
                        onDragStart = { at: Offset ->
                            last = (fraction(at.x) * total).toLong()
                            scrubbing.value(last)
                        },
                        onDragEnd = {
                            scrubbing.value(null)
                            last?.let { seeking.value(it) }
                            last = null
                        },
                        onDragCancel = {
                            scrubbing.value(null)
                            last = null
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            last = (fraction(change.position.x) * total).toLong()
                            scrubbing.value(last)
                        },
                    )
                },
    ) {
        val track = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape)
        Box(track.background(Color.White.copy(alpha = 0.25f)))
        Box(track.fillMaxWidth(ahead).background(Color.White.copy(alpha = 0.45f)))
        Box(track.fillMaxWidth(played).background(Alles.Lime))
        Box(
            Modifier.offset { IntOffset((played * width - knob.toPx() / 2).roundToInt(), 0) }
                .size(knob)
                .clip(CircleShape)
                .background(Alles.Lime)
        )
    }
}

/** A menu above the controls, anchored bottom right, with a check on the current choice. */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun MenuSheet(
    title: String,
    entries: List<Choice>,
    onDismiss: () -> Unit,
) {
    Box(
        Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .pointerInput(Unit) { detectTapGestures { onDismiss() } }
            .windowInsetsPadding(WindowInsets.displayCutout)
    ) {
        Column(
            modifier =
                Modifier.align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 72.dp)
                    .widthIn(min = 220.dp, max = 340.dp)
                    .heightIn(max = 300.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Alles.SurfaceHigh)
                    .pointerInput(Unit) { detectTapGestures {} }
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 6.dp)
        ) {
            Text(
                title,
                color = Alles.Muted,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            entries.forEach { (label, current, run) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                        Modifier.fillMaxWidth()
                            .pressable(
                                onClick = {
                                    onDismiss()
                                    run()
                                },
                                label = label,
                            )
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    if (current) {
                        Icon(
                            Icons.Rounded.Check,
                            null,
                            tint = Alles.Lime,
                            modifier = Modifier.size(20.dp),
                        )
                    } else {
                        Spacer(Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        label,
                        color = if (current) Alles.Lime else Alles.Text,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** The next episode: before the end "Play next", after it "Play now · 10" counting down. */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun UpNextCard(
    up: UpNext,
    controlsShown: Boolean,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val item: TvItem = up.item
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
            modifier
                .windowInsetsPadding(WindowInsets.displayCutout)
                .padding(end = 24.dp, bottom = if (controlsShown) 104.dp else 24.dp)
                .widthIn(max = 400.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Alles.Surface.copy(alpha = 0.94f))
                .border(BorderStroke(1.dp, Alles.Outline), RoundedCornerShape(20.dp))
                .padding(12.dp),
    ) {
        Artwork(
            item.thumb ?: item.poster,
            Modifier.width(120.dp).height(68.dp).clip(RoundedCornerShape(10.dp)),
            item.title,
        )
        Column(
            Modifier.weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                "Up next",
                color = Alles.Lime,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                item.subtitle ?: item.title,
                color = Alles.Text,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier.padding(top = 6.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Alles.Lime)
                        .pressable(onClick = onPlay, label = "Play next")
                        .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Icon(
                    Icons.Rounded.PlayArrow,
                    null,
                    tint = Alles.Ink,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    if (up.ended) "Play now · ${up.left}" else "Play next",
                    color = Alles.Ink,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun ErrorCard(
    message: String,
    jellyfinUrl: String,
    onJellyfin: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
            modifier
                .padding(24.dp)
                .widthIn(max = 420.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Alles.Surface.copy(alpha = 0.96f))
                .padding(24.dp),
    ) {
        Icon(Icons.Rounded.ErrorOutline, null, tint = Alles.Coral, modifier = Modifier.size(32.dp))
        Text(
            message,
            color = Alles.Text,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (jellyfinUrl.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                        Modifier.clip(RoundedCornerShape(22.dp))
                            .background(Alles.SurfaceHigh)
                            .pressable(onClick = onJellyfin, label = "Watch in Jellyfin")
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.OpenInNew,
                        null,
                        tint = Alles.Text,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Watch in Jellyfin",
                        color = Alles.Text,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
            Box(
                modifier =
                    Modifier.clip(RoundedCornerShape(22.dp))
                        .background(Alles.Lime)
                        .pressable(onClick = onClose, label = "Close")
                        .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text("Close", color = Alles.Ink, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
