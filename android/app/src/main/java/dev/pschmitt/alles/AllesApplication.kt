package dev.pschmitt.alles

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import dev.pschmitt.alles.data.Repository
import dev.pschmitt.alles.data.SessionStore
import dev.pschmitt.alles.data.db.AllesDatabase
import dev.pschmitt.alles.net.AllesApi
import dev.pschmitt.alles.push.Push
import dev.pschmitt.alles.sync.LiveUpdates
import dev.pschmitt.alles.sync.SyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class AllesApplication : Application() {
    /** Lives as long as the process: outlives screens for uploads and streams. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val privateTabs by lazy { dev.pschmitt.alles.ui.PrivateTabs(this) }

    val mediaDownloads by lazy { dev.pschmitt.alles.data.MediaDownloads(this, scope) }

    lateinit var repository: Repository
        private set

    val impersonation = kotlinx.coroutines.flow.MutableStateFlow<Repository?>(null)

    private lateinit var live: LiveUpdates

    override fun onCreate() {
        super.onCreate()
        CrashTrace.install(this)
        val session = SessionStore(this)
        CrashReporting.start(this, session.serverUrl, scope)
        repository = Repository(this, AllesDatabase.open(this), AllesApi(session), session)
        live = LiveUpdates(this, repository, scope)
        dev.pschmitt.alles.ui.components.MdiIcons.scope = scope
        dev.pschmitt.alles.ui.components.MdiIcons.loader = { repository.api.mdiPaths(it) }
        createChannels()
        SyncWorker.schedule(this)
        // Live events only while the app is visible; pushes cover the rest.
        ProcessLifecycleOwner.get()
            .lifecycle
            .addObserver(
                object : DefaultLifecycleObserver {
                    override fun onStart(owner: LifecycleOwner) {
                        live.start()
                        repository.live.start()
                        SyncWorker.kick(this@AllesApplication)
                    }

                    override fun onStop(owner: LifecycleOwner) {
                        privateTabs.lockAll()
                        live.stop()
                        repository.live.stop()
                    }
                }
            )
        if (session.token.value != null) Push.ensureRegistered(this)
    }

    private fun createChannels() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                    CHANNEL_NOTIFICATIONS,
                    getString(R.string.channel_notifications),
                    NotificationManager.IMPORTANCE_HIGH,
                )
                .apply { description = getString(R.string.channel_notifications_description) }
        )
        manager.createNotificationChannel(
            NotificationChannel(
                    dev.pschmitt.alles.data.DownloadNotifications.CHANNEL,
                    getString(R.string.channel_downloads),
                    NotificationManager.IMPORTANCE_LOW,
                )
                .apply { description = getString(R.string.channel_downloads_description) }
        )
    }

    companion object {
        const val CHANNEL_NOTIFICATIONS = "notifications"

        fun from(context: Context): AllesApplication =
            context.applicationContext as AllesApplication
    }
}
