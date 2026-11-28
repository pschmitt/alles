package dev.pschmitt.alles.push

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.pschmitt.alles.AllesApplication
import dev.pschmitt.alles.MainActivity
import dev.pschmitt.alles.R
import dev.pschmitt.alles.data.Repository
import dev.pschmitt.alles.net.ApiException
import dev.pschmitt.alles.sync.SyncWorker
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class NotificationInbox(private val context: Context, private val repository: Repository) {
    private val lock = Mutex()

    suspend fun drain() = lock.withLock {
        val session = repository.session
        val token = session.token.value ?: return@withLock
        if (
            !session.directNotifications ||
                !androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
        )
            return@withLock
        while (session.token.value == token && session.directNotifications) {
            val entries =
                try {
                    repository.api.notifications(session.notificationCursor)
                } catch (_: IOException) {
                    // The next reconnect or periodic sync retries using the same cursor.
                    return@withLock
                }
            if (entries.isEmpty()) return@withLock
            for ((id, payload) in entries) {
                if (session.token.value != token || !session.directNotifications) return@withLock
                Notifications.show(
                    context,
                    if (payload.tag == null) payload.copy(tag = "inbox-$id") else payload,
                )
                session.notificationCursor = id
            }
        }
    }
}

class DirectNotificationService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var listener: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = AllesApplication.from(this)
        val session = app.repository.session
        if (intent?.action == STOP) session.directNotifications = false
        if (!session.directNotifications || session.token.value == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                "Always-on notifications",
                NotificationManager.IMPORTANCE_LOW,
            )
        )
        val open =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE,
            )
        val stop =
            PendingIntent.getService(
                this,
                0,
                Intent(this, DirectNotificationService::class.java).setAction(STOP),
                PendingIntent.FLAG_IMMUTABLE,
            )
        val status =
            NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_bolt)
                .setContentTitle("Alles notifications are on")
                .setContentText("Listening directly to your Alles server")
                .setContentIntent(open)
                .setOngoing(true)
                .addAction(0, "Turn off", stop)
                .build()
        ServiceCompat.startForeground(
            this,
            STATUS_ID,
            status,
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
        if (listener?.isActive != true) {
            listener = scope.launch {
                session.token.collectLatest { token ->
                    if (token == null) {
                        stopSelf()
                        return@collectLatest
                    }
                    var backoff = 1_000L
                    while (isActive && session.directNotifications) {
                        app.notificationInbox.drain()
                        try {
                            app.repository.api.events().collect { event ->
                                backoff = 1_000
                                when (event.type) {
                                    "hello" -> {
                                        if (session.automaticLocationSharing) {
                                            SyncWorker.kick(this@DirectNotificationService)
                                        }
                                        app.notificationInbox.drain()
                                    }
                                    "notification",
                                    "notification_queued" -> app.notificationInbox.drain()
                                    "snapshot_changed" -> {
                                        if (event.reason == "lagged") app.notificationInbox.drain()
                                        SyncWorker.kick(this@DirectNotificationService)
                                    }
                                }
                            }
                        } catch (error: IOException) {
                            if (error is ApiException && error.code == 401) {
                                stopSelf()
                                return@collectLatest
                            }
                        }
                        delay(backoff)
                        backoff = (backoff * 2).coerceAtMost(60_000)
                    }
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "direct_delivery"
        private const val STATUS_ID = 73
        private const val STOP = "dev.pschmitt.alles.STOP_DIRECT_NOTIFICATIONS"

        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, DirectNotificationService::class.java),
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, DirectNotificationService::class.java))
        }
    }
}
