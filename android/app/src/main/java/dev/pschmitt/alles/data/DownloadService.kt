package dev.pschmitt.alles.data

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.pschmitt.alles.AllesApplication
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Keeps the process in the foreground with a progress notification while downloads run. */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watching: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val downloads = AllesApplication.from(this).mediaDownloads
        ServiceCompat.startForeground(
            this,
            DownloadNotifications.PROGRESS_ID,
            DownloadNotifications.progress(this, downloads.status.value),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
        if (watching == null)
            watching = scope.launch {
                downloads.status.collect { status ->
                    if (status.values.none { it is MediaDownloads.Status.Downloading }) {
                        ServiceCompat.stopForeground(
                            this@DownloadService,
                            ServiceCompat.STOP_FOREGROUND_REMOVE,
                        )
                        stopSelf()
                    } else
                        getSystemService(NotificationManager::class.java)
                            .notify(
                                DownloadNotifications.PROGRESS_ID,
                                DownloadNotifications.progress(this@DownloadService, status),
                            )
                }
            }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, DownloadService::class.java),
            )
        }
    }
}

/** Cancel, Retry and Dismiss on the download notifications. */
class DownloadActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val downloads = AllesApplication.from(context).mediaDownloads
        val key = DownloadNotifications.key(intent)
        when (intent.action) {
            DownloadNotifications.ACTION_CANCEL ->
                if (key != null) downloads.cancel(key) else downloads.cancelAll()
            DownloadNotifications.ACTION_RETRY ->
                if (key != null && !downloads.retry(key)) {
                    // The app was restarted since: open it to start the download again.
                    DownloadNotifications.dismissResult(context, key)
                    context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
                        context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
            DownloadNotifications.ACTION_DISMISS -> if (key != null) downloads.cancel(key)
        }
    }
}

object DownloadNotifications {
    const val CHANNEL = "downloads"
    const val PROGRESS_ID = 0x0d0a
    const val ACTION_CANCEL = "dev.pschmitt.alles.download.CANCEL"
    const val ACTION_RETRY = "dev.pschmitt.alles.download.RETRY"
    const val ACTION_DISMISS = "dev.pschmitt.alles.download.DISMISS"
    private const val EXTRA_KEY = "key"
    private const val RESULT_TAG = "download"

    private val keys = ConcurrentHashMap<Int, MediaDownloads.Key>()

    private fun id(key: MediaDownloads.Key): Int = key.hashCode().also { keys[it] = key }

    fun key(intent: Intent): MediaDownloads.Key? =
        intent.getIntExtra(EXTRA_KEY, 0).takeIf { intent.hasExtra(EXTRA_KEY) }?.let(keys::get)

    private fun action(context: Context, action: String, key: MediaDownloads.Key?) =
        PendingIntent.getBroadcast(
            context,
            (action + (key?.let(::id) ?: 0)).hashCode(),
            Intent(context, DownloadActionReceiver::class.java).setAction(action).apply {
                if (key != null) putExtra(EXTRA_KEY, id(key))
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun open(context: Context): PendingIntent? =
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            PendingIntent.getActivity(
                context,
                0,
                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }

    fun progress(
        context: Context,
        status: Map<MediaDownloads.Key, MediaDownloads.Status>,
    ): Notification {
        val running = status.entries.filter { it.value is MediaDownloads.Status.Downloading }
        val all = running.map { it.value as MediaDownloads.Status.Downloading }
        val received = all.sumOf { it.received }
        val total = all.takeIf { list -> list.all { it.total != null } }?.sumOf { it.total!! }
        val speed = all.sumOf { it.bytesPerSecond }
        val single = running.singleOrNull()
        val title =
            single?.value?.title?.let { "Downloading $it" }
                ?: if (running.isEmpty()) "Preparing download"
                else "Downloading ${running.size} files"
        val text =
            listOfNotNull(
                    when {
                        received == 0L -> "Starting…"
                        total != null -> "${formatBytes(received)} of ${formatBytes(total)}"
                        else -> formatBytes(received)
                    },
                    speed.takeIf { it > 0 }?.let { "${formatBytes(it)}\u2060/\u2060s" },
                )
                .joinToString(" · ")
        return NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setColor(0xFFC8F031.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(open(context))
            .apply {
                if (total != null && total > 0)
                    setProgress(1000, (received * 1000 / total).toInt().coerceIn(0, 1000), false)
                else setProgress(0, 0, true)
                addAction(0, "Cancel", action(context, ACTION_CANCEL, single?.key))
            }
            .build()
    }

    fun finished(context: Context, key: MediaDownloads.Key, title: String) {
        post(
            context,
            key,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setColor(0xFFC8F031.toInt())
                .setContentTitle("Downloaded")
                .setContentText(title)
                .setAutoCancel(true)
                .setContentIntent(open(context))
                .build(),
        )
    }

    fun failed(context: Context, key: MediaDownloads.Key, title: String, message: String) {
        post(
            context,
            key,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_warning)
                .setColor(0xFFC8F031.toInt())
                .setContentTitle("Couldn't download $title")
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setAutoCancel(true)
                .setContentIntent(open(context))
                .addAction(0, "Retry", action(context, ACTION_RETRY, key))
                .addAction(0, "Dismiss", action(context, ACTION_DISMISS, key))
                .build(),
        )
    }

    fun dismissResult(context: Context, key: MediaDownloads.Key) {
        NotificationManagerCompat.from(context).cancel(RESULT_TAG, id(key))
    }

    private fun post(context: Context, key: MediaDownloads.Key, notification: Notification) {
        if (
            Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED
        )
            return
        NotificationManagerCompat.from(context).notify(RESULT_TAG, id(key), notification)
    }
}

/** Sizes as the TV tab shows them: 1000-based, one decimal below 100. */
fun formatBytes(value: Long): String {
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var size = value.toDouble()
    var unit = 0
    while (size >= 1000 && unit < units.lastIndex) {
        size /= 1000
        unit += 1
    }
    val text = if (size >= 100 || unit == 0) Math.round(size).toString() else "%.1f".format(size)
    // No line break inside a size.
    return "$text\u00A0${units[unit]}"
}
