package dev.pschmitt.alles.ui.player

import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import dev.pschmitt.alles.data.MediaDownloads
import dev.pschmitt.alles.data.Repository
import dev.pschmitt.alles.net.ApiException
import dev.pschmitt.alles.net.TvItem
import dev.pschmitt.alles.net.TvPlayRequest
import dev.pschmitt.alles.net.TvPlayback
import dev.pschmitt.alles.net.TvTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The "Up next" card: [left] counts down from 10 once the video ended. */
data class UpNext(val item: TvItem, val ended: Boolean, val left: Int = 10)

/**
 * One viewing: the Media3 player, the Alles stream token and everything the controls show. The same
 * flow as `class Player` in web/app.js.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class PlayerSession(
    private val repository: Repository,
    private val scope: CoroutineScope,
    private val appScope: CoroutineScope,
    val player: ExoPlayer,
    private val prefs: SharedPreferences,
    private val itemId: String,
    private val fromStart: Boolean,
    /** Jellyfin link of the item, for the error card before a playback exists. */
    private val fallbackUrl: String,
    private val downloads: MediaDownloads,
    private val stash: Boolean,
) {
    private val api = repository.api

    var playback by mutableStateOf<TvPlayback?>(null)
        private set

    var request by mutableStateOf(TvPlayRequest(itemId))
        private set

    /** The chosen subtitle (a track index), null for off. */
    var subtitleIndex by mutableStateOf<Int?>(null)
        private set

    var error by mutableStateOf<String?>(null)
        private set

    var notice by mutableStateOf<String?>(null)
        private set

    /** Waiting for the server (starting, switching tracks, next episode). */
    var loading by mutableStateOf(true)
        private set

    var buffering by mutableStateOf(false)
        private set

    var isPlaying by mutableStateOf(false)
        private set

    /** The user wants it running (true while buffering too); the controls hide only then. */
    var playWhenReady by mutableStateOf(true)
        private set

    var positionMs by mutableLongStateOf(0)
        private set

    var bufferedMs by mutableLongStateOf(0)
        private set

    var durationMs by mutableLongStateOf(0)
        private set

    var speed by mutableFloatStateOf(1f)
        private set

    var upNext by mutableStateOf<UpNext?>(null)
        private set

    var ended by mutableStateOf(false)
        private set

    val jellyfinUrl: String
        get() = playback?.jellyfinUrl?.takeIf { it.isNotBlank() } ?: fallbackUrl

    /** The stream token, null once the server was told to free it. */
    private var token: String? = null
    private var lastReport = 0L
    private var retries = 0
    private var closing = false
    private var started = false
    private var playingLocal = false
    private var countdown: Job? = null
    private var noticeJob: Job? = null
    private var pollJob: Job? = null
    private var loadJob: Job? = null

    private val listener =
        object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                this@PlayerSession.isPlaying = isPlaying
                if (!isPlaying && player.playbackState != Player.STATE_ENDED) report(false)
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                this@PlayerSession.playWhenReady = playWhenReady
            }

            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) retries = 0
                if (state == Player.STATE_ENDED && !loading) {
                    ended = true
                    report(false)
                    showUpNext(true)
                } else if (state != Player.STATE_ENDED) ended = false
            }

            override fun onTracksChanged(tracks: Tracks) = applySubtitle()

            override fun onPlayerError(e: PlaybackException) {
                if (closing || loading) return
                val pb = playback
                if (playingLocal) {
                    playingLocal = false
                    loadJob = scope.launch {
                        try {
                            loadOnline()
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            fail("Couldn't play this download or start the stream.")
                        }
                    }
                    return
                }
                if (pb == null) {
                    fail("This video can't be played here.")
                    return
                }
                if (retries < 3) {
                    retries += 1
                    scope.launch {
                        delay(1000L * retries)
                        if (!closing) player.prepare()
                    }
                } else {
                    fail(
                        if (pb.kind == "hls") "The stream stopped. Try again in a moment."
                        else "This video can't be played here."
                    )
                }
            }
        }

    init {
        player.addListener(listener)
        pollJob = scope.launch { poll() }
    }

    fun start() {
        if (started) return
        started = true
        loadJob = scope.launch {
            try {
                if (loadSaved(itemId)) return@launch
                loadOnline()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(message(e))
            }
        }
    }

    private suspend fun loadOnline() {
        if (stash) {
            val link = api.stashPlay(itemId)
            startStandalone(MediaItem.fromUri(api.absoluteUrl(link.url)))
        } else {
            load(TvPlayRequest(itemId, startMs = if (fromStart) 0 else null))
        }
    }

    private suspend fun loadSaved(id: String): Boolean {
        val user = repository.state.first().snapshot?.user ?: return false
        if (
            repository.session.token.value == null ||
                (stash &&
                    (repository.impersonating ||
                        user.username != "pschmitt" ||
                        !user.admin ||
                        !user.connectors.stash))
        )
            return false
        val library =
            MediaDownloads.Library(
                repository.session.serverUrl,
                user.username,
                if (stash) "stash" else "tv",
            )
        val file =
            withContext(Dispatchers.IO) { downloads.localFile(MediaDownloads.Key(library, id)) }
                ?: return false
        playingLocal = true
        startStandalone(MediaItem.fromUri(Uri.fromFile(file)))
        return true
    }

    private fun startStandalone(item: MediaItem) {
        playback = null
        player.setMediaItem(item)
        player.playWhenReady = true
        loading = false
        player.prepare()
    }

    private fun message(e: Exception) =
        (e as? ApiException)?.readable?.takeIf { it.isNotBlank() }
            ?: e.message?.takeIf { it.isNotBlank() }
            ?: "Couldn't start playback"

    private suspend fun poll() {
        while (true) {
            delay(250)
            val duration = player.duration
            durationMs =
                if (duration != C.TIME_UNSET && duration > 0) duration
                else playback?.durationMs ?: 0
            positionMs = player.currentPosition.coerceAtLeast(0)
            bufferedMs = player.bufferedPosition.coerceAtLeast(0)
            speed = player.playbackParameters.speed
            val next = playback?.next
            val left = durationMs - positionMs
            // Up next during the credits of a real episode, not a short clip.
            if (next != null && durationMs > 300_000 && left in 1..29_999 && !loading) {
                if (upNext == null) showUpNext(false)
            }
            if (player.isPlaying && System.currentTimeMillis() - lastReport > 15_000) report(false)
        }
    }

    private fun say(text: String) {
        notice = text
        noticeJob?.cancel()
        noticeJob = scope.launch {
            delay(2500)
            notice = null
        }
    }

    private fun fail(text: String) {
        loading = false
        buffering = false
        error = text
    }

    /**
     * Ask the server for a stream and start it; [keepSubtitle] leaves the subtitle choice alone.
     */
    private suspend fun load(
        req: TvPlayRequest,
        keepPosition: Boolean = false,
        keepSubtitle: Boolean = false,
    ) {
        val resumeAt = if (keepPosition) player.currentPosition else null
        loading = true
        error = null
        upNext = null
        ended = false
        countdown?.cancel()
        // Free the old stream first; its token is dead afterwards.
        val old = token
        if (old != null) {
            val position = player.currentPosition
            token = null
            player.pause()
            runCatching { api.tvProgress(old, position, true) }
        }
        val pb = api.tvPlay(req)
        if (closing) {
            runCatching { api.tvProgress(pb.token, 0, true) }
            return
        }
        playback = pb
        request = req
        token = pb.token
        lastReport = System.currentTimeMillis()
        retries = 0
        if (!keepSubtitle) {
            var wanted = pb.subtitleIndex
            // First start: the language picked last time, if this item has it.
            if (wanted == null && !req.burn && req.subtitleIndex == null) {
                val language = prefs.getString(PREF_SUBTITLES, "").orEmpty()
                if (language.isNotEmpty()) {
                    wanted =
                        pb.subtitles
                            .firstOrNull { it.url != null && it.language == language }
                            ?.index
                }
            }
            subtitleIndex = wanted
        }
        val subtitles =
            pb.subtitles
                .filter { it.url != null }
                .map {
                    MediaItem.SubtitleConfiguration.Builder(Uri.parse(api.absoluteUrl(it.url!!)))
                        .setMimeType(MimeTypes.TEXT_VTT)
                        .setLanguage(it.language)
                        .setLabel(it.label)
                        .setId(subtitleId(it.index))
                        .build()
                }
        val item =
            MediaItem.Builder()
                .setUri(api.absoluteUrl(pb.url))
                .setSubtitleConfigurations(subtitles)
                .apply { if (pb.kind == "hls") setMimeType(MimeTypes.APPLICATION_M3U8) }
                .build()
        // Text subtitles stay off until applySubtitle() picks one.
        player.trackSelectionParameters =
            player.trackSelectionParameters
                .buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
        player.setMediaItem(item, resumeAt ?: pb.startMs)
        player.prepare()
        player.playWhenReady = true
        loading = false
        applySubtitle()
    }

    private fun subtitleId(index: Int) = "alles-sub-$index"

    private fun matches(id: String?, index: Int) =
        id != null && (id == subtitleId(index) || id.endsWith(":${subtitleId(index)}"))

    /** Show the chosen text subtitle, or none. Runs again when the tracks have loaded. */
    private fun applySubtitle() {
        val wanted = subtitleIndex?.takeIf { !request.burn }
        val params = player.trackSelectionParameters.buildUpon()
        if (wanted == null) {
            params.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            params.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            val group =
                player.currentTracks.groups.firstOrNull { group ->
                    group.type == C.TRACK_TYPE_TEXT &&
                        (0 until group.length).any { matches(group.getTrackFormat(it).id, wanted) }
                }
            if (group != null)
                params.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
        }
        val built = params.build()
        if (built != player.trackSelectionParameters) player.trackSelectionParameters = built
    }

    fun chooseSubtitle(subtitle: TvTrack?) {
        prefs.edit { putString(PREF_SUBTITLES, subtitle?.language.orEmpty()) }
        if (subtitle == null) {
            if (request.burn) {
                restart(
                    request.copy(
                        subtitleIndex = null,
                        burn = false,
                        startMs = player.currentPosition,
                    ),
                    keepSubtitle = true,
                ) {
                    subtitleIndex = null
                    applySubtitle()
                }
            } else {
                subtitleIndex = null
                applySubtitle()
            }
            return
        }
        if (subtitle.url != null && !request.burn) {
            subtitleIndex = subtitle.index
            applySubtitle()
            return
        }
        // Image subtitles (or leaving burned-in ones): restart where we are.
        say(
            if (subtitle.url != null) "Switching subtitles…"
            else "Drawing these subtitles into the picture…"
        )
        restart(
            request.copy(
                subtitleIndex = subtitle.index,
                burn = subtitle.url == null,
                startMs = player.currentPosition,
            ),
            keepSubtitle = true,
        ) {
            subtitleIndex = subtitle.index
            applySubtitle()
        }
    }

    fun chooseAudio(track: TvTrack) {
        if (track.index == playback?.audioIndex) return
        say("Switching audio…")
        restart(
            request.copy(audioIndex = track.index, startMs = player.currentPosition),
            keepSubtitle = true,
        ) {}
    }

    private fun restart(req: TvPlayRequest, keepSubtitle: Boolean, then: () -> Unit) {
        loadJob?.cancel()
        loadJob = scope.launch {
            try {
                load(req, keepPosition = true, keepSubtitle = keepSubtitle)
                then()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(message(e))
            }
        }
    }

    fun changeSpeed(rate: Float) = player.setPlaybackSpeed(rate)

    fun toggle() {
        when {
            error != null || loading -> return
            player.playbackState == Player.STATE_ENDED -> {
                countdown?.cancel()
                upNext = null
                player.seekTo(0)
                player.play()
            }
            player.isPlaying -> player.pause()
            else -> player.play()
        }
    }

    fun skip(seconds: Int) = seek(player.currentPosition + seconds * 1000L)

    fun seek(ms: Long) {
        val limit = (durationMs - 500).coerceAtLeast(0)
        val target = ms.coerceIn(0, limit)
        player.seekTo(target)
        positionMs = target
    }

    private fun showUpNext(ended: Boolean) {
        val next = playback?.next ?: return
        if (upNext != null && !ended) return
        countdown?.cancel()
        upNext = UpNext(next, ended)
        if (!ended) return
        countdown = scope.launch {
            var left = 10
            while (left > 0) {
                upNext = UpNext(next, true, left)
                delay(1000)
                left -= 1
            }
            playNext()
        }
    }

    fun playNext() {
        val next = playback?.next ?: return
        countdown?.cancel()
        loadJob?.cancel()
        loadJob = scope.launch {
            try {
                load(TvPlayRequest(next.id))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(message(e))
            }
        }
    }

    /** Progress to Jellyfin: every 15 s while playing, on pause, and `stopped` when leaving. */
    private fun report(stopped: Boolean) {
        val current = token ?: return
        if (closing && !stopped) return
        val position = player.currentPosition.coerceAtLeast(0)
        lastReport = System.currentTimeMillis()
        if (stopped) token = null
        (if (stopped) appScope else scope).launch {
            try {
                api.tvProgress(current, position, stopped)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {}
        }
    }

    /** Leave: stop the stream on the server, then refresh the TV tab's "Continue watching". */
    fun close() {
        if (closing) return
        val current = token
        val position = player.currentPosition.coerceAtLeast(0)
        closing = true
        token = null
        countdown?.cancel()
        pollJob?.cancel()
        loadJob?.cancel()
        player.removeListener(listener)
        player.stop()
        appScope.launch {
            if (current != null) runCatching { api.tvProgress(current, position, true) }
            if (!stash) repository.refreshTv()
        }
    }

    companion object {
        /** The web app's key. */
        const val PREF_SUBTITLES = "alles.subtitles"
    }
}
