package dev.pschmitt.alles.ui.player

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import dev.pschmitt.alles.AllesApplication
import dev.pschmitt.alles.ui.LockedTab
import dev.pschmitt.alles.ui.PrivateTabs
import dev.pschmitt.alles.ui.ProtectPrivateContent
import dev.pschmitt.alles.ui.theme.AllesTheme

/** Full-screen video player for the TV tab: Media3 under custom Compose controls. */
@androidx.annotation.OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {
    private lateinit var session: PlayerSession
    private var inPip by mutableStateOf(false)
    private var landscape by mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val itemId = intent.getStringExtra(EXTRA_ITEM_ID)
        if (itemId == null) {
            finish()
            return
        }
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.attributes =
            window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        hideSystemBars()

        val app = AllesApplication.from(this)
        val repository =
            if (intent.getBooleanExtra(EXTRA_IMPERSONATION, false)) {
                app.impersonation.value?.takeIf { it.session.token.value != null }
            } else app.repository
        if (repository == null) {
            finish()
            return
        }
        val stash = intent.getBooleanExtra(EXTRA_STASH, false)
        session =
            PlayerSession(
                repository = repository,
                scope = lifecycleScope,
                appScope = app.scope,
                player = ExoPlayer.Builder(this).build(),
                prefs = getSharedPreferences("alles-player", Context.MODE_PRIVATE),
                itemId = itemId,
                fromStart = intent.getBooleanExtra(EXTRA_FROM_START, false),
                fallbackUrl = intent.getStringExtra(EXTRA_URL).orEmpty(),
                downloads = app.mediaDownloads,
                stash = stash,
            )

        setContent {
            AllesTheme {
                BackHandler(onBack = ::close)
                val required by app.privateTabs.required.collectAsStateWithLifecycle()
                val unlocked by app.privateTabs.unlocked.collectAsStateWithLifecycle()
                val section = PrivateTabs.Section.Stash
                val protected = stash && section in required
                val locked = protected && section !in unlocked
                ProtectPrivateContent(protected)
                LaunchedEffect(locked) {
                    if (locked) session.player.pause() else session.start()
                }
                if (locked) {
                    LockedTab(app.privateTabs, section)
                } else
                    PlayerScreen(
                        session = session,
                        title = intent.getStringExtra(EXTRA_TITLE).orEmpty(),
                        subtitle = intent.getStringExtra(EXTRA_SUBTITLE),
                        inPip = inPip,
                        landscape = landscape,
                        onClose = ::close,
                        onPip = if (protected) null else ::enterPip,
                        onRotate = ::rotate,
                    )
            }
        }
    }

    private fun hideSystemBars() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    private fun close() {
        session.close()
        finish()
    }

    private fun rotate() {
        landscape = !landscape
        requestedOrientation =
            if (landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
    }

    private fun enterPip() {
        if (
            intent.getBooleanExtra(EXTRA_STASH, false) &&
                PrivateTabs.Section.Stash in AllesApplication.from(this).privateTabs.required.value
        )
            return
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        runCatching {
            enterPictureInPictureMode(
                PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()
            )
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (::session.isInitialized && session.isPlaying && session.error == null) enterPip()
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: android.content.res.Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
    }

    override fun onStop() {
        super.onStop()
        if (!::session.isInitialized) return
        // A dismissed picture-in-picture window stops the activity while still in PiP mode.
        if (isInPictureInPictureMode) close() else session.player.pause()
    }

    override fun onDestroy() {
        if (::session.isInitialized) {
            session.close()
            session.player.release()
        }
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_ITEM_ID = "itemId"
        private const val EXTRA_STASH = "stash"

        fun stashIntent(context: Context, id: String, title: String) =
            intent(context, id, title, null, "").putExtra(EXTRA_STASH, true)

        private const val EXTRA_IMPERSONATION = "impersonating"
        private const val EXTRA_FROM_START = "fromStart"
        private const val EXTRA_URL = "url"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_SUBTITLE = "subtitle"

        fun intent(
            context: Context,
            itemId: String,
            title: String,
            subtitle: String?,
            jellyfinUrl: String,
            fromStart: Boolean = false,
        ) =
            Intent(context, PlayerActivity::class.java)
                .putExtra(EXTRA_ITEM_ID, itemId)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_SUBTITLE, subtitle)
                .putExtra(EXTRA_URL, jellyfinUrl)
                .putExtra(EXTRA_FROM_START, fromStart)
                .putExtra(
                    EXTRA_IMPERSONATION,
                    AllesApplication.from(context).impersonation.value != null,
                )
    }
}
